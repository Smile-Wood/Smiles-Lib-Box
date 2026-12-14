# Mixin 结构地图

给「想改但不知道从哪下手」的时候看。本文所有结论都来自实测（解包九个 jar 后 `javap` 比对），不是推测。

---

## 一、当前只有两个 mixin

| 文件 | 目标类 | 负责 |
|---|---|---|
| `LibNotificationsMixin` | HUD | 游戏内、没开界面时的通知与信息条 |
| `LibNotificationsScreenMixin` | `Screen` | 有界面时的通知 |

两者互斥：原版 HUD 只在不打界面时渲染，所以不会叠影。

配置在 `src/client/resources/smile_libbox.client.mixins.json`，`required: true`、`defaultRequire: 1`（注入失败即崩，这是故意的，宁可炸也不静默失效）。

---

## 二、注入点与版本分支

### LibNotificationsMixin

```
<1.21.1        @Mixin(Gui.class)    @Inject(method="render")
>=1.21.1 <26.2 @Mixin(Gui.class)    @Inject(method="render")            多一个 DeltaTracker 参数
>=26.2         @Mixin(Hud.class)    @Inject(method="extractRenderState") 换了类也换了方法名
```

**实测**：1.20.1 ~ 1.21.11 八个版本的产物里，注解值全是 `method_1753`。
源码写的是字符串 `"render"`，Loom 的 mixin 注解处理器在编译期把它 remap 成了 intermediary 名写进常量池。

### LibNotificationsScreenMixin

```
<1.21.11       @Inject(method="renderWithTooltip")
1.21.11        @Inject(method="renderWithTooltipAndSubtitles")   实测仍是 method_47413
>=26.2         @Inject(method="extractRenderStateWithTooltipAndSubtitles")
```

名字改过三次，但**前两档映射到同一个 `method_47413`**。26.2 是另一个方法。

---

## 三、为什么 jar 里没有 refmap

refmap 是「运行时才把 `"render"` 翻译成 `method_1753`」的方案。
你的构建走的是另一条路：**编译期就翻译好，直接把 intermediary 名写进 `.class`**。

两条路二选一。`VersionedMixinPlugin#getRefMapperConfig()` 返回 `null`，就是这个选择的显式声明。

所以「把 refmap 放进 jar」这件事本身不成立 —— 没有可放的东西，也不需要。

（真要改成运行时映射，得把注解改回写死 `"render"` 并关掉 AP，反而更脆：每个版本都得重新生成 refmap，而且 `"render"` 在 26.2 上根本不存在。）

---

## 四、intermediary 为什么能跨版本

实测 `intermediary-v2.tiny`：

| 版本 | `method_1753` 对应 |
|---|---|
| 1.20.1 | `Gui.render(GuiGraphics, float)` |
| 1.21.11 | `Gui.render(GuiGraphics, DeltaTracker)` |

**同名、同类、签名只差参数类型。** intermediary 的设计目标就是「同一个方法在不同版本用同一个号」，所以跨版本稳定。

这是「八版合一」的技术基础。

---

## 五、八版合一的真实障碍

对比 1.20.1 ~ 1.21.11 的全部 intermediary 符号（153/153/153/154/154/154/154/162 个；26.2 未混淆，不计入），差异只有 11 个：

| 符号 | 只在 | 用处 |
|---|---|---|
| `method_25442` | 1.20.1 | `VersionedScreen`（`Screen.hasShiftDown`） |
| `class_9779` | ≥1.21.1 | `LibNotificationsMixin`（DeltaTracker） |
| `class_11900` | 1.21.11 | `McCalls` / `UiBackend`（`KeyMapping$Category`） |
| `class_11908` | 1.21.11 | `VersionedScreen`（`KeyEvent`） |
| `class_11909` | 1.21.11 | `VersionedScreen`（`MouseButtonEvent`） |
| `class_2960` | 1.21.11 | `McCalls`（`Identifier`） |
| `field_62556` | 1.21.11 | `McCalls` / `UiBackend`（`KeyMapping$Category.MISC`） |
| `method_60655` | 1.21.11 | `McCalls`（`Identifier.fromNamespaceAndPath`） |
| `method_74239` | 1.21.11 | `VersionedScreen`（`InputWithModifiers.hasShiftDown`） |
| `method_74245` | 1.21.11 | `VersionedScreen`（`MouseButtonEvent.button`） |
| `method_74698` | 1.21.11 | `McCalls`（`KeyMapping$Category.register`） |

