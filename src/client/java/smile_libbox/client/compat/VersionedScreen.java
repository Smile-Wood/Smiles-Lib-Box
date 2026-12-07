package smile_libbox.client.compat;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
//? if >=26.2 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
//? if <26.2 {
import net.minecraft.util.FormattedCharSequence;
//?}
import smile_libbox.api.ui.Ui;
import smile_libbox.api.ui.UiCanvas;
import smile_libbox.api.ui.UiHost;
import smile_libbox.api.ui.UiScreen;
import smile_libbox.api.ui.UiTooltip;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * 使用方界面在真实 {@link Screen} 上的宿主。
 *
 * <p>1.20.2 / 1.21.9 的签名变化全部由库按版本编译吃下；使用方只实现
 * {@link UiScreen}（纯 Java 接口），常量池零 MC 引用。</p>
 *
 * <p>配置界面要的「原版材质」全部来自这里：按钮是 {@code Button}，滑块是
 * {@link AbstractSliderButton} 的子类，都由 {@code Screen} 统一绘制，
 * 使用方只管给出位置和回调。</p>
 */
public final class VersionedScreen extends Screen implements UiHost {

	private final UiScreen spec;
	private final Map<Integer, AbstractWidget> widgets = new HashMap<>();
	private final Map<Integer, Slider> sliders = new HashMap<>();
	private int nextButtonId = 1;

	/** 本帧要显示的原版 tooltip；由 {@link #tooltip} 记下，render 末尾统一画。 */
	private List<UiTooltip> pendingTipLines;
	private int pendingTipX;
	private int pendingTipY;

	public VersionedScreen(UiScreen spec) {
		super(Component.literal(spec.title()));
		this.spec = spec;
	}

	public UiScreen spec() {
		return this.spec;
	}

	// ------------------------------------------------------------------ UiHost

	@Override
	public int width() {
		return this.width;
	}

	@Override
	public int height() {
		return this.height;
	}

	@Override
	public double guiScale() {
		// 1.20.1 返回 double、部分版本返回 int：显式转换两边都能编译
		return (double) Minecraft.getInstance().getWindow().getGuiScale();
	}

	@Override
	public int textWidth(String value) {
		return this.font.width(value == null ? "" : value);
	}

	@Override
	public int button(int x, int y, int w, int h, String label, Runnable onPress) {
		Button widget = Button.builder(Component.literal(label == null ? "" : label),
				b -> onPress.run()).bounds(x, y, w, h).build();
		this.addRenderableWidget(widget);
		int id = this.nextButtonId++;
		this.widgets.put(id, widget);
		return id;
	}

