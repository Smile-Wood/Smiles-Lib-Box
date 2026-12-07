package smile_libbox.client.mixin;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexSorting;

import net.minecraft.client.Minecraft;
//? if <26.2 {
import net.minecraft.client.gui.GuiGraphics;
//?}
import net.minecraft.client.renderer.GameRenderer;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import smile_libbox.api.notify.Notifications;

/**
 * 在整帧渲染结束后画通用通知栈——所以它能盖在任何已打开的界面之上。
 *
 * <p>当前适配 1.20.1 的 {@code render(FJZ)V}（末尾 boolean 是 renderHand 标志）。
 * 其它版本的 jar 里这份 mixin 会被 {@code LibBoxMixinPlugin} 禁用，
 * 通知功能降级为使用方自己的 actionbar 兜底，不会因描述符对不上而崩。
 */
@Mixin(GameRenderer.class)
public abstract class LibNotificationsMixin {

	// 只有 1.20.1 的 render(FJZ)V 描述符适配过；其它版本编译成空 mixin，
	// 运行时还会被 LibBoxMixinPlugin 直接禁用，功能交给使用方的 actionbar 兜底。
	//? if >=1.20.2 {
	//?} else {
	@Inject(method = "render(FJZ)V", at = @At("TAIL"))
	private void libbox$drawNotifications(float partialTick, long nanoTime, boolean renderHand, CallbackInfo ci) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || client.options.hideGui) {
			return;
		}
		Window window = client.getWindow();
		int width = window.getGuiScaledWidth();
		int height = window.getGuiScaledHeight();

		Matrix4f savedProjection = RenderSystem.getProjectionMatrix();
		PoseStack modelView = RenderSystem.getModelViewStack();
		modelView.pushPose();
		try {
			Matrix4f ortho = new Matrix4f().setOrtho(0.0F, (float) width, (float) height, 0.0F,
					1000.0F, 21000.0F);
			RenderSystem.setProjectionMatrix(ortho, VertexSorting.ORTHOGRAPHIC_Z);
			modelView.setIdentity();
			// GUI 顶点在 z=0；不推到远处就会落在近平面(1000)之前被整片裁掉。
			modelView.translate(0.0F, 0.0F, -11000.0F);
			RenderSystem.applyModelViewMatrix();
			RenderSystem.enableBlend();
			RenderSystem.defaultBlendFunc();
			RenderSystem.disableCull();
			RenderSystem.disableDepthTest();
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);

			// 先把这一帧游戏 GUI（含 Screen 按钮/HUD 文字）挂起的顶点全部提交，
			// 让它们先画完，通知再覆盖上去。
			client.renderBuffers().bufferSource().endBatch();
			GuiGraphics graphics = new GuiGraphics(client, client.renderBuffers().bufferSource());
			Notifications.render(graphics, width, height);
			graphics.flush();
		} finally {
			RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
			RenderSystem.enableDepthTest();
			RenderSystem.enableCull();
			modelView.popPose();
			RenderSystem.applyModelViewMatrix();
			RenderSystem.setProjectionMatrix(savedProjection, VertexSorting.ORTHOGRAPHIC_Z);
		}
	}
	//?}
}