具体核实过这十一个符号：

| 符号 | 实际用途 |
|---|---|
| `method_25442` | `Screen.hasShiftDown()`（静态）；1.20.4 起同一个方法换了 id，所以只在 1.20.1 露出 |
| `class_9779` | `DeltaTracker`，1.21.1 起 HUD 渲染多这个参数 |
| `class_11900` | `KeyMapping$Category`：1.21.9 起键位注册的分类参数从字符串换成它 |
| `class_11908` | `KeyEvent`，1.21.9 起的键盘事件对象 |
| `class_11909` | `MouseButtonEvent`，1.21.9 起的鼠标事件对象 |
| `class_2960` | 1.21.11 的 `Identifier`（≤1.21.8 叫 `ResourceLocation`，同一个号换了名） |
| `field_62556` | `KeyMapping$Category.MISC` |
| `method_60655` | `Identifier.fromNamespaceAndPath` |
| `method_74239` | `InputWithModifiers.hasShiftDown`，1.21.9 起修饰键跟着事件对象走 |
| `method_74245` | `MouseButtonEvent.button` |
| `method_74698` | `KeyMapping$Category.register` |

差异集中在**输入事件 API**（1.21.9 / 1.21.11 换了事件对象）和 **HUD 注入点签名**（1.21.1 起多 `DeltaTracker`）两处，都是原版签名变化带来的，**属于适配层内部的新旧实现差异，不是架构障碍**。

> 早先这里还列过 4 个「只在 1.20.1」的符号（`class_2960` / `field_44669` / `method_25293` / `method_51422`），它们来自 `VersionedScreen#panel()` 的「旧版 32px 平铺 + 0.25 亮度」分支。列表底板改成跟随整屏背景后（见 `UiHost#panel`）这条分支整体删掉，四个符号随之消失 —— 顺手少了 4 个版本差异点。

### 但公开签名有一条硬分界

`VersionedScreen` 的 **43 行公开签名**在 1.20.1 ~ 1.21.8 完全一致。到 **1.21.9** 变了 5 行：

```
1.21.8                         1.21.9+
mouseClicked(double,double,int)  →  mouseClicked(MouseButtonEvent, boolean)
keyPressed(int,int,int)          →  keyPressed(KeyEvent)
mouseDragged(double,double,int)  →  mouseDragged(MouseButtonEvent, double, double)
mouseReleased(double,double,int) →  mouseReleased(MouseButtonEvent)
mouseScrolled(...)               →  mouseScrolled(..., double)
```

这五个是**继承自 `Screen` 的 `@Override` 方法**，不是库自己的接口 —— 签名由原版决定，改不了。所以继承 `Screen` 的类必须按版本二选一。

### 结论：八版最多合成两个

按上面的硬约束，1.20.1 ~ 1.21.11 这群只能这样分组：

| 组 | 版本 | 依据 |
|---|---|---|
| G1 | 1.20.1 ~ 1.21.8 | 公开签名一致；HUD 注入点分两档（1.21.1 前后差 `DeltaTracker`） |
| G2 | 1.21.11 | 输入事件已是新对象；HUD 注入点与 1.21.8 相同 |
| G3 | 26.2 | 正式名 + Java 25，必须独立 |

而 G1 内部 HUD 注入点的描述符还差一档：

```
1.20.1 ~ 1.20.6   drawNotifications(GuiGraphics, float, CallbackInfo)
1.21.1 ~ 1.21.8   drawNotifications(GuiGraphics, DeltaTracker, CallbackInfo)
```

mixin 处理器的签名必须和注入目标的方法签名匹配。同一个类里不能有两个同名的 `drawNotifications` 只差参数 —— Java 允许重载，但 `@Inject` 会把两个都尝试应用，其中一个必然失败。

所以真正干净的合并是：

