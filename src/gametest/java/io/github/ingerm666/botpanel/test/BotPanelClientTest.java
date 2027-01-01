package io.github.ingerm666.botpanel.test;

import io.github.ingerm666.botpanel.PanelScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;

/** Clicks through the real board in a real world. The bot part needs a Carpet jar in libs-test/. */
@SuppressWarnings("UnstableApiUsage")
public class BotPanelClientTest implements FabricClientGameTest {
	private static final String BOT = "sand";

	@Override
	public void runTest(ClientGameTestContext context) {
		// The GUI size of a 2560x1440 screen at automatic scale is 427x240, so test the tight layout.
		context.runOnClient(client -> {
			client.options.languageCode = "zh_cn";
			client.options.getSoundSourceOptionInstance(net.minecraft.sounds.SoundSource.MASTER).set(0.0);
		});
		context.getInput().resizeWindow(1280, 720);
		context.runOnClient(client -> {
			client.options.guiScale().set(3);
			client.resizeGui();
		});

		try (TestSingleplayerContext world = context.worldBuilder().adjustSettings(settings -> settings.setAllowCommands(true)).create()) {
			TestServerContext server = world.getServer();
			world.getConnection().waitForChunksRender();
			context.waitTicks(10);

			context.getInput().pressKey(InputConstants.KEY_V);
			context.waitForScreen(PanelScreen.class);
			context.takeScreenshot("1-empty-board");

			context.runOnClient(client -> {
				for (var child : client.gui.screen().children()) {
					if (child instanceof EditBox box && box.getValue().isEmpty()) {
						box.setValue(BOT);
					}
				}
			});
			context.clickScreenButton("添加");
			context.takeScreenshot("2-bot-added");
			click(context, "+");
			context.takeScreenshot("2b-add-another");
			click(context, "返回");

			boolean quick = "sliders".equals(System.getenv("BOT_PANEL_TEST"));
			if (!quick && FabricLoader.getInstance().isModLoaded("carpet")) {
				testBots(context, server);
			}

			if (quick) {
				System.out.println("QUICK RUN, sliders only");
			} else if (FabricLoader.getInstance().isModLoaded("tweakermore")) {
				testSwitches(context, server);
			} else {
				check(!hasButton(context, "开关"), "no switches page without the mods");
			}

			server.runCommand("gamerule advance_time true");
			server.runCommand("gamerule advance_weather true");
			click(context, "单人创造");
			context.takeScreenshot("6-creative");
			click(context, "永远白天");
			context.waitTicks(10);
			check(server.computeOnServer(s -> s.overworld().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_TIME)) == false,
					"time is stopped");
			click(context, "永远晴天");
			context.waitTicks(10);
			check(server.computeOnServer(s -> s.overworld().getGameRules().get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER)) == false,
					"weather is stopped");

			testSliders(context, server);

			click(context, "编辑按钮");
			click(context, "§e永远白天");
			context.takeScreenshot("7-edit-button");
			click(context, "取消");

			context.getInput().pressKey(InputConstants.KEY_V);
			context.waitForScreen(null);

