package smile_libbox.client.compat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import smile_libbox.api.notify.Notifications;
import smile_libbox.api.ui.UiText;

/**
 * {@link Notifications} 的渲染后端：左下角通知栈 + 动画，按每个游戏版本编译。
 *
 * <p>绘制全部走<b>探测式反射</b>：{@code GuiGraphics#fill} / {@code drawString} /
 * {@code flush} 这些方法的名字一二十年没变，但参数表在各版本间微调过，
 * 这里按「方法名 + 参数形状」找一次然后缓存，调用方完全不接触版本相关类型。
 * 找不到某个方法时只跳过绘制、不抛异常——通知是锦上添花，不能把游戏搞崩。
 */
public final class NotifyBackend implements Notifications.Backend {
	private static final Logger LOGGER = LoggerFactory.getLogger("smile_libbox/NotifyBackend");

	/** 距左下角的左右边距（GUI 像素）。 */
	private static final int MARGIN = 4;
	/**
	 * 距屏幕底部的安全距离：通知栈整块抬到主菜单版本号那一行之上。
	 *
	 * <p>这一条是<b>备用方案</b>的核心，也是唯一不依赖渲染层的保证。主菜单的
	 * 版本号（{@code "Minecraft x.y.z"}）画在 {@code height - 10} 那一行，
	 * 而通知原先的底框正好占 {@code height-15 ~ height-2} —— 两者的垂直范围完全
	 * 重叠，横向够宽时必然撞在一起。谁在上层只决定「谁盖谁」，重叠本身不会被
	 * 任何分层修好。</p>
	 *
	 * <p>所以不再赌分层：底边留出 18px，反正 {@code height - 10} 之上。这 18px
	 * 里，通知底框实际下沿落在 {@code height - 16}（{@code LINE_HEIGHT + BG_PAD}
	 * 之后），屏幕上就多出正好 16px 的空缝 —— 那是给游戏内信息条
	 * （{@code InfoBackend}）主动让出来的位置，信息条高 16、贴屏幕底边住进去，
	 * 两者垂直上严丝合缝、谁也不盖谁。</p>
	 */
	private static final int BOTTOM_MARGIN = 18;
	private static final int LINE_HEIGHT = 9;
	/**
	 * 底框相对文字的垂直余量（上下各一份）。
	 *
	 * <p>不是为了好看，是为了让 1.21.8+ 的分层能判通过：那一版用
	 * {@code ScreenRectangle.encompasses} 决定文字要不要上浮到底框之上，
	 * 而文字的边界来自字形实际墨迹（{@code Font.prepareText#bounds}），
	 * 未必正好等于 {@code top + LINE_HEIGHT}。贴着画就可能差一个像素判不过，
	 * 文字又掉回色块同层 —— 也就是继续糊着。留 2px 是原版
	 * {@code drawStringWithBackdrop} 的同款保险。</p>
	 */
	private static final int BG_PAD = 2;
	/** 行距要容得下「底框高度 + 一点缝」，否则相邻两条的底框会互相压。 */
	private static final int ROW_PITCH = LINE_HEIGHT + BG_PAD * 2 + 1;
	/**
	 * 底框颜色：几乎不透明的深色。
	 *
	 * <p>原来是 {@code 0x80000000}（聊天框同款半透明）。半透明的前提是「下面没有
	 * 需要读的东西」，可主菜单底下就是闪烁的星空和版本号 —— 透过来的景象会把
	 * 文字衬得发糊，看起来像「没画出底框」。提高到约 88% 不透明之后，底框在任何
	 * 背景上都成立，同一条通知不会再因为背后内容不同而时清时浊。</p>
	 */
	private static final int BG_COLOR = 0xE0000000;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	/**
	 * 左侧强调色带的槽宽 —— <b>与 {@code InfoBackend.ACCENT_W} 同宽</b>。
	 *
	 * <p>通知栈和信息条都贴在屏幕左下角，一个在上一排、一个贴底，两条的左沿
	 * 必须落在同一条竖线上，否则看起来像两块没对齐的补丁。信息条的结构是
	 * {@code [色带 2][内边距 2][文字]}、底框从 0 开始；通知原来是
	 * {@code [内边距 2][文字]}、底框从 2 开始 —— 文字碰巧都在 4，底框却差 2。</p>
	 *
	 * <p>所以这里补一个同样宽的空槽再画底框：底框左沿 {@code 4 - 2 - 2 = 0}，
	 * 文字仍在 4，两条彻底对齐。设了强调色就往这个槽里画那 2px 的色带；
	 * 没设就什么都不画，槽里露出底框本身 —— <b>「没有颜色时左侧也填充背景」</b>
	 * 就是这么实现的，靠的是底框已经把槽盖住，而不是额外补一笔同色矩形。</p>
	 */
	private static final int ACCENT_W = 2;

