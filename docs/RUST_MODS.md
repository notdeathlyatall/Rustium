# Writing your own Rust mod for Rustium

Rustium can host third-party mods written in Rust. You write a small native
library, drop it in a folder, and Rustium loads it and calls it once per rendered
frame. This page is the whole contract: the manifest, the ABI, the lifecycle, and
the things that will hurt you if you ignore them.

> **Read this first.** A Rust mod is native code running inside the game process
> with the game's privileges. There is no sandbox and no way for Rustium to stop a
> mod that crashes, corrupts memory or panics — the game goes down with it. Only
> load Rust mods whose source you have read or whose author you trust, exactly as
> you would only run a `.jar` you trust. This is why the `rust_mods` feature is
> **off by default**.

## What a Rust mod is for — and not for

**For:** per-frame work Rustium has no opinion about — your own counters and
metrics, custom logging, a simulation of your own, calculations you want in Rust
rather than Java, prototypes you want to A/B without writing a mixin.

**Not for (yet):** touching the world. A mod callback receives no game objects and
no handles into Minecraft. It can log, read a frame counter and a clock, and run
your own Rust code. Anything that needs to read or draw the game needs a hook, and
hooks are Rustium's own business — see [the compatibility rules](COMPATIBILITY.md).

**About Iris, Sodium and VulkanMod:** a Rust mod is free to do whatever it likes.
It may break shaders, it may break VulkanMod, it may produce black frames. That is
allowed — it is your mod, and Rustium does not pretend to control it. What Rustium
guarantees is narrower and still true: **Rustium's own code** never touches draw
order, shaders or GPU state. If a Rust mod misbehaves, set `"rust_mods": false` and
the game is back to Rustium's guaranteed behaviour.

## Quick start

```bash
cd examples/rustmod-hello
cargo build --release
```

Then:

1. Create `config/rustium/rustmods/` next to your `mods/` folder.
2. Copy the built library and the manifest, renaming the library to match the id:
   - Linux: `hello.so`, macOS: `hello.dylib`, Windows: `hello.dll`
   - `hello.json`
3. Set `"rust_mods": true` in `config/rustium.json`.
4. Start the game. The log shows:
   `Loaded Rust mod Hello Rust Mod 0.1.0 (hello) from hello.so.`
   `Rust mods: 1 loaded, 0 skipped, from …/config/rustium/rustmods.`

If nothing appears, read the skipped line — every rejection names its reason.

## Folder layout

```
config/rustium/rustmods/
  hello.json        manifest, id must match the file name
  hello.so          the library (hello.dylib / hello.dll on other platforms)
  another.json
  another.so
```

One manifest and one library per mod, side by side. Nothing else is read from that
folder, Rustium writes nothing there, and deleting a pair uninstalls the mod.

## Manifest

```json
{
  "schema": 1,
  "id": "hello",
  "name": "Hello Rust Mod",
  "version": "0.1.0",
  "abi": 1,
  "library": "hello.so",
  "permissions": ["frame"]
}
```

| Field | Required | Rules |
| --- | --- | --- |
| `schema` | no | Manifest format. Currently `1`; missing means `1`. |
| `id` | yes | 1–64 chars of `a-z`, `0-9`, `-`, `_`. **Must equal the file name** without its extension. |
| `name` | no | Display name for the log. Defaults to the id. |
| `version` | no | Free-form, for the log. Defaults to `0.0.0`. |
| `abi` | yes | Must be `1`. Anything else is refused, not guessed at. |
| `library` | yes | File name of the library in the same folder. |
| `permissions` | no | Only `"frame"` exists today; anything else is refused. |

The manifest is validated *before* the library is opened, so a typo cannot load
anything. A rejected mod is one log line and the rest still load.

## The ABI

Three things: one exported symbol, and two structs. Plain C layout, no Rust types,
no allocator and no callbacks into Java from your code.

### The symbol

```rust
#[no_mangle]
pub extern "C" fn rustium_mod_v1() -> *const ModV1
```

Rustium looks up exactly this name in your library. Returning null, a descriptor
with the wrong `abi`, a `struct_size` smaller than the version Rustium knows, a name
that does not match the manifest, or a missing `init` is a rejected mod.

### `HostV1` — what Rustium gives you

| Field | Type | Meaning |
| --- | --- | --- |
| `abi` | `u32` | `1` |
| `struct_size` | `u32` | `size_of::<HostV1>()` as Rustium compiled it |
| `log` | `extern "C" fn(u32, *const u8, usize)` | Log one UTF-8 message. Level `0` info, `1` warning, `2` error. |
| `frame_index` | `extern "C" fn() -> u64` | Frames rendered since Rustium started. |
| `elapsed_millis` | `extern "C" fn() -> u64` | Milliseconds since Rustium started. |

