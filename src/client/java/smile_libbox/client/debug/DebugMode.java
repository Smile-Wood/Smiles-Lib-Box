package smile_libbox.client.debug;

import java.lang.management.ManagementFactory;
import java.util.List;

import net.fabricmc.loader.api.FabricLoader;

/**
 * 「现在是不是在调试」—— 所有调试入口（{@code /showtestinfo}、示例配置页的
 * Mod Menu 按钮）共用这一个判据。
 *
 * <h2>为什么不直接用 {@code isDevelopmentEnvironment()}</h2>
 *
 * <p>那个判定问的是「这个 jar 是不是从源码目录跑的」，而 IDE 的 <b>Run</b> 和
 * <b>Debug</b> 两种情况都会命中 —— 于是普通启动也会注册调试指令。它回答不了
 * 「现在是不是在调试」这个问题。</p>
 *
 * <h2>真正的判据：JVM 有没有挂 JDWP</h2>
 *
 * <p>IDE 点 <b>Debug</b> 时会给 JVM 加 {@code -agentlib:jdwp=...}（老版本 IDEA
 * 是 {@code -Xrunjdwp}），点 <b>Run</b> 不加。这条参数只能由启动方在 JVM 起来前
 * 决定、运行期无法追加，所以「参数里有 jdwp」就等于「这次确实是调试启动」，
 * 不会误判。查它不用反射、不用 Mixin，{@link ManagementFactory} 是 JDK 自带的。</p>
 *
 * <p>覆盖方式始终优先：</p>
 * <ul>
 *   <li>{@code -Dsmile_libbox.debug=true} —— 正式包上临时验收；</li>
 *   <li>{@code -Dsmile_libbox.debug=false} —— 调试启动但不想看到这些入口。</li>
 * </ul>
 */
public final class DebugMode {

	private static final boolean ACTIVE = resolve();

	private DebugMode() {
	}

	/** 调试入口该不该出现。 */
	public static boolean active() {
		return ACTIVE;
	}

	/**
	 * 是不是从源码目录跑的（IDE、{@code gradlew runClient}）。
	 *
	 * <p>只用来决定「要不要提示一句怎么开调试」，不参与功能开关 ——
	 * 否则又回到了「Run 也算调试」的老问题。</p>
	 */
	public static boolean development() {
		try {
			return FabricLoader.getInstance().isDevelopmentEnvironment();
		} catch (Throwable ignored) {
			return false;
		}
	}

	private static boolean resolve() {
		String override = System.getProperty("smile_libbox.debug");
		if (override != null && !override.isBlank()) {
			return Boolean.parseBoolean(override);
		}
		return debuggerAttached();
	}

	/** JVM 启动参数里有没有 JDWP 代理 —— 有就是 Debug 启动。 */
	private static boolean debuggerAttached() {
		try {
			List<String> args = ManagementFactory.getRuntimeMXBean().getInputArguments();
			for (String arg : args) {
				if (arg == null) {
					continue;
				}
				// 现代 JVM：-agentlib:jdwp=transport=...
				// 旧版 / 部分 IDE：-Xrunjdwp:transport=... 或 -Xdebug
				if (arg.startsWith("-agentlib:jdwp")
						|| arg.startsWith("-Xrunjdwp")
						|| arg.startsWith("-Xdebug")) {
					return true;
				}
			}
		} catch (Throwable ignored) {
			// 拿不到启动参数（极少见）就当作没在调试：宁可少一个调试入口，
			// 也不要在玩家侧凭空多出一条指令。
		}
		return false;
	}
}