	private static final long DWELL_MS = 4000L;
	private static final long ENTER_MS = 220L;
	private static final long EXIT_MS = 300L;
	/** 同时最多 5 条。界面开着时也是 5 条 —— 主菜单里同样该能叠几条。 */
	private static final int MAX_ROWS = 5;
	private static final float SLOT_TAU_MS = 45.0F;

	private static final List<Entry> ENTRIES = new ArrayList<>();
	private static long lastFrameAt;

	/** 反射方法缓存：null = 该版本上没找到，跳过对应绘制。 */
	private static Method fill;
	private static Method drawString;
	private static Method flush;
	private static Method fontWidth;
	/**
	 * 1.21.8+ 的分层入口。GUI 从那个版本起改成「先抽取渲染状态、再统一提交」，
	 * 同一层里的色块与文字按提交顺序混排 —— 通知不单独占一层时，就会和界面文字
	 * 交错误排（表现是黑底和字糊在一起）。调一次本方法，通知整栈就压在新的一层上。
	 * 更早的版本没有这个方法，解析结果为 null，退化成直接画。
	 */
	private static Method nextStratum;
	private static boolean reflectionResolved;
	private static boolean renderFailedLogged;
	private static boolean drawLogged;
	private static boolean stratumFailedLogged;

	private NotifyBackend() {
	}

	/** 由客户端入口创建（类本身无状态，实例只是给门面一个持有者）。 */
	public static NotifyBackend create() {
		return new NotifyBackend();
	}

	@Override
	public void show(UiText text, int durationMs) {
		show(text, durationMs, 0);
	}

	@Override
	public void show(UiText text, int durationMs, int accentColor) {
		if (text == null || text.isEmpty()) {
			return;
		}
		long now = System.currentTimeMillis();
		// 三种形态在入口处一次转成 Component：翻译键在此刻按当前语言解析，
		// JSON 里的 clickEvent / hoverEvent 也在这里落地（悬停超链接、点击开页面）。
		Component component = VersionedScreen.toComponent(text);
		Entry entry = new Entry(component, now, durationMs <= 0 ? DWELL_MS : durationMs,
				// 只看有没有给出不透明色：alpha 为 0 等于「没设」，
				// 直接当 0 处理，免得画出一条看不见却仍占着槽的色带。
				(accentColor >>> 24) == 0 ? 0 : accentColor);
		ENTRIES.add(0, entry);
		dropOverflow(now);
	}

	@Override
	public void clear() {
		ENTRIES.clear();
		lastFrameAt = 0L;
	}

