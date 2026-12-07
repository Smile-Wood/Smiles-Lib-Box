package smile_libbox.client.integration;

import net.minecraft.network.chat.Component;
import smile_libbox.api.notify.Notifications;
import smile_libbox.api.ui.ConfigSpec;
import smile_libbox.api.ui.Ui;

import java.util.LinkedHashMap;
import java.util.List;

/**
 * <b>示例配置（不是库的功能配置）</b>：只在开发 / 测试环境由 Mod Menu 打开，
 * 目的是在一处展示库支持的所有配置行渲染。使用者可以随意改动本类，
 * 它没有读写任何真实配置文件。
 *
 * <p>两个标签页 test1 / test2 共用 {@link #addSections(ConfigSpec.Page)}，因此内容完全
 * 一致；行的上下顺序就是下面 {@link #SECTIONS} 里配置类的声明顺序。</p>
 */
public final class ExampleConfigPage {

	private ExampleConfigPage() {
	}

	/** 一段配置类；add() 里加行的顺序就是它在页面上的上下顺序。 */
	private interface Section {
		void add(ConfigSpec.Page page);
	}

	// ---------------------------------------------------------------- 配置类（顺序即页面顺序）

	/** 第一组：开关、滑块、输入框、循环按钮。 */
	private static final class Display implements Section {
		@Override
		public void add(ConfigSpec.Page page) {
			page.toggle("example.display.enabled", tr("example.display.enabled"),
					tr("example.display.enabled.tip"), true, true, null);

			page.sliderOnly("example.display.quality", tr("example.display.quality"),
					tr("example.display.quality.tip"), 2, 0, 4, 2, null);

			page.slider("example.display.scale", tr("example.display.scale"),
					tr("example.display.scale.tip"), 75, 10, 200, 100, null);

			page.number("example.display.delay", tr("example.display.delay"),
					tr("example.display.delay.tip"), 600, 60, 3600, 600, null);
		}
	}

	/** 第二组：整数循环按钮 + 字符串循环按钮，展示左右键翻页与文本组件 tooltip。 */
	private static final class Voice implements Section {
		@Override
		public void add(ConfigSpec.Page page) {
			LinkedHashMap<Integer, String> engines = new LinkedHashMap<>();
			engines.put(1234, "smile_libbox.example.engine.onecore");
			engines.put(5678, "smile_libbox.example.engine.sapi");
			engines.put(9012, "smile_libbox.example.engine.edge");
			page.cycle("example.voice.engine", tr("example.voice.engine"),
					tr("example.voice.engine.tip"), engines, 1234, 1234, null)
					.last().tooltipWhen(1234,
							"{\"translate\":\"smile_libbox.example.tip.engine\",\"color\":\"gold\"}");

			LinkedHashMap<String, String> modes = new LinkedHashMap<>();
			modes.put("auto", "smile_libbox.example.mode.auto");
			modes.put("manual", "smile_libbox.example.mode.manual");
			modes.put("off", "smile_libbox.example.mode.off");
			page.cycleString("example.voice.mode", tr("example.voice.mode"),
					tr("example.voice.mode.tip"), modes, "auto", "auto", null);
		}
	}

	/** 第三组：字符串、动作、说明文字。 */
	private static final class Chat implements Section {
		@Override
		public void add(ConfigSpec.Page page) {
			page.string("example.chat.format", tr("example.chat.format"),
					tr("example.chat.format.tip"), "{name}: {text}", "", null);

			page.action("example.chat.action", tr("example.chat.action"),
					tr("example.chat.action.tip"),
					() -> tr("example.chat.action.button"), ExampleConfigPage::testMessage);
		}
	}

	/** 第四组：带条件 tooltip 的开关（只有打开时才提示）。 */
	private static final class Combat implements Section {
		@Override
		public void add(ConfigSpec.Page page) {
			page.toggle("example.combat.slam", tr("example.combat.slam"),
					tr("example.combat.slam.tip"), false, false, null)
					.last().tooltipWhen(true,
							"{\"translate\":\"smile_libbox.example.tip.slam\",\"color\":\"#FF5555\"}");
		}
	}

	/**
	 * 配置类的声明顺序 = 页面从上到下的行顺序。要加新分组就在这里按位置插入。
	 */
	private static final List<Section> SECTIONS = List.of(
			new Display(), new Voice(), new Chat(), new Combat());

	// ---------------------------------------------------------------- 页面构建

	/** 供 Mod Menu 入口调用：两个标签页内容一致。 */
	public static ConfigSpec build(Object parent) {
		ConfigSpec spec = new ConfigSpec(tr("example.title"), parent, null);
		for (String tab : List.of("test1", "test2")) {
			ConfigSpec.Page page = spec.page(tab);
			addSections(page);
			page.bottom.button(() -> tr("example.test.button"), ExampleConfigPage::testMessage);
		}
		return spec;
	}

	private static void addSections(ConfigSpec.Page page) {
		for (Section section : SECTIONS) {
			section.add(page);
		}
	}

	/** 底部按钮 / 动作行共用：推出一条测试消息，走库自带的通用通知栈。 */
	private static void testMessage() {
		Notifications.show(Component.literal(tr("example.test.message")), 4000);
	}

	private static String tr(String key) {
		return Ui.tr("smile_libbox." + key);
	}
}
