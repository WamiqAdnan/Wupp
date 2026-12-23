#!/usr/bin/env bash
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

if [[ -z "${ANDROID_NDK_HOME:-}" ]]; then
  if [[ -n "${ANDROID_SDK_ROOT:-}" && -d "$ANDROID_SDK_ROOT/ndk" ]]; then
    ANDROID_NDK_HOME="$(ls -d "$ANDROID_SDK_ROOT"/ndk/* | sort -V | tail -n 1)"
  elif [[ -n "${ANDROID_HOME:-}" && -d "$ANDROID_HOME/ndk" ]]; then
    ANDROID_NDK_HOME="$(ls -d "$ANDROID_HOME"/ndk/* | sort -V | tail -n 1)"
  else
    echo "ANDROID_NDK_HOME is not set and could not be auto-detected" >&2
    exit 1
  fi
fi

NDK_BIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/linux-x86_64/bin"
if [[ ! -d "$NDK_BIN" ]]; then
  echo "NDK bin directory not found: $NDK_BIN" >&2
  exit 1
fi

export AR_aarch64_linux_android="$NDK_BIN/llvm-ar"
export RANLIB_aarch64_linux_android="$NDK_BIN/llvm-ranlib"
export AR_armv7_linux_androideabi="$NDK_BIN/llvm-ar"
export RANLIB_armv7_linux_androideabi="$NDK_BIN/llvm-ranlib"
export AR_x86_64_linux_android="$NDK_BIN/llvm-ar"
export RANLIB_x86_64_linux_android="$NDK_BIN/llvm-ranlib"

export CC_aarch64_linux_android="$NDK_BIN/aarch64-linux-android26-clang"
export CXX_aarch64_linux_android="$NDK_BIN/aarch64-linux-android26-clang++"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$NDK_BIN/aarch64-linux-android26-clang"

export CC_armv7_linux_androideabi="$NDK_BIN/armv7a-linux-androideabi26-clang"
export CXX_armv7_linux_androideabi="$NDK_BIN/armv7a-linux-androideabi26-clang++"
export CARGO_TARGET_ARMV7_LINUX_ANDROIDEABI_LINKER="$NDK_BIN/armv7a-linux-androideabi26-clang"

export CC_x86_64_linux_android="$NDK_BIN/x86_64-linux-android26-clang"
export CXX_x86_64_linux_android="$NDK_BIN/x86_64-linux-android26-clang++"
export CARGO_TARGET_X86_64_LINUX_ANDROID_LINKER="$NDK_BIN/x86_64-linux-android26-clang"

ABIS="${WUPP_RUST_ABIS:-arm64-v8a}"
TARGET_DIR="${CARGO_TARGET_DIR:-$SCRIPT_DIR/target}"

# engine-patches/ holds fixes the pinned engine doesn't have yet. If there are any, build from a
# patched copy of that same engine commit. A patch that no longer fits stops the build.
ENGINE_ARGS=()
PATCHES=("$SCRIPT_DIR"/engine-patches/*.patch)
if [[ -e "${PATCHES[0]}" ]]; then
  ENGINE_DIR="$SCRIPT_DIR/target/patched-engine"
  read -r ENGINE_URL ENGINE_REV < <(sed -n \
    's/^whatsapp-rust = { git = "\([^"]*\)", rev = "\([^"]*\)".*/\1 \2/p' "$SCRIPT_DIR/Cargo.toml")
  ENGINE_KEY="$(echo $ENGINE_REV $(git hash-object "${PATCHES[@]}"))"
  if [[ "$(cat "$ENGINE_DIR/.patched" 2>/dev/null)" != "$ENGINE_KEY" ]]; then
    rm -rf "$ENGINE_DIR"
    git init -q "$ENGINE_DIR"
    git -C "$ENGINE_DIR" fetch -q --depth 1 "$ENGINE_URL" "$ENGINE_REV"
    git -C "$ENGINE_DIR" checkout -q FETCH_HEAD
    git -C "$ENGINE_DIR" apply "${PATCHES[@]}"
    echo "$ENGINE_KEY" > "$ENGINE_DIR/.patched"
  fi
  cat > "$ENGINE_DIR/.patched.toml" <<EOF
[patch."$ENGINE_URL"]
whatsapp-rust = { path = "$ENGINE_DIR" }
whatsapp-rust-sqlite-storage = { path = "$ENGINE_DIR/storages/sqlite-storage" }
EOF
  ENGINE_ARGS=(--config "$ENGINE_DIR/.patched.toml")
  # Cargo notes the copy in Cargo.lock, so put the real one back afterwards.
  cp "$SCRIPT_DIR/Cargo.lock" "$ENGINE_DIR/.Cargo.lock"
  trap 'cp "$ENGINE_DIR/.Cargo.lock" "$SCRIPT_DIR/Cargo.lock"' EXIT
fi

for ABI in $ABIS; do
  case "$ABI" in
    arm64-v8a)
      TARGET="aarch64-linux-android"
      ;;
    armeabi-v7a)
      TARGET="armv7-linux-androideabi"
      ;;
    x86_64)
      TARGET="x86_64-linux-android"
      ;;
    *)
      echo "Unsupported ABI in WUPP_RUST_ABIS: $ABI" >&2
      exit 1
      ;;
  esac

  (cd "$SCRIPT_DIR" && cargo build --release --target "$TARGET" "${ENGINE_ARGS[@]}" "$@")
  JNI_DIR="$REPO_ROOT/app/src/main/jniLibs/$ABI"
  mkdir -p "$JNI_DIR"
  cp "$TARGET_DIR/$TARGET/release/libwhatsbridge_rs.so" "$JNI_DIR/libwhatsbridge_rs.so"
  if [[ "$ABI" == "arm64-v8a" || "$ABI" == "x86_64" ]]; then
    if [[ -x "$NDK_BIN/llvm-objdump" ]]; then
      ALIGNS="$("$NDK_BIN/llvm-objdump" -p "$JNI_DIR/libwhatsbridge_rs.so" | awk '/LOAD/ && /align 2\*\*/ { sub(/.*align 2\*\*/, ""); print $1 }')"
      if [[ -z "$ALIGNS" ]]; then
        echo "ERROR: Could not read ELF LOAD alignment for $JNI_DIR/libwhatsbridge_rs.so" >&2
        exit 1
      fi
      for pow in $ALIGNS; do
        if (( pow < 14 )); then
          echo "ERROR: $JNI_DIR/libwhatsbridge_rs.so has LOAD segment align 2**$pow (< 16 KB)" >&2
          exit 1
        fi
      done
    fi
  fi
  ls -lh "$JNI_DIR/libwhatsbridge_rs.so"
done