	@Override
	public void buttonText(int id, String label) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget != null) {
			widget.setMessage(Component.literal(label == null ? "" : label));
		}
	}

	@Override
	public void buttonEnabled(int id, boolean enabled) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget != null) {
			widget.active = enabled;
		}
	}

	/** 按钮 / 滑块用原版的 active 字段置灰；输入框还要关掉编辑，否则仍能键入。 */
	@Override
	public void widgetEnabled(int id, boolean enabled) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget == null) {
			return;
		}
		widget.active = enabled;
		if (widget instanceof EditBox box) {
			box.setEditable(enabled);
		}
	}

	@Override
	public int slider(int x, int y, int w, int h, String label, int value, int min, int max,
			int step, IntConsumer onChange) {
		Slider widget = new Slider(x, y, w, h, label, value, min, max, step, onChange);
		this.addRenderableWidget(widget);
		int id = this.nextButtonId++;
		this.widgets.put(id, widget);
		this.sliders.put(id, widget);
		return id;
	}

	@Override
	public void sliderValue(int id, int value) {
		Slider widget = this.sliders.get(id);
		if (widget != null) {
			widget.setIntValue(value);
		}
	}

	@Override
	public void moveWidget(int id, int x, int y) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget != null) {
			widget.setX(x);
			widget.setY(y);
		}
	}

	@Override
	public void widgetVisible(int id, boolean visible) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget != null) {
			widget.visible = visible;
		}
	}

	@Override
	public int textBox(int x, int y, int w, int h, String hint, String initial,
			java.util.function.Consumer<String> onChange) {
		EditBox box = new EditBox(this.font, x, y, w, h, Component.literal(hint));
		box.setHint(Component.literal(hint));
		box.setValue(initial == null ? "" : initial);
		box.setResponder(onChange);
		this.addRenderableWidget(box);
		int id = this.nextButtonId++;
		this.widgets.put(id, box);
		return id;
	}

	@Override
	public String textBoxValue(int id) {
		AbstractWidget widget = this.widgets.get(id);
		return widget instanceof EditBox box ? box.getValue() : "";
	}

	@Override
	public boolean textBoxFocused(int id) {
		AbstractWidget widget = this.widgets.get(id);
		return widget instanceof EditBox box && box.isFocused();
	}

	@Override
	public void textBoxValue(int id, String value) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget instanceof EditBox box) {
			box.setValue(value == null ? "" : value);
		}
	}

	@Override
	public void textBoxFocus(int id, boolean focused) {
		AbstractWidget widget = this.widgets.get(id);
		if (!(widget instanceof EditBox box)) {
			return;
		}
		box.setFocused(focused);
		// Screen 的焦点目标和 widget 自身的 focused 是两回事，两个都要改，
		// 否则键盘事件会被继续送给别的控件。
		this.setFocused(focused ? box : null);
	}

	@Override
	public int numberBox(int x, int y, int w, int h, String initial,
			java.util.function.Consumer<String> onChange, Runnable onCommit) {
		NumberBox box = new NumberBox(this.font, x, y, w, h, initial, onChange, onCommit);
		this.addRenderableWidget(box);
		int id = this.nextButtonId++;
		this.widgets.put(id, box);
		return id;
	}

	@Override
	public void textBoxColor(int id, int argb) {
		AbstractWidget widget = this.widgets.get(id);
		if (widget instanceof EditBox box) {
			box.setTextColor(argb);
		}
	}

	@Override
	public void clearButtons() {
		this.widgets.clear();
		this.sliders.clear();
		this.setFocused(null);
		this.clearWidgets();
	}

	@Override
	public void close() {
		this.onClose();
	}

	@Override
	public void open(Object screenHandle) {
		Ui.open(screenHandle);
	}

	@Override
	public String tr(String key, Object... args) {
		return Ui.tr(key, args);
	}

	// ------------------------------------------------------------------ Screen 生命周期

	@Override
	protected void init() {
		this.spec.init(this);
	}

	//? if >=26.2 {
	/*@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick) {
		this.pendingTipLines = null;
		this.spec.render(new CanvasImpl(graphics, this.font), this, mouseX, mouseY, partialTick);
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		// tooltip 必须盖在原版 widget 之上，放在 super 之后画
		this.spec.renderOverlay(new CanvasImpl(graphics, this.font), this,
				mouseX, mouseY, partialTick);
		this.flushTooltip(graphics);
	}
	*///?} else {
	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		this.pendingTipLines = null;
		this.renderBackgroundCompat(graphics, mouseX, mouseY, partialTick);
		this.spec.render(new CanvasImpl(graphics, this.font), this, mouseX, mouseY, partialTick);
		super.render(graphics, mouseX, mouseY, partialTick);
		// tooltip 必须盖在原版 widget 之上，放在 super 之后画
		this.spec.renderOverlay(new CanvasImpl(graphics, this.font), this,
				mouseX, mouseY, partialTick);
		this.flushTooltip(graphics);
	}
	//?}

	@Override
	public void tooltipLines(int mouseX, int mouseY, List<UiTooltip> lines) {
		if (lines == null || lines.isEmpty()) {
			return;
		}
		this.pendingTipLines = lines;
		this.pendingTipX = mouseX;
		this.pendingTipY = mouseY;
	}

	/**
	 * 交给原版绘制：跟随鼠标、自动换行、自动翻面。
	 *
	 * <p>1.21.8 起 {@code GuiGraphics} 把 tooltip 改成「下一帧再画」
	 * （{@code setTooltipForNextFrame}），旧的 {@code renderComponentTooltip}
	 * 已被移除；这里按版本各调各的。</p>
	 */
	//? if >=26.2 {
	/*private void flushTooltip(GuiGraphicsExtractor graphics) {
	*///?} else {
	private void flushTooltip(GuiGraphics graphics) {
	//?}
		if (this.pendingTipLines == null) {
			return;
		}
		List<Component> components = new ArrayList<>(this.pendingTipLines.size());
		for (UiTooltip line : this.pendingTipLines) {
			// 每行各自上色：argb 为 0 的行跟随原版默认色
			Style style = line.argb == 0
					? Style.EMPTY
					: Style.EMPTY.withColor(line.argb & 0xFFFFFF);
			Component base = line.componentJson == null
					? Component.literal(line.text) : parseComponent(line.componentJson);
			components.add(base.copy().withStyle(style));
		}
		//? if >=26.2 {
		/*graphics.setComponentTooltipForNextFrame(this.font, components,
				this.pendingTipX, this.pendingTipY);
		*///?} else {
		//? if >=1.21.8 {
		/*graphics.setComponentTooltipForNextFrame(this.font, components,
				this.pendingTipX, this.pendingTipY);
		*///?} else {
		graphics.renderComponentTooltip(this.font, components,
				this.pendingTipX, this.pendingTipY);
		//?}
		//?}
		this.pendingTipLines = null;
	}

	/**
	 * 解析 MC 文本组件 JSON：全反射，避免把只存在于某一个版本的序列化入口写进常量池。
	 *
	 * <p>1.20.x 是 {@code Component$Serializer.fromJson(String)}；1.21.8+ 改成
	 * {@code ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, json)}。两者都试，
	 * 都不成功就退化成字面文字 —— 一个提示文案不该让整个配置界面打不开。</p>
	 */
	private static Component parseComponent(String json) {
		String raw = json == null ? "" : json.trim();
		if (raw.isEmpty()) {
			return Component.literal("");
		}
		if (!raw.startsWith("{") && !raw.startsWith("[")) {
			return Component.literal(json);
		}
		try {
			com.google.gson.JsonElement element = com.google.gson.JsonParser.parseString(raw);
			try {
				Class<?> serializer = Class.forName("net.minecraft.network.chat.Component$Serializer");
				for (java.lang.reflect.Method method : serializer.getMethods()) {
					if (!method.getName().startsWith("fromJson")
							|| method.getParameterCount() != 1) {
						continue;
					}
					Class<?> parameter = method.getParameterTypes()[0];
					Object argument = parameter == String.class ? raw
							: parameter == com.google.gson.JsonElement.class ? element : null;
					if (argument == null) {
						continue;
					}
					try {
						Object value = method.invoke(null, argument);
						if (value instanceof Component parsed) {
							return parsed;
						}
					} catch (Throwable ignored) {
						// 换下一个候选重载
					}
				}
			} catch (Throwable ignored) {
				// 这个版本没有旧式 Serializer
			}
			try {
				Class<?> holder = Class.forName("net.minecraft.network.chat.ComponentSerialization");
				Object codec = holder.getField("CODEC").get(null);
				Class<?> opsType = Class.forName("com.mojang.serialization.JsonOps");
				Object ops = opsType.getField("INSTANCE").get(null);
				Class<?> dynamicOps = Class.forName("com.mojang.serialization.DynamicOps");
				java.lang.reflect.Method parse = codec.getClass()
						.getMethod("parse", dynamicOps, Object.class);
				Object dataResult = parse.invoke(codec, ops, element);
				Object optional = dataResult.getClass().getMethod("result").invoke(dataResult);
				if (optional instanceof java.util.Optional<?> result
						&& result.isPresent() && result.get() instanceof Component parsed) {
					return parsed;
				}
			} catch (Throwable ignored) {
				// 这个版本也没有 CODEC，走下面的字面退化
			}
		} catch (Throwable ignored) {
			// JSON 本身非法（比如只写了半截），同样按字面文字显示
		}
		return Component.literal(json);
	}

	@Override
	public void onClose() {
		Object parent = this.spec.parent();
		this.spec.close();
		//? if >=26.2 {
		/*Minecraft.getInstance().setScreenAndShow((Screen) parent);
		*///?} else {
		Minecraft.getInstance().setScreen((Screen) parent);
		//?}
	}

	@Override
	public boolean isPauseScreen() {
		return this.spec.pause();
	}

	// ------------------------------------------------------------------ 原版签名转发

	/*
	 * 所有输入事件都先交给原版控件，再由使用方处理。
	 *
	 * 顺序不能反：配置界面的按钮、滑块全是真实 widget，只有 super 会去遍历
	 * children 并把事件派发下去；早先直接 return spec.xxx 时，这些控件看着在那儿
	 * 却点不动、滑条也拖不快。
	 */

	//? if >=26.2 {
	/*// 26.2 的渲染入口是 extractRenderState，背景由原版自己画，这里不需要兼容层。
	*///?} else {
	//? if >=1.20.2 {
	/*private final void renderBackgroundCompat(GuiGraphics graphics, int mouseX, int mouseY,
			float partialTick) {
		this.renderBackground(graphics, mouseX, mouseY, partialTick);
	}
	*///?} else {
	private final void renderBackgroundCompat(GuiGraphics graphics, int mouseX, int mouseY,
			float partialTick) {
		this.renderBackground(graphics);
	}
	//?}
	//?}

	//? if >=1.21.9 {
	/*@Override
	public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		if (this.spec.beforeKey(event.key())) {
			return true;
		}
		if (super.keyPressed(event)) {
			return true;
		}
		return this.spec.key(event.key(), event.scancode(), event.modifiers());
	}

	@Override
	public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
		if (super.mouseClicked(event, doubleClick)) {
			return true;
		}
		return this.spec.click(event.x(), event.y(), event.button());
	}

	@Override
	public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double dragX, double dragY) {
		if (super.mouseDragged(event, dragX, dragY)) {
			return true;
		}
		return this.spec.drag(event.x(), event.y(), event.button());
	}

	@Override
	public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
		if (super.mouseReleased(event)) {
			return true;
		}
		return this.spec.release(event.x(), event.y(), event.button());
	}
	*///?} else {
	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (this.spec.beforeKey(keyCode)) {
			return true;
		}
		if (super.keyPressed(keyCode, scanCode, modifiers)) {
			return true;
		}
		return this.spec.key(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			return true;
		}
		return this.spec.click(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (super.mouseDragged(mouseX, mouseY, button, dragX, dragY)) {
			return true;
		}
		return this.spec.drag(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (super.mouseReleased(mouseX, mouseY, button)) {
			return true;
		}
		return this.spec.release(mouseX, mouseY, button);
	}
	//?}

	//? if >=1.20.2 {
	/*@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		return this.spec.scroll(mouseX, mouseY, scrollY);
	}
	*///?} else {
	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
		return this.spec.scroll(mouseX, mouseY, delta);
	}
	//?}

	// ------------------------------------------------------------------ 数字输入框

	/**
	 * 整数输入框：滑条行的「切到数字输入」用。
	 *
	 * <p>只覆写回车提交；Esc 由 {@link UiScreen#beforeKey(int)} 在 Screen 关界面之前
	 * 拦下。1.21.11 起 EditBox 的键盘回调换成 {@code KeyEvent}，其余节点是
	 * {@code (int,int,int)} —— 这个分叉只存在于本文件，界面层看不到。</p>
	 */
	private static final class NumberBox extends EditBox {

		private static final int ENTER = 257;
		private static final int NUMPAD_ENTER = 335;

		private final Runnable onCommit;
		private boolean committing;

		NumberBox(Font font, int x, int y, int w, int h, String initial,
				java.util.function.Consumer<String> onChange, Runnable onCommit) {
			super(font, x, y, w, h, Component.literal(""));
			this.setMaxLength(24);
			this.setValue(initial == null ? "" : initial);
			// 不做字符过滤：非法内容必须能敲进去，界面层才能实时标红并说明原因。
			// responder 要挂在 setValue 之后，否则构造时的初始值会被当成一次用户输入。
			this.setResponder(onChange == null ? (java.util.function.Consumer<String>) ignored -> { } : onChange);
			this.onCommit = onCommit;
		}

		//? if >=1.21.11 {
		/*@Override
		public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
			if (event.key() == ENTER || event.key() == NUMPAD_ENTER) {
				this.commit();
				return true;
			}
			return super.keyPressed(event);
		}
		*///?} else {
		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			if (keyCode == ENTER || keyCode == NUMPAD_ENTER) {
				this.commit();
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		//?}

		private void commit() {
			if (this.committing) {
				return;
			}
			this.committing = true;
			try {
				if (this.onCommit != null) {
					this.onCommit.run();
				}
			} finally {
				this.committing = false;
			}
		}
	}

	// ------------------------------------------------------------------ 原版滑块

	/**
	 * 整数滑块：把 {@link AbstractSliderButton} 的 0~1 比例量换算成整数区间。
	 *
	 * <p>显示文字就是当前数值 —— 这和 masa 系把值画在滑条里是同一个位置，
	 * 但用的是原版贴图与高亮状态。</p>
	 *
	 * <p><b>档位：</b>原版滑条只认 0~1 的连续比例，所以「只能停在支持的值上」必须
	 * 在这里把它掰回来。档位表与 {@code ConfigSpec.Row#steps()} 完全同构：
	 * {@code min, min+step, …, max}，末尾那段不足一格的残档也算合法落点
	 * （{@code 1~50} 步长 2 时滑到头就是 50，不会卡在 49）。拖动时先吸到最近档位，
	 * 再把比例写回档位，滑钮就不会停在两档之间。</p>
	 *
	 * <p><b>方向键：</b>原版要求先按回车把滑条切进「可改值」状态，左右键才生效，而且
	 * 每按一次只挪 {@code 1/(width-8)} 的比例 —— 在吸附之后这个位移通常不足半格，
	 * 会被自己掰回原值，看起来像「按了没反应」。这里直接接管：只要这颗滑条拿到了焦点
	 * （点击或 Tab 选中都算），左右键就是「退一档 / 进一档」，按住 Shift 一次走五档。</p>
	 */
	private static final class Slider extends AbstractSliderButton {

		/** GLFW 的左右方向键码：跨版本都是这两个（26.2 也没改）。 */
		private static final int KEY_LEFT = 263;
		private static final int KEY_RIGHT = 262;
		/** 按住 Shift 一次走这么多档，长值域的滑条不用按到手酸。 */
		private static final int FAST_STEPS = 5;

		private final int min;
		private final int max;
		/** 档位间隔，恒 {@code >= 1}；由 {@code ConfigSpec.Row#stepInt()} 算好后传进来。 */
		private final int step;
		/** 档位表（含末尾残档），建一次复用：每次渲染都算一遍没必要。 */
		private final int[] stops;
		private final IntConsumer onChange;
		/** 外部设值时置位，避免把「刷新显示」当成一次用户拖动。 */
		private boolean silent;

		Slider(int x, int y, int width, int height, String label, int value, int min, int max,
				int step, IntConsumer onChange) {
			super(x, y, width, height, Component.literal(label == null ? "" : label),
					ratio(value, min, max));
			this.min = min;
			this.max = Math.max(min, max);
			this.step = Math.max(1, step);
			this.stops = buildStops(this.min, this.max, this.step);
			this.onChange = onChange;
			this.updateMessage();
		}

		/** 与 {@code ConfigSpec.Row#steps()} 同一套规则：等距档位 + 末尾「到顶」档。 */
		private static int[] buildStops(int min, int max, int step) {
			int span = max - min;
			if (span <= 0) {
				return new int[] { min };
			}
			int full = span / step;
			boolean tail = full * step < span;
			int[] values = new int[full + 1 + (tail ? 1 : 0)];
			for (int i = 0; i <= full; i++) {
				values[i] = min + i * step;
			}
			if (tail) {
				values[values.length - 1] = max;
			}
			return values;
		}

		private static double ratio(int value, int min, int max) {
			return max <= min ? 0.0 : (double) (value - min) / (double) (max - min);
		}

		/** 当前比例对应的整数，钳在 {@code [min, max]}。 */
		private int current() {
			int span = this.max - this.min;
			int raw = this.min + (int) Math.round(this.value * (double) span);
			return Math.max(this.min, Math.min(this.max, raw));
		}

		/** 离给定值最近的档位。 */
		private int nearest(int value) {
			int clamped = Math.max(this.min, Math.min(this.max, value));
			int best = clamped;
			int bestDiff = Integer.MAX_VALUE;
			for (int candidate : this.stops) {
				int diff = Math.abs(candidate - clamped);
				if (diff < bestDiff) {
					bestDiff = diff;
					best = candidate;
				}
			}
			return best;
		}

		/** 给定值在档位表里的下标。 */
		private int indexOf(int value) {
			int best = 0;
			int bestDiff = Integer.MAX_VALUE;
			for (int i = 0; i < this.stops.length; i++) {
				int diff = Math.abs(this.stops[i] - value);
				if (diff < bestDiff) {
					bestDiff = diff;
					best = i;
				}
			}
			return best;
		}

		/**
		 * 方向键走档：改值 + 回调，返回是否消费了这次按键。
		 *
		 * <p>按「档位下标」位移，而不是在比例上加 {@code 1/(width-8)} —— 后者在吸附
		 * 之后通常不足半格，会被掰回原值，表现成「按了没反应」。当前值不在档位上时，
		 * 从它最近的那一档起算，一次按键必定落到相邻档位。</p>
		 */
		private boolean stepBy(int dir, int count) {
			if (!this.active || this.stops.length <= 1) {
				return false;
			}
			int from = this.indexOf(this.nearest(this.current()));
			int target = Math.max(0, Math.min(this.stops.length - 1, from + dir * count));
			int next = this.stops[target];
			if (next == this.current()) {
				// 已经在两端：吃掉按键，别让它顺手把焦点挪到别的控件上
				return true;
			}
			this.silent = true;
			this.value = ratio(next, this.min, this.max);
			this.silent = false;
			this.updateMessage();
			if (this.onChange != null) {
				this.onChange.accept(next);
			}
			return true;
		}

		/** 左右方向键 → 退一档 / 进一档；Shift 一次走五档。返回是否消费了这次按键。 */
		private boolean handleArrow(int keyCode, boolean shiftKey) {
			int dir = keyCode == KEY_LEFT ? -1 : keyCode == KEY_RIGHT ? 1 : 0;
			if (dir == 0) {
				return false;
			}
			this.stepBy(dir, shiftKey ? FAST_STEPS : 1);
			return true;
		}

		//? if >=1.21.9 {
		/*@Override
		public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
			// 事件自带修饰键（InputWithModifiers#hasShiftDown），不必再问 Screen
			if (this.handleArrow(event.key(), event.hasShiftDown())) {
				return true;
			}
			return super.keyPressed(event);
		}
		*/
		//?} else {
		@Override
		public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
			// GLFW_MOD_SHIFT = 0x01；老版本的事件不带修饰键对象，查一次静态键盘状态兜底
			boolean shiftKey = (modifiers & 0x01) != 0
					|| net.minecraft.client.gui.screens.Screen.hasShiftDown();
			if (this.handleArrow(keyCode, shiftKey)) {
				return true;
			}
			return super.keyPressed(keyCode, scanCode, modifiers);
		}
		//?}

		/**
		 * 外部改值（重置、从数字框提交、切页刷新）：如实显示，不吸附也不回调。
		 *
		 * <p>打开界面不该把配置里已有的 123 悄悄改成 124，所以这里原样收下；
		 * 玩家真的拖动或按方向键时，才由 {@link #applyValue()} / {@link #stepBy(int, int)}
		 * 落到档位上。</p>
		 */
		void setIntValue(int value) {
			this.silent = true;
			this.value = ratio(Math.max(this.min, Math.min(this.max, value)), this.min, this.max);
			this.silent = false;
			this.updateMessage();
		}

		/** 显示的就是当前值，和旁边的数字框始终一致。 */
		@Override
		protected void updateMessage() {
			this.setMessage(Component.literal(String.valueOf(this.current())));
		}

		@Override
		protected void applyValue() {
			if (this.silent) {
				return;
			}
			// 真正的拖动：吸到最近档位，并把比例掰回档位，滑钮不停在两档之间
			int snapped = this.nearest(this.current());
			this.silent = true;
			this.value = ratio(snapped, this.min, this.max);
			this.silent = false;
			if (this.onChange != null) {
				this.onChange.accept(snapped);
			}
		}
	}

	// ------------------------------------------------------------------ UiCanvas

	/** 把 {@code GuiGraphics} + {@code Font} 包装成纯 Java 绘图接口。 */
	static final class CanvasImpl implements UiCanvas {

		//? if >=26.2 {
		/*private final GuiGraphicsExtractor graphics;
		*///?} else {
		private final GuiGraphics graphics;
		//?}
		private final Font font;

		//? if >=26.2 {
		/*CanvasImpl(GuiGraphicsExtractor graphics, Font font) {
			this.graphics = graphics;
			this.font = font;
		}
		*///?} else {
		CanvasImpl(GuiGraphics graphics, Font font) {
			this.graphics = graphics;
			this.font = font;
		}
		//?}

		@Override
		public void fill(int x1, int y1, int x2, int y2, int argb) {
			this.graphics.fill(x1, y1, x2, y2, argb);
		}

		@Override
		//? if >=26.2 {
		/*public void text(String value, int x, int y, int argb, boolean shadow) {
			this.graphics.text(this.font, value, x, y, argb, shadow);
		}
		*///?} else {
		public void text(String value, int x, int y, int argb, boolean shadow) {
			this.graphics.drawString(this.font, value, x, y, argb, shadow);
		}
		//?}

		@Override
		//? if >=26.2 {
		/*public void centered(String value, int x, int y, int argb) {
			this.graphics.centeredText(this.font, value, x, y, argb);
		}
		*///?} else {
		public void centered(String value, int x, int y, int argb) {
			this.graphics.drawCenteredString(this.font, value, x, y, argb);
		}
		//?}

		@Override
		public void scissor(int x1, int y1, int x2, int y2) {
			this.graphics.enableScissor(x1, y1, x2, y2);
		}

		@Override
		public void endScissor() {
			this.graphics.disableScissor();
		}

		@Override
		public int textWidth(String value) {
			return this.font.width(value);
		}

		@Override
		public String fit(String value, int maxWidth) {
			if (maxWidth <= 0 || this.font.width(value) <= maxWidth) {
				return value;
			}
			return this.font.plainSubstrByWidth(value, Math.max(8, maxWidth - 6)) + "…";
		}

		//? if >=26.2 {
		/*// 按像素宽度折行：只依赖 Font.width(String)，绕开 FormattedCharSequence 的版本差异。
		@Override
		public List<String> wrap(String value, int maxWidth) {
			List<String> lines = new ArrayList<>();
			if (maxWidth <= 0) {
				lines.add(value);
				return lines;
			}
			StringBuilder current = new StringBuilder();
			for (int i = 0; i < value.length(); ) {
				int codePoint = value.codePointAt(i);
				String ch = new String(Character.toChars(codePoint));
				if (current.length() > 0 && this.font.width(current + ch) > maxWidth) {
					lines.add(current.toString());
					current.setLength(0);
				}
				current.append(ch);
				i += Character.charCount(codePoint);
			}
			if (current.length() > 0 || lines.isEmpty()) {
				lines.add(current.toString());
			}
			return lines;
		}
		*///?} else {
		@Override
		public List<String> wrap(String value, int maxWidth) {
			List<String> result = new ArrayList<>();
			for (FormattedCharSequence line : this.font.split(Component.literal(value), maxWidth)) {
				StringBuilder sb = new StringBuilder();
				line.accept((index, style, codePoint) -> {
					sb.appendCodePoint(codePoint);
					return true;
				});
				result.add(sb.toString());
			}
			return result;
		}
		//?}
	}
}
