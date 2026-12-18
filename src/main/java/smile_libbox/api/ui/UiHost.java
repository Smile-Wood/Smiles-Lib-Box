package smile_libbox.api.ui;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 屏幕宿主：把 {@code Screen} 的尺寸、按钮、关闭/打开等操作收敛成纯 Java 签名。
 *
 * <p>配置界面里所有「有原版材质」的控件（按钮、滑块、输入框）都通过这里创建，
 * 由库按目标版本挂上真正的原版 widget —— 使用方永远不碰贴图坐标，
 * 也就不会出现「自己画色块」那种和游戏观感对不上的界面。</p>
 */
public interface UiHost {

	int width();

	int height();

	/**
	 * 当前 GUI 缩放倍率。
	 *
	 * <p>布局里的右端留白要按它折算：{@code width} 已经是缩放后的逻辑像素，
	 * 只有拿到倍率才能换算出「恒定物理宽度」的边距。</p>
	 */
	double guiScale();

	/** 字符串像素宽度。建控件之前就要量标签列宽，所以放在宿主上而不是画布上。 */
	int textWidth(String value);

	/**
	 * 文字组件的像素宽度 —— 翻译键要先翻译、JSON 要先解析，只有宿主知道准确值。
	 *
	 * <p>默认实现退化成 {@link #textWidth(String)}（用原样字符串量），
	 * 那只对字面量准确；配置界面在能量准的时候会优先调这个。</p>
	 */
	default int textWidth(UiText text) {
		return this.textWidth(UiText.orEmpty(text).plain());
	}

	/**
	 * 添加一个原版按钮，返回库内部的控件 id。
	 *
	 * @param label 文字，可以是字面量、翻译键或文本组件 JSON（见 {@link UiText}）
	 */
	int button(int x, int y, int width, int height, UiText label, Runnable onPress);

	/** 纯文本版，等价于 {@code button(..., UiText.literal(label), ...)}。 */
	default int button(int x, int y, int width, int height, String label, Runnable onPress) {
		return this.button(x, y, width, height, UiText.literal(label), onPress);
	}

	void buttonText(int id, UiText label);

	/** 纯文本版，等价于 {@code buttonText(id, UiText.literal(label))}。 */
	default void buttonText(int id, String label) {
		this.buttonText(id, UiText.literal(label));
	}

	void buttonEnabled(int id, boolean enabled);

	/**
	 * 通用「可用 / 不可用」开关：按钮与滑块变成原版的灰色禁用态（不响应点击），
	 * 输入框变成不可编辑（文字变暗）。
	 *
	 * <p>配置界面用它实现「前置项关闭时，从属项整体置灰」。</p>
	 */
	void widgetEnabled(int id, boolean enabled);

	/**
	 * 添加一个原版滑块，返回库内部的控件 id。
	 *
	 * @param value 初始值，会被夹到 {@code [min, max]}
	 * @param onChange 拖动时回调，参数是夹取后的整数值
	 */
	default int slider(int x, int y, int width, int height, String label, int value, int min, int max,
			IntConsumer onChange) {
		return this.slider(x, y, width, height, label, value, min, max, 1, onChange);
	}

	/**
	 * 带步长的原版滑块：滑钮只能停在 {@code min + n * step} 上，拖动时被吸附到最近的档位，
	 * 与原版滑条一样是「离散档位」而不是任意中间值。
	 *
	 * <p>{@code step = 1} 就是逐整数的老行为。宿主实现负责在拖动过程中把滑钮画在吸附后的
	 * 位置上，否则会出现「值已经是 5，滑钮却停在 4.3 的位置」的错位。</p>
	 *
	 * @param step 档位间隔，{@code <= 0} 视为 1
	 */
	int slider(int x, int y, int width, int height, String label, int value, int min, int max,
			int step, IntConsumer onChange);

	/** 外部改值（RESET、配置文件被改）时刷新滑块显示，不触发 {@code onChange}。 */
	void sliderValue(int id, int value);

	/** 移动一个已创建的控件。列表滚动时按行重排就靠它。 */
	void moveWidget(int id, int x, int y);

	/**
	 * 把这个控件标记成「跟着列表滚动」的：它要裁在列表可视区里绘制。
	 *
	 * <p>原版 {@code Screen} 是整屏遍历 {@code renderables} 画控件的，没有裁剪这一层。
	 * 列表用的是像素级滚动，滚出去的行如果按原样画，右侧那颗按钮会盖到页签和底栏上
	 * （左侧标签因为走的是画布裁剪所以正常）。宿主收到这个标记后改用「逐个绘制 +
	 * 裁到列表矩形」的方式，于是两边的出入表现一致。</p>
	 */
	default void listWidget(int id) {
	}

