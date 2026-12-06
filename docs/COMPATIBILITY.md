# Rustium compatibility rules

Compatibility is the primary requirement of this project. Any optimisation that would put
it at risk is rejected, even when it is faster.

## 1. Hooks are as light as possible

| Allowed | Not allowed |
| --- | --- |
| `@Inject`, `@ModifyVariable`, `@ModifyArg`, `@ModifyArgs`, `@WrapOperation` | `@Overwrite` |
| Small, local injections at a named point | `@Redirect` on a whole call site |
| Replacing a single expression | Replacing whole classes or methods |

Conventions every Rustium mixin follows:

- `@Mixin(value = Target.class, priority = 2000)` — Rustium applies **after** other mods, so
  their edits are already in place and Rustium writes on top of the final code instead of
  under it. (Mixin applies lower priority first; a high number runs last.)
- `require = 0` on every injector, plus `"injectors": {"defaultRequire": 0}` in
  `rustium.mixins.json`. If another mod moved or removed the target, the injector is skipped
  silently instead of raising an injection failure.
- The mixin config is `"required": false`, so a config that cannot load is skipped rather
  than fatal.
- Mixins live in `io.github.notdeathlyatall.rustium.mixin.<feature id>` and nothing else, so
  `RustiumMixinPlugin` can gate a whole feature with one prefix check.
- No mixin ever writes a field, block state, chunk section, packet or NBT tag that vanilla
  would not write. Optimisations change *how fast*, not *what*.

## 2. No fighting over the same code

Rustium's feature set is split so each part has exactly one specialist counterpart. If that
counterpart is installed, Rustium steps aside before Mixin sees the class.

