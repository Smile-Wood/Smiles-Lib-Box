# Smile's Lib Box

[English](README.md)

跨版本 Fabric 前置库（Minecraft 1.20.1 ~ 26.2）。把「当前是什么版本、有哪些能力」收敛成一套固定接口，并把版本间变化的 Minecraft 接口（配置界面、输入、讲述人、弹出消息）按版本编译成适配层。

框架由官方 Fabric CLI（`fabric init`）生成。**故意不提供万能包**：适配层按版本编译、refmap 由该版本的 MC jar 生成，`depends.minecraft` 是 `~<版本>`，装错会被 Loader 直接拒绝。`smile_libbox.api` 下零 `net.minecraft` 引用，所以使用方可以只出一个 jar。

## 产物与安装

- `smile_libbox-1.0.28+<版本>.jar` —— 1.20.1、1.20.4、1.20.6、1.21.1、1.21.4、1.21.5、1.21.8、1.21.11、26.2（Stonecutter/Loom）

26.2 的 jar 与其它版本走同一个 Stonecutter 节点：26.x 的客户端**未混淆**，Fabric 改用非重映射 Loom 插件，因此没有 intermediary / refmap。同一份源码里的版本差异用 Stonecutter 条件注释（`//? if >=26.2 { ... //? }`）处理。

把**与游戏版本匹配的那个 jar** 放进 `mods/`，并在 `fabric.mod.json` 里声明 `"depends": { "smile_libbox": "*" }`。

## 功能

- **版本 / 能力判断** —— `GameVersion`、`MinecraftVersions`、`Compat`、`Conditional` 表达式；数值来自客户端 jar 的 `version.json`（纯 JDK 读取），1.21.9 前后两套 `pack_version` 结构统一成主版本 + 次版本。
- **纯 Java 门面** —— `api.ui`（配置页、界面、键位、游戏访问）与 `api.notify`（弹出消息栈）。world / event / debug / link 四个门面已在 1.0.28 删除；需要版本绑定的注入点时，由使用方自己的模组承担。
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
| `DebugMode` | 游戏是否以调试模式启动：`active()`、`development()` |
| `VersionedMixinPlugin` / `SoftTargetMixinPlugin` | Mixin 门控基类：版本表达式 + mod id + 标记类，无 refmap |
| `ui.Ui` | 纯 Java 游戏门面；`whenReady` / `onTick` / `onStarted` / `onJoin` / `serverAddress` / `sendCommand` / `hasCommand` / `openLink` / `onlinePlayers` |
| `ui.UiScreen` / `UiHost` / `UiCanvas` / `KeyRef` | 纯 Java 的界面 / 宿主 / 绘图 / 键位契约 |
| `ui.ConfigSpec` / `ConfigScreen` | 配置页以纯数据描述，由库用原版 widget 渲染 |
| `ui.ConfigLayout` / `ConfigValues` | JSON 路线，得到同一个 `ConfigSpec` |
| `ui.UiHost#tooltip` / `#tooltipLines` | 原版 tooltip，可逐行上色 |
| `notify.Notifications` | 弹出消息栈：`show` / `showComponent` / `showTranslated` / `clear`，可选左侧强调色 |
| `hud.Info` | 游戏内 HUD 信息条：`create` / `show` / `showText` / `change` / `feed` / `delete` |

## 游戏内 HUD 信息条（`hud.Info`）

贴屏幕左下／右下的一条窄栏，**跟随原版 HUD**：原版 HUD 渲染的时候它就渲染，
按 F1 清屏时它也一起消失。打开聊天框、背包这类界面时原版 HUD 仍在渲染，
所以那时信息条也还在；主菜单、暂停菜单没有 HUD，它自然也不画。

```java
Info bar = Info.create(Info.Anchor.LEFT, 120);        // 宽度是硬上限
bar.show(stack(DIAMOND), stack(GOLD_INGOT), "🔥");
bar.showText(0, "123");                                // 在第 0 个资源后短暂显示文字
bar.change(GOLD_INGOT, EMERALD, "换成绿宝石");          // 按内容换图标，并顶到最前
```

