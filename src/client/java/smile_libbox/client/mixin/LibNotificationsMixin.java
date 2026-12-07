package smile_libbox.client.mixin;

import net.minecraft.client.Minecraft;
//? if <26.2 {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.gui.Gui;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import smile_libbox.api.notify.Notifications;

/**
 * 在 HUD 渲染结束后画通知栈 —— 负责「游戏内、没有打开界面」这一种情形。
 *
 * <p>有界面时（含主菜单）由 LibNotificationsScreenMixin 负责，两者分工不重叠：
 * 原版只在没有界面时才会渲染 HUD，所以这里天然就是「纯游戏内」，
 * 不会和界面那条路径叠影。</p>
 *
 * <p>为什么挂在 HUD 而不是帧末的 GameRenderer：HUD 渲染时 GUI 投影矩阵已经是好的，
 * 直接按 GUI 坐标画即可；挂在帧末则要自己搭一套正交投影，还容易和模组包
 * （如 Iris）抢矩阵状态。少碰底层也就少一类兼容问题。</p>
 *
 * <p>26.2 把渲染改成「先抽取渲染状态、再统一提交」，HUD 不再接收 GuiGraphics，
 * 那个版本没有可用的注入点（编译成空 mixin，运行时也被插件禁用）。</p>
 */
@Mixin(Gui.class)
public abstract class LibNotificationsMixin {

	//? if <1.21.1 {
	@Inject(method = "render", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
		if (clientReady() && graphics != null) {
			Notifications.render(graphics, Minecraft.getInstance().getWindow().getGuiScaledWidth(),
					Minecraft.getInstance().getWindow().getGuiScaledHeight());
		}
	}
	//?}

	//? if >=1.21.1 && <26.2 {
	/*@Inject(method = "render", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics,
			net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
		if (clientReady() && graphics != null) {
			Notifications.render(graphics, Minecraft.getInstance().getWindow().getGuiScaledWidth(),
					Minecraft.getInstance().getWindow().getGuiScaledHeight());
		}
	}
	*///?}

	/**
	 * 这一帧该不该画：库可用、没隐藏 HUD、也没有打开界面。
	 *
	 * <p>26.2 的 {@code Gui} 同时是界面容器，{@code screen()} 挂在它身上，
	 * {@code options.hideGui} 也已移走 —— 那部分判断放在下面的条件块里。</p>
	 */
	private static boolean clientReady() {
		if (!Notifications.available()) {
			return false;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.options == null) {
			return false;
		}
		//? if <26.2 {
		return !client.options.hideGui && client.screen == null;
		//?} else {
		/*return false;
		*///?}
	}
}
