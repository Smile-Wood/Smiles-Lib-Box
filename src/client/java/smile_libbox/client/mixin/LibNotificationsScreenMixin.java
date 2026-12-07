package smile_libbox.client.mixin;

import net.minecraft.client.Minecraft;
//? if >=26.2 {
/*import net.minecraft.client.gui.GuiGraphicsExtractor;
*///?} else {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.gui.screens.Screen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import smile_libbox.api.notify.Notifications;

/**
 * 在<b>任何已打开的界面</b>（含主菜单、暂停菜单、模组配置页）渲染完最后一帧后画通知栈。
 *
 * <p>这是「通知不只在游戏内可见」的关键：以前只在帧末画，而那条路径要求已在世界中，
 * 主菜单就完全看不到通知。挂到 {@code Screen#render} 尾部后，只要有一个界面开着就能
 * 显示，且因为画在所有原版控件之后，不会被界面元素盖住。</p>
 *
 * <p>与 {@link LibNotificationsMixin} 的分工：那条负责「没有界面的游戏内 HUD」，
 * 这条负责「有界面」。原版 HUD 只在不打界面时渲染，两边互斥，不会叠影。</p>
 *
 * <p>{@code Screen#render} 的签名跨版本很稳定（{@code GuiGraphics,int,int,float}），
 * 唯一的变化是 26.2 改名为 {@code extractRenderState} 并把类型换成
 * {@code GuiGraphicsExtractor}。</p>
 */
@Mixin(Screen.class)
public abstract class LibNotificationsScreenMixin {

	//? if >=26.2 {
	/*@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick, CallbackInfo ci) {
		libbox$drawOnScreen(graphics);
	}
	*///?} else {
	@Inject(method = "render", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics, int mouseX, int mouseY,
			float partialTick, CallbackInfo ci) {
		libbox$drawOnScreen(graphics);
	}
	//?}

	private static void libbox$drawOnScreen(Object graphics) {
		if (!Notifications.available() || graphics == null) {
			return;
		}
		Minecraft client = Minecraft.getInstance();
		if (client == null) {
			return;
		}
		//? if <26.2 {
		// F1 隐藏 HUD 时界面本身仍在，但通知属于 HUD，一起藏
		if (client.options != null && client.options.hideGui) {
			return;
		}
		//?}
		// 分层由 NotifyBackend 自己负责（1.21.8+ 会调 nextStratum 单独占一层），
		// 这里只把图形对象交给它 —— 放在界面渲染的最后不等于「在下一层」，
		// 同层内的文字仍可能被重排到通知上面
		Notifications.render(graphics, client.getWindow().getGuiScaledWidth(),
				client.getWindow().getGuiScaledHeight());
	}
}
