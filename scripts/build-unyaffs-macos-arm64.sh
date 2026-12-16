#!/usr/bin/env bash

set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

archive="$repo_root/third_party/unyaffs/unyaffs_0.9.7.orig.tar.gz"

expected_sha256="099ee9e51046b83fe8555d7a6284f6fe4fbae96be91404f770443d8129bd8775"

target="$repo_root/Flashtool/src/main/resources/native/mac/FlashTool.app/Contents/MacOS/x10flasher_native/unyaffs"

echo "=== Verifying source archive ==="

printf '%s  %s\n' "$expected_sha256" "$archive" |
    shasum -a 256 -c -

build_dir="$(mktemp -d "${TMPDIR:-/tmp}/flashtool-unyaffs.XXXXXX")"

trap 'rm -rf "$build_dir"' EXIT

tar -xzf "$archive" -C "$build_dir"

cd "$build_dir/unyaffs-0.9.7"

sdk="$(xcrun --sdk macosx --show-sdk-path)"
compiler="$(xcrun --sdk macosx --find clang)"

echo "=== Building unyaffs 0.9.7 ==="

make -B CC="$compiler" \
    CFLAGS="-O2 -Wall -arch arm64 -isysroot \"$sdk\" -mmacosx-version-min=11.0"

echo "=== Verifying executable ==="

file unyaffs
vtool -show-build unyaffs
otool -L unyaffs

./unyaffs -V

echo "=== Installing into Flashtool resources ==="

install -m 755 unyaffs "$target"

shasum -a 256 "$target"

echo "unyaffs build completed successfully."