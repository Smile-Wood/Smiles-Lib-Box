package smile_libbox.api.ui;

/**
 * 一段界面文字：字面量、翻译键，或者一整段 MC 文本组件 JSON。
 *
 * <p><b>为什么会存在这个东西。</b>模组自定义的文字原先只能传 {@link String}，
 * 库在客户端一律 {@code Component.literal(text)} —— 于是翻译键得自己先
 * {@link Ui#tr(String, Object...)} 转好，而点击事件、悬停事件、渐变颜色这些
 * 只有文本组件才有的东西，根本没法塞进一个字符串里。</p>
 *
 * <p>本类就是那个「能表达完整文本组件」的纯 Java 载体：保持 main 源集零
 * {@code net.minecraft} 引用（依赖方 jar 才能跨版本），真正的
 * {@code Component} 由库的客户端适配层按目标版本构造。</p>
 *
 * <h2>三种形态</h2>
 * <ul>
 *   <li>{@link #literal(String)} —— 原样显示，翻译键不会被解析（想显示
 *       {@code item.apple} 这行字就用它）；</li>
 *   <li>{@link #translate(String, Object...)} —— 按当前语言取译文，
 *       {@code args} 依次填 {@code %s}/{@code %1$s}；</li>
 *   <li>{@link #json(String)} —— 直接给完整文本组件 JSON，这才是
 *       <b>点击事件、悬停事件、渐变色、insertion</b> 的入口：
 *       <pre>{@code
 *UiText.json("""
 *    {"text":"点我","color":"#55FF55",
 *     "clickEvent":{"action":"open_url","value":"https://example.com"},
 *     "hoverEvent":{"action":"show_text","contents":{"text":"打开官网"}}}
 *    """)
 *       }</pre>
 *   </li>
 * </ul>
 *
 * <p>{@link #of(String)} 是「智能版」：以 <code>{</code> 开头的串当 JSON，
 * 其余当字面量。它只用来兼容旧的 {@code String} 参数，<b>不会</b>自动把
 * {@code smile_libbox.xxx} 当翻译键 —— 猜错比报错更难查，要翻译就显式写
 * {@link #translate}。</p>
 *
 * <p>不可变、线程安全；{@code null} 会被当成空串，界面不会因为少传一段字而崩。</p>
 */
public final class UiText {

	/** 用 {@link #of(String)} 时，判断「这是不是一段 JSON」的前缀。 */
	private static final String JSON_PREFIX = "{";

	/** 这种文字怎么变成 {@code Component}。 */
	public enum Kind {
		/** 原样显示。 */
		LITERAL,
		/** 翻译键 + 参数。 */
		TRANSLATABLE,
		/** 完整文本组件 JSON。 */
		JSON,
		/**
		 * 已经是一个真正的 {@code Component}（原版/其它模组直接传进来的）。
		 *
		 * <p>原版界面 API 本来就用 {@code Component}，所以「手上已经有
		 * {@code Component.translatable(...)} 或带 clickEvent 的组件」是最常见的情形。
		 * 这个形态让它们<b>原样透传</b>，一个字段都不改 —— 库只是拿着它算宽度、画出来。</p>
		 */
		COMPONENT
	}

	public final Kind kind;
	/**
	 * 文字本体：{@link Kind#LITERAL} 是原文、{@link Kind#TRANSLATABLE} 是翻译键、
	 * {@link Kind#JSON} 是 JSON 串；{@link Kind#COMPONENT} 恒为空（内容在
	 * {@link #payload} 里）。永不为 {@code null}。
	 */
	public final String value;
	/** 翻译键的填充参数；其它形态为空数组。 */
	public final Object[] args;
	/**
	 * {@link Kind#COMPONENT} 形态承载的那个 {@code Component} 实例。
	 *
	 * <p>声明成 {@link Object} 是为了让本类（以及整个 UI 包）保持零
	 * {@code net.minecraft} 引用：依赖方的 jar 因此能跨版本，而真正的类型
	 * 只在客户端适配层强转一次。</p>
	 */
	public final Object payload;

	/** 全空的文字，用于 {@code null} 兜底。 */
	public static final UiText EMPTY = new UiText(Kind.LITERAL, "", new Object[0], null);

	private UiText(Kind kind, String value, Object[] args, Object payload) {
		this.kind = kind;
		this.value = value == null ? "" : value;
		this.args = args == null ? new Object[0] : args;
		this.payload = payload;
	}

	// ------------------------------------------------------------------ 构造

	/** 原样显示的一段字。 */
	public static UiText literal(String text) {
		return text == null || text.isEmpty() ? EMPTY : new UiText(Kind.LITERAL, text, null, null);
	}

