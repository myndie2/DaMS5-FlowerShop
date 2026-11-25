#!/usr/bin/env bash
# One job owns the image from its construction to its optional publication.
set -euo pipefail
umask 077

: "${IMAGE_SERVICE:?}"
: "${IMAGE_CONTEXT:?}"
: "${IMAGE_DIGEST_FILE:?}"
: "${CI_PROJECT_DIR:?}"
: "${CI_COMMIT_SHA:?}"
: "${CI_JOB_ID:?}"
cd "$CI_PROJECT_DIR"
[[ "$IMAGE_SERVICE" =~ ^[a-z0-9]+(-[a-z0-9]+)*$ ]]
[[ "$IMAGE_DIGEST_FILE" =~ ^[a-z0-9-]+\.txt$ ]]
if [[ -n "${IMAGE_JAR:-}" ]]; then
  test -s "$IMAGE_JAR"
fi
report_dir="$CI_PROJECT_DIR/ci-reports/$IMAGE_SERVICE"
mkdir -p "$report_dir"
# Do not reuse a digest left by a previous job on the runner.
rm -f -- "$CI_PROJECT_DIR/$IMAGE_DIGEST_FILE"
work_dir=$(mktemp -d)
local_image="localhost/flowershop/${IMAGE_SERVICE}:${CI_COMMIT_SHA}-${CI_JOB_ID}"
cleanup() {
  status=$?
  trap - EXIT
  buildah rmi "$local_image" >/dev/null 2>&1 || true
  rm -rf "$work_dir"
  exit "$status"
}
trap cleanup EXIT
trap 'exit 130' INT
trap 'exit 143' TERM

publish=false
if [[ "${CI_PIPELINE_SOURCE:-}" != merge_request_event && -z "${CI_MERGE_REQUEST_ID:-}" && "${CI_COMMIT_BRANCH:-}" == main &&
      "${CI_COMMIT_REF_PROTECTED:-}" == true ]]; then
  publish=true
  # Fail closed: a mistaken variable must never redirect a push to Polytech.
  if [ "${EXTERNAL_REGISTRY:-}" != registry.gitlab.com ] ||
     [ "${EXTERNAL_REGISTRY_IMAGE:-}" != registry.gitlab.com/laysa66/flowershop-images ]; then
    echo 'Destination de publication interdite.' >&2
    exit 1
  fi
  if [ -z "${EXTERNAL_REGISTRY_USER:-}" ] || [ -z "${EXTERNAL_REGISTRY_PASSWORD:-}" ]; then
    echo 'Identifiants GitLab.com absents.' >&2
    exit 1
  fi
fi

printf '\n=== Construction de %s ===\n' "$IMAGE_SERVICE"
buildah build --isolation=chroot --platform=linux/amd64 --pull=always \
  --format=docker --file "$IMAGE_CONTEXT/Dockerfile" --tag "$local_image" "$IMAGE_CONTEXT"
# Despite its name, this push exports a LOCAL archive; it contacts no registry.
buildah push "$local_image" "docker-archive:$work_dir/image.tar:$local_image"
printf '\n=== Scan local Trivy ===\n'
df -h "$work_dir" "$CI_PROJECT_DIR"
df -i "$work_dir" "$CI_PROJECT_DIR"
scan_status=0
trivy image --input "$work_dir/image.tar" --cache-dir "$work_dir/trivy-cache" \
  --scanners vuln --severity HIGH,CRITICAL --exit-code 1 --timeout 10m \
  --no-progress --format table --output "$report_dir/trivy-report.txt" || scan_status=$?
if [[ -f "$report_dir/trivy-report.txt" ]]; then
  cat "$report_dir/trivy-report.txt"
fi
if [[ "$scan_status" != 0 ]]; then
  echo 'Scan en échec : aucune publication.' >&2
  exit "$scan_status"
fi
if [[ "$publish" != true ]]; then
  echo 'Image validée. Branche/MR : aucune connexion ni publication vers un registre.'
  exit 0
fi

printf '\n=== Publication de l’archive scannée sur GitLab.com ===\n'
printf '%s' "$EXTERNAL_REGISTRY_PASSWORD" |
  skopeo login --authfile "$work_dir/auth.json" \
    --username "$EXTERNAL_REGISTRY_USER" --password-stdin "$EXTERNAL_REGISTRY"
skopeo copy --authfile "$work_dir/auth.json" --retry-times 3 \
  --digestfile "$work_dir/published-digest.txt" "docker-archive:$work_dir/image.tar" \
  "docker://${EXTERNAL_REGISTRY_IMAGE}/${IMAGE_SERVICE}:${CI_COMMIT_SHA}"
digest=$(cat "$work_dir/published-digest.txt")
if ! printf '%s\n' "$digest" | grep -Eq '^sha256:[0-9a-f]{64}$'; then
  echo 'Digest publié invalide.' >&2
  exit 1
fi
# Only a successfully published digest becomes a deployment artifact.
printf '%s\n' "$digest" > "$CI_PROJECT_DIR/$IMAGE_DIGEST_FILE"
