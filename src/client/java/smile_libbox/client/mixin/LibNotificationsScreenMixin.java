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
import smile_libbox.client.compat.HudState;

/**
 * 在<b>任何已打开的界面</b>（含主菜单、暂停菜单、模组配置页）全部画完之后画通知栈。
 *
 * <p>这是「通知不只在游戏内可见」的关键：以前只在帧末画，而那条路径要求已在世界中，
 * 主菜单就完全看不到通知。</p>
 *
 * <p><b>为什么挂在 {@code renderWithTooltip} 而不是 {@code Screen#render}：</b>
 * 后者远远不是「界面画完了」。{@code TitleScreen} 是先调 {@code super.render()}
 * 再画 logo、splash 和右下角的版本号；也就是说注入在 {@code Screen#render} 尾部时，
 * 通知比版本号先提交，随后被版本号盖住 —— 表现为文字糊在一起，底框的半透明也被
 * 后面的内容破坏。{@code renderWithTooltip} 才是原版真正的收尾（{@code GameRenderer}
 * 调的就是它），内部先 {@code this.render(...)} 再画 tooltip，注入它的 TAIL 才保证
 * 通知在全部界面内容之上。</p>
 *
 * <p>顺带解决模糊层：{@code Screen#renderBackground} 内部会调
 * {@code blurBeforeThisStratum()}，把「当前最后一层」之前的内容交给
 * {@code processBlurEffect}。挂在 {@code Screen#render} 尾部时新开的层紧贴背景层，
 * 会被卷进模糊；挂在收尾处则一定在模糊层之后。</p>
 *
 * <p>与 {@link LibNotificationsMixin} 的分工：那条负责「没有界面的游戏内 HUD」，
 * 这条负责「有界面」。原版 HUD 只在不打界面时渲染，两边互斥，不会叠影。</p>
 *
 * <p>方法名跨版本改过两次：1.20.1 ~ 1.21.8 是 {@code renderWithTooltip}，
 * 1.21.11 改成 {@code renderWithTooltipAndSubtitles}，26.2 再改成
 * {@code extractRenderStateWithTooltipAndSubtitles} 并把类型换成
 * {@code GuiGraphicsExtractor}。</p>
 */
@Mixin(Screen.class)
public abstract class LibNotificationsScreenMixin {

	//? if >=26.2 {
	/*@Inject(method = "extractRenderStateWithTooltipAndSubtitles", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
			float partialTick, CallbackInfo ci) {
		libbox$drawOnScreen(graphics);
	}
	*///?} else if >=1.21.11 {
	/*@Inject(method = "renderWithTooltipAndSubtitles", at = @At("TAIL"))
	private void libbox$drawNotifications(GuiGraphics graphics, int mouseX, int mouseY,
			float partialTick, CallbackInfo ci) {
		libbox$drawOnScreen(graphics);
	}
	*///?} else {
	@Inject(method = "renderWithTooltip", at = @At("TAIL"))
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
		// F1 隐藏 HUD 时界面本身仍在，但通知属于 HUD，一起藏 ——
		// 否则「清屏」之后左下角还挂着一块底框，等于没清干净。
		if (HudState.hidden()) {
			return;
		}
		// 分层完全交给 NotifyBackend：它会把底框与文字各开一层（1.21.8+ 的
		// 渲染状态会重排同层内容，只靠「画在最后」保不住前后关系）。
		Notifications.render(graphics, client.getWindow().getGuiScaledWidth(),
				client.getWindow().getGuiScaledHeight());
	}
}
