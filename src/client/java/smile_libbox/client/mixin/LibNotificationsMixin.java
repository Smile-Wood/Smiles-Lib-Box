package smile_libbox.client.mixin;

import net.minecraft.client.Minecraft;
//? if >=26.2 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.Gui;
//?}

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import smile_libbox.api.hud.Info;
import smile_libbox.api.notify.Notifications;
import smile_libbox.client.compat.HudState;

/**
 * 在 HUD 渲染结束后画通知栈与信息条 —— 负责「游戏内、没有打开界面」这一种情形。
 *
 * <p>有界面时（含主菜单）由 {@code LibNotificationsScreenMixin} 负责通知；
 * 信息条只看「原版 HUD 有没有在画」，有界面但 HUD 仍在渲染时它照样在
 * （打开背包、聊天框就是这种情形），F1 清屏时则跟着一起消失。</p>
 *
 * <p>原版只在没有界面时才会渲染 HUD，所以通知在这里天然就是「纯游戏内」，
 * 不会和界面那条路径叠影。</p>
 *
 * <p>为什么挂在 HUD 而不是帧末的 GameRenderer：HUD 渲染时 GUI 投影矩阵已经是好的，
 * 直接按 GUI 坐标画即可；挂在帧末则要自己搭一套正交投影，还容易和模组包
 * （如 Iris）抢矩阵状态。少碰底层也就少一类兼容问题。</p>
 *
 * <p><b>26.2 的 HUD 换类了</b>：{@code Gui} 不再是 HUD，HUD 拆成了独立的
 * {@code Hud}，入口是 {@code extractRenderState(GuiGraphicsExtractor, DeltaTracker)}。
 * 早先这里判断成「那个版本没有可用的注入点」，结果 26.2 上「游戏内没开界面」时
 * 通知完全不显示。现在按版本分别挂到 {@code Gui} / {@code Hud}。</p>
 */
//? if >=26.2 {
/*@Mixin(Hud.class)
*///?} else {
@Mixin(Gui.class)
//?}
public abstract class LibNotificationsMixin {

	//? if <1.21.1 {
	@Inject(method = "render", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
		drawAll(graphics);
	}
	//?}

	//? if >=1.21.1 && <26.2 {
	/*@Inject(method = "render", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics,
			net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
		drawAll(graphics);
	}
	*///?}

	//? if >=26.2 {
	/*@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphicsExtractor graphics,
			net.minecraft.client.DeltaTracker deltaTracker, CallbackInfo ci) {
		drawAll(graphics);
	}
	*///?}

	private static void drawAll(Object graphics) {
		if (graphics == null) {
			return;
		}
		// 原版 HUD 被 F1 藏起来了，我们也不画：两个元件都是 HUD 的一部分，
		// 清屏就该真的清干净。（旧版这条判断其实由原版自己拦住了，26.2 的
		// Hud#extractRenderState 在被隐藏时仍会调用，所以必须显式判一次。）
		if (HudState.hidden()) {
			return;
		}
		if (!Notifications.available() && !Info.available()) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null || client.options == null) {
			return;
		}
		int width = client.getWindow().getGuiScaledWidth();
		int height = client.getWindow().getGuiScaledHeight();

		// 通知：有界面时由 LibNotificationsScreenMixin 负责，这里只画「纯游戏内」，
		// 否则同一条通知会在 HUD 与界面两条路径上各画一遍。
		if (!HudState.screenOpen()) {
			Notifications.render(graphics, width, height);
		}
		// 信息条：只跟原版 HUD 同命 —— 原版 HUD 在画，它就画。
		// 刻意不看「有没有打开界面」：打开聊天框、背包时原版 HUD 仍在渲染，
		// 信息条也该跟着在。F1 的情况上面已经拦掉了。
		Info.render(graphics, width, height);
	}
}