| 规则 | 行为 |
| --- | --- |
| 长度 | 跟着内容走（内容短条就短），`create` 传入的值是**上限**，再钳到「屏幕边缘 → 原版快捷栏」减去 `reserve`。内容靠折叠，绝不把条撑宽。 |
| 尺寸 | 行高 16、紧贴屏幕底边 —— 正好住进通知栈主动让出来的那条缝，两者垂直上不重叠。 |
| 底框 | 老版通知弹窗同款半透明黑（约 50%），只包住内容，不是一整块黑砖。 |
| 层级 | 与原版 HUD 同层（不单独分层），因此压得住 HUD 内容又不会浮在别的东西之上。 |
| 刷新 | 整行一起向上滚一格 —— 不逐项错峰、不左右平移、不做宽度动画。 |
| `change(旧, 新)` | 按资源内容匹配，把新资源顶到最前，且**不触发**滚动动画（换图标不该让整行闪一下）。 |
| `change(旧, 新, 文字)` | 同上，另加文字升降动效；旧资源本就在首位时，图标也不重播。 |
| 溢出 | `[锚点][文字] …… [尾部 1~3 个资源][…+N]`；`N` 涵盖锚点左侧与被折叠的全部数量。 |
| 资源 | `ItemStack` 画成物品图标；`String` / `Component` 画成文字；其它取 `toString()`。 |

### 自定义列表

`feed(Supplier<List<?>>)` 定期重读列表，**按给定顺序**显示 —— 不自动调度、不重排、
不把某项抢到前面。列表里插 `Info.L` / `Info.R` 可切换其后资源的对齐侧，
于是同一行能左边放状态、右边放指示灯：

```java
bar.feed(() -> List.of("存活 3 天", Info.R, stack(GOLD_INGOT), "在线 12 人"));
```

可见性完全跟随原版 HUD：HUD 在画它就在画，F1 清屏时一起消失。

## 调试指令

`/showtestinfo` —— 信息条的目视验收入口。仅当游戏以调试模式启动时注册（IDE 的
**Debug** / 挂 JDWP，与 `DebugMode.active()` 同一判据）；普通启动没有这条指令。
可用 `-Dsmile_libbox.debug=true/false` 强制开关。

| 子命令 | 展示内容 |
| --- | --- |
| `show` | 4 个资源（物品 + emoji）带文字 —— 基本形态 |
| `many [n]` | `n` 个资源 —— 溢出折叠与 `…+N` 计数 |
| `text <索引> <内容>` | 在某个资源后挂文字 —— 原地换字 |
| `change` | 换图标 —— 确认整行**不**滚动 |
| `feed` | 自定义列表 + `Info.L` / `Info.R` 分段对齐 |
| `tick` | 列表每 500ms 变一次 —— 向上滚一格 |
| `right` | 右下角信息条 —— 镜像与宽度钳制 |
| `width <n>` | 改宽度上限 —— 内容折叠而不撑宽 |
| `off` | 收掉信息条，恢复干净 HUD |

逻辑（不是像素）由 `bash tools/selftest-info/run.sh` 覆盖：21 条断言，覆盖顺序、
各方法的动画静默性、`feed` 调度、标记、文字到期与宽度下限。

## 配置行类型

`ConfigSpec.Page` 的行按加入顺序从上到下渲染：

| 行 | API | JSON |
| --- | --- | --- |
| 开关 | `toggle(key, label, tooltip, value, default, save)` | `"type": "toggle"` |
| 滑块 + 数字框 | `slider(...)` | `"type": "slider"` |
| 仅输入框 | `number(...)` / `slider(...).last().boxOnly()` | `"type": "number"` 或 `"boxOnly": true` |
| **仅滑块** | `sliderOnly(...)` / `slider(...).last().sliderOnly()` | `"type": "sliderOnly"` 或 `"sliderOnly": true` |
| **循环按钮** | `cycle(key, label, tooltip, Map<Integer,UiText>, value, default, save)` | `"type": "cycle"` + `"options": {"1234": "mod.key"}` |
| 字符串循环 | `cycleString(key, label, tooltip, Map<String,UiText>, value, default, save)` | 同上，但 key 不是数字 |
| 文本框 | `string(...)` | `"type": "string"` |
| 说明 / 动作 | `text(...)` / `action(...)` | `"type": "text"` / `"type": "action"` |

循环按钮字典：**key 是写进配置的值**（1234 这类整数，或字符串），**value 是文字**（`UiText`，通常是 `UiText.translate(...)`）。左键按 `LinkedHashMap` 的插入顺序向后翻，右键向前翻；字典顺序不会被数值排序改变。

## 文字：`UiText` 与 `Component` 的关系

MC / Fabric 的界面 API 本来就用文本组件（`Component`），本库**不重新发明一套**。之所以还多一个 `smile_libbox.api.ui.UiText`，只有一个原因：配置界面（`ConfigScreen`）住在纯 Java 层，它要在**还不知道当前语言**的时候测量标签列宽、折行、截断 —— 那里不能出现 `Component` 类型，否则依赖方的 jar 就绑死在某个游戏版本上了。

`UiText` 只是一个**能跨过纯 Java 边界的文本组件载体**，四种形态对应原版四种常见写法：

