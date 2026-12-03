package smile_libbox.api.notify;

import net.minecraft.network.chat.Component;

/**
 * 跨 mod 通用的左下角通知栈：多个 mod 共用同一叠提示、同一种入场/退场动画。
 *
 * <p>使用方<b>不碰任何渲染 API</b>：只把要说的话（可以带 {@code §} 颜色码的
 * {@link Component}）和停留时长交给这里，由库在每帧末尾统一画在所有界面之上。
 * 渲染入口由库自己的 mixin 调用，使用方无需注册事件或改投影矩阵。
 *
 * <p>库缺失时的兜底由使用方负责——典型做法是退回原版 actionbar
 * （{@code player.displayClientMessage(text, true)}）。
 *
 * <h2>行为</h2>
 * <ul>
 *   <li>新消息在最下方进场（上浮 + 淡入，先快后慢），把已有的消息往上顶；</li>
 *   <li>停留 {@code durationMs} 后向左滑出（先慢后快）+ 淡出；</li>
 *   <li>同时最多 5 条，第 6 条在第 6 行直接滑出；</li>
 *   <li>{@link #show} <b>不按文字去重</b>：快速连来的消息全部叠成一列。</li>
 * </ul>
 */
public final class Notifications {
	private static Backend backend;

	private Notifications() {
	}

	/** 由库在客户端初始化时安装；重复安装以最后一次为准。 */
	public static void install(Backend backend) {
		Notifications.backend = backend;
	}

	/** 库可用（backend 已安装）时为 true。使用方据此决定是否走 actionbar 兜底。 */
	public static boolean available() {
		return backend != null;
	}

	/** 推一条通知。{@code durationMs <= 0} 时用库的默认值（4000ms）。 */
	public static void show(Component text, int durationMs) {
		if (backend != null && text != null) {
			backend.show(text, durationMs);
		}
	}

	/** 清空当前所有通知（退出世界时调用）。 */
	public static void clear() {
		if (backend != null) {
			backend.clear();
		}
	}

	/** 供库内部的渲染 mixin 调用：画这一帧。 */
	public static void render(Object graphics, int screenWidth, int screenHeight) {
		if (backend != null) {
			backend.render(graphics, screenWidth, screenHeight);
		}
	}

	/**
	 * 渲染后端：由库按目标游戏版本编译实现。
	 *
	 * <p>{@code graphics} 故意声明成 {@link Object}——各版本 GuiGraphics 的类名与
	 * 方法签名不完全一致，实现里用探测式调用，使用方永远看不到这些差异。
	 */
	public interface Backend {
		void show(Component text, int durationMs);

		void clear();

		void render(Object graphics, int screenWidth, int screenHeight);
	}
}