	/**
	 * 同步列表可视区（屏幕坐标），宿主用它裁剪行内控件、以及拦掉落在列表外的点击。
	 *
	 * <p>每帧调一次即可；界面自己改布局时（折行、缩放变化）下一帧就生效。</p>
	 */
	default void setListBounds(int left, int top, int right, int bottom) {
	}

	/**
	 * 列表滚动遮挡条：在给定矩形里画一层底色（泥土）。
	 *
	 * <p>配置界面在列表<b>可视区外侧</b>的上下各调一次：行被裁剪框裁在可视区里，
	 * 这两条就贴在裁剪框外面，行滚到边缘时像滑进面板底下。矩形不覆盖头尾两行控件，
	 * 右边界也止于滚动条左侧 —— 滚动条是独立控件，不使用本钩子绘制。</p>
	 *
	 * <p>库自带的宿主画与整屏背景同一平铺网格的泥土：菜单里和背景完全重合（看不出条），
	 * 游戏里显出泥土条，即使在世界中也强制遮挡滚动。自定义宿主可画自己的遮挡条
	 * （例如跟随主题色）；默认什么都不画。</p>
	 */
	default void panel(int x1, int y1, int x2, int y2) {
	}

	/**
	 * 控件的显隐。
	 *
	 * <p>列表把不可见的行藏起来：原版控件由 {@code Screen} 统一绘制，
	 * 不受 {@link UiCanvas#scissor} 约束，滚出可视区后不隐藏就会盖到页签上。</p>
	 */
	void widgetVisible(int id, boolean visible);

	/** 添加一个文本输入框（搜索框等），返回库内部 id。 */
	int textBox(int x, int y, int width, int height, String hint, String initial,
			Consumer<String> onChange);

	/**
	 * 同 {@link #textBox}，额外在失焦时回调一次。
	 *
	 * <p>用来做「失焦兜底保存」：键入过程中内容合法就已实时写回，失焦时再确认一次，
	 * 保证点到别处再关界面也不会漏掉最后一次编辑。</p>
	 */
	default int textBox(int x, int y, int width, int height, String hint, String initial,
			Consumer<String> onChange, Runnable onBlur) {
		return this.textBox(x, y, width, height, hint, initial, onChange);
	}

	String textBoxValue(int id);

	boolean textBoxFocused(int id);

	/** 覆写输入框内容，不触发 responder。 */
	void textBoxValue(int id, String value);

	/** 聚焦 / 取消聚焦输入框，同时改宿主 Screen 的焦点目标（否则键盘事件送不进去）。 */
	void textBoxFocus(int id, boolean focused);

	/**
	 * 建一个专用于整数的输入框：回车时触发 {@code onCommit}，每次内容变化触发
	 * {@code onChange}（用来做实时合法性检测），失焦时触发 {@code onBlur}。
	 *
	 * <p>这里<b>不过滤</b>输入字符：非法的字符必须能真的敲进去，界面层才能把它标红
	 * 并说明原因；过滤掉了就永远看不到「为什么不对」。合法性判定由
	 * {@link ConfigSpec.Row#numberError(String)} 统一负责。</p>
	 *
	 * <p>{@code onBlur} 用来在玩家点到别处时把越界内容钳到最近的边界 —— 回车与失焦
	 * 是两条都会走收口逻辑的路径，缺一条就会出现「点了别处还留着 9999」。</p>
	 *
	 * <p>Esc 不在这里处理 —— 由 {@link UiScreen#beforeKey(int)} 在 Screen 抢先关界面之前
	 * 拦下并转成「取消输入」。</p>
	 */
	default int numberBox(int x, int y, int width, int height, String initial,
			Consumer<String> onChange, Runnable onCommit, Runnable onBlur) {
		return this.numberBox(x, y, width, height, initial, onChange, onCommit);
	}

	int numberBox(int x, int y, int width, int height, String initial,
			Consumer<String> onChange, Runnable onCommit);

	/** 旧签名：不需要实时校验时不必传 {@code onChange}。 */
	default int numberBox(int x, int y, int width, int height, String initial,
			Runnable onCommit) {
		return this.numberBox(x, y, width, height, initial, null, onCommit);
	}

