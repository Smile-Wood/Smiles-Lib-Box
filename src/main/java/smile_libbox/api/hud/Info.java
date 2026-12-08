package smile_libbox.api.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import smile_libbox.api.ui.UiText;

/**
 * 游戏内 HUD 信息条：贴屏幕左下／右下的一条窄栏，用来显示「资源 + 一小段文字」。
 *
 * <p><b>只在游戏内、且跟随原版 HUD</b>：原版 HUD 能渲染的时候它就渲染，
 * 原版 HUD 被 F1 收起来的时候它也跟着消失。打开聊天框、背包这类界面时原版 HUD
 * 仍在渲染，所以那时信息条也还在；主菜单、暂停菜单这类没有 HUD 的地方则不画。</p>
 *
 * <p><b>长度是上限，不是固定值</b>：创建时给一个宽度上限，实际宽度跟着内容走
 * （内容少条就短），内容再多也不会超过上限。上限还会被自动钳到「屏幕边缘 →
 * 原版快捷栏」这段距离之内，避免压到原版 HUD；要给别的模组 HUD 让位就再加
 * {@code reserve}。</p>
 *
 * <p><b>尺寸与位置固定</b>：行高只有 16px，紧贴屏幕底边，正好住进通知栈主动
 * 让出来的那条缝 —— 两者垂直上不重叠，底框也只包住内容，不是一整块黑砖。</p>
 *
 * <p><b>与原版 HUD 同层</b>：不单独分层，所以它压得住 HUD 内容，又不会像通知
 * 那样被提到别的界面内容之上。</p>
 *
 * <p><b>刷新只向上滚</b>：内容变化时整行向上滚出一格、新内容自下升入，没有逐项
 * 错峰、没有左右平移、没有宽度伸缩。这是 HUD 元件该有的观感 —— 位置稳定，
 * 只有内容在换。</p>
 *
 * <h2>资源</h2>
 * <p>{@code show / showText / change} 里的「资源」是 {@link Object}：
 * {@code ItemStack} 画成物品图标，{@code String} / {@code Component} 画成文字，
 * 其它类型取 {@code toString()}。本类不引用任何 Minecraft 类型，
 * 具体怎么画由库的渲染后端决定，所以使用方 jar 可以跨版本。</p>
 *
 * <h2>自定义列表</h2>
 * <p>{@link #feed(Supplier)} 接受一个「返回列表的函数」，列表项直接当作资源显示，
 * <b>不做自动调度</b>（不重排、不抢首位），顺序就是函数返回的顺序；每次内容变化
 * 同样只向上滚一格。列表里插入 {@link #L} / {@link #R} 可以切换其后资源的对齐方向，
 * 于是同一行能同时有左侧主信息和右侧状态位。</p>
 *
 * <pre>{@code
 * Info info = Info.create(Info.Anchor.LEFT, 120);
 * info.show(stack(DIAMOND), stack(GOLD_INGOT), "🔥");
 * info.showText(0, "123");
 *
 * info.feed(() -> List.of("存活 3 天", Info.R, stack(GOLD_INGOT)));
 * }</pre>
 */
public final class Info {

	/** 对齐方向。 */
	public enum Anchor {
		/** 贴屏幕左下角，内容从左往右排。 */
		LEFT,
		/** 贴屏幕右下角，内容从右往左排。 */
		RIGHT
	}

	/**
	 * 列表里的「切到左对齐」标记；本身不绘制。
	 *
	 * <p>用静态常量而非字符串，是为了和真正的资源内容区分开 —— 玩家完全可能
	 * 显示一个叫 {@code "L"} 的字符串资源，用字符串当标记会误判。
	 */
	public static final Object L = new Marker("L");

	/** 列表里的「切到右对齐」标记；本身不绘制。 */
	public static final Object R = new Marker("R");

	/** 文字默认停留时长（毫秒）。 */
	public static final int DEFAULT_DWELL_MS = 2400;

	private static volatile Backend backend;
	private static final List<Info> PENDING = new ArrayList<>();

	private final Anchor anchor;
	private final int width;
	private final int reserve;

	private final List<Object> items = new ArrayList<>();
	private Supplier<List<?>> feedSource;
	private long lastFeedPollAt;
	private long feedPollMs = 100L;

	private UiText text;
	private int textIndex = -1;
	private long textUntilAt;
	private boolean feedMode;