	@Override
	public void render(Object graphics, int screenWidth, int screenHeight) {
		if (graphics == null) {
			return;
		}
		long now = System.currentTimeMillis();
		float dt = lastFrameAt == 0L ? 16.0F : Math.min(100.0F, Math.max(0.0F, now - lastFrameAt));
		lastFrameAt = now;

		for (Entry e : ENTRIES) {
			if (e.exitAt == 0L && e.expiresAt <= now) {
				e.exitAt = now;
			}
		}
		dropOverflow(now);
		ENTRIES.removeIf(e -> e.exitAt > 0L && now - e.exitAt >= EXIT_MS);
		if (ENTRIES.isEmpty()) {
			return;
		}

		float follow = 1.0F - (float) Math.exp(-dt / SLOT_TAU_MS);
		for (int i = 0; i < ENTRIES.size(); i++) {
			Entry e = ENTRIES.get(i);
			e.slotTarget = i;
			if (e.bornAt == now) {
				e.slot = e.slotTarget;
			}
			e.slot += (e.slotTarget - e.slot) * follow;
		}

		resolveReflection(graphics);
		if (fill == null || drawString == null) {
			return;
		}
		if (!drawLogged) {
			drawLogged = true;
			LOGGER.info("[Smile's Lib Box] 通知渲染已启用（graphics={}）",
					graphics.getClass().getName());
		}
		Object font = Minecraft.getInstance().font;
		if (font == null) {
			return;
		}
		try {
			List<Layout> layouts = new ArrayList<>();
			for (int i = ENTRIES.size() - 1; i >= 0; i--) {
				Layout layout = layout(ENTRIES.get(i), screenHeight, now);
				if (layout != null) {
					layouts.add(layout);
				}
			}

			// 整体先单独占一层，保证通知压在所有界面内容之上。
			stratum(graphics);

			// 每条通知「底框 → 文字」紧挨着提交，绝不拆成两批。
			//
			// 这是整件事的关键。1.21.8 起 GUI 不再即时绘制，而是把每一笔攒进
			// GuiRenderState，由 findAppropriateNode() 决定它落到哪一层：
			//
			//   前一个元素的矩形 encompass 住当前矩形  →  up()，当前元素上浮一层
			//   否则                                   →  按矩形交集往 parent 方向退
			//
			// 原版的 drawStringWithBackdrop 正是靠「先 fill 底框、再 drawString 文字」
			// 这两步紧挨着提交来保证文字在上：文字的矩形必然被它自己的底框包围，
			// 于是上浮到色块之上。
			//
			// 反过来说，「所有底框一批、所有文字一批」是错的：画完最后一个底框后，
			// 第一个文字的矩形落在别的行、包围不了，导航就会把它退回更早的层，
			// 结果文字和别人的底框混排 —— 也就是看起来糊在一起。
			// 配置列表没这个问题，是因为它的底板是一整块大矩形，把所有行都包住了。
			//
			// 底框四边都留 {@link #BG_PAD} 的余量（原版 drawStringWithBackdrop 同款）：
			// 上浮判定用的是 ScreenRectangle.encompasses，必须让底框真的把文字框住，
			// 而文字矩形的边界由字形墨迹算出，未必正好等于 top + LINE_HEIGHT。
			for (Layout layout : layouts) {
				// 底框向左多吃 {@link #ACCENT_W}：那一段就是和信息条对齐的色带槽。
				int left = layout.x - BG_PAD - ACCENT_W;
				int right = layout.x + layout.width + BG_PAD;
				int top = layout.top - BG_PAD;
				int bottom = layout.top + LINE_HEIGHT + BG_PAD;
				if (layout.accent != 0) {
					// 设了强调色：槽里画色带，底框从槽右沿开始 —— 两块不重叠，
					// 底框仍然紧挨文字提交，1.21.8+ 的上浮判定照旧成立。
					fill.invoke(graphics, left, top, left + ACCENT_W, bottom,
							withAlpha(layout.accent, layout.alpha));
					fill.invoke(graphics, left + ACCENT_W, top, right, bottom,
							withAlpha(BG_COLOR, layout.alpha));
				} else {
					// 没设颜色：底框连槽一起铺满。左沿和信息条一样落在 0，
					// 文字左边距自然也就一致 —— 不需要再补一笔同色矩形。
					fill.invoke(graphics, left, top, right, bottom,
							withAlpha(BG_COLOR, layout.alpha));
				}
				drawString.invoke(graphics, font, layout.text, layout.x, layout.top,
						withAlpha(TEXT_COLOR, layout.alpha), false);
				batch(graphics);
			}
		} catch (Throwable t) {
			// 通知不是关键功能：跳过这一帧，但首次异常写日志，避免静默吞掉难排查。
			if (!renderFailedLogged) {
				renderFailedLogged = true;
				LOGGER.warn("[Smile's Lib Box] 通知渲染失败（后续不再重复输出）", t);
			}
		}
	}

