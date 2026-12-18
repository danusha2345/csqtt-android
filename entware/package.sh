#!/usr/bin/env bash
set -euo pipefail

if [[ $# -ne 4 ]]; then
    echo "usage: $0 <binary> <entware-arch> <version> <output-dir>" >&2
    exit 2
fi

binary=$1
architecture=$2
version=$3
output_dir=$4
script_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)
work_dir=$(mktemp -d)
trap 'rm -rf -- "$work_dir"' EXIT

test -x "$binary"
mkdir -p "$work_dir/data/opt/bin" \
    "$work_dir/data/opt/etc/init.d" \
    "$work_dir/data/opt/libexec" \
    "$output_dir"

install -m 0755 "$binary" "$work_dir/data/opt/bin/csqtt-client"
install -m 0600 "$script_dir/files/opt/etc/csqtt.conf" "$work_dir/data/opt/etc/csqtt.conf"
install -m 0755 "$script_dir/files/opt/etc/init.d/S99csqtt" "$work_dir/data/opt/etc/init.d/S99csqtt"
install -m 0755 "$script_dir/files/opt/libexec/csqtt-tun" "$work_dir/data/opt/libexec/csqtt-tun"
install -m 0755 "$script_dir/install.sh" "$work_dir/data/install.sh"

bundle="$output_dir/csqtt-entware_${version}_${architecture}.tar.gz"
tar -C "$work_dir/data" -czf "$bundle" .
echo "$bundle"