	private boolean visible;
	private long dataRev;
	private long scrollRev;
	private long textRev;
	private long lastChangeAt;

	private Info(Anchor anchor, int width, int reserve) {
		this.anchor = anchor;
		this.width = Math.max(24, width);
		this.reserve = Math.max(0, reserve);
	}

	// ------------------------------------------------------------------ 生命周期

	/**
	 * 创建一条信息条。{@code width} 是宽度上限（GUI 像素），实际还会被钳到
	 * 「屏幕边缘 → 原版快捷栏」的距离之内。
	 */
	public static Info create(Anchor anchor, int width) {
		return create(anchor, width, 0);
	}

	/** 同上，额外让出 {@code reserve} 像素给别的模组 HUD。 */
	public static Info create(Anchor anchor, int width, int reserve) {
		Info bar = new Info(anchor == null ? Anchor.LEFT : anchor, width, reserve);
		Backend impl = backend;
		if (impl != null) {
			impl.attach(bar);
		} else {
			synchronized (PENDING) {
				PENDING.add(bar);
			}
		}
		return bar;
	}

	/** 由库在客户端初始化时安装；安装前创建的条会在安装时补挂上。 */
	public static void install(Backend impl) {
		backend = impl;
		List<Info> pending;
		synchronized (PENDING) {
			pending = new ArrayList<>(PENDING);
			PENDING.clear();
		}
		for (Info bar : pending) {
			impl.attach(bar);
		}
	}

	/** 库可用时为 true。 */
	public static boolean available() {
		return backend != null;
	}

	/** 供库的 HUD mixin 调用：画这一帧的全部信息条。 */
	public static void render(Object graphics, int screenWidth, int screenHeight) {
		Backend impl = backend;
		if (impl != null) {
			impl.render(graphics, screenWidth, screenHeight);
		}
	}

	// ------------------------------------------------------------------ 内容

	/** 用一组资源替换整行内容（不带动画调度，顺序即显示顺序）。 */
	public Info show(Object... resources) {
		List<Object> list = new ArrayList<>();
		if (resources != null) {
			Collections.addAll(list, resources);
		}
		return show(list);
	}

	/** 同上，接受现成的列表。 */
	public Info show(List<?> resources) {
		clearFeedSource();
		this.feedMode = false;
		boolean changed = replaceItems(resources);
		setVisible(true);
		if (changed) {
			markChanged();
		}
		return this;
	}

	/**
	 * 在某个资源后面显示一小会文字，到时间自动复原。
	 *
	 * <p>索引按「资源在列表里的位置」算；同一个位置再次调用是原地换字
	 * （旧字上移、新字自下升入），不会整行重排。</p>
	 *
	 * <p>文字可以是字面量、翻译键或完整文本组件 JSON（见 {@link UiText}）。</p>
	 */
	public Info showText(int index, UiText text) {
		return showText(index, text, DEFAULT_DWELL_MS);
	}

	public Info showText(int index, UiText text, int dwellMs) {
		if (text == null || text.isEmpty() || items.isEmpty()) {
			return this;
		}
		this.textIndex = Math.max(0, Math.min(index, items.size() - 1));
		this.text = text;
		this.textUntilAt = System.currentTimeMillis() + Math.max(200, dwellMs);
		this.textRev++;
		notifyInvalidate();
		return this;
	}

	/** 纯文本版，等价于 {@code showText(index, UiText.literal(text))}。 */
	public Info showText(int index, String text) {
		return showText(index, UiText.literal(text));
	}

	/** 纯文本版，带停留时长。 */
	public Info showText(int index, String text, int dwellMs) {
		return showText(index, UiText.literal(text), dwellMs);
	}

	/** 按资源内容找锚点；找不到时退化成第 0 位。 */
	public Info showText(Object anchorResource, UiText text) {
		return showText(indexOf(anchorResource), text);
	}

	/** 纯文本版按资源找锚点。 */
	public Info showText(Object anchorResource, String text) {
		return showText(anchorResource, UiText.literal(text));
	}

	/**
	 * 直接传一个现成的 {@code Component}（原版 API 的常规形态）。
	 *
	 * @param component 任意版本的 {@code net.minecraft.network.chat.Component}
	 */
	public Info showComponent(int index, Object component) {
		return showText(index, UiText.component(component));
	}

