package smile_libbox.client.debug;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
//? if <26.2 {
import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
//?} else {
/*import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
*///?}
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import smile_libbox.SmileSLibBox;
import smile_libbox.api.DebugMode;
import smile_libbox.api.hud.Info;

/**
 * {@code /showtestinfo} —— 信息条的独占调试指令。
 *
 * <p><b>只在调试模式下注册</b>，判据在 {@link DebugMode}：JVM 启动参数里有没有
 * JDWP（也就是 IDE 是点的 <b>Debug</b> 还是 <b>Run</b>）。普通启动、正式安装的
 * jar 里这条指令都不存在，玩家既不会误触，也不会有人问「这条黑条是从哪冒出来的」。</p>
 *
 * <p>需要强制开关时用 {@code -Dsmile_libbox.debug=true/false}，优先于调试器判定。</p>
 *
 * <h2>子命令</h2>
 * <ul>
 *   <li>{@code show} —— 摆 4 个资源（物品 + emoji 混排）并挂一条文字，看基本形态</li>
 *   <li>{@code many [n]} —— 摆 {@code n} 个资源，看溢出折叠与计数</li>
 *   <li>{@code text <idx> <文字>} —— 在指定资源后挂文字，测原地换字</li>
 *   <li>{@code change} —— 反复换图标，确认「换图标不滚、只闪文字」</li>
 *   <li>{@code feed} —— 切到自定义列表模式，测 {@link Info#L} / {@link Info#R} 分段对齐</li>
 *   <li>{@code tick} —— 每 20 tick 往列表里塞一条，测「向上滚一格」</li>
 *   <li>{@code right} —— 换到右下角，确认整体镜像与宽度钳制</li>
 *   <li>{@code width <n>} —— 改宽度上限，确认内容靠折叠而不撑宽</li>
 *   <li>{@code off} —— 收掉，恢复干净 HUD</li>
 * </ul>
 */
public final class InfoDebug {

	/**
	 * 命令构建入口。旧版是 {@code ClientCommandManager}，26.2 改名成 {@code ClientCommands}，
	 * 方法本身没变（literal / argument），所以只换这一层壳。
	 */
	private static final class Cmds {
		static LiteralArgumentBuilder<FabricClientCommandSource> literal(String name) {
			//? if <26.2 {
			return ClientCommandManager.literal(name);
			//?} else {
			/*return ClientCommands.literal(name);
			*///?}
		}

		static <T> com.mojang.brigadier.builder.RequiredArgumentBuilder<FabricClientCommandSource, T>
				argument(String name, com.mojang.brigadier.arguments.ArgumentType<T> type) {
			//? if <26.2 {
			return ClientCommandManager.argument(name, type);
			//?} else {
			/*return ClientCommands.argument(name, type);
			*///?}
		}
	}

	/**
	 * 调试开关：由 {@link DebugMode} 统一判定 —— <b>挂了调试器才算调试</b>。
	 *
	 * <p>不看 {@code isDevelopmentEnvironment()}：那个判定把 IDE 的 Run 和 Debug
	 * 一视同仁，普通启动也会注册指令。判据改成 JVM 启动参数里有没有 JDWP，
	 * 详见 {@link DebugMode}。</p>
	 */
	private static final boolean DEBUG = DebugMode.active();

	private static Info bar;
	private static Info rightBar;
	private static final AtomicInteger FEED_SEQ = new AtomicInteger();

	private InfoDebug() {
	}

