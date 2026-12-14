A **UI utility library** for Fabric mods. It gives dependent mods a stable, pure-Java way to build config screens, pop notifications and draw an in-game HUD bar — without ever touching Minecraft's version-bound internals.

**Smile's Lib Box does nothing on its own.** No blocks, no items, no screen of its own. You install it because another mod lists it as a dependency, and then it just sits there making that mod's UI work.

## What it gives you

- **`smile_libbox.api.ui`** — a plain-Java screen facade (`Ui`, `UiScreen`, `UiCanvas`, `UiHost`, `ConfigSpec`, `ConfigScreen`, `ConfigLayout`, `KeyRef`). Config pages are described as pure data and rendered with vanilla widgets by the library. Nothing under that package references a `net.minecraft.*` type, verified against the class constant pools — so *your* main jar stays free of game types.
- **`notify.Notifications`** — a notification stack with fade/slide animation, an optional left accent color, and text components (translation keys, JSON, click/hover events).
- **`hud.Info`** — an in-game HUD bar for showing and updating short bits of text, with scaled item icons and a matching notification popup.
- **`GameVersion` / `MinecraftVersions` / `Compat` / `Conditional`** — small helpers to read version/pack/protocol data and check capabilities behind simple expressions.
- **`DebugMode`** — whether the game was launched under a debugger (`active()`), so your debug commands or dev entries only appear during IDE Debug runs, not normal launches.

## Installation

Drop the matching jar into `mods/`. [Fabric API](https://modrinth.com/mod/fabric-api) is required; nothing else needs configuring.

## For mod authors

Add it as a dependency and in your `fabric.mod.json` declare `"depends": { "smile_libbox": "*" }`. Then build your UI against the `smile_libbox.api.ui` / `api.notify` / `hud.Info` facades — all pure Java — and let the library handle the per-version adapters and mixins. Your code never sees them.

## 中文说明

Fabric 模组的 **UI 实用库**：给依赖它的模组提供一套稳定的纯 Java 接口，用来搭建配置界面、弹出通知和绘制游戏内 HUD 信息条，完全不用碰 Minecraft 那些随版本变化的内部实现。

**它本身不提供任何内容**，没有方块、物品、界面 —— 是别的模组声明依赖它，你才需要装，用来支撑那个模组的 UI。

提供的内容：`api.ui`（纯 Java 的屏幕/配置页/绘制/按键契约）、`notify.Notifications`（带动画的通知栈，支持左侧色带和文本组件）、`hud.Info`（游戏内信息条，含按 UI 缩放的物品图标和配套弹出框）、`DebugMode`（判定本次是否以调试模式启动，让调试指令只在 IDE Debug 运行时出现），以及一组读取版本/协议/数据包格式与能力判断的小工具。

丢进 `mods/` 即可，需要 [Fabric API](https://modrinth.com/mod/fabric-api)。

## Links

- [Source code](https://github.com/Smile-Wood/Smiles-Lib-Box)
- [中文 README](https://github.com/Smile-Wood/Smiles-Lib-Box/blob/main/README.zh-CN.md)
- [Issue tracker](https://github.com/Smile-Wood/Smiles-Lib-Box/issues)