	/**
	 * 把「旧资源」换成「新资源」，并<b>无动画</b>顶到列表最前。
	 *
	 * <p>不带动画：换图标这件事本身不该让整行滚一下，否则连着换几个就一直在闪。
	 * 带 {@code text} 时文字会用升降动效浮现，图标依旧不重播。</p>
	 *
	 * @return this，找不到旧资源时原样返回
	 */
	public Info change(Object oldResource, Object newResource) {
		return this.changeOn(oldResource, newResource, null);
	}

	/** 纯文本版：{@code text} 当字面量。 */
	public Info change(Object oldResource, Object newResource, String text) {
		return this.changeOn(oldResource, newResource, text == null ? null : UiText.literal(text));
	}

	/** 文本组件版：可以给翻译键或带点击事件的 JSON。 */
	public Info changeText(Object oldResource, Object newResource, UiText text) {
		return this.changeOn(oldResource, newResource, text);
	}

	private Info changeOn(Object oldResource, Object newResource, UiText text) {
		if (newResource == null) {
			return this;
		}
		int index = indexOf(oldResource);
		if (index < 0) {
			return this;
		}
		items.remove(index);
		items.add(0, newResource);
		markChangedNoScroll();

		if (text != null && !text.isEmpty()) {
			showText(0, text);
		} else if (this.text != null) {
			// 文字跟着锚点走：换到最前之后仍贴在同一个位置
			this.textIndex = 0;
			notifyInvalidate();
		}
		return this;
	}

	/**
	 * 设置「自定义列表来源」：每 {@code pollMs} 毫秒取一次，内容变了就整行向上滚一格。
	 *
	 * <p>不做自动调度：函数返回什么顺序就显示什么顺序，库不会把某项抢到前面、
	 * 也不会按时间排序。列表里可以放 {@link #L} / {@link #R} 切换对齐段。</p>
	 */
	public Info feed(Supplier<List<?>> source) {
		this.feedSource = source;
		this.lastFeedPollAt = 0L;
		this.feedMode = true;
		setVisible(true);
		pollFeed(true);
		return this;
	}

	/** 库内部使用：当前是不是「自定义列表」模式。 */
	public boolean feedMode() {
		return feedMode;
	}

	/** 列表轮询间隔（毫秒），默认 100。 */
	public Info feedPollMs(int ms) {
		this.feedPollMs = Math.max(20, ms);
		return this;
	}

	/** 停掉自定义列表，保留当前内容。 */
	public Info clearFeed() {
		clearFeedSource();
		return this;
	}

	/** 立刻收掉文字，不等计时。 */
	public Info clearText() {
		if (this.text == null) {
			return this;
		}
		this.text = null;
		this.textIndex = -1;
		this.textRev++;
		notifyInvalidate();
		return this;
	}

	/** 整条隐藏（下次 {@code show} 或 {@code feed} 会重新出现）。 */
	public Info delete() {
		clearText();
		setVisible(false);
		notifyInvalidate();
		return this;
	}

	// ------------------------------------------------------------------ 供后端读取

	/** 库内部使用：对齐方向。 */
	public Anchor anchor() {
		return anchor;
	}

	/** 库内部使用：宽度上限（已含 reserve 的扣减在渲染期做）。 */
	public int width() {
		return width;
	}

	/** 库内部使用：给别的 HUD 让出的像素。 */
	public int reserve() {
		return reserve;
	}

	/** 库内部使用：当前资源列表（只读）。 */
	public List<Object> items() {
		return Collections.unmodifiableList(items);
	}

	/** 库内部使用：当前文字；没有则为 null。 */
	public UiText text() {
		return text;
	}

	/** 库内部使用：文字挂靠的资源下标；没有文字时为 -1。 */
	public int textIndex() {
		return textIndex;
	}

	/** 库内部使用：文字是否还在展示期。 */
	public boolean textVisible(long now) {
		return text != null && now <= textUntilAt;
	}

	/** 库内部使用：是否可见。 */
	public boolean isVisible() {
		return visible;
	}

	/** 库内部使用：内容每次变化的版本号，后端据此判断要不要重排。 */
	public long dataRev() {
		return dataRev;
	}

	/** 库内部使用：需要「向上滚」的版本号（换图标不滚，所以单独一个）。 */
	public long scrollRev() {
		return scrollRev;
	}

	/** 库内部使用：文字变化版本号。 */
	public long textRev() {
		return textRev;
	}

	/** 库内部使用：最近一次内容变化的时间戳。 */
	public long lastChangeAt() {
		return lastChangeAt;
	}