	public static void register() {
		if (!DEBUG) {
			// 从源码目录启动、但没挂调试器（IDE 的 Run、gradlew runClient）：
			// 只提示一句怎么开，不注册指令 —— 这正是「普通启动」该有的样子。
			if (DebugMode.development()) {
				SmileSLibBox.LOGGER.info(
						"[Smile's Lib Box] 未检测到调试器，/showtestinfo 未注册（用 Debug 启动或加 -Dsmile_libbox.debug=true）");
			}
			return;
		}
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> {
			LiteralArgumentBuilder<FabricClientCommandSource> root =
					Cmds.literal("showtestinfo");

			root.then(Cmds.literal("show")
					.executes(ctx -> { cmdShow(); return 1; }));

			root.then(Cmds.literal("many")
					.executes(ctx -> { cmdMany(12); return 1; })
					.then(Cmds.argument("count", IntegerArgumentType.integer(1, 40))
							.executes(ctx -> { cmdMany(IntegerArgumentType.getInteger(ctx, "count")); return 1; })));

			root.then(Cmds.literal("text")
					.then(Cmds.argument("index", IntegerArgumentType.integer(0, 40))
							.then(Cmds.argument("content", com.mojang.brigadier.arguments.StringArgumentType.greedyString())
									.executes(ctx -> {
										cmdText(IntegerArgumentType.getInteger(ctx, "index"),
												com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "content"));
										return 1;
									}))));

			root.then(Cmds.literal("change")
					.executes(ctx -> { cmdChange(); return 1; }));

			root.then(Cmds.literal("feed")
					.executes(ctx -> { cmdFeed(); return 1; }));

			root.then(Cmds.literal("tick")
					.executes(ctx -> { cmdTick(); return 1; }));

			root.then(Cmds.literal("right")
					.executes(ctx -> { cmdRight(); return 1; }));

			root.then(Cmds.literal("width")
					.then(Cmds.argument("value", IntegerArgumentType.integer(40, 400))
							.executes(ctx -> {
								cmdWidth(IntegerArgumentType.getInteger(ctx, "value"));
								return 1;
							})));

			root.then(Cmds.literal("off")
					.executes(ctx -> { cmdOff(); return 1; }));

			dispatcher.register(root);
		});
		SmileSLibBox.LOGGER.info("[Smile's Lib Box] 调试指令已注册：/showtestinfo");
	}

	// ------------------------------------------------------------------ 子命令实现

	private static Info ensureBar() {
		if (bar == null) {
			bar = Info.create(Info.Anchor.LEFT, 200);
		}
		return bar;
	}

	private static void cmdShow() {
		Info b = ensureBar();
		b.show(stack(Items.DIAMOND_SWORD), stack(Items.GOLD_INGOT), "🔥", stack(Items.APPLE));
		b.showText(0, "123");
		say("show：4 个资源 + 文字 (锚点=0)");
	}

	private static void cmdMany(int count) {
		Info b = ensureBar();
		List<Object> list = new ArrayList<>();
		Object[] pool = {
				stack(Items.DIAMOND), stack(Items.IRON_INGOT), stack(Items.GOLD_INGOT),
				stack(Items.EMERALD), stack(Items.REDSTONE), "🔥", "⭐", "💎"
		};
		for (int i = 0; i < count; i++) {
			list.add(pool[i % pool.length]);
		}
		b.show(list);
		b.showText(0, "共 " + count + " 项");
		say("many：" + count + " 个资源（看 …+N 折叠）");
	}

	private static void cmdText(int index, String content) {
		Info b = ensureBar();
		b.showText(index, content);
		say("text：第 " + index + " 项后显示 \"" + content + "\"");
	}

	private static void cmdChange() {
		Info b = ensureBar();
		b.show(stack(Items.DIAMOND), stack(Items.IRON_INGOT), stack(Items.GOLD_INGOT), "⭐");
		// 换图标不滚、只有文字升降：连换三次，观察行位置是否稳定
		b.change(stack(Items.GOLD_INGOT), stack(Items.EMERALD), "换成绿宝石");
		say("change：金锭 → 绿宝石（顶到最前，无滚动）");
	}

	private static void cmdFeed() {
		int seq = FEED_SEQ.incrementAndGet();
		Info b = ensureBar();
		b.feed(() -> {
			List<Object> list = new ArrayList<>();
			list.add("存活 " + (3 + seq) + " 天");
			list.add(Info.R);                       // 右对齐段
			list.add(stack(Items.GOLD_INGOT));
			list.add("在线 " + (12 + seq) + " 人");
			return list;
		});
		say("feed：自定义列表 + L/R 分段对齐（第 " + seq + " 次）");
	}

	private static void cmdTick() {
		Info b = ensureBar();
		b.feed(() -> {
			// 每次调用多一条，模拟「上游数据更新」；库只向上滚，不重排
			int n = 3 + (int) (System.currentTimeMillis() / 800 % 5);
			List<Object> list = new ArrayList<>();
			for (int i = 0; i < n; i++) {
				list.add("事件 " + (i + 1));
			}
			list.add(Info.R);
			list.add(stack(Items.CLOCK));
			return list;
		}).feedPollMs(500);
		say("tick：列表每 500ms 变一次，观察向上滚一格");
	}

	private static void cmdRight() {
		if (rightBar == null) {
			rightBar = Info.create(Info.Anchor.RIGHT, 180);
		}
		rightBar.show(stack(Items.CLOCK), "TPS 20.0", stack(Items.COMPASS));
		rightBar.showText(1, "20.0");
		rightBar.feed(null);
		say("right：右下角信息条（确认镜像与宽度钳制）");
	}

	private static void cmdWidth(int value) {
		// 宽度是创建时的硬约束，这里重建一条来演示
		boolean right = bar != null && bar.anchor() == Info.Anchor.RIGHT;
		if (bar != null) {
			bar.delete();
		}
		bar = Info.create(right ? Info.Anchor.RIGHT : Info.Anchor.LEFT, value);
		cmdMany(12);
		say("width：上限改为 " + value + "px");
	}

	private static void cmdOff() {
		if (bar != null) {
			bar.delete();
			bar = null;
		}
		if (rightBar != null) {
			rightBar.delete();
			rightBar = null;
		}
		say("off：信息条已收掉");
	}

	private static ItemStack stack(net.minecraft.world.item.Item item) {
		return new ItemStack(item);
	}

	private static void say(String text) {
		net.minecraft.client.Minecraft client = net.minecraft.client.Minecraft.getInstance();
		if (client != null && client.player != null) {
			//? if <26.2 {
			client.player.displayClientMessage(Component.literal("[Info] " + text), false);
			//?} else {
			/*client.player.sendSystemMessage(Component.literal("[Info] " + text));
			*///?}
		}
		SmileSLibBox.LOGGER.info("[showtestinfo] {}", text);
	}
}