| Rustium feature | Steps aside for |
| --- | --- |
| `server_tick_optimizations` | Lithium |
| `item_entity_optimizations` | Lithium |
| `explosion_optimizations` | Lithium |
| `chunk_generation` | C2ME |
| `lighting_engine` | Starlight, ScalableLux |
| `chunk_render_pipeline` | Sodium, Iris, VulkanMod |
| `object_memory_layout` | FerriteCore |
| `network_pipeline` | Krypton |
| `redstone_updates` | Alternate Current |
| `entity_render_culling` | Entity Culling |
| `render_optimizations` | — (no mod on the list caches these lookups) |
| `rust_mods` | — (hosts mods Rustium did not write; opt-in, see [RUST_MODS.md](RUST_MODS.md)) |
| `native_kernels` | — (Rustium's own native library, with a Java fallback) |

When a feature gains mixins, they are added under
`src/mixinsets/<set>/java/io/github/notdeathlyatall/rustium/mixin/<feature id>/`, where
`<set>` is the mixin set the target names in `versions/<mc>/version.properties`. Before
adding one, check the corresponding mod's sources for the same target method; if it is
already hooked, choose a different injection point or drop the optimisation.

### The render optimisation in detail

**`render_optimizations` — name tags, chat, tooltips and player skins.** Three lookups
repeat inside a single frame for the same object:

- `Font.width(FormattedText)` and `Font.width(FormattedCharSequence)`, because a name tag
  measures itself for its background box and again for the text it places, and the chat,
  list and scoreboard overlays measure the same line objects every frame;
- `Font.split(FormattedText, int)`, because a hovered tooltip or an open chat line is
  re-wrapped to the same width on every frame it is visible, and wrapping walks and
  measures the whole text;
- `AbstractClientPlayer.getSkin()`, because the body, the cape layer, the elytra layer and
  the name tag path each ask the player-info lookup separately.

All three are pure for the duration of a frame, so Rustium stores the answer in a
frame-scoped table keyed by object identity (and, for wrapped lines, by the width wrapped
to) and retires the table when the next frame begins.

The stored value is always the one vanilla produced — the font's own width, the font's own
lines, the exact `PlayerSkin` instance. Wrapped lines are kept as a private copy and handed
out as a fresh list, exactly as the font returns them, so a caller that edits its list
cannot change the next caller's answer. The table is inactive unless a frame boundary has
been seen on the current thread. That matters when a hook cannot be applied: a missing boundary hook
disables the feature instead of letting an entry survive into a frame where the input could
have changed. The boundary is `EntityRenderDispatcher.prepare`, which runs once per frame
before any entity is drawn. A frame is retired by advancing one counter, so the boundary
costs a store rather than a table clear, and no draw call, draw order, shader program,
framebuffer or chunk pipeline is touched.

What it does **not** cache: model-part poses and cape animation. Those are recomputed every
frame by definition (a cache would freeze the animation), so they are deliberately left
alone rather than approximated.

Minecraft 1.8.9 keeps the same frame boundary (`EntityRenderDispatcher.prepare`), so it ships
the text half of this feature — width on `TextRenderer.getWidth(String)` and wrapped lines on
`TextRenderer.split(String, int)`. It does not
ship the skin half: 1.8.9 has no single skin lookup to reuse — each render layer asks the
texture manager for its own texture — so there is nothing pure to memoise there, and Rustium
leaves that path untouched rather than guessing at it.

### The two tick optimisations in detail

Both remove work that vanilla repeats; neither changes a result.

**`item_entity_optimizations` — dropped items.** Every item entity, every tick, asks its
level for the item entities within half a block of itself. In a pile of *n* items that is
*n* queries per tick, each walking every entity in the surrounding entity sections, which is
why a farm's worth of drops costs far more than the items' own physics. Rustium runs that
scan for a rotating quarter of the items per tick, so each item is still scanned once every
4 ticks. The scan only ever combines stacks — it never moves, ages, damages, despawns or
saves anything, and the item's own `tick()` runs in full — so stack contents and counts come
out identical and only the tick on which two stacks combine can differ, by at most 3.
Implemented as a cancelling `@Inject` at `HEAD` of the merge helper; the helper itself is
untouched, so other mods' injections into it still apply.

**`explosion_optimizations` — TNT, end crystals, beds, anchors and any other blast.** An
explosion casts 16×16×16 rays and steps along each in 0.225-block increments, asking for the
block state and fluid state at every step: a radius-4 blast is roughly 80 000 steps over a few
hundred distinct blocks, and no block can change while that scan runs (the blocks are removed
by the caller afterwards). Rustium memoises the state and fluid state per position for the
duration of one explosion only, and clears the memo at the start of the next one. The cached
values are the level's own `BlockState`/`FluidState` instances, so every caller sees exactly
what it would have seen without the cache. Implemented as a `HEAD` injection plus two
`@WrapOperation`s on the `getBlockState`/`getFluidState` call sites inside the scan.

On 1.21.1 the same feature also drops duplicate entries from the explosion's block list,
which that version fills with every surviving ray step and then shuffles and re-reads in
full. Rustium keeps the first occurrence of each position, in the same order, so the set of
destroyed blocks and their drops is unchanged. Minecraft 1.21.10 and newer already deduplicate
this list themselves, so there Rustium only adds the block-state memo.

The explosion work covers every source that goes through the server explosion — primed TNT,
end crystals, beds, respawn anchors, creepers, ghast fireballs, wither skulls and modded
explosions that use the vanilla path. On 1.8.9 `item_entity_optimizations`,
`render_optimizations` (text widths) and `rust_mods` ship; that version's explosion code is
laid out differently and is left untouched.

### What Rustium does not do about ping

Ping is the round-trip time of a packet to the server and back. No client mod can shorten
that path, and Rustium does not pretend to: it never rewrites, reorders, delays, batches or
drops a packet, and it touches no networking class at all — the `network_pipeline` feature
stays empty and steps aside for Krypton. What a client mod can honestly give back is the
CPU time it was taking from the client, which is what the render and tick work above does:
less work per frame means the client processes what arrives sooner and answers sooner.

## 3. Detect and adapt

`RustiumCompat.bootstrap()` runs once (idempotent) from the mod entrypoint and from the mixin
plugin's `onLoad`:

1. read the installed mod list (`InstalledMods`, never throws — a failure means "no mods
   known", not a crash);
2. read `config/rustium.json` (malformed = defaults, file left untouched);
3. resolve each feature: **conflict > config > default on**;
4. log one line per detected mod, one line per auto-disabled feature and a final
   `Rustium features enabled: n/13.` summary.

Failure of the whole step disables every feature and logs a single actionable error; the game
continues.

Mixin-level safety is layered:

- `shouldApplyMixin` returns `false` when its feature is off, and on any internal error;
- `"required": false` makes a broken config non-fatal;
- `defaultRequire = 0` (and `require = 0`) makes a missing target non-fatal.

## 4. Shared data formats never change

Rustium writes exactly one file: `config/rustium.json`. It never writes to a world save, a
chunk, a level.dat, a packet format or another mod's config. The config is additive and
versioned (`schema`) and exists only to turn features on and off, so:

- deleting the file is safe,
- deleting the mod is safe,
- a world created with Rustium loads identically without it.

## 5. Rendering and shaders are untouched

No Rustium feature hooks GPU state, draw order, shader programs, framebuffers or the chunk
render pipeline when Sodium/Iris are present — and the pipeline feature is auto-disabled
whenever either is installed. Rustium never reorders draws.

`render_optimizations` is the one feature that runs on the render thread, and it is still
not a rendering feature in this sense: it caches two pure per-frame lookups (a text's
width, a player's skin) and issues no draw call itself. It changes neither what is drawn
nor the order it is submitted in.

**Vulkan.** Nothing in Rustium is written against OpenGL: the render feature caches a
text width and a skin lookup, both of which are engine-side data. With VulkanMod installed
`chunk_render_pipeline` steps aside exactly as it does for Sodium and Iris, and Minecraft
26.x's built-in Vulkan graphics API needs no special handling. `rust_mods` is different
and is documented below: a third-party Rust mod may draw however it likes and Rustium makes
no claim about it.

## 6. Rust acceleration is optional and verified

The one native component is the Rust kernel library described in [RUST.md](RUST.md). It is
treated exactly like a mixin: if it cannot be used safely it is skipped, never forced.

- the library is loaded lazily, from a temporary extraction, never from the game folder;
- its ABI version is checked and its output is compared against the Java kernel on a
  65 536-element self-test before any call may use it;
- it only sees the `int[]` it is given, and produces exactly the array `Arrays.sort`
  produces, so no world, chunk, packet or config data can differ;
- it is gated by the `native_kernels` feature, so it can be turned off in
  `config/rustium.json` like anything else;
- a platform with no native build (or a jar stripped of the library) simply runs the Java
  kernel and logs one line.

## 7. Rustium's code is separate

- Mod id `rustium`, package root `io.github.notdeathlyatall.rustium`, mixin package
  `...rustium.mixin`, config file `rustium.json`, logger name `Rustium`.
- No reflection into other mods, no changing their configs or data, no shared static state.
- One dependency: the Fabric loader. No Fabric API requirement, so Rustium does not force an
  API version on anyone.

## 8. Test matrix

Run each row twice — once alone, once with the listed mods — and record crash, visual or
behavioural differences.

| # | Instance | What to check |
| --- | --- | --- |
| 1 | Rustium only | Launch, `Rustium features enabled: 12/13.` (opt-in `rust_mods` off), world loads, no crash |
| 2 | + Sodium | `chunk_render_pipeline` auto-disabled, chunks render normally |
| 3 | + Lithium | `server_tick_optimizations` auto-disabled, tick behaviour unchanged |
| 4 | + Iris + shader pack | `chunk_render_pipeline` disabled, shaders compile, no draw-order artefacts |
| 5 | + FerriteCore | `object_memory_layout` disabled, no memory-layout errors |
| 6 | + C2ME | `chunk_generation` disabled, terrain identical to vanilla seed |
| 7 | + Starlight and/or ScalableLux | `lighting_engine` disabled, lighting identical |
| 8 | + Krypton | `network_pipeline` disabled, multiplayer connect works |
| 9 | + Alternate Current | `redstone_updates` disabled, redstone timings identical |
| 10 | + Entity Culling | `entity_render_culling` disabled, entities still visible |
| 11 | All of the above together | Launch, the ten conflict-driven features disabled, world loads, 30 min play |
| 12 | Rustium removed from the "all" instance | World loads, config file ignored, no data loss |
| 13 | Rustium with the native library deleted from the jar | Logs `native kernel unavailable (...); using the Java kernel`, nothing else changes |
| 14 | Rustium only, a pile of 10 000 dropped items | Items still merge into full stacks shortly after landing, no lag spike, no crash |
| 15 | Rustium only, a TNT cluster and end-crystal spam | Same blocks destroyed and same drops as without Rustium |
| 16 | + Lithium | `item_entity_optimizations` and `explosion_optimizations` auto-disabled |
| 17 | Rustium with `item_entity_optimizations` / `explosion_optimizations` set to `false` in the config | Both features report `disabled in config`, behaviour identical to vanilla |
| 18 | Rustium only, 20+ players with capes visible | Same skin and cape on every player, same name tag widths and positions, no visual change |
| 19 | Rustium only, a full tab list and a long chat log | Text identical in size and position, no missing or clipped lines |
| 20 | Rustium with `render_optimizations` set to `false` | Feature reports `disabled in config`, behaviour identical to vanilla |
| 21 | + VulkanMod | `chunk_render_pipeline` auto-disabled, Vulkan world renders, no artefacts |
| 22 | Minecraft 26.3 with the Graphics API set to Vulkan | Same as the OpenGL row: world renders, no crash, `render_optimizations` behaves identically |
| 23 | Rustium with `rust_mods` enabled and the example mod installed | `Loaded Rust mod Hello Rust Mod 0.1.0 (hello)`, one log line per minute of frames, clean shutdown at exit |
| 24 | Rustium with `rust_mods` left at its default | `is opt-in and not enabled` logged, no folder scan, no native library opened |

Also check the log in rows 2–11: exactly one `auto-disabled` line per conflict and no
duplicate warnings.

### Status of this checkout

The runtime rows above require real Minecraft instances with those mods; they were not
executed in this environment. What was verified here is that all seven targets build, that
every testable jar contains the mixin classes and mixin config its target needs, and that
every injection point (owner, name and descriptor of the wrapped calls, and the injected
methods themselves) exists in that target's mapped Minecraft jar. For `render_optimizations`
the injected methods were read from that jar and the surrounding code was checked: the
width it caches is the font's own result, the skin it caches is the instance the lookup
returned, and the frame boundary is a method that runs once per frame before any entity is
drawn. Nothing in this document should be read as a claim that the in-game matrix passed,
that the render feature produces no visual difference in practice, or that any speed-up
has been measured here — rows 18–20 need a real client with real players, which this
environment does not have.

## 9. Porting a feature to a new target

1. Add or edit `versions/<mc>/version.properties` (toolchain, Java release, mappings, mixin
   compatibility level).
2. Pick the mixin set the target's classes actually match (`mixin_set` in
   `version.properties`) and put the mixins in `src/mixinsets/<set>/java/..`; shared,
   Minecraft-free logic stays in `src/common/java`. A one-off difference for a single target
   goes in `versions/<mc>/src/main/java/..` instead.
3. Bump `mixin_compat` (`JAVA_8` … `JAVA_25`) so Mixin accepts the target class version.
4. Re-run the relevant rows of the test matrix before shipping.
