#!/bin/sh
set -eu
: "${KUBE_NAMESPACE:?Namespace requis}"
: "${USER_SERVICE_IMAGE:?Image UserService avec digest requise}"
case "$USER_SERVICE_IMAGE" in
 registry.gitlab.com/laysa66/flowershop-images/user-service@sha256:*) ;;
 *) echo 'Image hors registre autorisé.' >&2; exit 1 ;;
esac
digest=${USER_SERVICE_IMAGE##*@sha256:}
[ "${#digest}" = 64 ] && ! printf '%s' "$digest" | grep -q '[^0-9a-f]' || exit 1
k() { kubectl --request-timeout=30s -n "$KUBE_NAMESPACE" "$@"; }
# Check all credentials before making any changes. Never display their values.
k get secret gitlab-com-registry flowershop-keycloak-db flowershop-user-db flowershop-keycloak-admin nginx-tls flowershop-config-access -o name
k apply --dry-run=server -f k8s/user-service-monitor.yaml
k apply --dry-run=server -f k8s/auth-databases.yaml
k apply -f k8s/auth-databases.yaml
kubectl -n "$KUBE_NAMESPACE" rollout status statefulset/flowershop-keycloak-db --timeout=600s
kubectl -n "$KUBE_NAMESPACE" rollout status statefulset/flowershop-user-db --timeout=600s
k create configmap flowershop-keycloak-realm --from-file=flowershop-realm.json=flowershop-realm.json --dry-run=client -o yaml | k apply -f -
k apply --dry-run=server -f k8s/keycloak.yaml
k apply -f k8s/keycloak.yaml
kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-keycloak --timeout=600s
render_dir=$(mktemp -d)
trap 'rm -rf "$render_dir"' EXIT
cp k8s/user-service.yaml "$render_dir/"
cat > "$render_dir/kustomization.yaml" <<EOF
resources:
- user-service.yaml
images:
- name: registry.gitlab.com/laysa66/flowershop-images/user-service
  newName: registry.gitlab.com/laysa66/flowershop-images/user-service
  digest: sha256:$digest
EOF
kubectl kustomize "$render_dir" > "$render_dir/rendered.yaml"
k apply --dry-run=server -f "$render_dir/rendered.yaml"
k apply -f "$render_dir/rendered.yaml"
kubectl -n "$KUBE_NAMESPACE" rollout status deployment/flowershop-user-service --timeout=600s
k apply -f k8s/user-service-monitor.yaml
