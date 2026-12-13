package smile_libbox.client.integration;

import smile_libbox.api.notify.Notifications;
import smile_libbox.api.ui.ConfigSpec;
import smile_libbox.api.ui.Ui;
import smile_libbox.api.ui.UiText;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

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
			// 字典的 value 用 UiText.translate：翻译在渲染期解析，语言切换后自动更新
			LinkedHashMap<Integer, UiText> engines = new LinkedHashMap<>();
			engines.put(1234, UiText.translate("smile_libbox.example.engine.onecore"));
			engines.put(5678, UiText.translate("smile_libbox.example.engine.sapi"));
			engines.put(9012, UiText.translate("smile_libbox.example.engine.edge"));
			page.cycle("example.voice.engine", tr("example.voice.engine"),
					tr("example.voice.engine.tip"), engines, 1234, 1234, null)
					.last().tooltipWhen(1234,
							"{\"translate\":\"smile_libbox.example.tip.engine\",\"color\":\"gold\"}");

			LinkedHashMap<String, UiText> modes = new LinkedHashMap<>();
			modes.put("auto", UiText.translate("smile_libbox.example.mode.auto"));
			modes.put("manual", UiText.translate("smile_libbox.example.mode.manual"));
			modes.put("off", UiText.translate("smile_libbox.example.mode.off"));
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
		// 通知同样收文本组件：这里用翻译键，实际项目也可以给带 clickEvent 的 JSON。
		// 每按一次换一种左侧色带：有色带 / 无色带两种形态交替出现，
		// 用来确认它们的文字左边距始终在同一条竖线上。
		int accent = (SEQ.incrementAndGet() & 1) == 0 ? 0 : 0xFF4DA3FF;
		Notifications.show(UiText.translate("smile_libbox.example.test.message"), 4000, accent);
	}

	/** 测试按钮按了几次，用来在「有色带 / 无色带」之间交替。 */
	private static final AtomicInteger SEQ = new AtomicInteger();

	/**
	 * 示例中的翻译入口。
	 *
	 * <p>返回 {@link UiText#translate} 而不是提前取好的字符串 —— 这正是本轮改造的重点：
	 * 界面文字一律以「文本组件」的形态交给库，翻译在渲染那一刻按当前语言解析，
	 * 于是语言切换后无需重开界面，也能配合 JSON 形态带上点击事件。</p>
	 */
	private static UiText tr(String key) {
		return UiText.translate("smile_libbox." + key);
	}
}
