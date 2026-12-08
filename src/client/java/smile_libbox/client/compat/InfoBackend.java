package smile_libbox.client.compat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import smile_libbox.api.hud.Info;

/**
 * {@link Info} 的渲染后端：把左下／右下那条窄栏画到 HUD 上。
 *
 * <h2>几个刻意的取舍</h2>
 *
 * <p><b>只用原版尺寸常量，不读 GUI 内部状态。</b>「屏幕边缘 → 原版快捷栏」这段
 * 距离并不需要反射去问 {@code Gui}：原版快捷栏固定 182×22 且水平居中，
 * 所以左侧可用宽度恒等于 {@code (guiWidth - 182) / 2}。这个算法在九个版本上完全
 * 一致，也不会因为某个版本把快捷栏挪进别的类而失效。</p>
 *
 * <p><b>宽度硬钳，不撑不缩。</b>使用方给的宽度只是<b>上限</b>：实际取
 * {@code min(上限, 可用宽度 - reserve - 边距)}。钳小之后内容靠折叠消化，
 * 绝不会压到快捷栏或别的模组 HUD。</p>
 *
 * <p><b>内容刷新只向上滚。</b>不逐项错峰、不左右平移、不伸缩宽度 —— 位置稳定，
 * 只有内容在换。{@code change} 换图标干脆不走这个动画（换图标本身不该闪）。</p>
 *
 * <p><b>物品用反射画。</b>{@code renderItem} 的参数表在 1.20.1 ~ 26.2 之间改过
 * 三次（有没有 {@code LivingEntity} / {@code Level} / {@code seed}），
 * 按「方法名 + 参数个头」找一次缓存，找不到就退化成画文字，
 * 一条 HUD 不该因为版本差异崩掉。</p>
 */
public final class InfoBackend implements Info.Backend {
	private static final Logger LOGGER = LoggerFactory.getLogger("smile_libbox/InfoBackend");

	/** 原版快捷栏宽度；它与「屏幕边缘 → 快捷栏」这段距离决定了宽度上限。 */
	private static final int HOTBAR_WIDTH = 182;
	/** 条与屏幕边缘的留白。 */
	private static final int MARGIN = 4;
	/** 单行高度：要容得下 16×16 的物品图标。 */
	private static final int ROW_H = 18;
	/** 物品格边长（原版物品图标就是 16×16，直接用原生尺寸最清晰）。 */
	private static final int CELL = 16;
	/** 元素之间的水平间距。 */
	private static final int GAP = 2;
	/** 条内左右内边距。 */
	private static final int PAD_X = 3;
	/** 左侧色带宽（挂着哪个模组的标识色）。 */
	private static final int ACCENT_W = 2;
	/** 距屏幕底部的距离：抬到版本文本之上，也不和快捷栏抢位置。 */
	private static final int BOTTOM = 6;

	private static final int BG_COLOR = 0xE0000000;
	private static final int ACCENT_COLOR = 0xFF4DA3FF;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int CHIP_BG = 0x33FFFFFF;

	/** 向上滚一格用的时长。 */
	private static final long SCROLL_MS = 180L;

	private static final List<Info> BARS = new ArrayList<>();

	private static Method fill;
	private static Method drawString;
	private static Method flush;
	private static Method nextStratum;
	private static Method fontWidth;
	private static Method renderItem;
	private static Method renderItemWithEntity;
	private static boolean reflectionResolved;
	private static boolean failedLogged;

	public static InfoBackend create() {
		return new InfoBackend();
	}

	private InfoBackend() {
	}

	@Override
	public void attach(Info bar) {
		if (bar != null && !BARS.contains(bar)) {
			BARS.add(bar);
		}
	}

	@Override
	public void invalidate(Info bar) {
		// 布局是每帧现算的，这里不需要做任何缓存失效
	}

	@Override
	public boolean sameResource(Object a, Object b) {
		if (a == b) {
			return true;
		}
		if (a == null || b == null) {
			return false;
		}
		if (a instanceof ItemStack left && b instanceof ItemStack right) {
			// 按种类比：数量变化不该被当成「新的资源」，否则每捡一个就滚一次
			return left.getItem() == right.getItem();
		}
		return a.equals(b);
	}

	@Override
	public void render(Object graphics, int screenWidth, int screenHeight) {
		if (graphics == null || BARS.isEmpty()) {
			return;
		}
		long now = System.currentTimeMillis();
		resolveReflection(graphics);

		try {
			boolean any = false;
			for (Info bar : BARS) {
				if (bar.isVisible()) {
					any = true;
					break;
				}
			}
			if (!any) {
				return;
			}

			stratum(graphics);
			for (Info bar : BARS) {
				if (!bar.isVisible()) {
					continue;
				}
				drawBar(graphics, bar, screenWidth, screenHeight, now);
			}
			batch(graphics);
		} catch (Throwable t) {
			if (!failedLogged) {
				failedLogged = true;
				LOGGER.warn("[Smile's Lib Box] 信息条渲染失败（后续不再重复输出）", t);
			}
		}
	}

