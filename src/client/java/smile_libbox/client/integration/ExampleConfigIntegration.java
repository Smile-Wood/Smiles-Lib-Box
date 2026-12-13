package smile_libbox.client.integration;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;
import smile_libbox.api.ui.Ui;
import smile_libbox.client.debug.DebugMode;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * 开发环境示例配置页的 Mod Menu 入口。
 *
 * <p><b>只在调试模式下报名</b>：正式环境 {@code getModConfigScreenFactory()} 返回
 * {@code null}，Mod Menu 因此不会给库显示「配置」按钮。判据与 {@code /showtestinfo}
 * 共用 {@link DebugMode} —— 挂调试器才算调试，所以 IDE 的 Run 不会也让这里冒出来。
 * 入口类本身留在 fabric.mod.json 里是安全的 —— Loader 只会在 Mod Menu 真的存在时
 * 才解析它，而且 Mod Menu 没有安装时没有任何代码会来取这个入口。</p>
 *
 * <p>{@link ConfigScreenFactory} 用动态代理实现，和 toolb 的做法一致：{@code Screen}
 * 只出现在接口的方法描述符里，本类常量池不写任何 {@code net.minecraft} 类型，
 * 因此 intermediary 与官方名两个命名空间共用同一份字节码。</p>
 */
public final class ExampleConfigIntegration implements ModMenuApi {

	/** 判据在类加载时取一次，之后不再变。 */
	private static final boolean DEV = DebugMode.active();
	private static final ConfigScreenFactory<?> FACTORY = createFactory();

	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return DEV ? FACTORY : null;
	}

	private static ConfigScreenFactory<?> createFactory() {
		return (ConfigScreenFactory<?>) Proxy.newProxyInstance(
				ConfigScreenFactory.class.getClassLoader(),
				new Class<?>[]{ConfigScreenFactory.class},
				new ScreenFactory());
	}

	private static final class ScreenFactory implements InvocationHandler {

		@Override
		public Object invoke(Object proxy, Method method, Object[] args) {
			switch (method.getName()) {
				case "create": {
					Object parent = args != null && args.length > 0 ? args[0] : null;
					return Ui.config(parent, ExampleConfigPage.build(parent));
				}
				case "equals":
					return Boolean.valueOf(proxy == args[0]);
				case "hashCode":
					return Integer.valueOf(System.identityHashCode(proxy));
				case "toString":
					return "SmileLibBoxExampleConfig";
				default:
					throw new UnsupportedOperationException(method.toString());
			}
		}
	}
}
