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
  so Iris and shader packs keep working.

## Config

`config/rustium.json` (created on first launch) is the only file Rustium writes:

```json
{
  "schema": 1,
  "note": "Rustium settings. Delete this file (or the mod) at any time; your worlds are untouched.",
  "features": {
    "server_tick_optimizations": false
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
