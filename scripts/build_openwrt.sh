#!/usr/bin/env bash
set -euo pipefail

repo_dir=$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)
version=$(sed -n 's/^version = "\([^"]*\)"/\1/p' "$repo_dir/rust-client/Cargo.toml" | head -n 1)
package_release=$(sed -n 's/^PKG_RELEASE:=//p' "$repo_dir/openwrt/Makefile")
version="$version-$package_release"
output_dir=${OPENWRT_OUTPUT_DIR:-$repo_dir/target/openwrt-packages}
entware_output_dir=${ENTWARE_OUTPUT_DIR:-$repo_dir/target/entware-packages}
build_entware=${BUILD_ENTWARE:-1}
export CARGO_TARGET_DIR=${CARGO_TARGET_DIR:-$repo_dir/rust-client/target}

declare -A openwrt_arch=(
    [x86_64-unknown-linux-musl]=x86_64
    [aarch64-unknown-linux-musl]=aarch64_generic
    [armv7-unknown-linux-musleabihf]=arm_cortex-a7_neon-vfpv4
    [mips-unknown-linux-musl]=mips_24kc
    [mipsel-unknown-linux-musl]=mipsel_24kc
)

declare -A entware_arch=(
    [x86_64-unknown-linux-musl]=x64-k3.2
    [aarch64-unknown-linux-musl]=aarch64-k3.10
    [armv7-unknown-linux-musleabihf]=armv7sf-k3.2
    [mips-unknown-linux-musl]=mips-k3.4
    [mipsel-unknown-linux-musl]=mipsel-k3.4
)

if [[ $# -eq 0 ]]; then
    targets=(
        x86_64-unknown-linux-musl
        aarch64-unknown-linux-musl
        armv7-unknown-linux-musleabihf
    )
else
    targets=("$@")
fi

command -v cargo-zigbuild >/dev/null || {
    echo "cargo-zigbuild is required: cargo install cargo-zigbuild" >&2
    exit 1
}

for target in "${targets[@]}"; do
    architecture=${openwrt_arch[$target]:-}
    [[ -n "$architecture" ]] || {
        echo "unsupported target: $target" >&2
        exit 2
    }
    toolchain=${RUST_TOOLCHAIN:-+1.97.1}
    extra_flags=()
    if [[ "$target" == mips-* || "$target" == mipsel-* ]]; then
        toolchain=${RUST_MIPS_TOOLCHAIN:-+nightly}
        toolchain_name=${toolchain#+}
        if ! command -v rustup >/dev/null || ! rustup component list --installed --toolchain "$toolchain_name" 2>/dev/null | grep -q '^rust-src'; then
            echo "rust-src is required for $target with toolchain $toolchain: rustup component add rust-src --toolchain $toolchain_name" >&2
            exit 1
        fi
        extra_flags=(-Z "build-std=std,panic_unwind")
    fi
    cargo "$toolchain" zigbuild \
        "${extra_flags[@]}" \
        --manifest-path "$repo_dir/rust-client/Cargo.toml" \
        --release --locked --target "$target"
    "$repo_dir/openwrt/package.sh" \
        "$CARGO_TARGET_DIR/$target/release/client" \
        "$architecture" "$version" "$output_dir"
    if [[ "$build_entware" == "1" ]]; then
        entware_target=${entware_arch[$target]:-}
        if [[ -n "$entware_target" ]]; then
            "$repo_dir/entware/package.sh" \
                "$CARGO_TARGET_DIR/$target/release/client" \
                "$entware_target" "$version" "$entware_output_dir"
        fi
    fi
done