	/** 库内部使用：要不要轮询列表了；需要时顺便把新内容取进来。 */
	public void pollFeedIfDue() {
		if (feedSource == null) {
			return;
		}
		long now = System.currentTimeMillis();
		if (now - lastFeedPollAt < feedPollMs) {
			return;
		}
		pollFeed(false);
	}

	// ------------------------------------------------------------------ 内部

	private void pollFeed(boolean force) {
		Supplier<List<?>> source = feedSource;
		if (source == null) {
			return;
		}
		if (!force) {
			long now = System.currentTimeMillis();
			if (now - lastFeedPollAt < feedPollMs) {
				return;
			}
			lastFeedPollAt = now;
		} else {
			lastFeedPollAt = System.currentTimeMillis();
		}

		List<?> next;
		try {
			next = source.get();
		} catch (Throwable ignored) {
			// 使用方的函数抛异常不能连累 HUD：保留上一帧内容
			return;
		}
		if (next == null) {
			next = Collections.emptyList();
		}
		if (replaceItems(next)) {
			markChanged();
		}
	}

	private void clearFeedSource() {
		feedSource = null;
		lastFeedPollAt = 0L;
	}

	/** @return 内容是否真的变了 */
	private boolean replaceItems(List<?> next) {
		if (next.isEmpty() && items.isEmpty()) {
			return false;
		}
		if (next.size() == items.size()) {
			boolean same = true;
			for (int i = 0; i < next.size(); i++) {
				if (!sameResource(items.get(i), next.get(i))) {
					same = false;
					break;
				}
			}
			if (same) {
				return false;
			}
		}
		items.clear();
		items.addAll(next);
		// 锚点越界就收掉文字，避免指到不存在的资源
		if (textIndex >= items.size()) {
			text = null;
			textIndex = -1;
			textRev++;
		}
		return true;
	}

	private int indexOf(Object resource) {
		Backend impl = backend;
		for (int i = 0; i < items.size(); i++) {
			Object candidate = items.get(i);
			if (candidate == resource) {
				return i;
			}
			if (impl != null && impl.sameResource(resource, candidate)) {
				return i;
			}
		}
		return -1;
	}

	private boolean sameResource(Object a, Object b) {
		Backend impl = backend;
		if (impl != null) {
			return impl.sameResource(a, b);
		}
		return a == b || (a != null && a.equals(b));
	}

	private void setVisible(boolean value) {
		if (visible != value) {
			visible = value;
			notifyInvalidate();
		}
	}

	private void markChanged() {
		lastChangeAt = System.currentTimeMillis();
		dataRev++;
		scrollRev++;
		notifyInvalidate();
	}

	/**
	 * 只换内容、不触发滚动动画。
	 *
	 * <p>{@code change} 走这条路：换图标不该让整行再滚一下，否则连着换几个就一直在闪。
	 * 刻意<b>不动</b> {@code lastChangeAt} —— 后端就是用「距上次变化多久」算偏移量的，
	 * 一旦更新它，这一帧就会重新开始向上滚一格。</p>
	 */
	private void markChangedNoScroll() {
		dataRev++;
		notifyInvalidate();
	}

	private void notifyInvalidate() {
		Backend impl = backend;
		if (impl != null) {
			impl.invalidate(this);
		}
	}

	/** 只是一个可辨识的身份标记，绝不参与绘制。 */
	private static final class Marker {
		private final String name;

		Marker(String name) {
			this.name = name;
		}

		@Override
		public String toString() {
			return "Info." + name;
		}
	}

	/**
	 * 渲染后端：由库按目标游戏版本编译实现，使用方永远不接触这些类型。
	 *
	 * <p>{@code graphics} 声明成 {@link Object}，因为各版本 GUI 图形类的
	 * 类名与参数表都不同；实现里用探测式调用兼容。</p>
	 */
	public interface Backend {
		/** 新条创建时登记。 */
		void attach(Info bar);

		/** 条的内容或可见性变了。 */
		void invalidate(Info bar);

		/** 画这一帧的全部信息条。 */
		void render(Object graphics, int screenWidth, int screenHeight);

		/**
		 * 两个「资源」算不算同一个。
		 *
		 * <p>核心是纯 Java 的，认不出 {@code ItemStack}；由后端在游戏侧比较
		 * （物品按种类比、其它按 {@code equals}）。</p>
		 */
		boolean sameResource(Object a, Object b);
	}
}
