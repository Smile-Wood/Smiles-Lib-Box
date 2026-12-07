package smile_libbox.api.ui;

/**
 * tooltip 中的一行：文字 + 可选颜色。
 *
 * <p>存在的理由：同一个 tooltip 里可能需要两种颜色 —— 比如「前置项没开」时，
 * 上面一行是这一项本身的说明（原版灰白），最后一行才是红色的「要启用此项，
 * 你需要开启 XXX」。整条同色的 {@link UiHost#tooltip(int, int, java.util.List, int)}
 * 表达不了这种情况。</p>
 *
 * <p>纯 Java 值对象，不含任何 MC 类型；颜色是 ARGB，{@code 0} 表示跟随原版默认色。</p>
 */
public final class UiTooltip {

	/** 已经翻译好的文字。 */
	public final String text;
	/** ARGB；{@code 0} = 原版 tooltip 默认文字色。 */
	public final int argb;
	/**
	 * MC 文本组件的 JSON 串（可选）。
	 *
	 * <p>非空时由库的客户端适配层按游戏版本解析成 {@code Component}：
	 * 1.20.x 用 {@code Component.Serializer}，1.21.8+ 用 {@code ComponentSerialization.CODEC}。
	 * 解析失败时退化为普通文字行，界面不会因此崩。</p>
	 */
	public final String componentJson;

	private UiTooltip(String text, int argb, String componentJson) {
		this.text = text == null ? "" : text;
		this.argb = argb;
		this.componentJson = componentJson;
	}

	public static UiTooltip of(String text) {
		return new UiTooltip(text, 0, null);
	}

	public static UiTooltip colored(String text, int argb) {
		return new UiTooltip(text, argb, null);
	}

	/** 一行 MC 文本组件（传 JSON 字符串，如 {@code {"text":"提示","color":"red"}}）。 */
	public static UiTooltip json(String componentJson) {
		return new UiTooltip("", 0, componentJson);
	}
}
