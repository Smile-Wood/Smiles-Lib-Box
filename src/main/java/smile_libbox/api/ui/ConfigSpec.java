package smile_libbox.api.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 配置界面的纯 Java 数据描述：只填数据，渲染由库负责。
 *
 * <p>这是「逐条代码定义」那一种写法；同样的结构也能由 {@link ConfigLayout}
 * 从 JSON 解析出来，两种定义的渲染结果完全一致 —— 界面只有一个实现，
 * 定义只是入口不同。</p>
 *
 * <p>所有文字都是已经取好值的 {@link String}：翻译键由 {@link Ui#tr(String, Object...)}
 * 先转成字符串，避免 {@code Component} 这类 MC 类型出现在描述符里。</p>
 */
public final class ConfigSpec {

	public final UiText title;
	public final Object parent;
	public final Runnable onSave;
	public final List<Page> pages = new ArrayList<>();

	/**
	 * 右下角的「完成」按钮是否显示，默认 {@code true}。
	 *
	 * <p>有些模组会在非常规的地方调用这套界面（嵌入式面板、别的模组转进来的子页面），
	 * 那时「完成 = 关闭整个界面」未必是对的，可以关掉它，改由 {@link #doneAction} 自己收尾。</p>
	 *
	 * <p>想一次关掉「完成 + 全部重置」两颗系统按钮，用 {@link #showSystemButtons(boolean)}。</p>
	 */
	public boolean showDone = true;
	/** 「完成」按钮的文字，{@code null} 用内置的「完成」。 */
	public UiText doneLabel;
	/** 点「完成」时执行的动作；{@code null} 表示关闭界面（默认行为）。 */
	public Runnable doneAction;

	/**
	 * 每行右侧的重置键与右下角的「全部重置」是否显示，默认 {@code true}。
	 *
	 * <p>关掉之后控件列会一直延伸到右端（滑条更长、切换键跟着右移），
	 * 适合值不该被界面复位、或者本来就没有默认值的模组。</p>
	 */
	public boolean showReset = true;

	/**
	 * @param title 窗口标题（字面量 / 翻译键 / 文本组件 JSON，见 {@link UiText}）
	 * @param parent 父界面句柄，可为 {@code null}
	 * @param onSave 点「完成」或关闭界面时调用，用来把值落盘；可为 {@code null}
	 */
	public ConfigSpec(UiText title, Object parent, Runnable onSave) {
		this.title = UiText.orEmpty(title);
		this.parent = parent;
		this.onSave = onSave;
	}

	/**
	 * 纯文本标题的便捷构造：等价于 {@code new ConfigSpec(UiText.of(title), ...)}，
	 * 所以以 {@code {} 开头会当作文本组件 JSON 解析。
	 */
	public ConfigSpec(String title, Object parent, Runnable onSave) {
		this(UiText.of(title), parent, onSave);
	}

	/** 是否显示右下角的「完成」。{@code false} 时只剩 Esc 能退出。 */
	public ConfigSpec showDone(boolean show) {
		this.showDone = show;
		return this;
	}

	/** 换掉「完成」按钮的文字与点击动作（传 {@code null} 动作表示仍走「关闭界面」）。 */
	public ConfigSpec doneAction(UiText label, Runnable action) {
		this.doneLabel = label;
		this.doneAction = action;
		return this;
	}

	/** 纯文本版完成按钮，等价于 {@code doneAction(UiText.of(label), action)}。 */
	public ConfigSpec doneAction(String label, Runnable action) {
		return this.doneAction(UiText.of(label), action);
	}

	/** 是否显示每行的重置键与「全部重置」。关掉后控件列向右延长。 */
	public ConfigSpec showReset(boolean show) {
		this.showReset = show;
		return this;
	}

	/**
	 * 一次决定这颗页面上的**系统按钮**（右下角「完成」+「全部重置」）显不显示。
	 *
	 * <p>传 {@code false} 等于 {@code showDone(false).showReset(false)}：整条底栏交给
	 * {@link Page#bottom} 自己安排，模组可以用自己的按钮把这一行填满（也可以一个都不放，
	 * 库会把这一行连同高度一起收掉，列表顺势向下多显示一行）。</p>
	 *
	 * <p>只想去掉其中一颗时仍用 {@link #showDone(boolean)} / {@link #showReset(boolean)}。</p>
	 */
	public ConfigSpec showSystemButtons(boolean show) {
		this.showDone = show;
		this.showReset = show;
		return this;
	}

	/**
	 * 这颗页面上是否有系统按钮：{@link #showDone} 与 {@link #showReset} 任一为真。
	 *
	 * <p>界面据此决定底栏要不要留位置 —— 两颗都关掉、模组也没往 {@link Page#bottom}
	 * 放东西时，底栏整条不占高度。</p>
	 */
	public boolean hasSystemButtons() {
		return this.showDone || this.showReset;
	}

	public Page page(UiText title) {
		Page page = new Page(title);
		this.pages.add(page);
		return page;
	}

	/** 纯文本页签标题，等价于 {@code page(UiText.of(title))}。 */
	public Page page(String title) {
		return this.page(UiText.of(title));
	}

	public static final class Page {
		public final UiText title;
		public final List<Row> rows = new ArrayList<>();
		/** 页面底部的动作按钮，排在左侧。 */
		public final List<Footer> footers = new ArrayList<>();
		/**
		 * 最下面那条**自定义区域**：位置、宽度、要放几个按钮与几行状态文字全由使用方
		 * 决定，库只负责照做（见 {@link Bottom}）。
		 */
		public final Bottom bottom = new Bottom();

		Page(UiText title) {
			this.title = UiText.orEmpty(title);
		}

		/** 底部动作按钮。文字固定。 */
		public Page footer(UiText label, Runnable onClick) {
			return this.footer(() -> label, () -> true, onClick);
		}

		/** 纯文本版底部按钮。 */
		public Page footer(String label, Runnable onClick) {
			return this.footer(UiText.of(label), onClick);
		}

		/**
		 * 底部动作按钮。文字与可用状态每次绘制重新取，用于「音色：小艺」这类动态内容、
		 * 以及「没装某个前置模组就置灰」这类运行时判定。
		 */
		public Page footer(Supplier<UiText> label, Supplier<Boolean> enabled, Runnable onClick) {
			this.footers.add(new Footer(label, enabled, onClick));
			return this;
		}

		/** 开关。{@code key} 是写回配置文件用的标识，可为 {@code null}。 */
		public Page toggle(String key, UiText label, UiText tooltip, boolean value,
				boolean defaultValue, Consumer<Boolean> save) {
			Row row = new Row(Kind.TOGGLE, label, tooltip);
			row.key = key;
			row.booleanValue = value;
			row.booleanDefault = defaultValue;
			row.booleanSave = save;
			this.rows.add(row);
			return this;
		}

		/** 纯文本版开关，等价于 {@code toggle(key, UiText.of(label), UiText.of(tooltip), ...)}。 */
		public Page toggle(String key, String label, String tooltip, boolean value,
				boolean defaultValue, Consumer<Boolean> save) {
			return this.toggle(key, UiText.of(label), UiText.of(tooltip), value, defaultValue, save);
		}

		/** 整数滑条。步长按值域自动算（见 {@link Row#autoStep()}）。 */
		public Page slider(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.slider(key, label, tooltip, value, min, max, defaultValue, 0, save);
		}

		/** 纯文本版整数滑条。 */
		public Page slider(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.slider(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, save);
		}

		/**
		 * 整数滑条，带步长。滑块只能停在 {@code min + n * step} 的位置上，
		 * 值域里能表示的不同数值就是 {@code (max - min) / step + 1} 个。
		 *
		 * <p>{@code step <= 0} 表示<b>自动</b>：按 {@code max - min} 的跨度挑一个能让
		 * 档位数保持在 20 上下的整齐步长，跨度越小步长越细。</p>
		 */
		public Page slider(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			Row row = new Row(Kind.SLIDER, label, tooltip);
			row.key = key;
			row.min = min;
			row.max = max;
			row.intStep = Math.max(0, step);
			// 这里只夹到范围、不吸附：boxOnly / sliderOnly 是链式后设的，
			// 「要不要吸附」得等行定型后由 ConfigScreen 调 normalize() 决定
			row.intValue = row.clamp(value);
			row.intDefault = row.clamp(defaultValue);
			row.intSave = save;
			this.rows.add(row);
			return this;
		}

		/** 纯文本版带步长滑条。 */
		public Page slider(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			return this.slider(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, step, save);
		}

		/**
		 * 只有输入框的整数行：不画滑条、也不画右侧的 T/≡ 切换键，控件列整个让给数字框。
		 *
		 * <p>等价于 {@code slider(...).last().boxOnly()}，适合范围大、用滑条根本拖不准的项
		 * （秒数、字数这类）。键入时实时校验、非法标红；内容在回车 / 关界面时写回配置。</p>
		 */
		public Page number(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.number(key, label, tooltip, value, min, max, defaultValue, 1, save);
		}

		/** 纯文本版只有输入框的整数行。 */
		public Page number(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.number(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, save);
		}

		/** 只有输入框的整数行，带步长：输入框接受任意合法整数，但滑条（若有）按档位停。 */
		public Page number(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			this.slider(key, label, tooltip, value, min, max, defaultValue, step, save);
			Row row = this.last();
			if (row != null) {
				row.boxOnly();
			}
			return this;
		}

		/** 纯文本版只有输入框的整数行，带步长。 */
		public Page number(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			return this.number(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, step, save);
		}

		/**
		 * 只有滑块的整数行：不画右侧 T/≡ 切换键，也不创建数字输入框。
		 *
		 * <p>等价于 {@code slider(...).last().sliderOnly()}。适合范围小、拖动就能
		 * 精确命中的项（比如 0~4 的档位），界面上不会多一颗没用的切换键。</p>
		 */
		public Page sliderOnly(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.sliderOnly(key, label, tooltip, value, min, max, defaultValue, 1, save);
		}

		/** 纯文本版只有滑块的整数行。 */
		public Page sliderOnly(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, Consumer<Integer> save) {
			return this.sliderOnly(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, save);
		}

		/** 只有滑块的整数行，带步长：滑钮只停在档位上，连输入框都不给。 */
		public Page sliderOnly(String key, UiText label, UiText tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			this.slider(key, label, tooltip, value, min, max, defaultValue, step, save);
			Row row = this.last();
			if (row != null) {
				row.sliderOnly();
			}
			return this;
		}

		/** 纯文本版只有滑块的整数行，带步长。 */
		public Page sliderOnly(String key, String label, String tooltip, int value, int min, int max,
				int defaultValue, int step, Consumer<Integer> save) {
			return this.sliderOnly(key, UiText.of(label), UiText.of(tooltip), value, min, max,
					defaultValue, step, save);
		}

		/**
		 * 循环按钮：左键按字典顺序向后翻，右键向前翻。
		 *
		 * <p>{@code options} 的 key 是写进配置的值（如 1234），value 是每一项的显示文字
		 * （见 {@link UiText}）；顺序按传入的
		 * {@link java.util.LinkedHashMap} 迭代顺序，不会按数值排序。</p>
		 */
		public Page cycle(String key, UiText label, UiText tooltip,
				java.util.Map<Integer, UiText> options, int value, int defaultValue,
				Consumer<Integer> save) {
			java.util.LinkedHashMap<String, UiText> labels = new java.util.LinkedHashMap<>();
			if (options != null) {
				for (java.util.Map.Entry<Integer, UiText> entry : options.entrySet()) {
					labels.put(String.valueOf(entry.getKey()), entry.getValue());
				}
			}
			return this.cycleTexts(key, label, tooltip, labels,
					String.valueOf(value), String.valueOf(defaultValue),
					save == null ? null : raw -> {
						try {
							save.accept(Integer.valueOf(raw));
						} catch (NumberFormatException ignored) {
							// 字典里只有数字 key 时才可能走到；不写回非法值
						}
					}, true);
		}

		/** 纯文本版循环按钮：{@code options} 的 value 当字面量（不翻译）。 */
		public Page cycleLiteral(String key, String label, String tooltip,
				java.util.Map<Integer, String> options, int value, int defaultValue,
				Consumer<Integer> save) {
			java.util.LinkedHashMap<String, UiText> labels = new java.util.LinkedHashMap<>();
			if (options != null) {
				for (java.util.Map.Entry<Integer, String> entry : options.entrySet()) {
					labels.put(String.valueOf(entry.getKey()), UiText.literal(entry.getValue()));
				}
			}
			return this.cycleTexts(key, UiText.of(label), UiText.of(tooltip), labels,
					String.valueOf(value), String.valueOf(defaultValue),
					save == null ? null : raw -> {
						try {
							save.accept(Integer.valueOf(raw));
						} catch (NumberFormatException ignored) {
							// 同上：只收数字 key
						}
					}, true);
		}

		/** 字符串版循环按钮：字典 key 本身就是写进配置的字符串。 */
		public Page cycleString(String key, UiText label, UiText tooltip,
				java.util.Map<String, UiText> options, String value, String defaultValue,
				Consumer<String> save) {
			return this.cycleTexts(key, label, tooltip, options, value, defaultValue, save, false);
		}

		/** 纯文本版字符串循环按钮：{@code options} 的 value 当字面量。 */
		public Page cycleStringLiteral(String key, String label, String tooltip,
				java.util.Map<String, String> options, String value, String defaultValue,
				Consumer<String> save) {
			java.util.LinkedHashMap<String, UiText> labels = new java.util.LinkedHashMap<>();
			if (options != null) {
				for (java.util.Map.Entry<String, String> entry : options.entrySet()) {
					labels.put(String.valueOf(entry.getKey()), UiText.literal(entry.getValue()));
				}
			}
			return this.cycleTexts(key, UiText.of(label), UiText.of(tooltip), labels,
					value, defaultValue, save, false);
		}

		private Page cycleTexts(String key, UiText label, UiText tooltip,
				java.util.Map<String, UiText> options, String value, String defaultValue,
				Consumer<String> save, boolean intMode) {
			Row row = new Row(Kind.CYCLE, label, tooltip);
			row.key = key;
			if (options != null) {
				for (java.util.Map.Entry<String, UiText> entry : options.entrySet()) {
					row.cycleLabels.put(String.valueOf(entry.getKey()), UiText.orEmpty(entry.getValue()));
				}
			}
			row.cycleValue = value == null ? "" : value;
			row.cycleDefault = defaultValue == null ? "" : defaultValue;
			row.cycleSave = save;
			row.cycleInt = intMode;
			this.rows.add(row);
			return this;
		}

		/** 纯说明文字，不占控件。 */
		public Page text(UiText value) {
			this.rows.add(new Row(Kind.TEXT, value, null));
			return this;
		}

		/** 纯文本版说明文字，等价于 {@code text(UiText.of(value))}。 */
		public Page text(String value) {
			return this.text(UiText.of(value));
		}

		/**
		 * 字符串输入框：直接键入内容。
		 *
		 * <p>不写正则就什么都收；写了正则（{@link Row#regex(String, String)} /
		 * {@link Row#regexFile(String)}）就实时校验，不合法的内容标红，鼠标悬停时
		 * 用红字 tooltip 说「不合法的字符串！仅支持{正则名}」。合法内容每敲一个字就写回，
		 * 非法内容不写回（关界面时丢弃）。</p>
		 *
		 * @param value 当前值，{@code null} 当空串
		 * @param defaultValue 重置用的默认值，{@code null} 当空串
		 * @param save 值变化时的写回口子，可为 {@code null}
		 */
		public Page string(String key, UiText label, UiText tooltip, String value,
				String defaultValue, Consumer<String> save) {
			Row row = new Row(Kind.STRING, label, tooltip);
			row.key = key;
			row.stringValue = value == null ? "" : value;
			row.stringDefault = defaultValue == null ? "" : defaultValue;
			row.stringSave = save;
			this.rows.add(row);
			return this;
		}

		/** 纯文本版字符串输入框。 */
		public Page string(String key, String label, String tooltip, String value,
				String defaultValue, Consumer<String> save) {
			return this.string(key, UiText.of(label), UiText.of(tooltip), value, defaultValue, save);
		}

		/**
		 * 刚添加的那一行，用来追加 {@link Row#regex(String)} 这类可选属性：
		 * {@code page.slider(...).last().regex("[0-9]{1,2}")}。
		 */
		public Row last() {
			return this.rows.isEmpty() ? null : this.rows.get(this.rows.size() - 1);
		}

		/**
		 * 一行「标签 + 按钮」。
		 *
		 * @param buttonLabel 按钮上的文字，每次绘制都会重新取（音色名这类动态内容）
		 */
		public Page action(String key, UiText label, UiText tooltip,
				Supplier<UiText> buttonLabel, Runnable onClick) {
			Row row = new Row(Kind.ACTION, label, tooltip);
			row.key = key;
			row.buttonLabel = buttonLabel;
			row.onClick = onClick;
			this.rows.add(row);
			return this;
		}

		/** 纯文本版「标签 + 按钮」（固定文字）。 */
		public Page action(String key, String label, String tooltip, String buttonLabel,
				Runnable onClick) {
			return this.action(key, UiText.of(label), UiText.of(tooltip),
					() -> UiText.of(buttonLabel), onClick);
		}
	}

	public enum Kind { TOGGLE, SLIDER, STRING, TEXT, ACTION, CYCLE }

	/** 底部动作按钮。 */
	public static final class Footer {
		public final Supplier<UiText> label;
		public final Supplier<Boolean> enabled;
		public final Runnable onClick;

		Footer(Supplier<UiText> label, Supplier<Boolean> enabled, Runnable onClick) {
			this.label = label;
			this.enabled = enabled;
			this.onClick = onClick;
		}

		/** 当前文字；{@code null} 当空处理。 */
		public UiText labelText() {
			return UiText.orEmpty(this.label == null ? null : this.label.get());
		}
	}

	/**
	 * 配置界面**最下面那一行**：与「全部重置」「完成」同一行，由使用方往里加按钮与状态文字。
	 *
	 * <p>这一行原本只放系统按钮，现在整行都是可自定义的：使用方加的按钮从列表左边界
	 * 往右排（或按 {@link Align#RIGHT} 从右往左排），系统按钮仍钉在右端，两边撞上时
	 * 自建按钮收窄，不会互相压住。**不会多占一行**，列表的可视行数不受影响。</p>
	 *
	 * <p>宽度按文字自动算（统一口径，不会一颗宽一颗窄），间距固定 {@link #GAP}；
	 * 按钮文字与禁用态**每帧重新取**，所以「执行中置灰」「剩余 N 个」这类状态直接写
	 * {@code Supplier} 即可，不必自己刷新控件。</p>
	 */
	public static final class Bottom {

		/** 一项：按钮或只读文字。 */
		public enum Kind { BUTTON, TEXT }

		/**
		 * 一行里各项的堆叠方向。
		 *
		 * <p>{@link #LEFT} 从列表左边界往右排（默认）；{@link #RIGHT} 从该行右端往左排，
		 * 所以先加的按钮在最右边。两种可以混着用 —— 比如左边放操作按钮、右边放「文档」，
		 * 库会让它们各占一头，撞上时收窄后加的这颗。</p>
		 */
		public enum Align { LEFT, RIGHT }

		/** 同一行里两颗按钮之间的间距。 */
		public static final int GAP = 6;
		/** 按钮左右内边距之和：宽度 = 文字宽 + 它。 */
		public static final int BUTTON_PADDING = 16;
		/** 按钮最小宽度。 */
		public static final int MIN_BUTTON_WIDTH = 40;

		public final List<Item> items = new ArrayList<>();

		/**
		 * 接下来添加的项默认靠哪边排。改它只影响**之后**的 {@code button/link}，
		 * 已经加进去的项不变；想单独改某一颗就用 {@code last().align(...)}。
		 */
		public Align align = Align.LEFT;

		/**
		 * 改默认对齐：之后的按钮从左往右排（{@link Align#LEFT}）还是从右往左排
		 * （{@link Align#RIGHT}）。链式写法通常紧跟在 {@code bottom} 后面。
		 */
		public Bottom align(Align value) {
			this.align = value == null ? Align.LEFT : value;
			return this;
		}

		/**
		 * 放一颗原版按钮。
		 *
		 * @param label 文字（见 {@link UiText}），每帧重新取；宽度按它算
		 * @param enabled 每帧重新取；{@code null} 表示恒可用
		 * @param onClick 点击回调
		 */
		public Bottom button(Supplier<UiText> label, Supplier<Boolean> enabled,
				Runnable onClick) {
			this.items.add(new Item(Kind.BUTTON, this.align, label, enabled, onClick, 0));
			return this;
		}

		/** 纯文本版按钮。 */
		public Bottom button(String label, Supplier<Boolean> enabled, Runnable onClick) {
			return this.button(() -> UiText.of(label), enabled, onClick);
		}

		/** 指定对齐的按钮，不受 {@link #align} 影响。 */
		public Bottom button(Align where, Supplier<UiText> label,
				Supplier<Boolean> enabled, Runnable onClick) {
			this.items.add(new Item(Kind.BUTTON, where, label, enabled, onClick, 0));
			return this;
		}

		/** 指定对齐的纯文本按钮（固定文字）。 */
		public Bottom button(Align where, String label,
				Supplier<Boolean> enabled, Runnable onClick) {
			return this.button(where, () -> UiText.of(label), enabled, onClick);
		}

		/** 恒可用的按钮。 */
		public Bottom button(Supplier<UiText> label, Runnable onClick) {
			return this.button(this.align, label, null, onClick);
		}

		/** 恒可用的纯文本按钮（固定文字）。 */
		public Bottom button(String label, Runnable onClick) {
			return this.button(this.align, () -> UiText.of(label), null, onClick);
		}

		/** 恒可用、且指定对齐的按钮。 */
		public Bottom button(Align where, Supplier<UiText> label, Runnable onClick) {
			return this.button(where, label, null, onClick);
		}

		/** 恒可用、且指定对齐的纯文本按钮（固定文字）。 */
		public Bottom button(Align where, String label, Runnable onClick) {
			return this.button(where, () -> UiText.of(label), null, onClick);
		}

		/**
		 * 一颗「打开网页」的按钮：点它用系统浏览器打开 {@code url}（{@link Ui#openLink}）。
		 * 需要动态可用性时改用 {@link #button(Supplier, Supplier, Runnable)} + {@link Ui#openLink}。
		 */
		public Bottom link(Supplier<UiText> label, String url) {
			return this.button(this.align, label, null, () -> Ui.openLink(url));
		}

		/** 纯文本网页按钮（固定文字）。 */
		public Bottom link(String label, String url) {
			return this.link(() -> UiText.of(label), url);
		}

		/** 指定对齐的网页按钮。 */
		public Bottom link(Align where, Supplier<UiText> label, String url) {
			return this.button(where, label, null, () -> Ui.openLink(url));
		}

		/** 指定对齐的纯文本网页按钮（固定文字）。 */
		public Bottom link(Align where, String label, String url) {
			return this.link(where, () -> UiText.of(label), url);
		}

		/**
		 * 刚才加的那一项，用来补一个「为什么灰着」的提示：
		 * {@code bottom.button(...).last().disabledTip("需要先登录")}。
		 *
		 * <p>不补就用内置的「该选项暂不可用」。</p>
		 */
		public Item last() {
			return this.items.isEmpty() ? null : this.items.get(this.items.size() - 1);
		}

		/**
		 * 只读文字，用画布画（在原版控件之上），适合「有进行中的批量任务」这类状态提示。
		 * 默认接在左对齐按钮之后；{@link Align#RIGHT} 时贴该行右端。超宽时自动截断。
		 *
		 * @param argb 文字颜色，如 {@code 0xFFFF5555} 是红字；{@code 0} 用原版默认色
		 */
		public Bottom text(Supplier<UiText> text, int argb) {
			this.items.add(new Item(Kind.TEXT, this.align, text, null, null, argb));
			return this;
		}

		/** 纯文本版只读文字（固定文字）。 */
		public Bottom text(String text, int argb) {
			return this.text(() -> UiText.of(text), argb);
		}

		/** 指定对齐的只读文字。 */
		public Bottom text(Align where, Supplier<UiText> text, int argb) {
			this.items.add(new Item(Kind.TEXT, where, text, null, null, argb));
			return this;
		}

		/** 指定对齐的纯文本只读文字（固定文字）。 */
		public Bottom text(Align where, String text, int argb) {
			return this.text(where, () -> UiText.of(text), argb);
		}
	}

	/** 底部那一行里的一项。横坐标与宽度由界面在排版时算出，不在这里存。 */
	public static final class Item {
		/** 内置的禁用提示键：没配 {@link #disabledTip} 时用它。 */
		public static final String DEFAULT_DISABLED_TIP = "smile_libbox.gui.unavailable";

		public final Bottom.Kind kind;
		/** 靠哪边排。加进来时的对齐方式，之后可以 {@link #align(Bottom.Align)} 改。 */
		public Bottom.Align align;
		public final Supplier<UiText> label;
		public final Supplier<Boolean> enabled;
		public final Runnable onClick;
		public final int argb;
		/**
		 * 按钮灰着时鼠标悬停显示的话；{@code null} / 空用
		 * {@link #DEFAULT_DISABLED_TIP}「该选项暂不可用」。
		 */
		public UiText disabledTip;

		Item(Bottom.Kind kind, Bottom.Align align, Supplier<UiText> label,
				Supplier<Boolean> enabled, Runnable onClick, int argb) {
			this.kind = kind;
			this.align = align == null ? Bottom.Align.LEFT : align;
			this.label = label;
			this.enabled = enabled;
			this.onClick = onClick;
			this.argb = argb;
		}

		/** 单独改这一项的对齐，链式：{@code last().align(Bottom.Align.RIGHT)}。 */
		public Item align(Bottom.Align value) {
			this.align = value == null ? Bottom.Align.LEFT : value;
			return this;
		}

		/** 指定「为什么点不了」，链式。 */
		public Item disabledTip(UiText tip) {
			this.disabledTip = tip;
			return this;
		}

		/** 纯文本版「为什么点不了」。 */
		public Item disabledTip(String tip) {
			return this.disabledTip(UiText.of(tip));
		}

		/** 当前文字；{@code null} 当空处理。 */
		public UiText labelText() {
			return UiText.orEmpty(this.label == null ? null : this.label.get());
		}

		/** 当前文字的原样字符串（量宽度、日志用；翻译键与 JSON 拿不到真实显示内容）。 */
		public String label() {
			return this.labelText().plain();
		}

		/** 当前是否可用；没写 {@code enabled} 就是恒可用。 */
		public boolean enabled() {
			return this.enabled == null || Boolean.TRUE.equals(this.enabled.get());
		}

		/** 禁用时显示的话；没配就是内置的「该选项暂不可用」。 */
		public UiText disabledTipText() {
			return this.disabledTip == null || this.disabledTip.isEmpty()
					? UiText.translate(DEFAULT_DISABLED_TIP) : this.disabledTip;
		}
	}
	public static final class Row {

		/** 整数输入的默认正则：允许负号，但必须至少有一位数字。 */
		public static final String DEFAULT_NUMBER_REGEX = "-?[0-9]+";

		public final Kind kind;
		public final UiText label;
		public final UiText tooltip;
		/** 配置文件里的标识；TEXT 行为 {@code null}。 */
		public String key;
		public boolean booleanValue;
		public boolean booleanDefault;
		public Consumer<Boolean> booleanSave;
		public int intValue;
		public int min;
		public int max;
		/**
		 * 滑块步长；{@code 0} 表示按值域自动算（{@link #autoStep()}）。
		 *
		 * <p>自动档是缺省：模组只给 {@code min / max}，库按跨度挑一个整齐的步长，
		 * 保证滑条的档位数既有手感（不会一格跨越半个值域）又不会多到拖不准。</p>
		 */
		public int intStep = 0;
		public int intDefault;
		public Consumer<Integer> intSave;
		/** 字符串行的当前值与默认值（{@link Kind#STRING}）。 */
		public String stringValue = "";
		public String stringDefault = "";
		public Consumer<String> stringSave;
		/**
		 * 输入框的合法性正则（整串匹配）。
		 *
		 * <p>SLIDER 缺省是 {@link #DEFAULT_NUMBER_REGEX}（整数）；STRING 缺省是
		 * {@code null}，表示什么都收。JSON 定义里对应 {@code "regex"} 字段。</p>
		 */
		public String regex;
		/**
		 * 正则的人话名字，出错提示写成「不合法的字符串！仅支持{名字}」。
		 * {@code null} 表示用内置名字（数字行「整数」、字符串行「文本」）。
		 * JSON 里对应 {@code "regexName"}。
		 */
		public UiText regexLabel;
		public Supplier<UiText> buttonLabel;
		public Runnable onClick;
		/**
		 * 前置选项：必须是一行 {@link Kind#TOGGLE}。它为关时本行整体禁用（控件变灰、
		 * 不响应点击），鼠标悬停时用红字提示先开启它。
		 *
		 * <p>一个前置可以带任意多个从属行（每个行各自指回它）；{@code null} 表示本行
		 * 既是前置项、也不受约束。JSON 定义里对应 {@code "requires": "<前置项的 key>"}。</p>
		 */
		public Row requires;

		/**
		 * 数值行是否「只要输入框」：不画滑条、不画 T/≡ 切换键，控件列整条给数字框。
		 *
		 * <p>键入手感与滑条行的数字框一致：实时校验、非法标红；区别是内容只在
		 * <b>回车 / 关界面 / 点「完成」</b>时写回配置，键入过程中不动配置。
		 * 关界面时非法内容直接丢弃，配置保持原值（显示也恢复成原值）。</p>
		 *
		 * <p>只对 {@link Kind#SLIDER} 生效；对其它行调用什么也不做。</p>
		 */
		public boolean boxOnly;
		/**
		 * 数值行是否「只要滑块」：不画 T/≡ 切换键，也不创建数字输入框。
		 * 只对 {@link Kind#SLIDER} 生效，和 {@link #boxOnly} 互斥（后者优先）。
		 */
		public boolean sliderOnly;

		/** 循环按钮的字典：key 是写进配置的值（字符串形式），value 是按钮文字（见 {@link UiText}）。顺序即翻页顺序。 */
		public final java.util.LinkedHashMap<String, UiText> cycleLabels = new java.util.LinkedHashMap<>();
		/** 循环按钮当前值与默认值（都是字典 key 的字符串形式）。 */
		public String cycleValue = "";
		public String cycleDefault = "";
		public Consumer<String> cycleSave;
		/** 值是否按整数写回配置（JSON 定义的 cycle 默认按整数）。 */
		public boolean cycleInt;

		/**
		 * 条件 tooltip：当这一行的值等于某个 key 时，显示对应的文字。
		 *
		 * <p>key 统一用 {@code String.valueOf(当前值)}，所以布尔、整数、字符串与循环按钮
		 * 都能用同一套声明；value 是 {@link UiText}，所以条件提示同样能带点击事件
		 * （{@code {"text":"去看看","clickEvent":{...}}}）。</p>
		 */
		public final java.util.LinkedHashMap<String, UiText> tooltipWhen = new java.util.LinkedHashMap<>();

		Row(Kind kind, UiText label, UiText tooltip) {
			this.kind = kind;
			this.label = UiText.orEmpty(label);
			this.tooltip = tooltip == null || tooltip.isEmpty() ? null : tooltip;
			// 数字行默认「只收整数」；字符串行默认「什么都收」，不写正则就不校验
			this.regex = kind == Kind.SLIDER ? DEFAULT_NUMBER_REGEX : null;
		}

		/** 链式指定前置项（必须为开关行；传非开关行会被忽略）。 */
		public Row requires(Row parent) {
			if (parent != null && parent.kind == Kind.TOGGLE && parent != this) {
				this.requires = parent;
			}
			return this;
		}

		/**
		 * 任意前置条件（每帧重取）：返回 {@code false} 时本行整体禁用 —— 控件变灰、
		 * 不响应点击，鼠标悬停时显示 {@link #disabledTip}（缺省「该选项暂不可用」）。
		 *
		 * <p>与 {@link #requires} 互相独立、可同时用。它不需要一行开关当前置，
		 * 适合「仅调试启动可用」「批量任务运行中禁用」这类环境条件：</p>
		 *
		 * <pre>{@code page.toggle("raw", "灰度深度", tip, on, def, save)
		 *     .last().enabledWhen(() -> DebugMode.active())
		 *     .disabledTip("仅调试启动时可用");}</pre>
		 *
		 * <p>JSON 定义的行没有这个钩子（JSON 没法写代码）；只有代码注册的行能用。</p>
		 */
		public Supplier<Boolean> enabledWhen;

		/** 链式指定任意前置条件（每帧重取；传 {@code null} 恢复为无条件可用）。 */
		public Row enabledWhen(Supplier<Boolean> condition) {
			this.enabledWhen = condition;
			return this;
		}

		/**
		 * 行被禁用（前置不满足或 {@link #enabledWhen} 为假）时，鼠标悬停显示的说明；
		 * {@code null} / 空用内置的「该选项暂不可用」（{@link Item#DEFAULT_DISABLED_TIP}）。
		 */
		public UiText disabledTip;

		/** 链式配置禁用提示（结构化文本）。 */
		public Row disabledTip(UiText tip) {
			this.disabledTip = tip;
			return this;
		}

		/** 链式配置禁用提示（纯文本）。 */
		public Row disabledTip(String tip) {
			return this.disabledTip(UiText.of(tip));
		}

		/** 当前生效的禁用提示：没配 {@link #disabledTip} 时用内置的「该选项暂不可用」。 */
		public UiText disabledTipText() {
			return this.disabledTip == null || this.disabledTip.isEmpty()
					? UiText.translate(Item.DEFAULT_DISABLED_TIP) : this.disabledTip;
		}

		/** 前置是否已满足。没有前置的行恒为可用。 */
		public boolean available() {
			return (this.requires == null || this.requires.booleanValue)
					&& (this.enabledWhen == null || Boolean.TRUE.equals(this.enabledWhen.get()));
		}

		/**
		 * 让这一行只留输入框（链式，只对 {@link Kind#SLIDER} 有意义）。
		 *
		 * <pre>{@code page.slider("ttl", "草稿保留", tip, 600, 60, 3600, 600, save)
		 *     .last().boxOnly();}</pre>
		 *
		 * <p>滑条和切换键都不再创建，控件列宽度全给数字框；回车 / 关界面时写回配置。</p>
		 */
		public Row boxOnly() {
			if (this.kind == Kind.SLIDER) {
				this.boxOnly = true;
			}
			return this;
		}

		/** 是否是「只要输入框」的数值行（非数值行永远为 {@code false}）。 */
		public boolean onlyBox() {
			return this.kind == Kind.SLIDER && this.boxOnly;
		}

		/**
		 * 让这一行只留滑块（链式，只对 {@link Kind#SLIDER} 有意义）。
		 * 不创建 T/≡ 切换键与数字输入框；与 {@link #boxOnly()} 同时出现时以输入框优先。
		 */
		public Row sliderOnly() {
			if (this.kind == Kind.SLIDER) {
				this.sliderOnly = true;
			}
			return this;
		}

		/** 是否是「只要滑块」的数值行。 */
		public boolean onlySlider() {
			return this.kind == Kind.SLIDER && this.sliderOnly && !this.boxOnly;
		}

		/**
		 * 显式设置滑块步长（只对 {@link Kind#SLIDER} 生效）。滑块只能停在
		 * {@code min + n * step} 的位置上。
		 *
		 * <p>不调用就是<b>自动</b>：库按 {@code max - min} 挑一个整齐步长，
		 * 见 {@link #autoStep()}。传 {@code step <= 0} 表示退回自动。</p>
		 *
		 * <p>只改档位、不动当前值 —— 打开界面不能顺手把配置里已有的数字改掉，
		 * 当前值要等玩家真的拖动或按方向键时才落到档位上。</p>
		 */
		public Row step(int step) {
			if (this.kind == Kind.SLIDER) {
				this.intStep = Math.max(0, step);
				this.intDefault = this.snapToStep(this.intDefault);
			}
			return this;
		}

		/**
		 * 把值收进 {@code [min, max]}，不做档位吸附。
		 */
		public int clamp(int value) {
			return Math.max(this.min, Math.min(this.max, value));
		}

		/**
		 * 行定型后的收尾：只把默认值吸附到合法档位（重置键必须落到能停的档位上）。
		 *
		 * <p><b>当前值不吸附</b>：配置里可能存着 123 而自动步长是 2，打开界面就把 123
		 * 改成 124 属于静默改配置。滑条会先把滑钮画在最近的档位上，等玩家真的拖动或按
		 * 方向键时才落到档位。</p>
		 *
		 * <p>必须在 {@link #boxOnly()} / {@link #sliderOnly()} 这些链式修饰<b>之后</b>调，
		 * 因为 {@code stepInt()} 要看它们决定步长。界面在每次重建行时调一次。</p>
		 */
		public Row normalize() {
			if (this.kind == Kind.SLIDER) {
				this.intValue = this.clamp(this.intValue);
				this.intDefault = this.snapToStep(this.intDefault);
			}
			return this;
		}

		/**
		 * 实际生效的步长：显式指定就照用，没指定（{@code 0}）就按值域自动算。
		 */
		public int stepInt() {
			// 纯输入框的行没有滑条，步长恒 1：手填的任意整数都是合法值
			if (this.kind == Kind.SLIDER && this.onlyBox()) {
				return 1;
			}
			return this.intStep > 0 ? this.intStep : this.autoStep();
		}

		/**
		 * 按 {@code max - min} 的跨度挑一个「整齐」的步长，让档位数落在 20 上下。
		 *
		 * <p>候选只有 1 / 2 / 5 × 10ⁿ 这种整齐数（和原版音量滑条的手感一致），
		 * 从中选档位数最接近 20 的那个：跨度 5 → 每格 1（6 档）、跨度 50 → 每格 2（26 档）、
		 * 跨度 150 → 每格 10（16 档）、跨度 3600 → 每格 200（19 档）。</p>
		 *
		 * <p>这样模组只写 {@code min / max} 就得到一个既能拖、又能一眼看出「一格是多少」
		 * 的滑条，不必自己算步长；方向键按档位走，不会按几千次才到顶。</p>
		 */
		public int autoStep() {
			int span = this.max - this.min;
			if (span <= 0) {
				return 1;
			}
			int target = 20;
			int best = 1;
			int bestDiff = Integer.MAX_VALUE;
			// 1 / 2 / 5 × 10ⁿ：逐量级比较，超过跨度就停
			for (long magnitude = 1; magnitude <= span; magnitude *= 10L) {
				for (int multiplier : new int[] { 1, 2, 5 }) {
					long candidate = magnitude * multiplier;
					if (candidate > span) {
						continue;
					}
					int count = (int) (span / candidate) + 1;
					int diff = Math.abs(count - target);
					// 同样接近时保留更小的步长：档位更细，方向键的作用更明显
					if (diff < bestDiff) {
						bestDiff = diff;
						best = (int) candidate;
					}
				}
			}
			return Math.max(1, best);
		}

		/**
		 * 档位表：{@code min, min+step, min+2*step, ……, max}。
		 *
		 * <p>关键点是<b>最后一个档位永远是 {@code max}</b>：自动步长未必整除跨度
		 * （{@code 1~50} 自动取 2），如果只认整除出来的档位，滑到最右会停在 49，
		 * 永远够不到 50 —— 玩家看不出原因，只会觉得滑条坏了。原版音量滑条也是
		 * 「满格就是最大值」，这里照同一套语义。</p>
		 */
		public int[] steps() {
			int step = this.stepInt();
			int span = this.max - this.min;
			if (span <= 0) {
				return new int[] { this.min };
			}
			int full = span / step;                    // 完整的格数
			boolean tail = full * step < span;         // 末尾有没有一段不足一格的残档
			int count = full + 1 + (tail ? 1 : 0);
			int[] values = new int[count];
			for (int i = 0; i < full + 1; i++) {
				values[i] = this.min + i * step;
			}
			if (tail) {
				values[count - 1] = this.max;
			}
			return values;
		}

		/** 这一行总共能停多少个档位（含两端）；值域无效时返回 1。 */
		public int stepCount() {
			return this.steps().length;
		}

		/**
		 * 把任意整数值对齐到最近的合法档位，并钳在 {@code [min, max]} 内。
		 *
		 * <p>「最近」按 {@link #steps()} 表逐个比较 —— 末尾那段残档（如 1~50 的 50）
		 * 也是合法落点，{@code 49} 会吸到 50 而不是退回 48。</p>
		 */
		public int snapToStep(int value) {
			int clamped = this.clamp(value);
			int step = this.stepInt();
			if (step <= 1) {
				// 逐整数就没有残档问题，直接返回（也省掉建表的开销）
				return clamped;
			}
			int best = clamped;
			int bestDiff = Integer.MAX_VALUE;
			for (int candidate : this.steps()) {
				int diff = Math.abs(candidate - clamped);
				if (diff < bestDiff) {
					bestDiff = diff;
					best = candidate;
				}
			}
			return best;
		}

		/** 当前值在档位表里的下标。 */
		public int stepIndex() {
			int[] values = this.steps();
			int snapped = this.snapToStep(this.intValue);
			int best = 0;
			int bestDiff = Integer.MAX_VALUE;
			for (int i = 0; i < values.length; i++) {
				int diff = Math.abs(values[i] - snapped);
				if (diff < bestDiff) {
					bestDiff = diff;
					best = i;
				}
			}
			return best;
		}

		/**
		 * 按档位往前走 / 往后退，返回落在档位表里的新值。
		 *
		 * <p>方向键改值就走它：以「档位下标」为单位移动，所以哪怕当前值不在档位上
		 * （配置里手填过），一次按键也一定落在相邻档位，不会原地不动。</p>
		 */
		public int stepBy(int delta) {
			int[] values = this.steps();
			int from = this.stepIndex();
			if (values.length <= 1 || delta == 0) {
				return values[from];
			}
			int next = Math.max(0, Math.min(values.length - 1, from + delta));
			return values[next];
		}

		/** 循环按钮：当前按钮文字，字典为空时给省略号。 */
		public UiText cycleLabel() {
			UiText label = this.cycleLabels.get(this.cycleValue);
			return label == null || label.isEmpty() ? UiText.literal("…") : label;
		}

		/** 循环按钮：按字典顺序向后 / 向前翻，返回是否真的换了值。 */
		public boolean cycleStep(int step) {
			if (this.kind != Kind.CYCLE || this.cycleLabels.isEmpty()) {
				return false;
			}
			java.util.List<String> keys = new java.util.ArrayList<>(this.cycleLabels.keySet());
			int index = keys.indexOf(this.cycleValue);
			int next = index < 0
					? (step >= 0 ? 0 : keys.size() - 1)
					: (index + step + keys.size()) % keys.size();
			String value = keys.get(next);
			if (value.equals(this.cycleValue)) {
				return false;
			}
			this.cycleValue = value;
			if (this.cycleSave != null) {
				this.cycleSave.accept(value);
			}
			return true;
		}

		/**
		 * 声明「当本行等于某个值时显示这段 tooltip」。
		 *
		 * @param value 匹配值，按 {@code String.valueOf} 比较（1234 / true / "auto"）
		 * @param tip 提示文字；可以是 JSON 文本组件，于是条件提示也能带点击事件
		 */
		public Row tooltipWhen(Object value, UiText tip) {
			if (value != null && tip != null && !tip.isEmpty()) {
				this.tooltipWhen.put(String.valueOf(value), tip);
			}
			return this;
		}

		/** 纯文本版条件 tooltip，等价于 {@code tooltipWhen(value, UiText.of(tip))}。 */
		public Row tooltipWhen(Object value, String tip) {
			return this.tooltipWhen(value, UiText.of(tip));
		}

		/** 当前值命中了哪条条件 tooltip；没命中返回 {@code null}。 */
		public UiText tooltipForCurrent() {
			UiText tip;
			switch (this.kind) {
				case TOGGLE -> tip = this.tooltipWhen.get(String.valueOf(this.booleanValue));
				case SLIDER -> tip = this.tooltipWhen.get(String.valueOf(this.intValue));
				case STRING -> tip = this.tooltipWhen.get(this.stringValue);
				case CYCLE -> tip = this.tooltipWhen.get(this.cycleValue);
				default -> tip = null;
			}
			return tip;
		}

		/** 改这一行的数字输入正则（链式，只在 SLIDER 行有意义）。 */
		public Row regex(String value) {
			this.regex = value;
			return this;
		}

		/**
		 * 改正则的同时给它一个人话名字，出错提示会写成
		 * 「不合法的字符串！仅支持{名字}」——名字是模组自己的说法，比如「本地文件夹」。
		 *
		 * <pre>{@code page.slider(...).last().regex("[A-Za-z]:\\\\.*", UiText.translate("my_mod.folder"));}</pre>
		 */
		public Row regex(String value, UiText label) {
			this.regex = value;
			this.regexLabel = label;
			return this;
		}

		/** 纯文本版正则名字，等价于 {@code regex(value, UiText.of(label))}。 */
		public Row regex(String value, String label) {
			return this.regex(value, UiText.of(label));
		}

		/**
		 * 只接受 {@code .ext} 结尾的文件名（大小写不敏感），提示文案自动变成
		 * 「不合法的字符串！仅支持.txt格式文件」。
		 *
		 * @param extension 扩展名，带不带点都行（{@code "txt"} / {@code ".txt"}）
		 */
		public Row regexFile(String extension) {
			String ext = extension == null ? "" : extension.trim();
			while (ext.startsWith(".")) {
				ext = ext.substring(1);
			}
			this.regex = "(?i).+\\." + Pattern.quote(ext) + "$";
			this.regexLabel = UiText.translate("smile_libbox.gui.regex.file", ext);
			return this;
		}

		/** 出错提示里用的正则名字：自定义了就用自定义的，否则是内置的「整数」/「文本」。 */
		public UiText regexName() {
			if (this.regexLabel != null && !this.regexLabel.isEmpty()) {
				return this.regexLabel;
			}
			return UiText.translate(this.kind == Kind.STRING
					? "smile_libbox.gui.regex.text" : "smile_libbox.gui.regex.integer");
		}

		/**
		 * 实时校验字符串输入框的内容。
		 *
		 * <p>没写正则就什么都算合法；写了就整串匹配，匹配不上返回 {@code "pattern"}，
		 * 界面据此标红并在悬停时提示「不合法的字符串！仅支持{@link #regexName()}」。
		 * 空串也照正则判（要求非空就写 {@code ".+"}），不额外拦截。正则写错了当作
		 * 「没有约束」，不让界面崩。</p>
		 */
		public String stringError(String raw) {
			String expression = this.regex;
			if (expression == null || expression.isEmpty()) {
				return null;
			}
			try {
				return Pattern.matches(expression, raw == null ? "" : raw) ? null : "pattern";
			} catch (PatternSyntaxException badRegex) {
				return null;
			}
		}

		/**
		 * 实时校验数字输入框的内容。
		 *
		 * <p>返回码只有两类，对应界面上的两条提示模板：</p>
		 * <ul>
		 *   <li>{@code "empty"} / {@code "pattern"} —— 内容不是这条正则能接受的东西，
		 *       提示「不合法的字符串！仅支持{@link #regexName()}」；</li>
		 *   <li>{@code "range_error"} —— 是个数字但超出 {@code min~max}（含溢出 int），
		 *       提示「不合法的数字！仅支持{min}~{max}之间的数据」。</li>
		 * </ul>
		 *
		 * <p>合法时返回 {@code null}。正则由使用方（代码或 JSON）提供，写错了不能让
		 * 界面崩：编译失败时退回「只校验整数」。</p>
		 */
		public String numberError(String raw) {
			String text = raw == null ? "" : raw.trim();
			if (text.isEmpty()) {
				return "empty";
			}
			String expression = this.regex == null || this.regex.isEmpty()
					? DEFAULT_NUMBER_REGEX : this.regex;
			try {
				if (!Pattern.matches(expression, text)) {
					return "pattern";
				}
			} catch (PatternSyntaxException badRegex) {
				// 使用方写了非法正则：跳过这一层，交给下面的整数解析兜底
			}
			int parsed;
			try {
				parsed = Integer.parseInt(text);
			} catch (NumberFormatException notAnInteger) {
				// 纯数字（如 99999999999999）只是溢出 int，按「超出范围」报；
				// 其余（非法正则兜底时遇到的字母）才算字符串不合法
				return isIntegerLiteral(text) ? "range_error" : "pattern";
			}
			return parsed < this.min || parsed > this.max ? "range_error" : null;
		}

		/** 整串是不是一个整数写法（允许负号）。 */
		private static boolean isIntegerLiteral(String text) {
			int start = text.startsWith("-") ? 1 : 0;
			if (start >= text.length()) {
				return false;
			}
			for (int i = start; i < text.length(); i++) {
				if (!Character.isDigit(text.charAt(i))) {
					return false;
				}
			}
			return true;
		}

		/** 这一行能否被 RESET 复位（只有带值的手动配置项可以）。 */
		public boolean resettable() {
			return this.kind == Kind.TOGGLE || this.kind == Kind.SLIDER
					|| this.kind == Kind.STRING || this.kind == Kind.CYCLE;
		}

		public boolean isDefaultValue() {
			return switch (this.kind) {
				case TOGGLE -> this.booleanValue == this.booleanDefault;
				case SLIDER -> this.intValue == this.intDefault;
				case STRING -> this.stringValue.equals(this.stringDefault);
				case CYCLE -> this.cycleValue.equals(this.cycleDefault);
				default -> true;
			};
		}

		/** 复位到默认值，返回是否真的改了。 */
		public boolean resetToDefault() {
			if (this.kind == Kind.TOGGLE) {
				if (this.booleanValue == this.booleanDefault) {
					return false;
				}
				this.booleanValue = this.booleanDefault;
				if (this.booleanSave != null) {
					this.booleanSave.accept(this.booleanValue);
				}
				return true;
			}
			if (this.kind == Kind.SLIDER) {
				if (this.intValue == this.intDefault) {
					return false;
				}
				this.intValue = this.intDefault;
				if (this.intSave != null) {
					this.intSave.accept(this.intValue);
				}
				return true;
			}
			if (this.kind == Kind.STRING) {
				if (this.stringValue.equals(this.stringDefault)) {
					return false;
				}
				this.stringValue = this.stringDefault;
				if (this.stringSave != null) {
					this.stringSave.accept(this.stringValue);
				}
				return true;
			}
			if (this.kind == Kind.CYCLE) {
				if (this.cycleValue.equals(this.cycleDefault)) {
					return false;
				}
				this.cycleValue = this.cycleDefault;
				if (this.cycleSave != null) {
					this.cycleSave.accept(this.cycleValue);
				}
				return true;
			}
			return false;
		}
	}
}