			// A file written by 0.1.0 has one "action" instead of steps.
			String key = context.computeOnClient(c -> "singleplayer/" + c.getSingleplayerServer().getWorldData().getLevelName());
			writeConfig("""
					{"language": "zh", "categories": [], "bots": {}, "points": [{"name": "old", "world": "%s", "bot": "sand",
					"x": 1, "y": 2, "z": 3, "yaw": 4, "pitch": 5, "mount": false, "action": "use continuous"}]}
					""".formatted(key));
			context.getInput().pressKey(InputConstants.KEY_V);
			context.waitForScreen(PanelScreen.class);
			click(context, "记录点");
			click(context, "编辑操作");
			click(context, "+ 添加操作");
			click(context, "跳一下");
			String saved = readConfig().replaceAll("\\s", "");
			check(saved.contains("\"steps\":[\"usecontinuous\",\"jumponce\"]") && !saved.contains("\"action\""), "old point was converted: " + saved);
		}
	}

	private static void testSliders(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("gamemode creative @a");
		context.waitTicks(10);
		double normal = fly(context, server);

		drag(context, 0, 1);
		context.waitTicks(10);
		context.takeScreenshot("6a-sliders-max");
		check(server.computeOnServer(s -> s.tickRateManager().tickrate()) == 500, "tick rate follows the slider");
		drag(context, 0, 0.34);
		context.waitTicks(10);
		check(server.computeOnServer(s -> s.tickRateManager().tickrate()) == 20, "tick rate is back to 20");
		type(context, 0, "33");
		context.waitTicks(10);
		check(server.computeOnServer(s -> s.tickRateManager().tickrate()) == 33, "tick rate follows the box");
		type(context, 0, "abc");
		context.waitTicks(5);
		check(server.computeOnServer(s -> s.tickRateManager().tickrate()) == 33, "nonsense changes nothing");
		type(context, 0, "20");
		context.waitTicks(10);

		// A slow world must not slow me down.
		type(context, 0, "2");
		context.waitTicks(10);
		float target = context.computeOnClient(c -> {
			try {
				var method = net.minecraft.client.Minecraft.class.getDeclaredMethod("getTickTargetMillis", float.class);
				method.setAccessible(true);
				return (Float) method.invoke(c, 50f);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
		check(server.computeOnServer(s -> s.tickRateManager().tickrate()) == 2, "the world is slow");
		long began = System.nanoTime();
		double slow = fly(context, server);
		System.out.println("FLY at tick rate 2: " + slow + " blocks, client tick " + target + " ms, took " + (System.nanoTime() - began) / 1_000_000 + " ms");
		check(target == 50, "I keep my speed in a slow world: " + target);
		type(context, 0, "20");
		context.waitTicks(10);

		drag(context, 1, 0.62);
		check(readConfig().contains("\"flySpeed\": 5.0"), "fly speed is saved: " + readConfig().lines().filter(l -> l.contains("fly")).toList());
		context.takeScreenshot("6b-sliders");
		double fast = fly(context, server);
		server.runCommand("gamemode survival @a");
		context.waitTicks(10);
		check(context.computeOnClient(c -> c.player.getAbilities().getFlyingSpeed()) == 0.05f, "survival stays normal");
		server.runCommand("gamemode creative @a");
		context.waitTicks(10);
		double again = fly(context, server);
		type(context, 1, "1");
		double back = fly(context, server);
		System.out.println("FLY normal " + normal + ", 5x " + fast + ", after a game mode change " + again + ", back " + back);
		check(fast > 3.5 * normal && again > 3.5 * normal && Math.abs(back - normal) < 0.2 * normal, "flying speed really changes");
	}

	/** Closes the board, flies forward for a second and returns the distance. */
	private static double fly(ClientGameTestContext context, TestServerContext server) {
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitForScreen(null);
		server.runCommand("execute at " + me(server) + " run tp " + me(server) + " ~ 100 ~ 0 0");
		context.waitTicks(5);
		context.runOnClient(c -> {
			c.player.getAbilities().flying = true;
			c.player.onUpdateAbilities();
			c.player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
		});
		context.waitTicks(2);
		var from = context.computeOnClient(c -> c.player.position());
		context.getInput().holdKeyFor(InputConstants.KEY_W, 20);
		double distance = context.computeOnClient(c -> c.player.position()).subtract(from).horizontalDistance();
		context.waitTicks(15);
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitForScreen(PanelScreen.class);
		return distance;
	}

	/** Moves the handle of a slider with the mouse, starting in the middle. */
	private static void drag(ClientGameTestContext context, int index, double to) {
		int[] box = context.computeOnClient(c -> {
			var slider = c.gui.screen().children().stream().filter(net.minecraft.client.gui.components.AbstractSliderButton.class::isInstance)
					.map(net.minecraft.client.gui.components.AbstractWidget.class::cast).toList().get(index);
			return new int[]{slider.getX(), slider.getY(), slider.getWidth()};
		});
		int y = (box[1] + 9) * 3;
		context.getInput().setCursorPos((box[0] + box[2] / 2) * 3, y);
		context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
		context.getInput().setCursorPos((box[0] + 2 + (box[2] - 4) * to) * 3, y);
		context.waitTicks(2);
		context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
		context.waitTicks(2);
	}

	private static void type(ClientGameTestContext context, int index, String text) {
		context.runOnClient(c -> {
			var boxes = c.gui.screen().children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList();
			boxes.get(index).setValue(text);
			var buttons = c.gui.screen().children().stream().filter(b -> b instanceof net.minecraft.client.gui.components.Button w
					&& w.getMessage().getString().equals("设置")).map(net.minecraft.client.gui.components.Button.class::cast).toList();
			buttons.get(index).onPress(null);
		});
		context.waitTicks(2);
	}

	private static void testBots(ClientGameTestContext context, TestServerContext server) {
		// Spawn like me: same place, same view.
		server.runCommand("tp @p ~ ~ ~ 37 25");
		context.waitTicks(10);
		click(context, "照我的样子召唤");
		server.waitFor(s -> bot(s) != null, 400);
		context.waitTicks(20);
		server.runOnServer(s -> {
			ServerPlayer me = me(s);
			ServerPlayer bot = bot(s);
			check(me.position().distanceTo(bot.position()) < 0.6, "bot stands where I stand: " + me.position() + " / " + bot.position());
			check(Math.abs(Mth.wrapDegrees(bot.getYRot() - 37)) < 0.5, "bot yaw " + bot.getYRot());
			check(Math.abs(bot.getXRot() - 25) < 0.5, "bot pitch " + bot.getXRot());
		});
		context.takeScreenshot("3-bot-spawned");

		// Look where I look, from another place.
		server.runCommand("tp " + me(server) + " ~3 ~ ~ 120 40");
		context.waitTicks(10);
		click(context, "看我看的地方");
		context.waitTicks(10);
		server.runOnServer(s -> {
			var target = me(s).pick(128, 1, false).getLocation();
			var toTarget = target.subtract(bot(s).getEyePosition()).normalize();
			double dot = toTarget.dot(bot(s).getViewVector(1));
			check(dot > 0.999, "bot aims at my target, dot=" + dot);
		});

		// Held slot, off hand and dropping.
		server.runCommand("item replace entity " + BOT + " hotbar.2 with diamond 5");
		server.runCommand("item replace entity " + BOT + " inventory.4 with dirt 64");
		server.runCommand("item replace entity " + BOT + " armor.head with iron_helmet");
		click(context, "3");
		context.waitTicks(5);
		check(server.computeOnServer(s -> bot(s).getMainHandItem().getCount()) == 5, "bot holds slot 3");
		click(context, "换到副手");
		context.waitTicks(5);
		check(server.computeOnServer(s -> bot(s).getOffhandItem().getCount()) == 5, "item moved to the off hand");
		click(context, "扔出所有东西");
		context.waitTicks(5);
		check(server.computeOnServer(s -> bot(s).getInventory().isEmpty()), "bot dropped everything");
		server.runCommand("kill @e[type=item]");

		// Save, move away, restore by replacing the online bot.
		click(context, "一直右键");
		context.waitTicks(5);
		var before = server.computeOnServer(s -> bot(s).position());
		float yaw = server.computeOnServer(s -> bot(s).getYRot());
		click(context, "存成记录点");
		server.runCommand("tp " + BOT + " ~5 ~ ~5 0 0");
		click(context, "记录点");
		context.takeScreenshot("4-points");
		// Edit the steps of the point: wait, then drop everything.
		click(context, "编辑操作");
		context.takeScreenshot("4b-steps");
		click(context, "+ 添加操作");
		click(context, "等一会儿");
		click(context, "扔出所有东西");
		context.takeScreenshot("4c-add-step");
		click(context, "返回");
		context.takeScreenshot("4d-steps-after");
		click(context, "返回");
		server.runCommand("item replace entity " + BOT + " hotbar.2 with diamond 5");
		context.waitTicks(3);

		int oldId = server.computeOnServer(s -> bot(s).getId());
		click(context, "恢复假人");
		server.waitFor(s -> bot(s) != null && bot(s).getId() != oldId, 400);
		context.waitTicks(20);
		server.runOnServer(s -> {
			check(bot(s).position().distanceTo(before) < 0.6, "bot is back: " + bot(s).position() + " / " + before);
			check(Math.abs(Mth.wrapDegrees(bot(s).getYRot() - yaw)) < 0.5, "bot view is back: " + bot(s).getYRot() + " / " + yaw);
		});
		context.takeScreenshot("5-restored");
		server.waitFor(s -> bot(s) != null && bot(s).getInventory().isEmpty(), 200);
		check(server.computeOnServer(s -> bot(s).getInventory().getSelectedSlot()) == 2, "the point also restores the held slot");

		// Minecart: I sit in it, the bot takes over once I get out.
		server.runCommand("execute at @p run summon minecart ~ ~ ~ {Tags:[\"t\"]}");
		context.waitTicks(5);
		server.runCommand("ride " + me(server) + " mount @e[type=minecart,tag=t,limit=1]");
		context.waitTicks(10);
		click(context, "假人");
		click(context, "照我的样子召唤");
		context.waitTicks(60);
		server.runCommand("ride " + me(server) + " dismount");
		server.waitFor(s -> bot(s) != null && bot(s).isPassenger(), 400);

		click(context, "下线");
		server.waitFor(s -> bot(s) == null, 200);

		testHauling(context, server);
	}

	private static void testHauling(ClientGameTestContext context, TestServerContext server) {
		server.runCommand("kill @e[type=item]");
		click(context, "搬运");
		context.takeScreenshot("8-haul-offline");
		click(context, "全部生成");
		server.waitFor(s -> haulers(s).size() == 4, 600);
		context.waitTicks(20);
		context.takeScreenshot("9-haul-online");
		server.runOnServer(s -> haulers(s).forEach(b ->
				check(b.position().distanceTo(me(s).position()) < 5, b.getScoreboardName() + " is near me")));
		for (int i = 1; i <= 4; i++) {
			server.runCommand("item replace entity mover" + i + " inventory.4 with dirt " + (10 * i));
			server.runCommand("item replace entity mover" + i + " hotbar.0 with diamond_pickaxe");
		}
		click(context, "全部消失");
		server.waitFor(s -> haulers(s).isEmpty(), 600);
		check(server.computeOnServer(s -> dirtOnGround(s)) == 0, "leaving drops nothing");

		// Drop and stay. The bots come back with what they carried.
		click(context, "全部生成");
		server.waitFor(s -> haulers(s).size() == 4, 600);
		context.waitTicks(40);
		check(server.computeOnServer(s -> haulers(s).stream().mapToInt(b -> b.getInventory().countItem(net.minecraft.world.item.Items.DIRT)).sum()) == 100,
				"they still carry everything");
		click(context, "全部扔出");
		server.waitFor(s -> dirtOnGround(s) + carried(s) == 100, 200);
		context.waitTicks(100);
		check(server.computeOnServer(s -> haulers(s).size()) == 4, "they stay after dropping");
		System.out.println("PICKED UP AGAIN: " + server.computeOnServer(s -> haulers(s).stream().mapToInt(b -> b.getInventory().countItem(net.minecraft.world.item.Items.DIRT)).sum()));
		context.takeScreenshot("9b-haul-dropped");
		server.runCommand("kill @e[type=item]");
		server.runCommand("clear @a");
		for (int i = 1; i <= 4; i++) {
			server.runCommand("item replace entity mover" + i + " inventory.4 with dirt " + (10 * i));
		}
		click(context, "全部消失");
		server.waitFor(s -> haulers(s).isEmpty(), 600);

		testUnload(context, server, false, "offline", "elsewhere", "near");
		testUnload(context, server, true, "offline", "elsewhere", "near");
		// A server far away, and one so slow that the board tells the bots to leave more than once.
		setLatency(context, 400);
		testUnload(context, server, false, "offline", "elsewhere");
		setLatency(context, 3500);
		testUnload(context, server, true, "near");
		setLatency(context, 0);
		context.waitTicks(80);

		// They must come back empty, also after an impatient double click.
		server.runCommand("kill @e[type=item]");
		click(context, "全部生成");
		click(context, "全部生成");
		context.waitTicks(200);
		server.waitFor(s -> haulers(s).size() == 4, 1200);
		server.runOnServer(s -> haulers(s).forEach(b ->
				check(b.getInventory().isEmpty(), b.getScoreboardName() + " kept nothing")));
		click(context, "全部消失");
		server.waitFor(s -> haulers(s).isEmpty(), 600);
	}

	/**
	 * Unloads at a new place, first with bots that are offline, then with bots that stand somewhere else, then with
	 * bots that stand next to me. As a plain player the spam limit of a real server applies, so the commands are
	 * counted the way the server does it.
	 */
	private static void testUnload(ClientGameTestContext context, TestServerContext server, boolean operator, String... starts) {
		context.runOnClient(client -> client.player.setPermissions(operator
				? net.minecraft.server.permissions.LevelBasedPermissionSet.OWNER : net.minecraft.server.permissions.PermissionSet.NO_PERMISSIONS));
		for (String start : starts) {
			server.runCommand("kill @e[type=item]");
			server.runCommand("clear @a");
			if (!start.equals("offline")) {
				click(context, "全部生成");
				server.waitFor(s -> haulers(s).size() == 4, 1200);
				context.waitTicks(40);
				for (int i = 1; i <= 4; i++) {
					server.runCommand("item replace entity mover" + i + " inventory.4 with dirt " + (10 * i));
				}
			}
			if (!start.equals("near")) {
				server.runCommand("execute at " + me(server) + " run tp " + me(server) + " ~40 ~ ~");
			}
			if (start.equals("offline")) {
				// They still carry what they left with.
				context.waitTicks(20);
				click(context, "全部生成");
				server.waitFor(s -> haulers(s).size() == 4, 1200);
				for (int i = 1; i <= 4; i++) {
					server.runCommand("item replace entity mover" + i + " inventory.4 with dirt " + (10 * i));
				}
				click(context, "全部消失");
				server.waitFor(s -> haulers(s).isEmpty(), 1200);
				server.runCommand("execute at " + me(server) + " run tp " + me(server) + " ~40 ~ ~");
			}
			context.waitTicks(operator ? 100 : 260);

			java.util.Map<Integer, Integer> stay = new java.util.TreeMap<>();
			int[] old = server.computeOnServer(s -> haulers(s).stream().mapToInt(ServerPlayer::getId).toArray());
			int[] spam = {0, 0};
			SENT.set(0);
			click(context, "生成并卸货");
			click(context, "生成并卸货");
			int ticks = 0;
			boolean done = false;
			while (!done) {
				check(++ticks < 1200, "unloading ends, " + start);
				int sent = SENT.getAndSet(0);
				spam[0] = Math.max(0, spam[0] - 1) + 20 * sent;
				spam[1] = Math.max(spam[1], spam[0]);
				server.runOnServer(s -> haulers(s).forEach(b -> stay.merge(b.getId(), 1, Integer::sum)));
				done = server.computeOnServer(s -> haulers(s).isEmpty() && dirtOnGround(s) + carried(s) == 100);
				context.waitTick();
			}
			for (int id : old) {
				if (start.equals("elsewhere")) {
					stay.remove(id);
				}
			}
			System.out.println("UNLOAD latency=" + latency + " operator=" + operator + " " + start + ": " + ticks + " ticks, each bot stayed " + stay.values() + ", spam " + spam[1]);
			check(stay.values().stream().allMatch(t -> t <= 20), "every bot leaves at once, " + start + ": " + stay);
			check(operator || spam[1] < 200, "no kick for spam: " + spam[1]);
			context.waitTicks(100);
			check(server.computeOnServer(s -> haulers(s).isEmpty()), "nobody came back, " + start);
			check(server.computeOnServer(s -> dirtOnGround(s) + carried(s)) == 100, "all items came out, " + start);
			int away = server.computeOnServer(s -> {
				int count = 0;
				for (var entity : s.overworld().getAllEntities()) {
					if (entity instanceof net.minecraft.world.entity.item.ItemEntity item && item.distanceTo(me(s)) > 10) {
						count += item.getItem().getCount();
					}
				}
				return count;
			});
			check(away == 0, "the items are where I am, " + start);
		}
	}

	private static volatile int latency;

	/** Everything the server says reaches the client this much later, in the same order. */
	private static void setLatency(ClientGameTestContext context, int millis) {
		context.runOnClient(client -> {
			if (latency == 0 && millis > 0) {
				try {
					var field = net.minecraft.network.Connection.class.getDeclaredField("channel");
					field.setAccessible(true);
					var channel = (io.netty.channel.Channel) field.get(client.getConnection().getConnection());
					channel.pipeline().addFirst("latency", new io.netty.channel.ChannelInboundHandlerAdapter() {
						@Override
						public void channelRead(io.netty.channel.ChannelHandlerContext ctx, Object message) {
							ctx.executor().schedule(() -> {
								ctx.fireChannelRead(message);
								ctx.fireChannelReadComplete();
							}, latency, java.util.concurrent.TimeUnit.MILLISECONDS);
						}
					});
				} catch (ReflectiveOperationException e) {
					throw new AssertionError(e);
				}
			}
			latency = Math.max(millis, 1);
		});
	}

	private static final java.util.concurrent.atomic.AtomicInteger SENT = new java.util.concurrent.atomic.AtomicInteger();

	static {
		net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents.COMMAND.register(c -> SENT.incrementAndGet());
	}

	private static final String TWEAKEROO = "fi.dy.masa.tweakeroo.config.FeatureToggle";
	private static final String TWEAKERMORE = "me.fallenbreath.tweakermore.config.TweakerMoreConfigs";
	private static final String MINIHUD = "fi.dy.masa.minihud.config.RendererToggle";

	/** Needs Tweakeroo, TweakerMore, MiniHUD, Litematica, Item Scroller and malilib in libs-test/. */
	private static void testSwitches(ClientGameTestContext context, TestServerContext server) {
		click(context, "开关");
		context.takeScreenshot("10-switches-off");
		String[][] all = {
				{"自动换工具", TWEAKEROO, "TWEAK_TOOL_SWITCH"}, {"经验修补", TWEAKEROO, "TWEAK_REPAIR_MODE"}, {"夜视", TWEAKEROO, "TWEAK_GAMMA_OVERRIDE"},
				{"灵活放置", TWEAKEROO, "TWEAK_FLEXIBLE_BLOCK_PLACEMENT"},
				{"拿投影材料", TWEAKERMORE, "AUTO_COLLECT_MATERIAL_LIST_ITEM"}, {"放回箱子", TWEAKERMORE, "AUTO_PUT_BACK_EXISTED_ITEM"},
				{"装满箱子", TWEAKERMORE, "AUTO_FILL_CONTAINER"}, {"清空箱子", TWEAKERMORE, "AUTO_CLEAN_CONTAINER"},
				{"亮度", MINIHUD, "OVERLAY_LIGHT_LEVEL"}, {"史莱姆区块", MINIHUD, "OVERLAY_SLIME_CHUNKS_OVERLAY"}};
		for (String gone : new String[]{"中继器调档", "照投影放", "潜影盒内容", "村民附魔书", "活塞顺序"}) {
			check(!hasButton(context, gone), gone + " is not on the page");
		}
		for (String[] one : all) {
			boolean before = isOn(context, one);
			click(context, one[0]);
			check(isOn(context, one) != before, one[0] + " changes");
			click(context, one[0]);
			check(isOn(context, one) == before, one[0] + " changes back");
		}
		click(context, "全部关掉");
		for (String[] one : all) {
			check(!isOn(context, one), one[0] + " is off");
		}

		// Of the container features only the last one stays on, and the corner of the screen names it.
		for (int i = 4; i <= 7; i++) {
			click(context, all[i][0]);
			for (int j = 4; j <= 7; j++) {
				check(isOn(context, all[j]) == (i == j), all[j][0] + " after turning on " + all[i][0]);
			}
		}
		check(isOn(context, new String[]{"", TWEAKERMORE, "CONTAINER_PROCESSOR_HINT"}), "the reminder is on");
		click(context, "自动换工具");
		click(context, "灵活放置");
		context.getInput().setCursorPos(450, 385);
		context.waitTicks(3);
		context.takeScreenshot("11-switches-on");

		// The switch really works: opening a chest throws out what is in it.
		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitForScreen(null);
		context.waitTicks(5);
		context.takeScreenshot("12-reminder");
		server.runCommand("clear @a");
		server.runCommand("kill @e[type=item]");
		server.runOnServer(s -> {
			ServerPlayer me = me(s);
			var pos = me.blockPosition().relative(me.getDirection(), 2);
			var level = s.overworld();
			level.setBlockAndUpdate(pos, net.minecraft.world.level.block.Blocks.CHEST.defaultBlockState());
			var chest = (net.minecraft.world.level.block.entity.ChestBlockEntity) level.getBlockEntity(pos);
			chest.setItem(0, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 64));
			chest.setItem(5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIRT, 36));
			me.openMenu(chest);
		});
		server.waitFor(s -> dirtOnGround(s) + carried(s) == 100, 200);
		context.waitForScreen(null);

		context.getInput().pressKey(InputConstants.KEY_V);
		context.waitForScreen(PanelScreen.class);
		click(context, "全部关掉");
		check(!isOn(context, all[7]) && !isOn(context, all[0]), "everything is off again");
	}

	private static boolean isOn(ClientGameTestContext context, String[] option) {
		return context.computeOnClient(client -> {
			try {
				Object value = Class.forName(option[1]).getField(option[2]).get(null);
				return (Boolean) Class.forName("fi.dy.masa.malilib.config.IConfigBoolean").getMethod("getBooleanValue").invoke(value);
			} catch (ReflectiveOperationException e) {
				throw new AssertionError(e);
			}
		});
	}

	private static boolean hasButton(ClientGameTestContext context, String text) {
		return context.computeOnClient(client -> client.gui.screen().children().stream()
				.anyMatch(c -> c instanceof net.minecraft.client.gui.components.AbstractWidget w && w.getMessage().getString().equals(text)));
	}

	private static java.util.List<ServerPlayer> haulers(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream().filter(p -> p.getScoreboardName().toLowerCase(java.util.Locale.ROOT).startsWith("mover")).toList();
	}

	private static int carried(net.minecraft.server.MinecraftServer server) {
		return me(server).getInventory().countItem(net.minecraft.world.item.Items.DIRT);
	}

	private static int dirtOnGround(net.minecraft.server.MinecraftServer server) {
		int count = 0;
		for (var entity : server.overworld().getAllEntities()) {
			if (entity instanceof net.minecraft.world.entity.item.ItemEntity item && item.getItem().is(net.minecraft.world.item.Items.DIRT)) {
				count += item.getItem().getCount();
			}
		}
		return count;
	}

	private static java.nio.file.Path configFile() {
		return FabricLoader.getInstance().getConfigDir().resolve("bot-panel.json");
	}

	private static void writeConfig(String text) {
		try {
			java.nio.file.Files.writeString(configFile(), text);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static String readConfig() {
		try {
			return java.nio.file.Files.readString(configFile());
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
	}

	private static void click(ClientGameTestContext context, String text) {
		context.clickScreenButton(text);
		context.waitTick();
	}

	private static String me(TestServerContext server) {
		return server.computeOnServer(s -> me(s).getScoreboardName());
	}

	private static ServerPlayer me(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream()
				.filter(p -> !p.getScoreboardName().equalsIgnoreCase(BOT) && !p.getScoreboardName().toLowerCase(java.util.Locale.ROOT).startsWith("mover")).findFirst().orElseThrow();
	}

	private static ServerPlayer bot(net.minecraft.server.MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream()
				.filter(p -> p.getScoreboardName().equalsIgnoreCase(BOT)).findFirst().orElse(null);
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			throw new AssertionError(what);
		}
	}
}