	// ------------------------------------------------------------------ 绘制

	private void drawBar(Object graphics, Info bar, int screenWidth, int screenHeight, long now)
			throws Exception {
		Minecraft client = Minecraft.getInstance();
		Object font = client.font;
		if (font == null) {
			return;
		}

		int usable = (screenWidth - HOTBAR_WIDTH) / 2 - bar.reserve() - MARGIN;
		int width = Math.min(bar.width(), Math.max(40, usable));
		int x = MARGIN;
		int y = screenHeight - BOTTOM - ROW_H;

		boolean right = bar.anchor() == Info.Anchor.RIGHT;
		if (right) {
			x = screenWidth - MARGIN - width;
		}

		// 底框 + 色带（色带始终贴屏幕外侧：左锚贴左、右锚贴右）
		fill.invoke(graphics, x, y, x + width, y + ROW_H, BG_COLOR);
		if (right) {
			fill.invoke(graphics, x + width - ACCENT_W, y, x + width, y + ROW_H, ACCENT_COLOR);
		} else {
			fill.invoke(graphics, x, y, x + ACCENT_W, y + ROW_H, ACCENT_COLOR);
		}

		// 内容：先算好这一帧所有元素相对内容区的坐标，再统一画
		List<Cell> cells = layout(bar, font, width - ACCENT_W - PAD_X * 2, now);

		// 向上滚一格：整行自下而上补位。变化后 SCROLL_MS 内做一次缓出。
		float offset = 0.0F;
		float alpha = 1.0F;
		long since = now - bar.lastChangeAt();
		if (since >= 0 && since < SCROLL_MS) {
			float t = since / (float) SCROLL_MS;
			float ease = 1.0F - (float) Math.pow(1.0F - t, 3.0);
			offset = (1.0F - ease) * ROW_H;
			alpha = ease;
		}

		int contentX = right ? (x + ACCENT_W + PAD_X) : (x + ACCENT_W + PAD_X);
		int baseY = y + (ROW_H - CELL) / 2 + Math.round(offset);
		for (Cell cell : cells) {
			int cx = contentX + cell.left;
			drawCell(graphics, font, cell, cx, baseY, alpha);
		}
	}

	/** 把一个资源画出来：物品走 renderItem，其它当文字。 */
	private void drawCell(Object graphics, Object font, Cell cell, int x, int y, float alpha)
			throws Exception {
		if (cell.item != null && renderItem != null) {
			// 物品自带颜色，不参与淡入淡出（改 alpha 要开混合，代价不值）
			renderItem.invoke(graphics, cell.item, x, y);
			return;
		}
		if (cell.chip) {
			// …+N 给一层底，数字才在深色底框上分得清
			fill.invoke(graphics, x - 2, y + 2, x + cell.width, y + CELL - 2,
					withAlpha(CHIP_BG, alpha));
		}
		int color = withAlpha(TEXT_COLOR, alpha);
		int textY = cell.chip ? y + 5 : y + (CELL - 8) / 2 + 1;
		drawString.invoke(graphics, font, cell.text, cell.chip ? x : x, textY, color, false);
	}

