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

			if (FabricLoader.getInstance().isModLoaded("carpet")) {
				testBots(context, server);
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

			click(context, "编辑按钮");
			click(context, "§e永远白天");
			context.takeScreenshot("7-edit-button");
			click(context, "取消");

			context.getInput().pressKey(InputConstants.KEY_V);
			context.waitForScreen(null);
		}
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

		// Save, move away, restore by replacing the online bot.
		click(context, "一直右键");
		context.waitTicks(5);
		var before = server.computeOnServer(s -> bot(s).position());
		float yaw = server.computeOnServer(s -> bot(s).getYRot());
		click(context, "存成记录点");
		server.runCommand("tp " + BOT + " ~5 ~ ~5 0 0");
		click(context, "记录点");
		context.takeScreenshot("4-points");
		int oldId = server.computeOnServer(s -> bot(s).getId());
		click(context, "恢复假人");
		server.waitFor(s -> bot(s) != null && bot(s).getId() != oldId, 400);
		context.waitTicks(20);
		server.runOnServer(s -> {
			check(bot(s).position().distanceTo(before) < 0.6, "bot is back: " + bot(s).position() + " / " + before);
			check(Math.abs(Mth.wrapDegrees(bot(s).getYRot() - yaw)) < 0.5, "bot view is back: " + bot(s).getYRot() + " / " + yaw);
		});
		context.takeScreenshot("5-restored");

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
				.filter(p -> !p.getScoreboardName().equalsIgnoreCase(BOT)).findFirst().orElseThrow();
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
