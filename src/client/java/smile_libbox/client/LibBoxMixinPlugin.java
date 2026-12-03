package smile_libbox.client;

import smile_libbox.api.Compat;
import smile_libbox.api.MinecraftVersions;
import smile_libbox.api.VersionedMixinPlugin;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * 库自身 mixin 的安全阀。
 *
 * <p>库按游戏版本分别出 jar，每个 jar 里的 mixin 与 refmap 都是用对应版本 MC 编译的。
 * 正常安装时只装匹配的那个 jar。若用户装错了版本（或用的是不绑定版本的通用兜底 jar），
 * 这里会一律禁用注入，让库只提供固定 API 而不去碰对不上的描述符——结果是功能降级，
 * 而不是启动崩溃。</p>
 *
 * <p>目标版本由构建期写进资源 {@code libbox-target.txt}；运行版本取自客户端
 * {@code version.json}，两者都无需 Loader 或 MC 类，mixin 阶段即可判定。</p>
 */
public final class LibBoxMixinPlugin extends VersionedMixinPlugin {

	/** 本 jar 编译时针对的游戏版本（来自 libbox-target.txt）。 */
	private static final String TARGET = readTarget();
	private static final boolean MATCHES_TARGET = !TARGET.isEmpty()
			&& TARGET.equals(MinecraftVersions.game());

	private static String readTarget() {
		try (InputStream in = LibBoxMixinPlugin.class.getClassLoader()
				.getResourceAsStream("libbox-target.txt")) {
			if (in == null) {
				return "";
			}
			String target = new String(in.readAllBytes(), StandardCharsets.UTF_8).trim();
			return target.isEmpty() || "*".equals(target) || "generic".equals(target) ? "" : target;
		} catch (Throwable ignored) {
			return "";
		}
	}

	@Override
	protected boolean accepts(String targetClassName, String mixinClassName) {
		if (!MATCHES_TARGET) {
			return false;
		}
		// 低版本没有 nextContextualInfoState，这个类编译出来是空的，跳过更干净
		if (mixinClassName.endsWith("LibContextualBarMixin")) {
			return Compat.eventBasedInput();
		}
		// 通知层目前只适配了 1.20.1 的 GameRenderer#render 描述符；
		// 其它版本禁用注入，使用方会自动退回 actionbar，而不是启动崩溃。
		if (mixinClassName.endsWith("LibNotificationsMixin")) {
			return "1.20.1".equals(TARGET);
		}
		return true;
	}
}
