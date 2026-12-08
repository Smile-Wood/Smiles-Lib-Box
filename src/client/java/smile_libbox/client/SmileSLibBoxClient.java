package smile_libbox.client;

import net.fabricmc.api.ClientModInitializer;
import smile_libbox.api.hud.Info;
import smile_libbox.api.notify.Notifications;
import smile_libbox.api.ui.Ui;
import smile_libbox.client.compat.InfoBackend;
import smile_libbox.client.compat.NotifyBackend;
import smile_libbox.client.compat.UiBackend;
import smile_libbox.client.debug.InfoDebug;

public class SmileSLibBoxClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// 使用方通过 Ui / Notifications / Info 门面访问 Minecraft；真正的实现由本 jar 按目标命名空间编译。
		Ui.install(new UiBackend());
		// 通用通知栈：使用方只发 Component + 时长，画在哪里/怎么动画由库决定。
		Notifications.install(NotifyBackend.create());
		// 游戏内 HUD 信息条：只在游戏内显示，长度硬约束，刷新只向上滚。
		Info.install(InfoBackend.create());

		// 调试入口：/showtestinfo —— 只在开启了「库的调试开关」时注册。
		InfoDebug.register();
	}
}
