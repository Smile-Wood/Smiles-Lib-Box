# Smile's Lib Box

[中文文档](README.zh-CN.md)

A cross-version Fabric prerequisite library for Minecraft 1.20.1–26.2. It turns "which version / which capability" into one fixed API, and compiles version-bound Minecraft interfaces (config screens, input, narrator, notifications) into per-version adapter layers.

Generated from the official Fabric CLI (`fabric init`). There is deliberately **no universal jar**: adapters are compiled against their own MC version with matching refmaps, and `depends.minecraft` is `~<version>`, so a mismatch is rejected by the Loader. Everything under `smile_libbox.api` is pure Java (zero `net.minecraft` references), which is why a dependent mod can ship a single jar.

## Artifacts and installation

- `smile_libbox-1.0.28+<version>.jar` — 1.20.1, 1.20.4, 1.20.6, 1.21.1, 1.21.4, 1.21.5, 1.21.8, 1.21.11, 26.2 (Stonecutter/Loom)

The 26.2 jar is built by the same Stonecutter node as the rest: 26.x ships an **unobfuscated** client, so Fabric uses the non-remapping Loom plugin and there is no intermediary / refmap. Version differences inside the shared source are handled with Stonecutter conditional comments (`//? if >=26.2 { ... //? }`).

Put **the jar matching the game version** into `mods/` and declare `"depends": { "smile_libbox": "*" }` in `fabric.mod.json`.

## Features

- **Version and capability checks** — `GameVersion`, `MinecraftVersions`, `Compat`, `Conditional` expressions; values come from the client jar's `version.json` (JDK only), with the pre/post-1.21.9 `pack_version` shapes normalised to major + minor.
- **Pure-Java facades** — `api.ui` (config pages, screens, key refs, game access) and `api.notify` (notification stack). The world / event / debug / link facades were removed in 1.0.28; anything that needs a version-bound injection point now lives in the consuming mod.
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
| `DebugMode` | Whether the game was launched under a debugger: `active()`, `development()` |
| `VersionedMixinPlugin` / `SoftTargetMixinPlugin` | Mixin gating bases: version expression + mod id + marker classes, no refmap |
| `ui.Ui` | Pure-Java game facade; `whenReady` / `onTick` / `onStarted` / `onJoin` / `serverAddress` / `sendCommand` / `hasCommand` / `openLink` / `onlinePlayers` |
| `ui.UiScreen` / `UiHost` / `UiCanvas` / `KeyRef` | Pure-Java screen / host / drawing / key contracts |
| `ui.ConfigSpec` / `ConfigScreen` | Config pages as pure data, rendered with vanilla widgets by the library |
| `ui.ConfigLayout` / `ConfigValues` | JSON route to the same `ConfigSpec` |
| `ui.UiHost#tooltip` / `#tooltipLines` | Vanilla tooltips, optionally coloured per line |
| `notify.Notifications` | Notification stack: `show` / `showComponent` / `showTranslated` / `clear`, optional left accent colour |
| `hud.Info` | In-game HUD bar: `create` / `show` / `showText` / `change` / `feed` / `delete` |

## In-game HUD bar (`hud.Info`)

A narrow strip pinned to the bottom-left or bottom-right that **follows the vanilla HUD**:
while the HUD renders, it renders; pressing F1 to hide the HUD hides it too. Screens like
chat or inventory keep the HUD rendering, so the bar stays; the title and pause screens have
no HUD, so nothing is drawn there.

```java
Info bar = Info.create(Info.Anchor.LEFT, 120);        // width is a hard cap
bar.show(stack(DIAMOND), stack(GOLD_INGOT), "🔥");
bar.showText(0, "123");                                // brief text after resource 0
bar.change(GOLD_INGOT, EMERALD, "换成绿宝石");          // swap by content, jump to front
```

