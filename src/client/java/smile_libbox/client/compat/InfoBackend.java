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
import smile_libbox.api.ui.UiText;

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
	/**
	 * 条与屏幕左右边缘的留白 —— <b>0 表示完全贴合边缘</b>。
	 *
	 * <p>贴边之后，色带就是屏幕上最外侧那道 2px 的线，条的底框也不必再为「离边缘
	 * 还有几像素」留一条缝，整条看起来是镶在屏幕角上的，而不是浮在画面里。</p>
	 *
	 * <p>同一个值也参与宽度上限的计算（可用宽度要扣掉它），所以贴边之后
	 * 可用宽度正好等于「屏幕边缘 → 原版快捷栏」那段距离，一像素都不浪费。</p>
	 */
	private static final int MARGIN = 0;
	/**
	 * 单行高度（GUI 缩放前的逻辑单位，实际屏幕像素是它乘以 GUI Scale）。
	 *
	 * <p>通知栈按 {@code NotifyBackend.BOTTOM_MARGIN} 抬到 {@code height - 18}，
	 * 底框下沿落在 {@code height - 16}。屏幕最下面这 16 个单位就都是信息条的地盘：
	 * 条高 14、贴底，于是</p>
	 *
	 * <pre>
	 *   通知底框下沿   height - 16
	 *   缝隙           2 单位       ← 就是这条缝
	 *   信息条          height - 14 ~ height
	 * </pre>
	 *
	 * <p>原本行高 16 时顶边正好顶在 {@code height - 16}，和通知底框严丝合缝地
	 * 贴在一起，两块深色底框连成一片，看起来像一坨。矮到 14 之后顶上让出 2 单位，
	 * 两条东西才分得开。</p>
	 *
	 * <p><b>图标跟着缩放，不裁切。</b>物品贴图是 16×16，比行高多 2，但没必要为这
	 * 2 个单位去裁掉图标四周的像素 —— {@code drawCell} 会把 pose 缩放
	 * {@link #ITEM_SCALE} 再画，图标整体缩到 14 见方、正好填满行高，四边完整。
	 * 逻辑单位缩了不代表看得糊：真正的屏幕像素是逻辑单位乘 GUI Scale，
	 * 3 倍缩放下 14 单位仍是 42 物理像素，比原版快捷栏里的图标清楚得多。</p>
	 */
	private static final int ROW_H = 14;
	/** 物品贴图的原始边长（16×16，见 {@link #ITEM_SCALE} 的推导）。 */
	private static final int CELL = 16;
	/**
	 * 物品绘制时的缩放比：让 16×16 的贴图正好落进 {@link #ROW_H} 高的行里。
	 *
	 * <p>用缩放而不是裁剪，是因为裁掉的是贴图四边本身 —— 方块类物品的边缘会被
	 * 削掉一圈，看起来像缺角。缩放虽然会重采样，但 0.875 的倍率在 2~4 倍 GUI
	 * 缩放下几乎看不出差别。</p>
	 */
	private static final float ITEM_SCALE = (float) ROW_H / (float) CELL;
	/** 原版字形高度（{@code Font.lineHeight} 是 9，实际墨迹高 8）。 */
	private static final int FONT_H = 8;
	/** 元素之间的水平间距。 */
	private static final int GAP = 2;
	/** 条内左右内边距。 */
	private static final int PAD_X = 2;
	/** 左侧色带宽（挂着哪个模组的标识色）。 */
	private static final int ACCENT_W = 2;
	/** 距屏幕底部的距离：直接贴底，占满通知栈让出来的缝。 */
	private static final int BOTTOM = 0;
	/** 能画出来的最小宽度：再窄就没有意义，直接不画，避免压到快捷栏。 */
	private static final int MIN_WIDTH = 24;

	/**
	 * 底框颜色：老版通知弹窗同款半透明黑。
	 *
	 * <p>原来是 {@code 0xE0000000}（88% 不透明），配上又宽又高的矩形，看上去
	 * 就是一块黑砖。信息条现在只包住内容（不再是一整条固定宽度的空盒子），
	 * 又只出现在游戏内，用回聊天框那种约 50% 的底就够读，背景也不会被糊掉。</p>
	 */
	private static final int BG_COLOR = 0x80000000;
	private static final int ACCENT_COLOR = 0xFF4DA3FF;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int CHIP_BG = 0x33FFFFFF;

	/** 向上滚一格用的时长。 */
	private static final long SCROLL_MS = 180L;

	private static final List<Info> BARS = new ArrayList<>();

	private static Method fill;
	private static Method drawString;
	private static Method fontWidth;
	private static Method renderItem;
	private static Method scissorOn;
	private static Method scissorOff;
	/** {@code GuiGraphics.pose()}；拿到就说明图标可以缩放而不是被裁。 */
	private static Method poseGet;
	private static Method posePush;
	private static Method posePop;
	private static Method poseTranslate;
	private static Method poseScale;
	/** 缩放参数要不要补第三个 0（PoseStack 是三参，Matrix3x2fStack 是两参）。 */
	private static boolean poseIs3d;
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

			// 刻意不另开一层、也不手动提交批次：它是 HUD 元件，要和原版 HUD
			// 同层同命 —— 同层意味着它按提交顺序排在本帧 HUD 之后，既压得住
			// HUD 内容，又不会像通知那样被单独提到一个更高的层上。
			// （通知必须自成一层的理由见 NotifyBackend，信息条没有那个需求。）
			for (Info bar : BARS) {
				if (!bar.isVisible()) {
					continue;
				}
				drawBar(graphics, bar, screenWidth, screenHeight, now);
			}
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

		// 宽度上限：先是使用方给的，再钳到「屏幕边缘 → 原版快捷栏」之内。
		// 贴边（MARGIN = 0）之后这段可用宽度就是全部余量，一个像素都不留给边距。
		int usable = (screenWidth - HOTBAR_WIDTH) / 2 - bar.reserve() - MARGIN;
		// 窄屏 / reserve 给太多时根本没有可放的地方：宁可整条不画，
		// 也不能用「至少 40」这种兜底反而压到快捷栏上。
		if (usable < MIN_WIDTH) {
			return;
		}
		int limit = Math.min(bar.width(), usable);
		int inner = Math.max(16, limit - ACCENT_W - PAD_X * 2);

		// 先排版，再按内容的实际宽度决定条有多长 —— 内容短条就短，
		// 不再是一条固定宽度、右边空一大块的盒子。
		List<Cell> cells = layout(bar, font, inner, now);
		int contentW = contentWidth(cells);
		if (contentW <= 0) {
			return;
		}

		boolean right = bar.anchor() == Info.Anchor.RIGHT;
		if (right) {
			// 右锚点：先在内容宽度内镜像，再把整条贴到屏幕右侧
			for (Cell cell : cells) {
				cell.left = contentW - cell.left - cell.width;
			}
		}

		int barW = ACCENT_W + PAD_X * 2 + contentW;
		// 极端情况下（只有一个超长的 …+N、或屏幕刚好卡在边界）内容本身可能比
		// 上限还宽一点点，这里再钳一次，保证条永远不会伸进快捷栏的地盘。
		if (barW > limit) {
			barW = limit;
		}
		int x = right ? screenWidth - MARGIN - barW : MARGIN;
		int y = screenHeight - BOTTOM - ROW_H;

		// 底框 + 色带（老版通知弹窗同款：只包住内容、半透明）
		fill.invoke(graphics, x, y, x + barW, y + ROW_H, BG_COLOR);
		if (right) {
			fill.invoke(graphics, x + barW - ACCENT_W, y, x + barW, y + ROW_H, ACCENT_COLOR);
		} else {
			fill.invoke(graphics, x, y, x + ACCENT_W, y + ROW_H, ACCENT_COLOR);
		}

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

		int contentX = x + ACCENT_W + PAD_X;
		// 传「这一行的顶边」，不是某个元素的基线：物品与文字高度不同，
		// 各自在 drawCell 里按自己的尺寸居中，才不会叠加偏移。
		int rowTop = y + Math.round(offset);

		// 一直裁到条的矩形之内，两个来源的溢出一起挡掉：
		//   ① 滚动时内容临时凸出（内容整体在纵向位移）
		//   ② 极端窄屏下内容比被钳过的条框还宽
		// 贴边之后这两点尤其要紧：漏出去的那一像素会直接落在屏幕边缘或压到快捷栏上。
		//
		// 图标走 pose 缩放时本来就画在行内，不用放宽；只有 pose 探测失败、退回
		// 原尺寸绘制时，16×16 的贴图才会上下各溢出 1，那时把裁剪区各放宽 1px，
		// 免得把图标四周削掉一圈。
		int clipPad = poseReady() ? 0 : 1;
		boolean clipped = beginClip(graphics, x, y - clipPad, x + barW, y + ROW_H + clipPad);
		try {
			for (Cell cell : cells) {
				drawCell(graphics, font, cell, contentX + cell.left, rowTop, alpha);
			}
		} finally {
			if (clipped) {
				endClip(graphics);
			}
		}
	}

	/** 开裁剪；该版本上没有对应方法就返回 false。 */
	private static boolean beginClip(Object graphics, int left, int top, int right, int bottom) {
		if (scissorOn == null) {
			return false;
		}
		try {
			// 参数是 (x1, y1, x2, y2)，不是 (x, y, w, h)——
			// 项目内 VersionedScreen 用的也是同一套语义。
			scissorOn.invoke(graphics, left, top, right, bottom);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	private static void endClip(Object graphics) {
		if (scissorOff == null) {
			return;
		}
		try {
			scissorOff.invoke(graphics);
		} catch (Throwable ignored) {
			// 关裁剪失败最多让内容多露一点，不影响后续帧
		}
	}

	/** 内容实际占的宽度（最右元素的右边界）。 */
	private static int contentWidth(List<Cell> cells) {
		int w = 0;
		for (Cell cell : cells) {
			w = Math.max(w, cell.left + cell.width);
		}
		return w;
	}

	/**
	 * 把一个资源画出来：物品走 renderItem（带缩放），其它当文字。
	 *
	 * @param rowTop 这一行的顶边（不含任何元素自身的偏移），各元素按自己的高度
	 *               在行内居中。物品靠 pose 缩到行高，不靠裁剪削边。
	 */
	private void drawCell(Object graphics, Object font, Cell cell, int x, int rowTop, float alpha)
			throws Exception {
		if (cell.item != null && renderItem != null) {
			// 物品自带颜色，不参与淡入淡出（改 alpha 要开混合，代价不值）
			// 缩放路线：缩到 ROW_H 见方后从 rowTop 起铺，正好填满整行；
			// 退路（拿不到 pose）：按原尺寸画，上下各溢出 1 由裁剪兜住。
			if (!itemScaled(graphics, cell.item, x, rowTop)) {
				renderItem.invoke(graphics, cell.item, x, rowTop + (ROW_H - CELL) / 2);
			}
			return;
		}
		if (cell.chip) {
			// …+N 给一层底，数字才在深色底框上分得清
			fill.invoke(graphics, x - 2, rowTop + 2, x + cell.width, rowTop + ROW_H - 2,
					withAlpha(CHIP_BG, alpha));
		}
		// 字形高 8，在行内垂直居中
		int textY = rowTop + (ROW_H - FONT_H) / 2;
		drawString.invoke(graphics, font, cell.text, x, textY, withAlpha(TEXT_COLOR, alpha), false);
	}

	/** pose 栈探测齐了，图标就能缩放绘制、不会被裁剪削边。 */
	private static boolean poseReady() {
		return poseGet != null && posePush != null && poseScale != null;
	}

	/**
	 * 用 pose 把物品缩到 {@link #ROW_H} 见方再画；pose 拿不到就返回 {@code false}，
	 * 由调用方按原尺寸直接画（宁可略微溢出，也不画不出来）。
	 *
	 * <p>顺序必须是「平移 → 缩放 → 在原点画」：贴图从左上角开始铺，先把目标位置
	 * 移过去、再缩放，图就落在 {@code (x, y)} 起、{@code ROW_H} 见方的框里。</p>
	 */
	private boolean itemScaled(Object graphics, Object item, int x, int y) throws Exception {
		if (!poseReady()) {
			return false;
		}
		Object stack = poseGet.invoke(graphics);
		if (stack == null) {
			return false;
		}
		posePush.invoke(stack);
		try {
			if (poseTranslate != null) {
				if (poseIs3d) {
					poseTranslate.invoke(stack, (float) x, (float) y, 0.0F);
				} else {
					poseTranslate.invoke(stack, (float) x, (float) y);
				}
			}
			if (poseIs3d) {
				poseScale.invoke(stack, ITEM_SCALE, ITEM_SCALE, 1.0F);
			} else {
				poseScale.invoke(stack, ITEM_SCALE, ITEM_SCALE);
			}
			renderItem.invoke(graphics, item, 0, 0);
			return true;
		} finally {
			if (posePop != null) {
				posePop.invoke(stack);
			}
		}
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
	 * <p>右锚点的镜像不在这里做：条的实际宽度要等 {@code contentWidth()} 量完才
	 * 知道，而镜像需要以「内容实际宽度」为基准。这里只负责算出相对内容区左边界
	 * 的坐标，镜像交给 {@code drawBar}。</p>
	 */
	private List<Cell> layout(Info bar, Object font, int inner, long now) {
		List<Object> items = bar.items();
		if (items.isEmpty()) {
			return Collections.emptyList();
		}

		boolean textLive = bar.textVisible(now);
		int textRowIndex = textLive ? bar.textIndex() : -1;
		UiText text = textLive ? bar.text() : null;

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

		// 右锚点的镜像不在这里做：条的实际宽度要等 contentWidth() 量完才知道，
		// 而「相对内容宽度镜像」必须用那个值，提前镜像会用错基准。
		return out;
	}

	/**
	 * 排一组资源：锚点当头，后面最多留 {@code KEEP_MAX} 个，其余折成尾部 …+N。
	 *
	 * <p>返回的 {@code cells} 里 {@code left} 是相对该组左边缘的坐标；
	 * 组本身由调用方决定贴哪一边。</p>
	 */
	private GroupGroup groupLayout(List<Piece> pieces, int anchorIdx, UiText text,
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
			// 占位宽 = 缩放后的实际宽度（ROW_H 见方），不是贴图原始的 16。
			// 用 CELL 会让每个图标后面多出 2 单位的空气，排出来的间距看着忽宽忽窄。
			p.width = ROW_H;
			return p;
		}
		// 资源本身也可以是 UiText（翻译键 / 带点击事件的 JSON）
		UiText text;
		if (raw instanceof UiText uiText) {
			text = uiText;
		} else if (raw instanceof Component component) {
			text = UiText.literal(component.getString());
		} else {
			text = UiText.literal(String.valueOf(raw));
		}
		if (text.isEmpty()) {
			return null;
		}
		Piece p = new Piece();
		p.text = VersionedScreen.toComponent(text);
		p.width = widthOf(font, p.text);
		return p;
	}

	/** 把 {@link UiText} 变成可绘制的 Cell：三种形态都交给 toComponent 落地。 */
	private Cell textCell(UiText text, Object font) {
		Cell c = new Cell();
		c.text = VersionedScreen.toComponent(text);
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

		// 裁剪：1.20.1 ~ 26.2 都是 enableScissor(x1,y1,x2,y2) / disableScissor()
		scissorOn = find(type, "enableScissor", void.class,
				int.class, int.class, int.class, int.class);
		scissorOff = find(type, "disableScissor", void.class);

		resolvePose(type, graphics);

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

	/**
	 * 解析 pose 栈：图标要缩到行高里，靠的就是它。
	 *
	 * <p>两套体系，只差方法名和 z 分量：</p>
	 * <ul>
	 *   <li>1.20.1 ~ 1.21.5 —— {@code com.mojang.blaze3d.vertex.PoseStack}：
	 *       {@code pushPose/popPose} + {@code translate(float,float,float)} /
	 *       {@code scale(float,float,float)}；</li>
	 *   <li>1.21.8 ~ 26.2 —— {@code org.joml.Matrix3x2fStack}：
	 *       {@code pushMatrix/popMatrix} + {@code translate(float,float)} /
	 *       {@code scale(float,float)}。</li>
	 * </ul>
	 *
	 * <p>先按三参探测，探不到再按两参，{@link #poseIs3d} 记住结果。</p>
	 */
	private static void resolvePose(Class<?> graphicsType, Object graphics) {
		poseGet = find(graphicsType, "pose", null);
		if (poseGet == null) {
			return;
		}
		Class<?> stack = poseGet.getReturnType();
		try {
			Object value = poseGet.invoke(graphics);
			if (value != null) {
				stack = value.getClass();
			}
		} catch (Throwable ignored) {
			// 拿不到实例就用声明类型，够探测方法名了
		}

		posePush = find(stack, "pushPose", null);
		posePop = find(stack, "popPose", null);
		if (posePush != null) {
			poseIs3d = true;
			poseTranslate = find(stack, "translate", null,
					float.class, float.class, float.class);
			poseScale = find(stack, "scale", null, float.class, float.class, float.class);
			return;
		}

		posePush = find(stack, "pushMatrix", null);
		posePop = find(stack, "popMatrix", null);
		poseIs3d = false;
		poseTranslate = find(stack, "translate", null, float.class, float.class);
		poseScale = find(stack, "scale", null, float.class, float.class);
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
