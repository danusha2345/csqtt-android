#!/usr/bin/env bash
set -euo pipefail

repo_dir=$(cd "$(dirname "$0")/.." && pwd)
staging=$(mktemp -d /tmp/csqtt-deploy.XXXXXXXX)
trap 'rm -rf -- "$staging"' EXIT
export CSQTT_UPLOAD_DIR="$staging"
export SUDO_UID
SUDO_UID=$(id -u)

# Load the installer helpers without running the installer.
# shellcheck disable=SC1090
source <(sed '$d' "$repo_dir/app/src/main/assets/deploy.sh")
valid_upload_dir
chmod 0755 "$staging"
if valid_upload_dir; then
    echo "Проверка приняла открытый каталог загрузки" >&2
    exit 1
fi
chmod 0700 "$staging"
valid_upload_dir
printf 'test\n' > "$UPLOAD_BINARY"
cleanup_deploy_uploads
test ! -e "$UPLOAD_BINARY"
echo "Deploy staging directory: OK"
