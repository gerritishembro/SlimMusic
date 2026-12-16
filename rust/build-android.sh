#!/usr/bin/env bash
# Builds the Rust core for Android and copies the stripped shared libraries into
# app/src/main/jniLibs so the Gradle build (and CI without Rust/NDK) can package them.
#
# Requirements: Rust (rustup target add aarch64-linux-android armv7-linux-androideabi
# x86_64-linux-android) and an Android NDK with ANDROID_NDK_HOME or ANDROID_HOME set.
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CRATE_DIR="$ROOT_DIR/rust/slimcore"
OUT_DIR="$ROOT_DIR/app/src/main/jniLibs"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME:-$HOME/android-sdk}/ndk"
  if [[ -d "$NDK_ROOT" ]]; then
    ANDROID_NDK_HOME="$(ls -d "$NDK_ROOT"/* | sort -V | tail -1)"
  fi
fi
if [[ -z "${ANDROID_NDK_HOME:-}" || ! -d "$ANDROID_NDK_HOME" ]]; then
  echo "Android NDK not found. Set ANDROID_NDK_HOME." >&2
  exit 1
fi

HOST_TAG="linux-x86_64"
if [[ "$(uname -s)" == "Darwin" ]]; then
  HOST_TAG="darwin-x86_64"
fi
TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG/bin"
API_LEVEL=26

export PATH="$HOME/.cargo/bin:$PATH"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/aarch64-linux-android${API_LEVEL}-clang"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$TOOLCHAIN/armv7a-linux-androideabi${API_LEVEL}-clang"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$TOOLCHAIN/x86_64-linux-android${API_LEVEL}-clang"

build_target() {
  local rust_target="$1"
  local abi="$2"
  local clang_prefix="$3"
  cargo build --manifest-path "$CRATE_DIR/Cargo.toml" --release --target "$rust_target"
  local lib="$CRATE_DIR/target/$rust_target/release/libslimcore.so"
  mkdir -p "$OUT_DIR/$abi"
  cp "$lib" "$OUT_DIR/$abi/libslimcore.so"
  "$TOOLCHAIN/llvm-strip" --strip-unneeded "$OUT_DIR/$abi/libslimcore.so" 2>/dev/null || true
  echo "Built $abi: $(du -h "$OUT_DIR/$abi/libslimcore.so" | cut -f1)"
}

build_target aarch64-linux-android arm64-v8a aarch64-linux-android
build_target armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi
build_target x86_64-linux-android x86_64 x86_64-linux-android

echo "Done. Libraries copied to $OUT_DIR"
