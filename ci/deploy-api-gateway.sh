#!/bin/sh
set -eu
: "${KUBE_NAMESPACE:?Namespace requis}"
: "${GATEWAY_IMAGE:?Digest Gateway requis}"
[ "$KUBE_NAMESPACE" = polytech-dams5-02 ] || exit 1
case "$GATEWAY_IMAGE" in
 registry.gitlab.com/laysa66/flowershop-images/api-gateway@sha256:*) ;;
 *) echo 'Image hors registre autorisé.' >&2; exit 1 ;;
esac
digest=${GATEWAY_IMAGE#registry.gitlab.com/laysa66/flowershop-images/api-gateway@sha256:}
[ "${#digest}" = 64 ] && ! printf '%s' "$digest" | grep -q '[^0-9a-f]' || exit 1
base=${GATEWAY_PUBLIC_BASE_URL:-https://dams5-02.students.polytech.lange.xyz}
base=${base%/}
[ "$base" = https://dams5-02.students.polytech.lange.xyz ] || exit 1
k() { kubectl --request-timeout=30s -n "$KUBE_NAMESPACE" "$@"; }
[ "$(kubectl config current-context)" = dams5-02 ] || { echo 'Contexte attendu : dams5-02.' >&2; exit 1; }
k get secret gitlab-com-registry flowershop-config-access nginx-tls flowershop-monitoring -o name
# Config Server remains mandatory: never disable it silently to make a rollout pass.
for dependency in flowershop-config-server flowershop-user-service flowershop-keycloak flowershop-kafka; do
  available=$(k get deployment "$dependency" -o jsonpath='{.status.availableReplicas}')
  case "$available" in
    ''|0) echo "Dépendance indisponible : $dependency. Aucun déploiement Gateway lancé." >&2; exit 1 ;;
  esac
done
product=$(k get service flowershop-product-service --ignore-not-found -o name)
if [ -z "$product" ]; then
  echo 'ProductService absent : les routes catalogue resteront indisponibles.'
fi
work_dir=$(mktemp -d)
previous=$(k get deployment flowershop-api-gateway --ignore-not-found -o jsonpath='{.metadata.annotations.deployment\.kubernetes\.io/revision}')
ingress_before=$(k get ingress flowershop-api-gateway --ignore-not-found -o name)
changed=false
ingress_applied=false
finish() {
  status=$?
  trap - EXIT
  if [ "$status" != 0 ] && [ "$changed" = true ]; then
    if [ -n "$previous" ]; then
      echo "Échec : retour à la révision Gateway $previous."
      k rollout undo deployment/flowershop-api-gateway --to-revision="$previous" || true
      kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-api-gateway --timeout=600s || true
    fi
    if [ "$ingress_applied" = true ] && [ -z "$ingress_before" ]; then
      k delete ingress flowershop-api-gateway --ignore-not-found || true
    fi
  fi
  rm -rf "$work_dir"
  exit "$status"
}
trap finish EXIT
# Create the Redis credential once; never rotate it on each pipeline.
existing=$(k get secret flowershop-gateway-redis --ignore-not-found -o name)
if [ -z "$existing" ]; then
  umask 077
  head -c 48 /dev/urandom | base64 | tr -d '\n' > "$work_dir/password"
  test -s "$work_dir/password"
  k create secret generic flowershop-gateway-redis --from-file=password="$work_dir/password"
  rm -f "$work_dir/password"
fi
cp k8s/api-gateway.yaml "$work_dir/"
cat > "$work_dir/kustomization.yaml" <<EOF
resources:
- api-gateway.yaml
images:
- name: registry.gitlab.com/laysa66/flowershop-images/api-gateway
  newName: registry.gitlab.com/laysa66/flowershop-images/api-gateway
  digest: sha256:$digest
EOF
kubectl kustomize "$work_dir" > "$work_dir/rendered.yaml"
grep -Fq "image: $GATEWAY_IMAGE" "$work_dir/rendered.yaml"
k apply --dry-run=server -f k8s/gateway-redis.yaml
k apply --dry-run=server -f "$work_dir/rendered.yaml"
k apply --dry-run=server -f k8s/api-gateway-monitor.yaml
k apply -f k8s/gateway-redis.yaml
kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-gateway-redis --timeout=300s
# Apply the backend before publishing its Ingress.
changed=true
k apply -f "$work_dir/rendered.yaml" --selector='!gateway.ingress-only'
kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-api-gateway --timeout=660s
k apply -f "$work_dir/rendered.yaml"
ingress_applied=true
check_http() {
  expected=$1
  path=$2
  attempt=1
  while :; do
    actual=$(curl --silent --show-error --connect-timeout 10 --max-time 20 \
      -o "$work_dir/response" -w '%{http_code}' "$base$path") || actual=000
    [ "$actual" = "$expected" ] && return 0
    retry=false
    case "$actual" in 000|502|503|504) retry=true ;; esac
    if [ "$expected" = 200 ]; then
      case "$actual" in 404|429) retry=true ;; esac
    fi
    if [ "$retry" = true ] && [ "$attempt" -lt 10 ]; then
      attempt=$((attempt + 1))
      sleep 3
    else
      echo "Contrôle HTTPS : attendu $expected, reçu $actual ($path)." >&2
      return 1
    fi
  done
}

check_http 200 /api/v1/identity/public/info
check_http 401 /api/v1/identity/user/profile
check_http 404 /api/v1/actuator/prometheus
check_http 404 /api/v1/deployment-check-unknown
changed=false
k apply -f k8s/api-gateway-monitor.yaml
echo 'Gateway déployée par digest, contrôles HTTPS réussis.'