Check `abi` and `struct_size` in `init` and return non-zero if you do not
understand the host. Rustium adds fields only at the end of the struct and only
with a new `abi`, so this is how you stay compatible across versions.

### `ModV1` — what you give Rustium

| Field | Type | Meaning |
| --- | --- | --- |
| `abi` | `u32` | `1` |
| `struct_size` | `u32` | `size_of::<ModV1>()` |
| `name` / `name_len` | `*const u8` / `usize` | UTF-8 name, must match the manifest id (case-insensitive, or contained in it) |
| `version` / `version_len` | `*const u8` / `usize` | UTF-8 version, for the log |
| `init` | `Option<extern "C" fn(*const HostV1) -> i32>` | Required. `0` means success. |
| `frame` | `Option<extern "C" fn()>` | Called once per rendered frame. |
| `shutdown` | `Option<extern "C" fn()>` | Called once at exit. |

The strings must stay alive for as long as the mod is loaded — string literals are
the easy answer. Rustium copies them; it never frees them.

### Error codes

`NativeKernels.rustModError` turns these into the sentence you see in the log.

| Code | Meaning |
| --- | --- |
| `0` | Loaded |
| `-1` | Library could not be opened |
| `-2` | `rustium_mod_v1` is not exported |
| `-3` | Descriptor `abi` is not 1 |
| `-4` | Descriptor malformed (size, name, or no `init`) |
| `-5` | `init` returned non-zero |
| `-100` | The native library is not active on this platform |

## Lifecycle

1. Rustium reads `config/rustium.json`. If `rust_mods` is not `true`, nothing else
   happens — no folder scan, no library opened.
2. Every `*.json` in `config/rustium/rustmods` is validated, in file-name order.
3. For each valid manifest, the library is opened, `rustium_mod_v1` resolved, the
   descriptor checked, and `init` called with the host table.
4. Once per rendered frame, Rustium calls every loaded mod's `frame` in load order.
5. At exit, every `shutdown` is called and the libraries are released.

The frame callback runs on the render thread, in the same place Rustium marks its
own frame boundary, so it is called exactly once per frame — not once per tick.

## Worked example

`examples/rustmod-hello` is a complete mod: a `Cargo.toml` with `crate-type =
["cdylib"]`, the two structs, three callbacks, and the export. The interesting parts:

```rust
extern "C" fn rustium_mod_init(host: *const HostV1) -> i32 {
    if host.is_null() { return 1; }
    let host = unsafe { &*host };
    if host.abi != MOD_ABI { return 2; }
    HOST.set(host);
    log(0, "hello from the example Rust mod");
    0
}
```

Because the descriptor ends up in a `static`, the example also implements `Sync` and
`Send` for `ModV1`. That is sound there because it points at immutable literals for
the life of the process; do the same only for reasons you can state.

Copy the folder, rename everything, and it is your mod.

## Rules that keep you out of trouble

- **Do not block.** `frame` runs on the render thread; sleeping there drops frames.
- **Do not panic.** `panic = "abort"` is used, so a panic takes the process with it.
  Validate inputs and return early instead.
- **Do not log every frame.** Each log call crosses into Java. Log every N frames
  (the example uses 3600) or on change.
- **Do not keep JNI or game references.** You are given no such handles on purpose.
- **Keep the ABI structs identical to this page.** Extra private fields inside your
  own module are fine; changing the shared structs is not.

## Troubleshooting

| Symptom | Cause |
| --- | --- |
| `… is opt-in and not enabled in config/rustium.json` | Set `"rust_mods": true`. |
| `Skipped Rust mod hello.json: no matching library next to it` | The library must be `hello.so` / `.dylib` / `.dll` in the same folder. |
| `id 'hello' must match the file name 'hello2'` | Rename the manifest or the id. |
| `abi 2 is not supported` | Rustium speaks ABI 1; rebuild against these structs. |
| `the native library is not active, so native mods cannot be loaded` | This platform has no Rustium native build, or the jar was stripped of it. |
| Mod loads but `frame` is never called | The frame hook did not apply on this target (another mod moved `EntityRenderDispatcher.prepare`). |
| Game crashes at startup with a mod installed | The mod's `init` crashed. Remove the pair; the log names the mod that was last loaded. |

## Status and limits

- Implemented and built for 26.1.2, 26.2, 26.3, 1.21.10, 1.21.11, 1.21.1 and 1.8.9.
  Every target hooks the same per-frame entry point, `EntityRenderDispatcher.prepare`.
- The only callback is per-frame. Per-tick callbacks and read-only game state are
  not exposed yet; when they are, they will arrive with `abi: 2` and the existing
  `struct_size` check will keep old mods working.
- Everything here was compiled and tested outside the game: the host loader was
  driven from a JVM against the example library (load, duplicate load, missing
  symbol, missing file, 4000 frames, shutdown). The in-game behaviour — that the
  frame callback lines up with the render loop on each target — needs a real client.
