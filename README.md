# Rustium

Optimise your game using Rust and Java — without breaking the mods you already run.

Rustium is a compatibility-first Fabric mod. It detects the specialist performance mods
already installed, turns off the part of itself that would duplicate their work, and logs a
plain-English reason for every decision. If a hook cannot be applied it is skipped, not
forced.

## Supported targets

| Minecraft | Toolchain | Java | Loader |
| --- | --- | --- | --- |
| 26.3 | Fabric, unobfuscated (Mojang names, no mappings) | 25 | 0.20.1 |
| 26.2 | Fabric, unobfuscated | 25 | 0.20.1 |
| 26.1.2 | Fabric, unobfuscated | 25 | 0.20.1 |
| 1.21.11 | Fabric, Mojang mappings | 21 | 0.20.1 |
| 1.21.10 | Fabric, Mojang mappings | 21 | 0.20.1 |
| 1.21.1 | Fabric, Mojang mappings | 21 | 0.20.1 |
| 1.8.9 | Ornithe (Feather mappings) | 8 | 0.19.5 |

One source tree, one build, one target at a time:

```bash
./gradlew build -Pmc=26.3        # jar in build/libs/
./gradlew build -Pmc=1.21.1
./gradlew build -Pmc=1.8.9       # needs a Java 8 toolchain on the Gradle JVM
./gradlew runClient -Pmc=26.3    # dev client
```

`-Pmc` defaults to `26.3`. Per-target versions live in `versions/<mc>/version.properties`.

## Releases

Every push to `main` builds all seven targets in GitHub Actions
([`.github/workflows/build.yml`](.github/workflows/build.yml)). A release is published the
first time a given `version` in `gradle.properties` reaches `main` (tag `v<version>`, jars
attached), and you can also publish one by pushing a `v*` tag or running the workflow
manually with a tag name. Existing releases are never overwritten.

## How compatibility works

- **Detection.** On startup Rustium reads the installed mod list once and logs what it found.
- **Auto-disable.** If Sodium, Lithium, Iris, FerriteCore, C2ME, Starlight, ScalableLux,
  Krypton, Alternate Current or Entity Culling already covers a feature, that feature is
  switched off with a clear log line.
- **Skipping, never crashing.** The mixin config is `"required": false` with
  `"injectors": {"defaultRequire": 0}`, and every mixin is behind a config plugin that can
  only return `true`, `false`, or skip. A failed hook is a skipped hook.
- **No shared data.** Rustium writes exactly one file, `config/rustium.json`. World saves,
  chunk data, packets and other mods' files are never touched, so removing Rustium always
  leaves the world safe.
- **No render-order or shader hooks.** GPU drawing, shaders and render order are untouched,
  so Iris, shader packs and VulkanMod keep working. If VulkanMod is installed the chunk
  renderer feature steps aside, and Minecraft 26.x's own Vulkan graphics API needs nothing
  from Rustium at all.
- **Third-party Rust mods are opt-in.** Rustium can host mods you write in Rust; they run
  only when you enable them, and they are outside the guarantees above on purpose.

## Rust acceleration

Rustium is not Java-only: bulk integer sorting runs in a Rust kernel (`native/`, built for
Linux, Windows and macOS on x86-64 and arm64). It is optional and verified — loaded lazily,
ABI-checked, compared against the Java kernel on 65 536 elements at startup, and used only
when it is actually faster. A platform without a native build, a jar stripped of the
library, or a single differing element logs one line and runs the identical Java
implementation instead.

Measured on 2 vCPU with JDK 25: 1.35x–1.66x faster than `Arrays.sort` for 4 096–262 144
elements, level at one million. [docs/RUST.md](docs/RUST.md) has the table, the design and
how to reproduce it.

## Dropped items, TNT and explosions

Two features target the situations where a server (or a big farm) actually drops frames.
Neither changes a game result:

- **Dropped items** — every item entity scans for neighbours to merge with on every tick, so
  a pile of *n* items performs *n* scans per tick. Rustium runs that scan for a rotating
  quarter of the items each tick: each item is still scanned once every 4 ticks, so stacks
  end up with the same contents and counts, and only the tick on which two stacks combine
  can differ by up to 3.