	/**
	 * 算出这一帧要画哪些元素、各自的横向位置（相对内容区左边界）。
	 *
	 * <p>布局规则（与预览页一致）：</p>
	 * <ul>
	 *   <li>有文字：{@code [锚点资源][文字] …… [尾部资源][…+N]}</li>
	 *   <li>无文字：{@code [资源…][…+N]}</li>
	 *   <li>{@code …+N} 永远在该组尾部，涵盖锚点左边与尾部放不下的全部数量</li>
	 * </ul>
	 *
	 * <p>{@code feed} 模式下 {@link Info#L} / {@link Info#R} 把资源切成两组：
	 * 主组贴屏幕外侧（左锚贴左、右锚贴右），副组贴另一侧，互不干扰。
	 * 这正好覆盖「左边是主信息、右边是状态位」这种用法。</p>
	 *
	 * <p>右锚点不单独写一套布局：所有坐标先按「左锚」算好，最后整体水平镜像
	 * （{@code x' = inner - x - width}）。镜像一次比维护两套逻辑不易出错。</p>
	 */
	private List<Cell> layout(Info bar, Object font, int inner, long now) {
		List<Object> items = bar.items();
		if (items.isEmpty()) {
			return Collections.emptyList();
		}

		boolean textLive = bar.textVisible(now);
		int textRowIndex = textLive ? bar.textIndex() : -1;
		String text = textLive ? bar.text() : null;

		// 展开成 piece，并按 L/R 分组
		List<Piece> main = new ArrayList<>();
		List<Piece> oppo = new ArrayList<>();
		int mainAnchor = -1;
		int oppoAnchor = -1;
		int side = 0;
		for (int i = 0; i < items.size(); i++) {
			Object raw = items.get(i);
			if (raw == Info.L) {
				side = 0;
				continue;
			}
			if (raw == Info.R) {
				side = 1;
				continue;
			}
			Piece piece = pieceOf(raw, font);
			if (piece == null) {
				continue;
			}
			piece.index = i;
			if (side == 1) {
				if (i == textRowIndex) {
					oppoAnchor = oppo.size();
				}
				oppo.add(piece);
			} else {
				if (i == textRowIndex) {
					mainAnchor = main.size();
				}
				main.add(piece);
			}
		}

		// 文字只跟着锚点所在的那一组走；找不到锚点就落在主组第一位
		boolean textInOppo = text != null && oppoAnchor >= 0;
		boolean textInMain = text != null && !textInOppo;
		if (textInMain && mainAnchor < 0) {
			mainAnchor = main.isEmpty() ? -1 : 0;
		}

		// 副组先排：它贴着对侧，宽度要从主组可用空间里预先扣掉
		GroupGroup gOppo = groupLayout(oppo, oppoAnchor, textInOppo ? text : null, font, inner);
		int mainAvail = inner - (gOppo.width > 0 ? gOppo.width + GAP : 0);
		GroupGroup gMain = groupLayout(main, mainAnchor, textInMain ? text : null, font,
				Math.max(24, mainAvail));

		List<Cell> out = new ArrayList<>();
		// 主组贴外侧边缘
		for (Cell c : gMain.cells) {
			out.add(c);
		}
		// 副组贴另一侧
		int oppoOrigin = Math.max(0, inner - gOppo.width);
		for (Cell c : gOppo.cells) {
			c.left += oppoOrigin;
			out.add(c);
		}

		// 右锚点整体镜像
		if (bar.anchor() == Info.Anchor.RIGHT) {
			for (Cell c : out) {
				c.left = inner - c.left - c.width;
			}
		}
		return out;
	}

	/**
	 * 排一组资源：锚点当头，后面最多留 {@code KEEP_MAX} 个，其余折成尾部 …+N。
	 *
	 * <p>返回的 {@code cells} 里 {@code left} 是相对该组左边缘的坐标；
	 * 组本身由调用方决定贴哪一边。</p>
	 */
	private GroupGroup groupLayout(List<Piece> pieces, int anchorIdx, String text,
			Object font, int avail) {
		GroupGroup out = new GroupGroup();
		if (pieces.isEmpty()) {
			return out;
		}
		int anchor = anchorIdx >= 0 && anchorIdx < pieces.size() ? anchorIdx : 0;
		int tailCount = pieces.size() - anchor - 1;
		int keepMax = Math.min(KEEP_MAX, tailCount);

		for (int k = keepMax; k >= 0; k--) {
			int hidden = pieces.size() - 1 - k;

			List<Cell> cells = new ArrayList<>();
			int cursor = 0;

			// 锚点
			Piece ap = pieces.get(anchor);
			Cell anchorCell = cellOf(ap);
			anchorCell.left = cursor;
			cells.add(anchorCell);
			cursor += ap.width + GAP;

			// 文字紧跟在锚点后面
			if (text != null && !text.isEmpty()) {
				Cell tc = textCell(text, font);
				tc.left = cursor;
				cells.add(tc);
				cursor += tc.width + GAP;
			}

			// 尾部
			for (int i = 1; i <= k; i++) {
				Cell c = cellOf(pieces.get(anchor + i));
				c.left = cursor;
				cells.add(c);
				cursor += c.width + GAP;
			}

			int w = cursor - (cells.isEmpty() ? 0 : GAP);
			if (hidden > 0) {
				int chipW = chipWidth(hidden, font);
				w += GAP + chipW;
			}

			if (w <= avail || k == 0) {
				if (hidden > 0) {
					Cell chip = chipCell(hidden, font);
					chip.left = cursor;
					cells.add(chip);
					cursor += chip.width + GAP;
				}
				out.cells = cells;
				out.width = cursor - (cells.isEmpty() ? 0 : GAP);
				return out;
			}
		}
		return out;
	}

	private Cell cellOf(Piece p) {
		Cell c = new Cell();
		c.item = p.item;
		c.text = p.text;
		c.width = p.width;
		return c;
	}

