package smile_libbox.api.hud;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import smile_libbox.api.hud.Info;
import smile_libbox.api.ui.UiText;

/**
 * {@link Info} 的纯逻辑自检：不需要游戏，{@code ./gradlew :1.20.1:test} 就能跑。
 *
 * <p>渲染好不好看只能在游戏里看，但「状态机有没有错」这件事完全可以在命令行验证：
 * 模板顺序、change 是否静默、feed 有没有自动调度、L/R 标记是否被当成资源、
 * 文字到期是否自动收，这些都是纯数据问题。把它们钉住，游戏里就只剩「像素对不对」
 * 这一个变量。</p>
 *
 * <p>刻意用 {@code main} 而不是 JUnit：本库的构建只跑 compile 与 build，
 * 不引测试框架依赖，一个自包含的 main 反而更容易在任何节点上跑起来。</p>
 */
public final class InfoSelfTest {

	private static int passed;
	private static int failed;

	private InfoSelfTest() {
	}

	public static void main(String[] args) {
		testShowOrder();
		testChangeIsSilent();
		testChangeMovesToFront();
		testChangeWithText();
		testFeedNoAutoReorder();
		testMarkersNotRendered();
		testTextExpires();
		testWidthIsHardLimit();
		testUnknownResourceNoop();
		testUiText();

		System.out.println();
		System.out.println(failed == 0
				? "== 全部通过 ==  " + passed + " passed / 0 failed"
				: "== 有失败项 ==  " + passed + " passed / " + failed + " failed");
		if (failed > 0) {
			System.exit(1);
		}
	}

	// ------------------------------------------------------------------ 用例

