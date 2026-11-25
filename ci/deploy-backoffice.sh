#!/bin/sh
set -eu

: "${KUBE_NAMESPACE:?Namespace requis}"
: "${EXTERNAL_REGISTRY_IMAGE:?Registre requis}"
image_repository="$EXTERNAL_REGISTRY_IMAGE/backoffice"
digest=$(cat backoffice-image-digest.txt)
if ! printf '%s\n' "$digest" | grep -Eq '^sha256:[0-9a-f]{64}$'; then
    echo "Digest de l’image backoffice invalide." >&2
    exit 1
fi

k() { kubectl --request-timeout=30s -n "$KUBE_NAMESPACE" "$@"; }

render_dir=$(mktemp -d)
trap 'rm -rf "$render_dir"' EXIT
cp k8s/backoffice.yaml "$render_dir/"
cat > "$render_dir/kustomization.yaml" <<EOF
apiVersion: kustomize.config.k8s.io/v1beta1
kind: Kustomization
resources:
  - backoffice.yaml
images:
  - name: $image_repository
    digest: $digest
EOF
kubectl kustomize "$render_dir" > "$render_dir/rendered.yaml"
grep -Fq "image: $image_repository@$digest" "$render_dir/rendered.yaml"

k get secret gitlab-com-registry nginx-tls -o name
k apply --dry-run=server -f "$render_dir/rendered.yaml"
k apply -f "$render_dir/rendered.yaml"
kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-backoffice --timeout=600s

public_url=https://dams5-02.students.polytech.lange.xyz/backoffice
for path in / /promotions /auth/callback; do
    curl --fail --silent --show-error --retry 3 --retry-all-errors --max-time 15 \
        "$public_url$path" -o "$render_dir/smoke.html"
    grep -Fq '/backoffice/assets/' "$render_dir/smoke.html"
done

redirect=$(curl --silent --show-error --max-time 15 -o /dev/null \
    -w '%{http_code} %{redirect_url}' "http://${public_url#https://}/promotions")
case "$redirect" in
    "301 $public_url/promotions"|"308 $public_url/promotions") ;;
    *)
        echo "La route HTTP du backoffice doit rediriger vers son URL HTTPS." >&2
        exit 1
        ;;
esac