| Rule | Behaviour |
| --- | --- |
| Length | Follows the content (short content, short bar); the value passed to `create` is a **cap**, further clamped to *screen edge → vanilla hotbar* minus `reserve`. Content folds, never stretches the bar. |
| Size | 16px tall, flush with the bottom edge — it sits in the gap the notification stack leaves open, so the two never overlap vertically. |
| Backdrop | Same translucent black as the old notification popup (~50%), sized to the content instead of being one wide black slab. |
| Layering | Drawn on the same stratum as the vanilla HUD (no extra stratum), so it covers HUD content without floating above everything. |
| Refresh | One row scrolls up, the whole row together — no per-item stagger, no horizontal sliding, no width animation. |
| `change(old, new)` | Matches by resource content, moves the new one to the front **without** the scroll animation (swapping an icon shouldn't flash the row). |
| `change(old, new, text)` | Same, plus the text animates in. If the old resource was already first, the icon does not replay either. |
| Overflow | `[anchor][text] …… [1~3 tail resources][…+N]`; `N` covers both the resources left of the anchor and those that did not fit. |
| Resources | `ItemStack` renders as an item icon; `String` / `Component` as text; anything else via `toString()`. |

### Custom lists

`feed(Supplier<List<?>>)` re-reads the list periodically and shows it **in the given
order** — no auto-scheduling, no re-sorting, no promotion to the front. Insert `Info.L` /
`Info.R` to switch the alignment side of the resources that follow, so one row can carry
left-hand status and right-hand indicators at once:

```java
bar.feed(() -> List.of("存活 3 天", Info.R, stack(GOLD_INGOT), "在线 12 人"));
```

Only in-game: the bar is bound to the HUD and hides whenever a screen is open.

## Debug command

`/showtestinfo` — visual acceptance for the HUD bar. Registered only when the game is
launched under a debugger (IDE **Debug** / JDWP attached — the same check as
`DebugMode.active()`); a normal launch has no such command. Force it on or off with
`-Dsmile_libbox.debug=true/false`.

| Subcommand | What it shows |
| --- | --- |
| `show` | 4 resources (items + emoji) with text — the basic shape |
| `many [n]` | `n` resources — overflow folding and the `…+N` count |
| `text <idx> <content>` | Text anchored at a resource — in-place text swap |
| `change` | Icon swap — confirms the row does **not** scroll |
| `feed` | Custom list with `Info.L` / `Info.R` split alignment |
| `tick` | List changes every 500 ms — the one-row-up scroll |
| `right` | Right-hand bar — mirroring and width clamping |
| `width <n>` | Change the width cap — content folds instead of stretching |
| `off` | Clear the bar, back to a clean HUD |

Logic (not pixels) is covered by `bash tools/selftest-info/run.sh` — 21 assertions on
ordering, silences behaviour, `feed` scheduling, markers, text expiry and width floors.

## Config screen rows

`ConfigSpec.Page` rows, in the order they are added:

| Row | API | JSON |
| --- | --- | --- |
| Toggle | `toggle(key, label, tooltip, value, default, save)` | `"type": "toggle"` |
| Slider + number box | `slider(...)` | `"type": "slider"` |
| Number box only | `number(...)` / `slider(...).last().boxOnly()` | `"type": "number"` or `"boxOnly": true` |
| **Slider only** | `sliderOnly(...)` / `slider(...).last().sliderOnly()` | `"type": "sliderOnly"` or `"sliderOnly": true` |
| **Cycle button** | `cycle(key, label, tooltip, Map<Integer,UiText>, value, default, save)` | `"type": "cycle"` with `"options": {"1234": "mod.key"}` |
| String cycle | `cycleString(key, label, tooltip, Map<String,UiText>, value, default, save)` | same, non-numeric option keys |
| Text box | `string(...)` | `"type": "string"` |
| Text / action | `text(...)` / `action(...)` | `"type": "text"` / `"type": "action"` |

Cycle dictionary: the **key** is the value written into config (integers such as `1234`, or strings), the **value** is the label (`UiText`, usually `UiText.translate(...)`). Left click steps forward in `LinkedHashMap` insertion order; right click steps backward. Dictionary order is never sorted numerically.

## Text: `UiText` vs `Component`

Minecraft and Fabric screens already speak text components (`Component`), and this library does **not** reinvent that. The only reason `smile_libbox.api.ui.UiText` exists is that the config screen (`ConfigScreen`) lives in the plain-Java layer and has to measure label columns, wrap and truncate **before the current language is known** — a `Component` type cannot appear there without pinning the dependent jar to one game version.

`UiText` is just a **carrier that lets a text component cross that plain-Java boundary**. Four forms map to the four usual vanilla spellings:

```java
UiText.component(Component.translatable("my_mod.opt"))   // existing component → passed through untouched
UiText.translate("my_mod.opt", arg)                      // translation key + args
UiText.literal("raw")                                    // literal, %s not expanded
UiText.json("{\"text\":\"Click\",\"clickEvent\":{...}}")   // full component JSON
```

Conversion happens exactly once on the client (`VersionedScreen.toComponent`): literals via `Component.literal`, keys via `Component.translatable`, JSON via the version-specific deserializer, and **an existing component is returned as-is**. That is what makes `clickEvent` / `hoverEvent` / gradients available on buttons, tabs, labels, tooltips, notifications and the HUD bar.

Direct `Component` shortcuts exist too: `Notifications.showComponent(...)` and `Info.showComponent(...)`.

Notifications reserve a slim column on their left edge (the same width the HUD `Info` bar uses for its accent). Pass a colour and it is drawn as a stripe to tell messages and warnings apart; omit it and the column is simply background — **the text starts at the same x either way**, so a mixed stack never looks ragged:

```java
Notifications.show(UiText.translate("mymod.saved"), 4000);                   // plain
Notifications.show(UiText.translate("mymod.failed"), 4000, 0xFFFF5555);      // red stripe
```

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
./gradlew build publishToMavenLocal     # all 9 version nodes
python tools/selftest-number/run_selftest.py   # pure-Java numeric validation regression
bash tools/selftest-info/run.sh                # HUD Info bar logic regression (38 checks)
```

The first command writes `versions/<version>/build/libs/smile_libbox-1.0.28+<version>.jar` for all nine supported versions. The 26.2 node uses the non-remapping Loom plugin (`loom-back-compat`): 26.x ships an unobfuscated client with no official mappings, so `mappings loom.officialMojangMappings()` is a no-op there and the jar needs no refmap.

**Why nine jars and not one**: 1.20.1 – 1.21.11 speak intermediary (`class_332`) while 26.2 speaks Mojang's own names (`GuiGraphicsExtractor`); a single method reference in a class file can only carry one of them. On top of that, 26.2 needs Java 25, so its classes cannot load on Java 17. See [doc/MIXIN_MAP.md](doc/MIXIN_MAP.md).

## Before touching a mixin

- [doc/MIXIN_MAP.md](doc/MIXIN_MAP.md) — injection points, version branches, symbol differences across the eight intermediary nodes, viable merge groups, troubleshooting
- [doc/MIXIN_MAP.html](doc/MIXIN_MAP.html) — interactive version: pick a version on the left, see what that node actually compiled to (read from the jar's constant pool via `javap`, not copied from source)

## License

MIT — see [LICENSE](LICENSE).