	private Piece pieceOf(Object raw, Object font) {
		if (raw == null) {
			return null;
		}
		if (raw instanceof ItemStack stack) {
			if (stack.isEmpty()) {
				return null;
			}
			Piece p = new Piece();
			p.item = stack;
			p.width = CELL;
			return p;
		}
		String text;
		if (raw instanceof Component component) {
			text = component.getString();
		} else {
			text = String.valueOf(raw);
		}
		if (text.isEmpty()) {
			return null;
		}
		Piece p = new Piece();
		p.text = Component.literal(text);
		p.width = widthOf(font, p.text);
		return p;
	}

	private Cell textCell(String text, Object font) {
		Cell c = new Cell();
		c.text = Component.literal(text);
		c.width = widthOf(font, c.text);
		return c;
	}

	private Cell chipCell(int hidden, Object font) {
		Cell c = new Cell();
		c.text = Component.literal("…+" + hidden);
		c.width = chipWidth(hidden, font);
		c.chip = true;
		return c;
	}

	/** 尾部最多保留几个资源（异向保留的 1~3 个）。 */
	private static final int KEEP_MAX = 3;

	private int chipWidth(int hidden, Object font) {
		return widthOf(font, Component.literal("…+" + hidden)) + 4;
	}

	private int widthOf(Object font, Component text) {
		try {
			if (fontWidth != null) {
				return (int) fontWidth.invoke(font, text);
			}
		} catch (Throwable ignored) {
			// 量不出来就按字数估，宁可略宽也不要画出界
		}
		return text.getString().length() * 6;
	}

	// ------------------------------------------------------------------ 反射

	private static void resolveReflection(Object graphics) {
		if (reflectionResolved) {
			return;
		}
		reflectionResolved = true;
		Class<?> type = graphics.getClass();
		fill = find(type, "fill", void.class, int.class, int.class, int.class, int.class, int.class);
		drawString = findAcceptingComponent(type, "drawString", int.class,
				new Class<?>[] { null, Component.class, int.class, int.class, int.class, boolean.class });
		if (drawString == null) {
			// 26.2 把 drawString 改名成 text（GuiGraphicsExtractor）
			drawString = findAcceptingComponent(type, "text", int.class,
					new Class<?>[] { null, Component.class, int.class, int.class, int.class, boolean.class });
		}
		flush = find(type, "flush", void.class);
		nextStratum = find(type, "nextStratum", void.class);

		Minecraft client = Minecraft.getInstance();
		if (client != null && client.font != null) {
			Class<?> fontType = client.font.getClass();
			fontWidth = findAcceptingComponent(fontType, "width", int.class,
					new Class<?>[] { Component.class });
		}

		// 物品绘制：方法名跨版本改过两次
		//   1.20.x ~ 1.21.x : renderItem(ItemStack,int,int)
		//   26.2（GUI 拆成 GuiGraphicsExtractor）: item(ItemStack,int,int)
		// 另外 fakeItem 在不渲染附魔光效/冷却时更轻，优先用它（只有 26.2 有）。
		renderItem = find(type, "fakeItem", void.class, ItemStack.class, int.class, int.class);
		if (renderItem == null) {
			renderItem = find(type, "renderItem", void.class, ItemStack.class, int.class, int.class);
		}
		if (renderItem == null) {
			renderItem = find(type, "item", void.class, ItemStack.class, int.class, int.class);
		}
		if (renderItem == null) {
			renderItem = find(type, "renderFakeItem", void.class, ItemStack.class, int.class, int.class);
		}
	}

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

	private static void stratum(Object graphics) {
		if (nextStratum == null) {
			return;
		}
		try {
			nextStratum.invoke(graphics);
		} catch (Throwable ignored) {
			// 分层失败就同层画，只是可能被界面内容盖住
		}
	}

	private static void batch(Object graphics) {
		if (flush == null) {
			return;
		}
		try {
			flush.invoke(graphics);
		} catch (Throwable ignored) {
			// 提交失败不影响后续帧
		}
	}

	private static int withAlpha(int argb, float factor) {
		int alpha = (argb >>> 24) & 0xFF;
		int scaled = Math.max(0, Math.min(255, Math.round(alpha * clamp01(factor))));
		return (scaled << 24) | (argb & 0x00FFFFFF);
	}

	private static float clamp01(float t) {
		return t < 0.0F ? 0.0F : (t > 1.0F ? 1.0F : t);
	}

	/** 一个待排版的资源。 */
	private static final class Piece {
		ItemStack item;
		Component text;
		int width;
		int index;
	}

	/** 排版好的一组：贴哪一边由调用方决定。 */
	private static final class GroupGroup {
		List<Cell> cells = Collections.emptyList();
		int width;
	}

	/** 排好版的一个绘制单元。 */
	private static final class Cell {
		ItemStack item;
		Component text;
		int width;
		int left;
		boolean chip;
	}
}
