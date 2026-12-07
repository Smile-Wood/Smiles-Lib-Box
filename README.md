# Smile's Lib Box

[中文文档](README.zh-CN.md)

A cross-version Fabric prerequisite library for Minecraft 1.20.1–26.2. It turns "which version / which capability" into one fixed API, and compiles version-bound Minecraft interfaces (screens, input, narrator, contextual bar) into per-version adapter layers.

Generated from the official Fabric CLI (`fabric init`). There is deliberately **no universal jar**: adapters are compiled against their own MC version with matching refmaps, and `depends.minecraft` is `~<version>`, so a mismatch is rejected by the Loader. Everything under `smile_libbox.api` is pure Java (zero `net.minecraft` references), which is why a dependent mod can ship a single jar.

## Artifacts and installation

- `smile_libbox-1.0.27+<version>.jar` — 1.20.1, 1.20.4, 1.20.6, 1.21.1, 1.21.4, 1.21.5, 1.21.8, 1.21.11 (Stonecutter/Loom)
- `smile_libbox-1.0.27+26.2.jar` — official-name build, no intermediary / refmap

Put **the jar matching the game version** into `mods/` and declare `"depends": { "smile_libbox": "*" }` in `fabric.mod.json`.

## Features

- **Version and capability checks** — `GameVersion`, `MinecraftVersions`, `Compat`, `Conditional` expressions; values come from the client jar's `version.json` (JDK only), with the pre/post-1.21.9 `pack_version` shapes normalised to major + minor.
- **Pure-Java facades** — `api.ui` (screens, config pages, key refs), `api.world` (player state, entity snapshots, outbound packet rules), `api.event`, `api.link`, `api.debug`.
- **Mixin gating** — `VersionedMixinPlugin` and `SoftTargetMixinPlugin` reject mismatched mixin classes before parsing.
- **Single-jar consumers** — MC types live only in the library's per-generation adapters; a consumer's constant pool has zero `net/minecraft` references.

## For mod authors

Pick a criterion by what you actually call — prefer capability / data-version checks over a game-version check (backport mods and year-based versions break naive comparisons):

| Want to know | API |
| --- | --- |
| Game version range | `GameVersion.atLeast("1.21.9")`, `Conditional.matches(">=1.21.9")` |
| Data / resource pack format | `MinecraftVersions.dataPackAtLeast(15, 0)`, `datapack:>=15.0`, `resourcepack:>=75.0` |
| Protocol / world / Java | `MinecraftVersions.protocol()`, `world()`, `java()` |
| ABI capability / mod / class | `Compat.eventBasedInput()`, `cap:`, `mod:`, `class:` |
| Combine conditions | `Conditional.matches(">=1.21.9 & mod:vanillabackport")` |

Comparisons support `>= > <= < == !=` plus `*`; join with `&`. Note that 26.x is greater than any `1.x` in semantic comparison — avoid upper bounds such as `<2.0`.

To keep one jar within a namespace generation: put version-bound implementations in **separate classes**, depend only on a stable no-MC-types interface, and load by string class name via `Conditional.choose(...)`; classes whose condition fails are never loaded. Gate mixins in `VersionedMixinPlugin.accepts()` / `getMixins()`, before parsing.

Across namespace generations (1.20.1–1.21.11 intermediary vs. 26.2 official names) lazy loading cannot help — class names are baked into the constant pool. Instead confine all MC types to a per-generation adapter layer and depend only on `smile_libbox.api.ui`; the library publishes one jar per generation.

## Fixed API quick reference

| Class | Purpose |
| --- | --- |
| `GameVersion` | `atLeast` / `isOlderThan` / `display` / `current` |
| `MinecraftVersions` | Game / protocol / world / data pack / resource pack / Java versions and `xxxAtLeast` comparisons |
| `Compat` | Capability booleans; locate and invoke methods by descriptor shape |
| `Conditional` | Expressions, lazy loading, `when` / `run` / `choose` / `instantiate` |
| `ModPresence` | Whether a mod is loaded / a class exists (without initialising it) |
| `VersionedMixinPlugin` / `SoftTargetMixinPlugin` | Mixin gating bases: version expression + mod id + marker classes, no refmap |
| `link.ModLinks` | Third-party bus: `onOverride` / `onSignal` / `dispatch` / `emit` / `active` |
| `event.ChatDraftEvents` | Chat draft capture / restore bus |
| `ui.Ui` | Pure-Java game facade; `whenReady` / `onTick` / `onStarted` / `onJoin` / `serverAddress` / `sendCommand` / `hasCommand` / `openLink` / `onlinePlayers` |
| `ui.UiScreen` / `UiHost` / `UiCanvas` / `KeyRef` | Pure-Java screen / host / drawing / key contracts |
| `ui.ConfigSpec` / `ConfigScreen` | Config pages as pure data, rendered with vanilla widgets by the library |
| `ui.ConfigLayout` / `ConfigValues` | JSON route to the same `ConfigSpec` |
| `ui.UiHost#tooltip` / `#tooltipLines` | Vanilla tooltips, optionally coloured per line |
| `world.World` / `EntityView` | Player state, entity snapshots, `groundDistance`, `equipChestArmor`, `maceToHotbar` |
| `world.Packets#addRule` | Cancel outbound container clicks before they are sent |
| `debug.Debug#call` | Explicit one-shot actions for AI / test tooling |

