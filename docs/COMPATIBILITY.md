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
| `chunk_generation` | C2ME |
| `lighting_engine` | Starlight, ScalableLux |
| `chunk_render_pipeline` | Sodium, Iris |
| `object_memory_layout` | FerriteCore |
| `network_pipeline` | Krypton |
| `redstone_updates` | Alternate Current |
| `entity_render_culling` | Entity Culling |
| `native_kernels` | — (Rustium's own native library, with a Java fallback) |

When a feature gains mixins, they are added under
`src/common/java/io/github/notdeathlyatall/rustium/mixin/<feature id>/`. Before adding one,
check the corresponding mod's sources for the same target method; if it is already hooked,
choose a different injection point or drop the optimisation.

## 3. Detect and adapt

`RustiumCompat.bootstrap()` runs once (idempotent) from the mod entrypoint and from the mixin
plugin's `onLoad`:

1. read the installed mod list (`InstalledMods`, never throws — a failure means "no mods
   known", not a crash);
2. read `config/rustium.json` (malformed = defaults, file left untouched);
3. resolve each feature: **conflict > config > default on**;
4. log one line per detected mod, one line per auto-disabled feature and a final
   `Rustium features enabled: n/9.` summary.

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
| 1 | Rustium only | Launch, `Rustium features enabled: 9/9.`, world loads, no crash |
| 2 | + Sodium | `chunk_render_pipeline` auto-disabled, chunks render normally |
| 3 | + Lithium | `server_tick_optimizations` auto-disabled, tick behaviour unchanged |
| 4 | + Iris + shader pack | `chunk_render_pipeline` disabled, shaders compile, no draw-order artefacts |
| 5 | + FerriteCore | `object_memory_layout` disabled, no memory-layout errors |
| 6 | + C2ME | `chunk_generation` disabled, terrain identical to vanilla seed |
| 7 | + Starlight and/or ScalableLux | `lighting_engine` disabled, lighting identical |
| 8 | + Krypton | `network_pipeline` disabled, multiplayer connect works |
| 9 | + Alternate Current | `redstone_updates` disabled, redstone timings identical |
| 10 | + Entity Culling | `entity_render_culling` disabled, entities still visible |
| 11 | All of the above together | Launch, the eight conflict-driven features disabled, world loads, 30 min play |
| 12 | Rustium removed from the "all" instance | World loads, config file ignored, no data loss |
| 13 | Rustium with the native library deleted from the jar | Logs `native kernel unavailable (...); using the Java kernel`, nothing else changes |

Also check the log in rows 2–11: exactly one `auto-disabled` line per conflict and no
duplicate warnings.

### Status of this checkout

The runtime rows above require real Minecraft instances with those mods; they were not
executed in this environment. What was verified here is the build of the default target and
the resolution logic itself. Nothing in this document should be read as a claim that the
in-game matrix passed.

## 9. Porting a feature to a new target

1. Add or edit `versions/<mc>/version.properties` (toolchain, Java release, mappings, mixin
   compatibility level).
2. Keep mixin targets in the version-specific source set
   `versions/<mc>/src/main/java/..` when the class or method differs between versions; shared
   compatibility code stays in `src/common/java`.
3. Bump `mixin_compat` (`JAVA_8` … `JAVA_25`) so Mixin accepts the target class version.
4. Re-run the relevant rows of the test matrix before shipping.
