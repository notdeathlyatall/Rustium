#!/usr/bin/env bash
# Build Rustium's native kernels for the platforms this runner can produce and
# collect them under artifacts/native/<platform>/ so the jar build can bundle
# them as ordinary resources.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
out="$root/artifacts/native"

# Run from inside the crate: cargo reads the nearest .cargo/config.toml starting
# at the working directory, and native/.cargo/config.toml is what points the
# aarch64-unknown-linux-gnu target at its cross linker.
cd "$root/native"

installed_targets="$(rustup target list --installed)"
echo "installed rust targets:"
printf '%s\n' "$installed_targets"

has_target() {
	printf '%s\n' "$installed_targets" | grep -qx -- "$1"
}

build() {
	local target="$1" platform="$2" library="$3"
	echo "==> building $target"
	cargo build --release --locked --target "$target"
	mkdir -p "$out/$platform"
	cp "target/$target/release/$library" "$out/$platform/$library"
	echo "    $platform/$library"
}

case "$(uname -s)" in
	Linux)
		build x86_64-unknown-linux-gnu linux-x86_64 librustium_native.so
		if has_target aarch64-unknown-linux-gnu; then
			build aarch64-unknown-linux-gnu linux-aarch64 librustium_native.so
		else
			echo "!! aarch64-unknown-linux-gnu is not installed, skipping linux-aarch64"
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