	private static void testShowOrder() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B", "C");
		check("show 保持给定顺序", list(bar).equals(Arrays.asList("A", "B", "C")), list(bar).toString());
	}

	/** change 换图标不该让整行滚一下：scrollRev 必须不变。 */
	private static void testChangeIsSilent() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B", "C");
		long scrollBefore = bar.scrollRev();
		long lastChangeBefore = bar.lastChangeAt();
		bar.change("B", "X");
		check("change 不触发滚动动画", bar.scrollRev() == scrollBefore,
				"scrollRev " + scrollBefore + " → " + bar.scrollRev());
		check("change 不更新 lastChangeAt（否则会重新滚）",
				bar.lastChangeAt() == lastChangeBefore);
	}

	private static void testChangeMovesToFront() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B", "C");
		bar.change("C", "X");
		check("change 把新资源顶到最前", list(bar).get(0).equals("X"), list(bar).toString());
		check("change 移除旧资源", !list(bar).contains("C"), list(bar).toString());
		check("change 不改变长度", list(bar).size() == 3, String.valueOf(list(bar).size()));
	}

	private static void testChangeWithText() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B", "C");
		bar.change("B", "X", "123");
		check("change 带文字时挂上文字", "123".equals(bar.text().plain()),
				String.valueOf(bar.text()));
		check("change 带文字时锚点是 0", bar.textIndex() == 0, String.valueOf(bar.textIndex()));
		long scrollBefore = bar.scrollRev();
		bar.change("A", "Y");
		check("change 纯换图标依然不滚", bar.scrollRev() == scrollBefore);
	}

	/** feed 不允许自动调度：返回什么顺序就显示什么，绝不被重排。 */
	private static void testFeedNoAutoReorder() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.feed(() -> Arrays.asList("旧", "中", "新"));
		check("feed 保持上游顺序", list(bar).equals(Arrays.asList("旧", "中", "新")), list(bar).toString());
		check("feed 进入列表模式", bar.feedMode());

		AtomicInteger n = new AtomicInteger();
		bar.feed(() -> {
			n.incrementAndGet();
			return Arrays.asList("t" + n.get(), "y");
		});
		check("feed 首次立即取一次", list(bar).get(0).equals("t1"), list(bar).toString());
	}

	private static void testMarkersNotRendered() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.feed(() -> Arrays.asList("左", Info.R, "右"));
		List<Object> items = new ArrayList<>(bar.items());
		check("L/R 标记保留在列表里（供后端分段）",
				items.size() == 3 && items.get(1) == Info.R, items.toString());
		check("L 与 R 是不同的标记", Info.L != Info.R);
	}

	private static void testTextExpires() throws RuntimeException {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B");
		long now = System.currentTimeMillis();
		bar.showText(0, "短", 200);
		check("文字刚挂上时可见", bar.textVisible(now));
		check("文字超时后不可见", !bar.textVisible(now + 400));
		bar.clearText();
		check("clearText 立刻收掉", bar.text() == null);
	}

	private static void testWidthIsHardLimit() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		check("宽度按传入值锁定", bar.width() == 120, String.valueOf(bar.width()));
		Info tiny = Info.create(Info.Anchor.LEFT, 1);
		check("宽度有下限（不许退化成 0）", tiny.width() >= 24, String.valueOf(tiny.width()));
		Info reserved = Info.create(Info.Anchor.LEFT, 120, 40);
		check("reserve 被记住", reserved.reserve() == 40, String.valueOf(reserved.reserve()));
	}

	private static void testUnknownResourceNoop() {
		Info bar = Info.create(Info.Anchor.LEFT, 120);
		bar.show("A", "B");
		bar.change("不存在", "X");
		check("change 找不到旧资源时不动列表", list(bar).equals(Arrays.asList("A", "B")),
				list(bar).toString());
	}

	/**
	 * {@link UiText} 三种形态与 {@code of} 的智能判定。
	 *
	 * <p>重点是 {@code of} 绝不把普通字符串当翻译键 —— 猜错会让本该原样显示的
	 * 文本变成「缺失翻译」，这类问题在界面上极难自查。</p>
	 */
	private static void testUiText() {
		check("literal 原样保存", UiText.literal("abc").value.equals("abc"));
		check("literal 形态正确", UiText.literal("abc").kind == UiText.Kind.LITERAL);
		check("translate 形态正确",
				UiText.translate("a.b").kind == UiText.Kind.TRANSLATABLE);
		check("translate 保留参数",
				UiText.translate("a.b", "x", "y").args.length == 2);
		check("json 形态正确",
				UiText.json("{\"text\":\"x\"}").kind == UiText.Kind.JSON);
		check("of 把 { 开头当 JSON",
				UiText.of("{\"text\":\"x\"}").kind == UiText.Kind.JSON);
		check("of 不把带点的普通串当翻译键",
				UiText.of("a.b.c").kind == UiText.Kind.LITERAL);
		check("of 空串得到 EMPTY", UiText.of("").isEmpty());
		check("null 兜成 EMPTY", UiText.orEmpty(null) == UiText.EMPTY);
		check("空文字判空", UiText.literal("").isEmpty());
		check("非空文字不判空", !UiText.literal("x").isEmpty());
		check("只有翻译键与 JSON 需要组件",
				UiText.translate("k").needsComponent()
						&& UiText.json("{}").needsComponent()
						&& !UiText.literal("x").needsComponent());
		// of(Object) 的动态入口：纯 Java 环境里没有真 Component，重点是「不误判」
		check("of(Object) 认字符串", UiText.of((Object) "abc").kind == UiText.Kind.LITERAL);
		check("of(Object) 原样返回 UiText",
				UiText.of((Object) UiText.translate("k")).kind == UiText.Kind.TRANSLATABLE);
		check("of(Object) 非组件对象退化成字面量",
				UiText.of((Object) Integer.valueOf(7)).plain().equals("7"));
		check("component(null) 得到 EMPTY", UiText.component(null) == UiText.EMPTY);
		check("COMPONENT 形态不需要 value 非空",
				!UiText.component(new Object()).isEmpty());
	}

	// ------------------------------------------------------------------ 工具

	private static List<Object> list(Info bar) {
		return new ArrayList<>(bar.items());
	}

	private static void check(String name, boolean ok) {
		check(name, ok, "");
	}

	private static void check(String name, boolean ok, String detail) {
		if (ok) {
			passed++;
			System.out.println("  OK   " + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
		} else {
			failed++;
			System.out.println("  FAIL " + name + (detail.isEmpty() ? "" : "  [" + detail + "]"));
		}
	}
}