## Config screen rows

`ConfigSpec.Page` rows, in the order they are added:

| Row | API | JSON |
| --- | --- | --- |
| Toggle | `toggle(key, label, tooltip, value, default, save)` | `"type": "toggle"` |
| Slider + number box | `slider(...)` | `"type": "slider"` |
| Number box only | `number(...)` / `slider(...).last().boxOnly()` | `"type": "number"` or `"boxOnly": true` |
| **Slider only** | `sliderOnly(...)` / `slider(...).last().sliderOnly()` | `"type": "sliderOnly"` or `"sliderOnly": true` |
| **Cycle button** | `cycle(key, label, tooltip, Map<Integer,String>, value, default, save)` | `"type": "cycle"` with `"options": {"1234": "mod.key"}` |
| String cycle | `cycleString(key, label, tooltip, Map<String,String>, value, default, save)` | same, non-numeric option keys |
| Text box | `string(...)` | `"type": "string"` |
| Text / action | `text(...)` / `action(...)` | `"type": "text"` / `"type": "action"` |

Cycle dictionary: the **key** is the value written into config (integers such as `1234`, or strings), the **value** is a translation key resolved when the page is built. Left click steps forward in `LinkedHashMap` insertion order; right click steps backward. Dictionary order is never sorted numerically.

Conditional tooltip — declare it on any value-bearing row, including cycle rows:

```java
page.cycle(...).last().tooltipWhen(1234,
    "{\"translate\":\"mymod.tip.engine\",\"color\":\"gold\"}");
page.toggle(...).last().tooltipWhen(true, "{\"text\":\"Enabled\",\"color\":\"red\"}");
```

The tooltip value is a **Minecraft text-component JSON string**, stored verbatim and parsed by the per-version adapter (`Component.Serializer` on 1.20.x, `ComponentSerialization.CODEC` on 1.21.8+). Invalid JSON degrades to literal text instead of breaking the screen. JSON definition uses `"tooltipWhen": {"1234": "{\"text\":...}"}`. Matching is done via `String.valueOf(currentValue)`, so booleans, integers, strings and cycle values all work.

## Example config page (development only) — EXAMPLE CODE

`src/client/java/smile_libbox/client/integration/` contains **example code, not a real feature**: `ExampleConfigPage` builds a preview page and `ExampleConfigIntegration` exposes it to Mod Menu. The factory is returned only when `FabricLoader.getInstance().isDevelopmentEnvironment()` is true, so production builds have no config button for the library. Mod Menu is a `compileOnly` dependency plus `modLocalRuntime` for `runClient`; it is **not** added to `depends`.

The page has two identical tabs, `test1` and `test2`. Rows appear in the declaration order of the nested config classes (`Display` → `Voice` → `Chat` → `Combat`). The custom bottom bar contains a **Test popup** button that pushes a test message through the library's notification stack; the message code was supplied separately and is intentionally left as-is for further edits. This section is a rendering showcase — expect it to be rewritten.

## Build

```bash
./gradlew build publishToMavenLocal     # eight intermediary version nodes
python tools/build_named26.py           # 26.2 official-name jar
python tools/selftest-number/run_selftest.py   # pure-Java numeric validation regression
```

The first command writes `versions/<version>/build/libs/smile_libbox-1.0.27+<version>.jar`. The 26.2 script cannot use Loom (no intermediary / refmap), so it compiles `named26/src` directly against the 26.2 client jar with JDK 26's `javac --release 25`; `MC_HOME` / `JAVAC` / `MC_VERSION` override the paths. Note that `//? if ...` branches are only comments there — the script rejects them before compiling.

## License

MIT — see [LICENSE](LICENSE).