- **Explosions** — TNT, end crystals, beds, respawn anchors, creepers and anything else that
  uses the vanilla blast. An explosion's ray march asks for the block and fluid state at
  roughly 80 000 steps that cover only a few hundred distinct blocks, and the blocks cannot
  change while it runs. Rustium answers repeat lookups from a per-explosion memo, and
  clears it before the next explosion. On 1.21.1 it also removes duplicate block positions
  from the blast's block list, which that version fills with one entry per ray step; the set
  of destroyed blocks and the drops are unchanged.

Both are normal Rustium features: they appear in `config/rustium.json`, they are switched off
when Lithium is installed, and every hook is a `HEAD` injection or a call-site wrap that is
skipped rather than forced if another mod moved the code. 1.8.9 ships the dropped-item
feature only, because its explosion code is laid out differently.

## Players, capes and name tags

The entity render path and the HUD ask for a few of the same answers more than once per
frame: a player's skin is looked up for the body, again for the cape, again for the elytra;
a name tag is measured once for its background box and again for the text it places; and a
hovered tooltip or an open chat line is re-wrapped to the same width on every frame it is
visible. Those lookups are pure — a font cannot change its metrics and a player cannot
change their skin between two draws of the same frame — so Rustium keeps the answer for the
rest of the frame and drops it when the next frame begins.

- **Frame-scoped, not permanent.** Every entry is retired at the next frame boundary by
  advancing one counter — a store, not a table clear — so a cached answer can never outlive
  the state that produced it and the boundary itself costs nothing per entry.
- **Keyed by identity.** Only the very same object is answered from the cache; a different
  object that merely reads the same is measured normally.
- **Same value vanilla produced.** The font's own width, the font's own wrapped lines (as a
  fresh list, so a caller that edits its copy cannot affect the next one), the exact
  `PlayerSkin` instance — nothing downstream can tell whether it was reused.
- **No rendering hooks.** No draw call, draw order, shader program, framebuffer or chunk
  pipeline is touched, so Iris and Sodium are unaffected. This is the one Rustium feature
  that runs on the render thread, and it only avoids repeated *lookups*, never draws.

If the hook that marks a frame boundary fails to apply on a target, the caches stay
inactive and the feature does nothing — it never serves a stale answer. 1.8.9 has the same
frame boundary (`EntityRenderDispatcher.prepare`), so the text-width half ships there too,
hooked on `TextRenderer.getWidth(String)` and `TextRenderer.split(String, int)`. That version
has no single skin lookup to reuse — each render layer fetches its own texture — so the skin
half is not applicable and left alone.

None of this touches the network. Ping is the round trip to the server and no client mod can
lower it: Rustium adds no packet work of any kind, and what a client can honestly give back
to responsiveness is frame time, which is what these caches remove.

## Write your own Rust mod

Rustium is also a small host for third-party Rust mods: write a native library that
exports one symbol, drop it and a JSON manifest in `config/rustium/rustmods/`, set
`"rust_mods": true`, and Rustium calls it once per rendered frame. The whole
contract — manifest fields, the two ABI structs, error codes, lifecycle and limits —
is in [docs/RUST_MODS.md](docs/RUST_MODS.md), with a complete working mod in
[`examples/rustmod-hello`](examples/rustmod-hello).

This is **off by default** and it is the one place Rustium runs code it did not ship.
There is no sandbox: a mod that crashes takes the game with it. A Rust mod may also
break Iris or VulkanMod — that is its business, not Rustium's, and turning `rust_mods`
off puts the game back to Rustium's guaranteed behaviour.

## Config

`config/rustium.json` (created on first launch) is the only file Rustium writes:

```json
{
  "schema": 1,
  "note": "Rustium settings. Delete this file (or the mod) at any time; your worlds are untouched.",
  "features": {
    "server_tick_optimizations": false,
    "item_entity_optimizations": true,
    "render_optimizations": true,
    "rust_mods": false
  }
}
```

A `false` value disables that feature. Conflicts always win: asking for a feature does not
override an installed mod that already does the same job. A malformed file is reported and
ignored, never overwritten.

See [docs/COMPATIBILITY.md](docs/COMPATIBILITY.md) for the full rules, conflict matrix and
the test plan.

## License

MIT — see [LICENSE](LICENSE).