```java
UiText.component(Component.translatable("my_mod.opt"))   // 已有组件 → 原样透传，一个字段都不改
UiText.translate("my_mod.opt", arg)                      // 翻译键 + 参数
UiText.literal("原文")                                    // 原样显示，不解析 %s
UiText.json("{\"text\":\"点我\",\"clickEvent\":{...}}")     // 完整文本组件 JSON
```

到客户端只转换一次（`VersionedScreen.toComponent`）：字面量走 `Component.literal`、翻译键走 `Component.translatable`、JSON 走版本对应的反序列化、**现成组件直接原样返回**。于是点击事件、悬停事件、渐变颜色这些只有文本组件才有的能力，在按钮、页签、标签、tooltip、通知、HUD 信息条上都能用。

各入口也都有直通 `Component` 的快捷方法：`Notifications.showComponent(...)`、`Info.showComponent(...)`。

通知条最左边留着一格窄槽，宽度和 HUD 信息条的色带一致。给了颜色就画成竖条，用来区分消息与警告；不给就只是底色 —— **两种情况的文字左边距完全相同**，一叠里混着有色带和没色带的也不会参差：

```java
Notifications.show(UiText.translate("mymod.saved"), 4000);                 // 无颜色
Notifications.show(UiText.translate("mymod.failed"), 4000, 0xFFFF5555);    // 红色竖条
```

条件 tooltip —— 任何带值的行都能声明，循环按钮也可以：

```java
page.cycle(...).last().tooltipWhen(1234,
    "{\"translate\":\"mymod.tip.engine\",\"color\":\"gold\"}");
page.toggle(...).last().tooltipWhen(true, "{\"text\":\"已开启\",\"color\":\"red\"}");
```

tooltip 内容是**原样的 MC 文本组件 JSON 字符串**，由按版本编译的适配层解析（1.20.x 用 `Component.Serializer`，1.21.8+ 用 `ComponentSerialization.CODEC`）；JSON 非法时退化成字面文字，不会让界面打不开。JSON 定义写作 `"tooltipWhen": {"1234": "{\"text\":...}"}`。匹配统一走 `String.valueOf(当前值)`，所以布尔、整数、字符串、循环值都支持。

## 示例配置页（仅开发环境）— 示例代码

`src/client/java/smile_libbox/client/integration/` 下是**示例代码，不是库的实际功能**：`ExampleConfigPage` 搭一个渲染预览页，`ExampleConfigIntegration` 把它报给 Mod Menu。只有 `FabricLoader.getInstance().isDevelopmentEnvironment()` 为真时才返回工厂，正式环境库不会出现「配置」按钮。Mod Menu 是 `compileOnly` 依赖，`runClient` 时额外放一份到运行时，**不写进 `depends`**。

页面有两个内容完全一样的标签页 `test1` / `test2`；行的上下顺序就是内嵌配置类的声明顺序（`Display` → `Voice` → `Chat` → `Combat`）。底部自定义栏有一颗「测试弹出框」按钮，点击走库自带的通知栈弹一条测试消息；消息代码由别处提供，按原样保留，后续会详细修改。这一节只是渲染展示，预期会被重写。

## 构建

```bash
./gradlew build publishToMavenLocal     # 9 个版本节点
python tools/selftest-number/run_selftest.py   # 数字输入校验的纯 Java 回归
bash tools/selftest-info/run.sh                # HUD 信息条的逻辑回归（38 项）
```

第一条产物在 `versions/<版本>/build/libs/smile_libbox-1.0.28+<版本>.jar`，覆盖全部九个支持版本。26.2 节点用非重映射 Loom 插件（`loom-back-compat`）：26.x 的客户端未混淆且官方不发布 mappings，所以那里的 `mappings loom.officialMojangMappings()` 是空操作，产物也不需要 refmap。

**为什么是九个 jar 而不是一个**：1.20.1 ~ 1.21.11 用 intermediary 名（`class_332`），26.2 用 Mojang 正式名（`GuiGraphicsExtractor`）；同一个类文件的一个方法引用只能写一个名字。再加上 26.2 需要 Java 25，产物在 Java 17 上加载不了。详见 [doc/MIXIN_MAP.md](doc/MIXIN_MAP.md)。

## 改 mixin 之前先看这个

- [doc/MIXIN_MAP.md](doc/MIXIN_MAP.md) — 注入点、版本分支、八版符号差异、可合并分组、故障排查
- [doc/MIXIN_MAP.html](doc/MIXIN_MAP.html) — 同一份内容的交互版，左边点版本、右边看该版实际编出的注入目标（`javap` 读 jar 常量池得出，不是照抄源码）

## License

MIT，见 [LICENSE](LICENSE)。