	/** 计算一条通知的位置与淡入淡出；已完全透明则返回 null。 */
	private static Layout layout(Entry entry, int screenHeight, long now) throws Exception {
		float enter = easeOut(clamp01((now - entry.bornAt) / (float) ENTER_MS));
		float exit = entry.exitAt == 0L ? 0.0F
				: easeIn(clamp01((now - entry.exitAt) / (float) EXIT_MS));
		float alpha = enter * (1.0F - exit);
		if (alpha <= 0.01F) {
			return null;
		}
		float y = screenHeight - BOTTOM_MARGIN - LINE_HEIGHT - entry.slot * ROW_PITCH;
		int width = (int) fontWidth.invoke(Minecraft.getInstance().font, entry.text);
		int x = MARGIN - Math.round(exit * (width + MARGIN * 2 + 24));
		return new Layout(entry.text, x, Math.round(y), width, alpha, entry.accent);
	}

	/**
	 * 超出的立刻退场（滑出去）。
	 *
	 * <p>数量限制只跟「有没有在游戏里」有关，跟有没有开界面无关 —— 主菜单里也该能
	 * 正常叠几条通知，而不是一开界面就只剩一条。</p>
	 */
	private static void dropOverflow(long now) {
		int limit = MAX_ROWS;
		for (int i = limit; i < ENTRIES.size(); i++) {
			Entry e = ENTRIES.get(i);
			if (e.exitAt == 0L) {
				e.exitAt = now;
			}
		}
	}

	/**
	 * 进入新的一层（1.21.8+ 才有 {@code nextStratum()}；更早版本是无操作）。
	 *
	 * <p>这是「通知与界面文字混在一层」的根治手段：那一版之后 GUI 不再即时绘制，
	 * 而是把每一笔攒成渲染状态再统一提交，同层内文字与色块会按提交顺序交错。
	 * 通知要压在所有界面内容之上，就必须自己起一层。</p>
	 *
	 * <p><b>必须把 graphics 实例传进去</b>：{@code nextStratum()} 是实例方法
	 * （内部是 {@code this.guiRenderState.nextStratum()}），以前写成
	 * {@code invoke(null)} 会抛 {@code NullPointerException}，被下面的
	 * {@code catch (Throwable)} 吞掉 —— 于是「调了但没生效」，症状就是怎么调
	 * 都提不上去、通知始终和界面文字糊在同一层。这类静默失败最容易骗人，
	 * 所以这里也让失败至少打一条日志。</p>
	 */
	private static void stratum(Object graphics) {
		if (nextStratum == null || graphics == null) {
			return;
		}
		try {
			nextStratum.invoke(graphics);
		} catch (Throwable t) {
			if (!stratumFailedLogged) {
				stratumFailedLogged = true;
				LOGGER.warn("[Smile's Lib Box] 通知分层失败，将退化为同层绘制", t);
			}
		}
	}

	/**
	 * 把这一批顶点提交掉，保证后面的内容压在它之上。
	 *
	 * <p>1.20.1 ~ 1.21.5 的 {@code GuiGraphics} 有 {@code flush()}；1.21.8 起改成
	 * 「提交渲染状态、由渲染器统一画」，没有这个方法 —— 那种情况下批次顺序本来就由
	 * 提交顺序决定，不需要（也无法）手动 flush，所以这里找不到方法就直接跳过。</p>
	 */
	private static void batch(Object graphics) {
		if (flush == null) {
			return;
		}
		try {
			flush.invoke(graphics);
		} catch (Throwable ignored) {
			// 提交失败也不影响后续帧：通知是锦上添花
		}
	}

	/** 把 ARGB 颜色的 alpha 乘上 {@code factor}（0~1），用来做淡入淡出。 */
	private static int withAlpha(int argb, float factor) {
		int alpha = (argb >>> 24) & 0xFF;
		int scaled = Math.max(0, Math.min(255, Math.round(alpha * clamp01(factor))));
		return (scaled << 24) | (argb & 0x00FFFFFF);
	}

