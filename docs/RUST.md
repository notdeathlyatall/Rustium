# Rust acceleration

Rustium ships one optional native kernel written in Rust, plus a pure-Java
implementation of the same kernel. The Java one is always present and always
correct; the Rust one is used only when it loads, passes a self-test and is
measurably faster for the call in question.

Compatibility comes first. That is why the native library:

- is **optional** — a missing, unloadable, foreign or stale library falls back to Java
  with one log line and no crash, including on platforms Rustium does not build for;
- is **verified** — the ABI version is checked and a fixed 65 536-element array is sorted
  by both implementations at startup; one differing element keeps Rustium on Java;
- is **isolation-only** — it gets the array, sorts it, returns. No game object, no world
  data, no packet, no file, no other mod's memory;
- produces **exactly** the array `Arrays.sort` produces, so nothing downstream can tell
  which path ran.

## The kernel: bulk `int` sorting

`NativeKernels.sort(int[])` sorts ascending with an LSD radix sort (O(n) passes) instead
of a comparison sort, which is where the win comes from.

| Elements | Java `Arrays.sort` | Rust kernel | Speedup |
| --- | --- | --- | --- |
| 4 096 | 0.027 ms | 0.018 ms | 1.51x |
| 8 192 | 0.059 ms | 0.036 ms | 1.66x |
| 16 384 | 0.126 ms | 0.094 ms | 1.35x |
| 65 536 | 0.557 ms | 0.340 ms | 1.64x |
| 262 144 | 2.462 ms | 1.736 ms | 1.42x |
| 1 000 000 | 10.431 ms | 10.515 ms | 0.99x |

Measured on 2 vCPU (x86-64), JDK 25, `bench/` harness, best of 20 runs after 12 warmup
runs, random `int` payloads. Reproduce with the benchmark described below.

Below `NativeKernels.MIN_SORT_LENGTH` (4 096 elements) the JNI round trip costs more than
the sort saves, so Java is used. Around one million elements the kernel is memory-bound
and the two implementations are level; the win is in the range game code actually sorts
(block positions, entity ids, work queues).

Everything else — hashing, math, copy loops — was tried and rejected: on a modern JVM a
native call is not faster than the JIT for scalar work, so it does not ship. Any future
kernel has to pass the same rule: **identical result, measured faster, or Java.**

## Design

- **Zero-copy array access.** The kernel runs inside a JNI critical section, so each
  element is read and written once instead of being copied into and out of the JVM.
- **No allocation for small arrays.** Under 32 768 elements the kernel uses four 8-bit
  passes with a 256-entry counter on the stack; above that it uses three 11-bit passes
  with a 2 048-entry counter that still fits in cache.
- **No panics across FFI.** The release profile sets `panic = "abort"`, every fallible
  step returns an error code (`0` ok, `-1` array access, `-2` bad length), and the array
  is written only after the sort finished.
- **No JVM state.** No global mutable state, no threads, no callbacks into Java.

## Third-party Rust mods

The same native library also hosts mods that other people write in Rust. That is a
separate, opt-in feature (`rust_mods`), it runs code Rustium did not ship, and it is
documented on its own page: [RUST_MODS.md](RUST_MODS.md). The kernels above never
depend on it: with `rust_mods` off — which is the default — the library loads
nothing but the sorting kernel.

## Where the library lives

```
native/                      Rust crate (cdylib, crate name rustium_native)
native/src/lib.rs            kernels and JNI entry points
native/ci-build.sh           builds the platforms a runner can produce
src/common/java/.../nativebridge/NativeKernels.java   loader, self-test, Java kernel
```

The compiled library is bundled into the jar as an ordinary resource:

```
native/linux-x86_64/librustium_native.so
native/linux-aarch64/librustium_native.so
native/windows-x86_64/rustium_native.dll
native/macos-x86_64/librustium_native.dylib
native/macos-aarch64/librustium_native.dylib
```

The library is extracted from the jar into a temporary directory, loaded, and self-tested —
and that work is deliberately **not on the launch thread**: Rustium starts it on a
low-priority daemon thread at launch, so the extraction, the `dlopen` and the 65 536-element
self-test overlap with the rest of startup instead of delaying it. Until it completes,
`NativeKernels.sort` uses the Java kernel, which produces the identical array; the switch is
invisible to every caller. The one exception is `rust_mods`: when third-party Rust mods are
enabled the library is loaded synchronously, because those mods have to exist before the
first frame.

On the development machine, extracting, loading and self-testing the library takes about
55–60 ms; that is the launch-time cost this arrangement removes from the main thread (with a
low-priority loader, so the render and tick threads keep the CPU).

That temporary copy is the only file Rustium creates besides `config/rustium.json`; no game
directory is touched, and it is deleted on exit.

## Building locally

```bash
cargo build --release --manifest-path native/Cargo.toml      # host platform only
bash native/ci-build.sh                                      # every platform this host can build
./gradlew build -Pmc=26.3
```

CI builds the libraries on Linux, Windows and macOS runners and stages them under
`src/common/resources/native/` before the Gradle build, so release jars contain all five
platforms. A jar built without them still works — it just logs that the native kernel is
unavailable and uses Java.

## Benchmarking

```bash
cargo build --release --manifest-path native/Cargo.toml
mkdir -p src/common/resources/native/linux-x86_64
cp native/target/release/librustium_native.so src/common/resources/native/linux-x86_64/
./gradlew build -Pmc=26.3          # puts the library on the classpath
```

Then run the harness in `bench/` (see `bench/src/Bench.java`) against
`build/classes/java/main`. It prints per-size timings for both kernels and fails loudly if
the two produce different arrays.