	/** 翻译键 + 参数，等价于客户端的 {@code Component.translatable}。 */
	public static UiText translate(String key, Object... args) {
		if (key == null || key.isEmpty()) {
			return EMPTY;
		}
		return new UiText(Kind.TRANSLATABLE, key, args, null);
	}

	/**
	 * 完整文本组件 JSON，支持 {@code clickEvent} / {@code hoverEvent} /
	 * {@code color} / {@code bold} 等全部字段。
	 */
	public static UiText json(String componentJson) {
		if (componentJson == null || componentJson.isBlank()) {
			return EMPTY;
		}
		return new UiText(Kind.JSON, componentJson, null, null);
	}

	/**
	 * 直接包一个现成的 {@code Component}（原版 API 的常规形态）。
	 *
	 * <pre>{@code
	 * page.toggle(key, UiText.component(Component.translatable("my_mod.opt")),
	 *             UiText.component(Component.literal("提示").withStyle(...)), ...);
	 * }</pre>
	 *
	 * @param component 任何版本的 {@code net.minecraft.network.chat.Component}；传
	 *        {@code null} 得到 {@link #EMPTY}
	 */
	public static UiText component(Object component) {
		return component == null ? EMPTY : new UiText(Kind.COMPONENT, "", null, component);
	}

	/**
	 * 兼容旧 {@code String} 参数的智能入口：以 <code>{</code> 开头视为文本组件
	 * JSON，其余一律当字面量。
	 *
	 * <p>刻意<b>不</b>猜测翻译键：字符串里出现点号太常见（文件名、域名），
	 * 猜错会让本该原样显示的文本变成「缺失翻译」。要翻译请显式用
	 * {@link #translate}。</p>
	 */
	public static UiText of(String text) {
		if (text == null || text.isEmpty()) {
			return EMPTY;
		}
		return text.startsWith(JSON_PREFIX)
				? new UiText(Kind.JSON, text, null, null)
				: new UiText(Kind.LITERAL, text, null, null);
	}

	/**
	 * 智能入口：如果传进来的是真正的 {@code Component}，就走 {@link #component}；
	 * 字符串走 {@link #of(String)}；已经是 {@code UiText} 就原样返回。
	 *
	 * <p>判定用接口名反射，因此本类仍然不引用任何 MC 类型。依赖方可以放心把
	 * 「有时是 String、有时是 Component」的动态文字直接扔进来。</p>
	 */
	public static UiText of(Object value) {
		if (value == null) {
			return EMPTY;
		}
		if (value instanceof UiText text) {
			return text;
		}
		if (value instanceof CharSequence chars) {
			return of(chars.toString());
		}
		if (isComponent(value)) {
			return new UiText(Kind.COMPONENT, "", null, value);
		}
		return literal(String.valueOf(value));
	}

	/**
	 * 这个对象是不是一个 MC 文本组件。
	 *
	 * <p>按接口全名判定，避免 import —— {@code Component} 在 1.20.1 ~ 26.2 之间
	 * 包名类名一直是 {@code net.minecraft.network.chat.Component}，所以这条判断
	 * 在九个目标版本上都成立。</p>
	 */
	private static boolean isComponent(Object value) {
		for (Class<?> type = value.getClass(); type != null; type = type.getSuperclass()) {
			for (Class<?> iface : type.getInterfaces()) {
				if ("net.minecraft.network.chat.Component".equals(iface.getName())) {
					return true;
				}
			}
		}
		return false;
	}

	/** 把可能为 {@code null} 的文字兜成 {@link #EMPTY}。 */
	public static UiText orEmpty(UiText text) {
		return text == null ? EMPTY : text;
	}

	// ------------------------------------------------------------------ 查询

	/** 是不是空文字（三种形态都算）。 */
	public boolean isEmpty() {
		return this.kind == Kind.COMPONENT ? this.payload == null : this.value.isEmpty();
	}

	/**
	 * 「大概会显示成什么」—— 取宽度估算、日志、以及 JSON 定义降级时用的纯文本。
	 *
	 * <p>翻译键形态返回键名本身（还没翻译），{@link Kind#JSON} 返回 JSON 原文，
	 * {@link Kind#COMPONENT} 返回组件的 {@code toString()}（仅用于日志，别拿它排版）。
	 * 真实宽度必须由客户端拿 {@code Font} 量。</p>
	 */
	public String plain() {
		if (this.kind == Kind.COMPONENT) {
			return this.payload == null ? "" : this.payload.toString();
		}
		return this.value;
	}

	/** 是不是只能由客户端解析的形态。 */
	public boolean needsComponent() {
		return this.kind != Kind.LITERAL;
	}

	@Override
	public String toString() {
		return this.kind + "(" + (this.kind == Kind.COMPONENT ? this.payload : this.value) + ")";
	}
}