	/** 按方法名 + 精确参数类型找一次，之后一直用缓存。 */
	private static void resolveReflection(Object graphics) {
		if (reflectionResolved) {
			return;
		}
		reflectionResolved = true;
		Class<?> type = graphics.getClass();
		// 必须精确匹配 fill(int,int,int,int,int)：GuiGraphics 还有个
		// fill(RenderType,int,int,int,int) 同为 5 参数，模糊匹配会命中它，
		// 用 5 个 int 调用时抛 IllegalArgumentException 被吞掉，背景就画不出来。
		fill = findMethod(type, "fill", "fill", void.class,
				int.class, int.class, int.class, int.class, int.class);
		// drawString(Font, Component, int, int, int, boolean)：第二参在 1.20.1 是
		// Component，其它版本可能是 FormattedText，用「接受 Component 的超类型」匹配。
		// 26.2 把 drawString 改名成 text（GuiGraphicsExtractor），所以两个名字都试。
		drawString = findAcceptingComponent(type, "drawString", int.class,
				new Class<?>[] { null, Component.class, int.class, int.class, int.class, boolean.class });
		if (drawString == null) {
			drawString = findAcceptingComponent(type, "text", int.class,
					new Class<?>[] { null, Component.class, int.class, int.class, int.class, boolean.class });
		}
		flush = findMethod(type, "flush", "flush", void.class);
		nextStratum = findMethod(type, "nextStratum", "nextStratum", void.class);
		Class<?> font = Minecraft.getInstance().font.getClass();
		// width(FormattedText)I / width(Component)I 都接受 Component，不能用
		// Component.isAssignableFrom(实际) 判断——那是反方向，会匹配失败让整条通知消失。
		fontWidth = findAcceptingComponent(font, "width", int.class,
				new Class<?>[] { Component.class });
	}

	/**
	 * 按可读名找方法，找不到就退回「运行时名字」再找一次。
	 *
	 * <p>这是个容易被忽略的坑：代码里的 {@code client.screen} 这类<b>类型引用</b>
	 * 会被 Loom 在编译期 remap 成 intermediary，但<b>字符串常量不会</b>。
	 * 所以 {@code find(type, "fill", ...)} 在开发环境（yarn 名）能找到，
	 * 到了玩家装的正式包里方法叫 {@code method_25294}，同一个调用就永远返回 null
	 * —— 表现为「开发者这儿好好的，发布版什么都不显示」，而且异常是被吞掉的。</p>
	 *
	 * <p>这里用 Fabric 的 {@link net.fabricmc.loader.api.MappingResolver} 把可读名
	 * 翻成当前运行期的真名再找一次。映射器拿不到（极早期或非 Fabric 环境）就只试原名。</p>
	 */
	private static Method findMethod(Class<?> type, String readable, String official,
			Class<?> returnType, Class<?>... params) {
		Method direct = find(type, readable, returnType, params);
		if (direct != null) {
			return direct;
		}
		String mapped = mapMethodName(type, readable, params);
		if (mapped != null && !mapped.equals(readable)) {
			return find(type, mapped, returnType, params);
		}
		return null;
	}

	/**
	 * 把可读方法名翻成当前运行期的名字；查不到就返回 {@code null}。
	 *
	 * <p>描述符必须按参数表真实拼出来 —— 映射器是按「类 + 名 + 描述符」三元组查表的，
	 * 描述符对不上会返回原名，等于白查。</p>
	 */
	private static String mapMethodName(Class<?> owner, String readable, Class<?>[] params) {
		try {
			net.fabricmc.loader.api.MappingResolver resolver =
					net.fabricmc.loader.api.FabricLoader.getInstance().getMappingResolver();
			String runtime = resolver.getCurrentRuntimeNamespace();
			if (runtime == null || runtime.isEmpty() || "named".equals(runtime)) {
				// 已经是可读名（开发环境），原样返回即可，不必再查
				return readable;
			}
			String ownerName = resolver.unmapClassName(runtime, owner.getName());
			StringBuilder desc = new StringBuilder("(");
			for (Class<?> param : params) {
				desc.append(descriptorOf(param));
			}
			desc.append(")V");
			return resolver.mapMethodName(runtime, ownerName, readable, desc.toString());
		} catch (Throwable ignored) {
			return null;
		}
	}

