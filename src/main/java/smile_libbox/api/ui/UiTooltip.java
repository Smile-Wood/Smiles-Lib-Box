package smile_libbox.api.ui;

/**
 * tooltip 中的一行：文字 + 可选颜色。
 *
 * <p>存在的理由：同一个 tooltip 里可能需要两种颜色 —— 比如「前置项没开」时，
 * 上面一行是这一项本身的说明（原版灰白），最后一行才是红色的「要启用此项，
 * 你需要开启 XXX」。整条同色的 {@link UiHost#tooltip(int, int, java.util.List, int)}
 * 表达不了这种情况。</p>
 *
 * <p>文字本身是 {@link UiText}，所以一行提示也可以是翻译键，或者带点击事件的
 * 文本组件（比如「去设置里打开」直接点开某个页面）。</p>
 *
 * <p>纯 Java 值对象，不含任何 MC 类型；颜色是 ARGB，{@code 0} 表示跟随原版默认色。</p>
 */
public final class UiTooltip {

	/** 这一行的文字。 */
	public final UiText text;
	/** ARGB；{@code 0} = 原版 tooltip 默认文字色。 */
	public final int argb;

	private UiTooltip(UiText text, int argb) {
		this.text = UiText.orEmpty(text);
		this.argb = argb;
	}

	public static UiTooltip of(UiText text) {
		return new UiTooltip(text, 0);
	}

	/** 纯文本版，等价于 {@code of(UiText.of(text))}。 */
	public static UiTooltip of(String text) {
		return new UiTooltip(UiText.of(text), 0);
	}

	public static UiTooltip colored(UiText text, int argb) {
		return new UiTooltip(text, argb);
	}

	/** 纯文本版带颜色。 */
	public static UiTooltip colored(String text, int argb) {
		return new UiTooltip(UiText.of(text), argb);
	}

	/** 一行完整文本组件 JSON（{@code {"text":...,"clickEvent":{...}}}）。 */
	public static UiTooltip json(String componentJson) {
		return new UiTooltip(UiText.json(componentJson), 0);
	}

	/** 一行翻译键。 */
	public static UiTooltip translate(String key, Object... args) {
		return new UiTooltip(UiText.translate(key, args), 0);
	}

	/** 「大概会显示成什么」—— 日志与降级用；翻译键返回键名、JSON 返回原文。 */
	public String plainText() {
		return this.text.plain();
	}
}