	/** 改输入框的文字颜色（非法值标红）。ARGB，原版 {@code EditBox#setTextColor}。 */
	void textBoxColor(int id, int argb);

	/**
	 * 用<b>原版 tooltip</b> 显示几行纯文本。
	 *
	 * <p>不自己画：原版 {@code GuiGraphics} 的 tooltip 会以鼠标为锚点、自动换行、
	 * 自动翻到屏幕内的另一侧，还带原版的背景与边框贴图。宿主按目标版本调用
	 * {@code renderComponentTooltip}（1.20.1~1.21.5）或
	 * {@code setComponentTooltipForNextFrame}（1.21.8+ / 26.2）。</p>
	 *
	 * <p>一帧只保留最后一次请求 —— 与 {@code Screen} 的原版行为一致；坐标通常是
	 * 当前鼠标位置。传空列表等于不显示。</p>
	 */
	default void tooltip(int mouseX, int mouseY, List<String> lines) {
		this.tooltip(mouseX, mouseY, lines, 0);
	}

	/**
	 * 同 {@link #tooltip(int, int, List)}，但接受 {@link UiText} —— 于是提示里也能
	 * 带翻译键、点击事件、悬停事件。
	 */
	default void tooltipText(int mouseX, int mouseY, List<UiText> lines) {
		this.tooltipText(mouseX, mouseY, lines, 0);
	}

	/**
	 * 同 {@link #tooltipText(int, int, List)}，可以给整条 tooltip 指定文字颜色。
	 */
	default void tooltipText(int mouseX, int mouseY, List<UiText> lines, int argb) {
		if (lines == null || lines.isEmpty()) {
			return;
		}
		List<UiTooltip> tips = new java.util.ArrayList<>(lines.size());
		for (UiText line : lines) {
			tips.add(UiTooltip.colored(line, argb));
		}
		this.tooltipLines(mouseX, mouseY, tips);
	}

	/**
	 * 同 {@link #tooltip(int, int, List)}，但可以给整条 tooltip 指定文字颜色。
	 *
	 * <p>{@code argb} 为 0 时用原版默认色（浅灰白）；传 {@code 0xFFFF5555} 就是整条红字 ——
	 * 配置界面用它标出「实时校验没通过」的原因与允许范围。颜色只影响文字，背景与边框
	 * 仍是原版 tooltip 的。</p>
	 */
	default void tooltip(int mouseX, int mouseY, List<String> lines, int argb) {
		if (lines == null || lines.isEmpty()) {
			return;
		}
		List<UiTooltip> tips = new java.util.ArrayList<>(lines.size());
		for (String line : lines) {
			tips.add(UiTooltip.colored(line, argb));
		}
		this.tooltipLines(mouseX, mouseY, tips);
	}

	/**
	 * 逐行给颜色的原版 tooltip。
	 *
	 * <p>一个框里可以有不同颜色的行：禁用行的提示就是「第一行原文说明 + 最后一行红字
	 * 告诉你先开前置项」。宿主只负责按版本把每行变成 {@code Component} 并上色，
	 * 框、换行、跟随鼠标仍由原版绘制。</p>
	 */
	void tooltipLines(int mouseX, int mouseY, List<UiTooltip> lines);

	void clearButtons();

	/**
	 * 关闭当前界面，回到构造时给定的父界面。
	 *
	 * <p>刻意不叫 {@code close}：宿主实现（VersionedScreen）同时是原版
	 * {@code Screen} 的子类，若这里也叫 close，Mojang 映射编译出的
	 * {@code UiHost.close} 会与 {@code Screen.close}（intermediary
	 * {@code method_25419}）在 tiny-remapper 的 yarn 目标名下撞成同一个
	 * {@code close()V}，被判为不可修复冲突，导致 dev 运行时 remap 整个失败。
	 * 换名后两者互不干扰。</p>
	 */
	void closeScreen();

	/** 打开另一个由 {@link Ui#screen(UiScreen)} 创建出来的界面句柄。 */
	void open(Object screenHandle);

	String tr(String key, Object... args);

	/**
	 * 弹一条左下角通知（走库的通知栈，与模组自己发的通知同一个队列）。
	 *
	 * <p>界面层是纯 Java 包，碰不到 {@code Component}，所以这里只传翻译键与参数，
	 * 由宿主负责翻成 {@code Component} 再交给通知后端。</p>
	 *
	 * <p>默认什么都不做：不想在配置界面里弹提示的宿主可以不实现。</p>
	 */
	default void notify(String translationKey, Object... args) {
	}
}
