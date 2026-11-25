#!/usr/bin/env bash
set -euo pipefail

# Buildah's Fedora image already supplies Buildah and usually curl.
dnf install -y skopeo tar gzip ca-certificates
if ! command -v curl >/dev/null 2>&1; then
  dnf install -y curl
fi
dnf clean all
version=0.69.3
case "$(uname -m)" in
  x86_64) arch=64bit ;;
  aarch64) arch=ARM64 ;;
  *) echo 'Architecture Trivy non prise en charge.' >&2; exit 1 ;;
esac
download_dir=$(mktemp -d)
trap 'rm -rf "$download_dir"' EXIT
asset="trivy_${version}_Linux-${arch}.tar.gz"
base="https://github.com/aquasecurity/trivy/releases/download/v${version}"
for file in "$asset" "trivy_${version}_checksums.txt"; do
  curl --fail --show-error --location --retry 3 --connect-timeout 15 --max-time 180 \
    "$base/$file" -o "$download_dir/$file"
done
(
  cd "$download_dir"
  awk -v file="$asset" '$2 == file {print}' "trivy_${version}_checksums.txt" > selected.sha256
  test "$(wc -l < selected.sha256)" -eq 1
  sha256sum --check selected.sha256
)
tar -xzf "$download_dir/$asset" -C "$download_dir" trivy
install -m 0755 "$download_dir/trivy" /usr/local/bin/trivy
trivy --version
