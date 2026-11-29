#!/usr/bin/env bash
# Build Rustium's native kernels for the platforms this runner can produce and
# collect them under artifacts/native/<platform>/ so the jar build can bundle
# them as ordinary resources.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
manifest="$root/native/Cargo.toml"
out="$root/artifacts/native"

build() {
	local target="$1" platform="$2" library="$3"
	echo "==> building $target"
	cargo build --release --locked --manifest-path "$manifest" --target "$target"
	mkdir -p "$out/$platform"
	cp "$root/native/target/$target/release/$library" "$out/$platform/$library"
	echo "    $platform/$library"
}

installed_targets="$(rustup target list --installed)"

has_target() {
	case "\n$installed_targets\n" in
		*"\n$1\n"*) return 0 ;;
		*) return 1 ;;
	esac
}

case "$(uname -s)" in
	Linux)
		build x86_64-unknown-linux-gnu linux-x86_64 librustium_native.so
		if has_target aarch64-unknown-linux-gnu; then
			build aarch64-unknown-linux-gnu linux-aarch64 librustium_native.so
		fi
		;;
	Darwin)
		build aarch64-apple-darwin macos-aarch64 librustium_native.dylib
		build x86_64-apple-darwin macos-x86_64 librustium_native.dylib
		;;
	MINGW*|MSYS*|CYGWIN*)
		build x86_64-pc-windows-msvc windows-x86_64 rustium_native.dll
		;;
	*)
		echo "Unsupported build host: $(uname -s)" >&2
		exit 1
		;;
esac

echo "Native libraries in $out:"
find "$out" -type f | sort
