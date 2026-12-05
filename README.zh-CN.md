# Smile's Lib Box

[English](README.md)

跨版本 Fabric 前置库（Minecraft 1.20.1 ~ 26.2）。把「当前是什么版本、有哪些能力」收敛成一套固定接口，并把版本间变化的 Minecraft 接口（界面、输入、讲述人、上下文条）按版本编译成适配层。

框架由官方 Fabric CLI（`fabric init`）生成。**故意不提供万能包**：适配层按版本编译、refmap 由该版本的 MC jar 生成，`depends.minecraft` 是 `~<版本>`，装错会被 Loader 直接拒绝。`smile_libbox.api` 下零 `net.minecraft` 引用，所以使用方可以只出一个 jar。

## 产物与安装

- `smile_libbox-1.0.26+<版本>.jar` —— 1.20.1、1.20.4、1.20.6、1.21.1、1.21.4、1.21.5、1.21.8、1.21.11（Stonecutter/Loom）
- `smile_libbox-1.0.26+26.2.jar` —— 官方名编译，无 intermediary / refmap

把**与游戏版本匹配的那个 jar** 放进 `mods/`，并在 `fabric.mod.json` 里声明 `"depends": { "smile_libbox": "*" }`。

## 功能

- **版本 / 能力判断** —— `GameVersion`、`MinecraftVersions`、`Compat`、`Conditional` 表达式；数值来自客户端 jar 的 `version.json`（纯 JDK 读取），1.21.9 前后两套 `pack_version` 结构统一成主版本 + 次版本。
- **纯 Java 门面** —— `api.ui`（界面、配置页、键位）、`api.world`（玩家状态、实体快照、出站包规则）、`api.event`、`api.link`、`api.debug`。
- **Mixin 门控** —— `VersionedMixinPlugin` / `SoftTargetMixinPlugin` 在解析前剔除不匹配的 mixin 类。
- **使用方单 jar** —— MC 类型只存在于库按代编译的适配层，使用方常量池零 `net/minecraft` 引用。

## 给模组作者

判断依据按你实际调用的 API 选——优先用「能力 / 数据版本」而不是游戏版本（backport 模组与年份版本号会让朴素比较失效）：

| 想判断什么 | 用哪个接口 |
| --- | --- |
| 游戏版本区间 | `GameVersion.atLeast("1.21.9")`、`Conditional.matches(">=1.21.9")` |
| 数据包 / 资源包格式 | `MinecraftVersions.dataPackAtLeast(15, 0)`、`datapack:>=15.0`、`resourcepack:>=75.0` |
| 协议 / 世界 / Java 版本 | `MinecraftVersions.protocol()`、`world()`、`java()` |
| ABI 能力 / 模组 / 类 | `Compat.eventBasedInput()`、`cap:`、`mod:`、`class:` |
| 多条件 | `Conditional.matches(">=1.21.9 & mod:vanillabackport")` |

比较支持 `>= > <= < == !=` 与 `*`；用 `&` 连接。注意 26.x 在语义版本比较里大于任何 `1.x`，别用 `<2.0` 这类上界。

同一个命名空间代内要保持单 jar：把版本相关的实现**拆成独立类**，主流程只依赖不含 MC 类型的稳定接口，用字符串类名经 `Conditional.choose(...)` 装配；条件不成立的类永远不会被加载。Mixin 侧在 `VersionedMixinPlugin.accepts()` / `getMixins()` 里门控，且发生在解析前。

跨命名空间代（1.20.1–1.21.11 的 intermediary 与 26.2 的官方名）时延迟加载无效——类名是编译期写进常量池的。改用：把 MC 类型全关进按代编译的适配层，只依赖 `smile_libbox.api.ui`；库按代各出一个 jar。

## 固定接口速查

| 类 | 作用 |
| --- | --- |
| `GameVersion` | `atLeast` / `isOlderThan` / `display` / `current` |
| `MinecraftVersions` | 游戏 / 协议 / 世界 / 数据包 / 资源包 / Java 版本及 `xxxAtLeast` 比较 |
| `Compat` | 能力布尔；按描述符形状定位并调用方法 |
| `Conditional` | 表达式、延迟加载、`when` / `run` / `choose` / `instantiate` |
| `ModPresence` | 模组是否加载、类是否存在（不初始化） |
| `VersionedMixinPlugin` / `SoftTargetMixinPlugin` | Mixin 门控基类：版本表达式 + mod id + 标记类，无 refmap |
| `link.ModLinks` | 第三方联动总线：`onOverride` / `onSignal` / `dispatch` / `emit` / `active` |
| `event.ChatDraftEvents` | 聊天草稿捕获 / 回填总线 |
| `ui.Ui` | 纯 Java 游戏门面；`whenReady` / `onTick` / `onStarted` / `onJoin` / `serverAddress` / `sendCommand` / `hasCommand` / `openLink` / `onlinePlayers` |
| `ui.UiScreen` / `UiHost` / `UiCanvas` / `KeyRef` | 纯 Java 的界面 / 宿主 / 绘图 / 键位契约 |
| `ui.ConfigSpec` / `ConfigScreen` | 配置页以纯数据描述，由库用原版 widget 渲染 |
| `ui.ConfigLayout` / `ConfigValues` | JSON 路线，得到同一个 `ConfigSpec` |
| `ui.UiHost#tooltip` / `#tooltipLines` | 原版 tooltip，可逐行上色 |
| `world.World` / `EntityView` | 玩家状态、实体快照、`groundDistance`、`equipChestArmor`、`maceToHotbar` |
| `world.Packets#addRule` | 在出站容器操作发包前拦截 |
| `debug.Debug#call` | 显式调用的一次性动作，供 AI / 测试工具使用 |

## 构建

```bash
./gradlew build publishToMavenLocal     # 8 个 intermediary 版本节点
python tools/build_named26.py           # 26.2 官方名 jar
python tools/selftest-number/run_selftest.py   # 数字输入校验的纯 Java 回归
```

第一条产物在 `versions/<版本>/build/libs/smile_libbox-1.0.26+<版本>.jar`。26.2 不能用 Loom（无 intermediary / refmap），脚本用 JDK 26 的 `javac --release 25` 直接对 26.2 客户端 jar 编译 `named26/src`；`MC_HOME` / `JAVAC` / `MC_VERSION` 可覆盖路径。注意 `//? if ...` 在那里只是注释——脚本会在编译前拦截。

## License

MIT，见 [LICENSE](LICENSE)。
