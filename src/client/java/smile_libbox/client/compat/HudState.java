package smile_libbox.client.compat;

import net.minecraft.client.Minecraft;

/**
 * 原版 HUD 当前的可见性 —— 通知栈与信息条都靠它决定「这一帧该不该画」。
 *
 * <p>判据只有一条：<b>原版 HUD 能渲染，我们就渲染；原版 HUD 被藏起来，我们也藏</b>。
 * 玩家按 F1 清屏时，原版把整个 HUD 收掉，我们这两个元件也就跟着消失，
 * 让画面真的干净；松开 F1 立刻回来，不需要任何额外状态。</p>
 *
 * <p>别看错成「有没有打开界面」：打开聊天框、背包时原版 HUD 仍在渲染，
 * 那时信息条也该在。两件事是独立的，所以分成两个方法。</p>
 */
public final class HudState {

	private HudState() {
	}

	/** 原版 HUD 是否被 F1 藏起来了。 */
	public static boolean hidden() {
		Minecraft client = Minecraft.getInstance();
		if (client == null) {
			return true;
		}
		//? if <26.2 {
		return client.options == null || client.options.hideGui;
		//?} else {
		/*// 26.2 把 hideGui 挪进了 Hud 自己（Hud#isHidden），不再挂在 Options 上
		return client.gui == null || client.gui.hud == null || client.gui.hud.isHidden();
		*///?}
	}

	/** 当前是否打开了界面（含聊天框这类半透明界面）。 */
	public static boolean screenOpen() {
		Minecraft client = Minecraft.getInstance();
		if (client == null) {
			return false;
		}
		//? if <26.2 {
		return client.screen != null;
		//?} else {
		/*return client.gui != null && client.gui.screen() != null;
		*///?}
	}
}
