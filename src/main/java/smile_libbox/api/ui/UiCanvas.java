package smile_libbox.api.ui;

import java.util.List;

/**
 * 绘图画布：使用方唯一能碰到的绘图面。
 *
 * <p>接口里只有 Java 原生类型，没有任何 {@code net.minecraft} 描述符，
 * 因此使用方的 class 常量池可以做到零 MC 引用。库按目标命名空间分别实现：
 * 1.20.1~1.21.11 用 {@code GuiGraphics}，26.2 起用 {@code GuiGraphicsExtractor}。</p>
 *
 * <p>文字统一收 {@link UiText}（见它的说明）：字面量、翻译键、完整文本组件 JSON
 * 都能画，所以点击事件这类只有文本组件才有的东西在画布上一样能用。旧的
 * {@code String} 版本保留为 {@link UiText#of(String)} 的便捷重载。</p>
 */
public interface UiCanvas {

	void fill(int x1, int y1, int x2, int y2, int argb);

	/** 画一段文字（左对齐）。 */
	void text(UiText value, int x, int y, int argb, boolean shadow);

	/** 纯文本版，等价于 {@code text(UiText.of(value), ...)}。 */
	default void text(String value, int x, int y, int argb, boolean shadow) {
		this.text(UiText.of(value), x, y, argb, shadow);
	}

	/** 居中画一段文字，{@code x} 是中心点。 */
	void centered(UiText value, int x, int y, int argb);

	/** 纯文本版居中。 */
	default void centered(String value, int x, int y, int argb) {
		this.centered(UiText.of(value), x, y, argb);
	}

	void scissor(int x1, int y1, int x2, int y2);

	void endScissor();

	/** 字符串像素宽度。 */
	int textWidth(String value);

	/**
	 * 文字组件的像素宽度 —— 翻译键要先翻译、JSON 要先解析，只有实现知道准确值。
	 *
	 * <p>默认退化成按原样字符串量（只对字面量准确）。</p>
	 */
	default int textWidth(UiText value) {
		return this.textWidth(UiText.orEmpty(value).plain());
	}

	/** 按像素宽度截断，尾部加省略号。 */
	String fit(String value, int maxWidth);

	/**
	 * 按像素宽度截断一段文字组件。
	 *
	 * <p>默认实现只在字面量上准；{@link UiText.Kind#JSON} 这类由实现按真实宽度处理。</p>
	 */
	default UiText fit(UiText value, int maxWidth) {
		UiText text = UiText.orEmpty(value);
		if (text.kind != UiText.Kind.LITERAL) {
			return text;
		}
		return UiText.literal(this.fit(text.value, maxWidth));
	}

	/** 按像素宽度折行，返回逐行文本。 */
	List<String> wrap(String value, int maxWidth);

	/**
	 * 按像素宽度折行一段文字组件，返回逐行文字组件。
	 *
	 * <p>默认实现只处理字面量；其余形态原样返回单行（宁可略微超宽，也不要画错内容）。</p>
	 */
	default List<UiText> wrap(UiText value, int maxWidth) {
		UiText text = UiText.orEmpty(value);
		if (text.kind != UiText.Kind.LITERAL) {
			return List.of(text);
		}
		List<String> lines = this.wrap(text.value, maxWidth);
		List<UiText> out = new java.util.ArrayList<>(lines.size());
		for (String line : lines) {
			out.add(UiText.literal(line));
		}
		return out;
	}
}
