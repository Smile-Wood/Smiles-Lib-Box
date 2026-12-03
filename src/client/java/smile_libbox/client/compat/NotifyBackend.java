package smile_libbox.client.compat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import smile_libbox.api.notify.Notifications;

/**
 * {@link Notifications} 的渲染后端：左下角通知栈 + 动画，按每个游戏版本编译。
 *
 * <p>绘制全部走<b>探测式反射</b>：{@code GuiGraphics#fill} / {@code drawString} /
 * {@code flush} 这些方法的名字一二十年没变，但参数表在各版本间微调过，
 * 这里按「方法名 + 参数形状」找一次然后缓存，调用方完全不接触版本相关类型。
 * 找不到某个方法时只跳过绘制、不抛异常——通知是锦上添花，不能把游戏搞崩。
 */
public final class NotifyBackend implements Notifications.Backend {
	/** 距左下角的边距（GUI 像素）。 */
	private static final int MARGIN = 4;
	private static final int LINE_HEIGHT = 9;
	private static final int ROW_PITCH = 11;
	/**
	 * 近实色黑底：通知画在整帧末尾，底下的聊天框/hotbar 文字已经在画面上，
	 * 50% 半透明只会把底字压成灰色、和通知文字糊在一起。0xE0 保留一点
	 * 半透明感，同时足够盖住底层亮色文字。
	 */
	private static final int BG_COLOR = 0xE0000000;
	private static final int TEXT_COLOR = 0xFFFFFFFF;

	private static final long DWELL_MS = 4000L;
	private static final long ENTER_MS = 220L;
	private static final long EXIT_MS = 300L;
	private static final int MAX_ROWS = 5;
	private static final float SLOT_TAU_MS = 45.0F;

	private static final List<Entry> ENTRIES = new ArrayList<>();
	private static long lastFrameAt;

	/** 反射方法缓存：null = 该版本上没找到，跳过对应绘制。 */
	private static Method fill;
	private static Method drawString;
	private static Method flush;
	private static Method shaderColor;
	private static Method fontWidth;
	private static boolean reflectionResolved;

	private NotifyBackend() {
	}

	/** 由客户端入口创建（类本身无状态，实例只是给门面一个持有者）。 */
	public static NotifyBackend create() {
		return new NotifyBackend();
	}

	@Override
	public void show(Component text, int durationMs) {
		if (text == null) {
			return;
		}
		long now = System.currentTimeMillis();
		Entry entry = new Entry(text, now, durationMs <= 0 ? DWELL_MS : durationMs);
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
		if (fill == null || drawString == null || flush == null) {
			return;
		}
		Object font = Minecraft.getInstance().font;
		if (font == null) {
			return;
		}
		try {
			shade(1.0F);
			// 从最旧往最新画：动画交叠时新的压在上面。
			for (int i = ENTRIES.size() - 1; i >= 0; i--) {
				draw(graphics, font, ENTRIES.get(i), screenHeight, now);
			}
			shade(1.0F);
		} catch (Throwable ignored) {
			// 通知不是关键功能：任何反射异常都静默跳过这一帧。
		}
	}

	/** 画一条消息。 */
	private static void draw(Object graphics, Object font, Entry entry, int screenHeight, long now)
			throws Exception {
		float enter = easeOut(clamp01((now - entry.bornAt) / (float) ENTER_MS));
		float exit = entry.exitAt == 0L ? 0.0F
				: easeIn(clamp01((now - entry.exitAt) / (float) EXIT_MS));
		float alpha = enter * (1.0F - exit);
		if (alpha <= 0.01F) {
			return;
		}
		float y = screenHeight - MARGIN - LINE_HEIGHT - entry.slot * ROW_PITCH
				+ (1.0F - enter) * ROW_PITCH * 0.9F;
		int width = (int) fontWidth.invoke(font, entry.text);
		int x = MARGIN - Math.round(exit * (width + MARGIN * 2 + 24));
		int top = Math.round(y);

		// ColorModulator 是片元阶段统一乘的：黑底、白字、红字一起淡。
		shade(alpha);
		fill.invoke(graphics, x - 2, top - 2, x + width + 2, top + LINE_HEIGHT, BG_COLOR);
		drawString.invoke(graphics, font, entry.text, x, top, TEXT_COLOR, false);
		flush.invoke(graphics);
		shade(1.0F);
	}

	/** 让第 6 条及以后的立刻退场（它们会在第 6 行滑出去）。 */
	private static void dropOverflow(long now) {
		for (int i = MAX_ROWS; i < ENTRIES.size(); i++) {
			Entry e = ENTRIES.get(i);
			if (e.exitAt == 0L) {
				e.exitAt = now;
			}
		}
	}

	/** RenderSystem.setShaderColor(1,1,1,alpha)：找不到就把颜色当无操作。 */
	private static void shade(float alpha) {
		if (shaderColor == null) {
			return;
		}
		try {
			shaderColor.invoke(null, 1.0F, 1.0F, 1.0F, alpha);
		} catch (Throwable ignored) {
		}
	}

	/** 按方法名 + 参数形状找一次，之后一直用缓存。 */
	private static void resolveReflection(Object graphics) {
		if (reflectionResolved) {
			return;
		}
		reflectionResolved = true;
		Class<?> type = graphics.getClass();
		fill = find(type, "fill", 5, int.class, void.class);
		drawString = find(type, "drawString", 6, Component.class, int.class);
		flush = find(type, "flush", 0, null, void.class);
		Class<?> font = Minecraft.getInstance().font.getClass();
		fontWidth = find(font, "width", 1, Component.class, int.class);
		try {
			shaderColor = Class.forName("com.mojang.blaze3d.systems.RenderSystem")
					.getMethod("setShaderColor", float.class, float.class, float.class, float.class);
		} catch (Throwable ignored) {
			shaderColor = null;
		}
	}

	/** 找 public 方法：参数个数匹配、至少一个参数类型匹配、返回类型匹配。 */
	private static Method find(Class<?> type, String name, int arity, Class<?> mustHave,
			Class<?> returnType) {
		for (Method method : type.getMethods()) {
			if (!method.getName().equals(name) || method.getParameterCount() != arity) {
				continue;
			}
			if (returnType != null && method.getReturnType() != returnType) {
				continue;
			}
			if (mustHave != null) {
				boolean hit = false;
				for (Class<?> param : method.getParameterTypes()) {
					if (param.isAssignableFrom(mustHave)) {
						hit = true;
						break;
					}
				}
				if (!hit) {
					continue;
				}
			}
			return method;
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

	/** 一条通知；下标 0 = 最新。 */
	private static final class Entry {
		final Component text;
		final long bornAt;
		final long expiresAt;
		long exitAt;
		float slot;
		float slotTarget;

		Entry(Component text, long now, long duration) {
			this.text = text;
			this.bornAt = now;
			this.expiresAt = now + duration;
		}
	}
}