	/** 参数类型的 JVM 描述符；{@code null}（通配位）按 Object 处理，只用于查表。 */
	private static String descriptorOf(Class<?> type) {
		Class<?> actual = type == null ? Object.class : type;
		if (actual.isPrimitive()) {
			if (actual == int.class) {
				return "I";
			}
			if (actual == boolean.class) {
				return "Z";
			}
			if (actual == float.class) {
				return "F";
			}
			if (actual == double.class) {
				return "D";
			}
			if (actual == long.class) {
				return "J";
			}
			if (actual == short.class) {
				return "S";
			}
			if (actual == byte.class) {
				return "B";
			}
			if (actual == char.class) {
				return "C";
			}
			return "V";
		}
		return "L" + actual.getName().replace('.', '/') + ";";
	}

	/** 找 public 方法，参数类型必须逐个精确相等。null 表示该位任意。 */
	private static Method find(Class<?> type, String name, Class<?> returnType, Class<?>... params) {
		for (Method method : type.getMethods()) {
			if (!method.getName().equals(name) || method.getParameterCount() != params.length) {
				continue;
			}
			if (returnType != null && method.getReturnType() != returnType) {
				continue;
			}
			Class<?>[] actual = method.getParameterTypes();
			boolean ok = true;
			for (int i = 0; i < params.length; i++) {
				if (params[i] != null && params[i] != actual[i]) {
					ok = false;
					break;
				}
			}
			if (ok) {
				return method;
			}
		}
		return null;
	}

	/**
	 * 同 {@link #find}，但参数位写成 {@link Component} 时允许实际参数是它的超类型
	 * （如 1.20.1 的 {@code width(FormattedText)}）。方向必须是
	 * {@code actual.isAssignableFrom(Component)}，写反会让 fontWidth 解析为 null。
	 */
	private static Method findAcceptingComponent(Class<?> type, String name, Class<?> returnType,
			Class<?>[] shape) {
		for (Method method : type.getMethods()) {
			if (!method.getName().equals(name) || method.getParameterCount() != shape.length) {
				continue;
			}
			if (returnType != null && method.getReturnType() != returnType) {
				continue;
			}
			Class<?>[] actual = method.getParameterTypes();
			boolean ok = true;
			for (int i = 0; i < shape.length; i++) {
				if (shape[i] == null) {
					continue;
				}
				if (shape[i] == Component.class) {
					if (!actual[i].isAssignableFrom(Component.class)) {
						ok = false;
						break;
					}
				} else if (shape[i] != actual[i]) {
					ok = false;
					break;
				}
			}
			if (ok) {
				return method;
			}
		}
		return null;
	}

	private static float clamp01(float t) {
		return t < 0.0F ? 0.0F : (t > 1.0F ? 1.0F : t);
	}

	private static float easeOut(float t) {
		float inv = 1.0F - t;
		return 1.0F - inv * inv * inv;
	}

	private static float easeIn(float t) {
		return t * t * t;
	}

	/** 一帧内算好的绘制布局。 */
	private static final class Layout {
		final Component text;
		final int x;
		final int top;
		final int width;
		final float alpha;
		/** 左侧色带颜色；0 表示没设颜色 —— 槽里不画色带，露出底框。 */
		final int accent;

		Layout(Component text, int x, int top, int width, float alpha, int accent) {
			this.text = text;
			this.x = x;
			this.top = top;
			this.width = width;
			this.alpha = alpha;
			this.accent = accent;
		}
	}

	/** 一条通知；下标 0 = 最新。 */
	private static final class Entry {
		final Component text;
		final long bornAt;
		final long expiresAt;
		/** 左侧强调色；0 = 没设，左边那格用底框填满（左边距与信息条一致）。 */
		final int accent;
		long exitAt;
		float slot;
		float slotTarget;

		Entry(Component text, long now, long duration, int accent) {
			this.text = text;
			this.bornAt = now;
			this.expiresAt = now + duration;
			this.accent = accent;
		}
	}
}