- **1.20.1 / 1.20.4**（Java 17，旧 GUI 背景，旧 HUD 签名）
- **1.20.6**（Java 21，但仍是旧 HUD 签名）
- **1.21.1 ~ 1.21.8**（Java 21，DeltaTracker）
- **1.21.11**（Java 21，DeltaTracker，但输入事件换了）
- **26.2**（独立）

也就是九个合到五个。收益是 jar 数量减半，代价是每个合并组都要重新验证——而且组内的输入事件分支仍然得靠条件编译，并不能真正「一份代码」。

### Java 版本的实测澄清

「高版本 Java 能跑低版本 MC」这句话成立，但方向要看清：

| 你的操作 | 是否可行 |
|---|---|
| Java 26 的 JVM 加载 major 61 的类 | ✅ 可以 |
| 用 `--release 17` 编译、但 classpath 指向 26.2 的 jar | ✅ 可以（实测 `javac --release 17` 通过） |
| Java 17 的 JVM 加载 major 69 的类 | ❌ 不行 |

第三行才是真约束：**引用了 26.2 的 API，就必须用 Java 25 编译；产物在 Java 17 上加载不了。**
所以 26.2 不能和任何一个 Java 17/21 的版本合并。

再加上 Java 版本：1.20.1/1.20.4 是 Java 17，1.20.6+ 是 Java 21。
Java 21 编出的类文件在 Java 17 上**跑不了**，所以合并后的那个 jar 必须以 Java 17 为目标。

---

## 六、26.2 为什么合不进去

三条，任何一条都足够：

1. **类名完全不同**：`class_332` vs `GuiGraphicsExtractor`。同一个类文件的一个方法引用只能写一个名字。
2. **Java 25**：`deps.java_release=25`，类文件 major 69。要在 Java 17/21 上跑就得降到 17 编译，但 26.2 的 API 需要 25。
3. **没有 intermediary**：26.1 起 MC 未混淆，Yarn 和 Intermediary 停在 1.21.11，26.2 的 intermediary 版本号是 `0.0.0`。

注意第 2 点的方向：**「高版本 Java 能跑低版本 MC」成立，但反过来不成立**。
Java 26 的 JVM 能加载 major 61 的类；但你要 import 26.2 的 API，就必须用 Java 25 编译，产物在 Java 17 上加载不了。
所以真正的约束是「引用了哪套符号」，JVM 版本只是被动结果。

---

## 七、要改的话，动哪里

### 改注入位置（换一个方法挂）

只改 `src/client/java/smile_libbox/client/mixin/*.java` 里的 `@Inject(method = "...")`。
名字写**源码名**（`renderWithTooltip` 这种），Loom 负责转成 intermediary。

改完必须 `./gradlew clean` —— Stonecutter 的增量缓存不认条件分支变化，不 clean 会沿用旧的生成结果。

### 加一个新的 mixin

1. 在 `src/client/java/smile_libbox/client/mixin/` 建类，`@Mixin(目标类.class)`。
2. 在 `src/client/resources/smile_libbox.client.mixins.json` 的 `client` 数组里加类名（不带包名）。
3. 需要按版本分支时用 Stonecutter 条件注释。**注意不支持嵌套**，必须拍平成 `//? if a && b`。
4. `./gradlew clean` 后构建。

### 门控（哪些版本才应用）

`LibBoxMixinPlugin extends VersionedMixinPlugin`，`accepts()` 里返回 `false` 就不注入。

现在它做的是「jar 的目标版本 ≠ 运行版本就全部禁用」，防止装错版本崩溃。
要按 mixin 精细化门控，可以在这里判断 `mixinClassName`。

---

## 八、故障排查对照

| 现象 | 多半是 |
|---|---|
| 启动崩溃，`Mixin apply failed` | 注入点名字在该版本不存在，或签名对不上 |
| 注入静默失效 | `LibBoxMixinPlugin` 判定版本不匹配，主动禁用了 —— 看日志有没有它的 WARN |
| 改了源码没生效 | 没 `./gradlew clean`，用的还是 `versions/<v>/build/generated` 里的旧产物 |
| 26.2 上不显示 | 检查 `compatibilityLevel` 是否 ≥ 类版本（现由 `deps.java_release` 生成，应为 `JAVA_25`） |
