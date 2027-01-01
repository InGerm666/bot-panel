package io.github.ingerm666.botpanel;

import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.phys.Vec3;

/** Sends commands exactly as if typed in chat, and keeps the last reply for the status line. */
final class Sender {
	private static final long REPLY_WINDOW_MS = 4000;

	private static String status = "";
	private static String reply = "";
	private static long lastSent;

	/**
	 * Vanilla servers kick players who are not operators for command spam: every line costs 20, one point is
	 * forgiven per tick, and 200 is too much. Queued commands wait so that we stay well below that. Only a burst
	 * that was planned as a whole may go up to the last safe line.
	 */
	private static final int LINE_COST = 20;
	/** A clock change this big is a new world or /time, not lag. */
	private static final int JUMP = 1200;
	private static final int QUEUE_LIMIT = 140;
	private static final int BURST_LIMIT = 180;
	private static int heat;
	private static long serverTime;
	/** How far our clock may be ahead of the server's. Forgiveness starts this much later, or lag would get us kicked. */
	private static final int MIN_SLACK = 10;
	private static final int MAX_SLACK = 40;
	private static int slack = MIN_SLACK;
	private static int grace;

	private Sender() {
	}

	static void tick() {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null) {
			heat = 0;
			return;
		}
		// The server forgives per tick of its own. Its clock runs on here and is set back whenever it lags, so only
		// time beyond the latest seen counts.
		long now = level.getGameTime();
		long passed = now - serverTime;
		if (!level.tickRateManager().runsNormally()) {
			passed = 1;
		} else if (passed <= 0 && passed > -JUMP) {
			slack = Math.clamp(MIN_SLACK - passed, slack, MAX_SLACK);
			return;
		} else if (Math.abs(passed) > JUMP) {
			passed = 0;
		}
		serverTime = now;
		if (now % 100 == 0 && slack > MIN_SLACK) {
			slack--;
		}
		long waited = Math.min(grace, passed);
		grace -= (int) waited;
		heat = (int) Math.max(0, heat - (passed - waited));
	}

	/** Counts every command, also those typed in chat. */
	static void onSent() {
		if (heat == 0) {
			grace = slack;
		}
		heat += LINE_COST;
	}

	/** Vanilla never kicks operators or the owner of a singleplayer world for command spam. */
	private static boolean unlimited() {
		Minecraft client = Minecraft.getInstance();
		return client.player != null && client.player.permissions().hasPermission(Permissions.COMMANDS_MODERATOR);
	}

	static boolean canQueue(int lines) {
		return unlimited() || heat + lines * LINE_COST <= QUEUE_LIMIT;
	}

	static boolean canBurst(int lines) {
		return unlimited() || heat + lines * LINE_COST <= BURST_LIMIT;
	}

	static String status() {
		return status;
	}

	static String reply() {
		return reply;
	}

	static void info(String text) {
		status = text;
		reply = "";
	}

	static void onReply(String text) {
		if (System.currentTimeMillis() - lastSent < REPLY_WINDOW_MS) {
			reply = text.replace('\n', ' ');
		}
	}

	static void sendAll(List<String> lines, String bot) {
		for (String line : lines) {
			send(expand(line, bot));
		}
	}

	static void send(String line) {
		LocalPlayer player = Minecraft.getInstance().player;
		line = line.strip();
		if (player == null || line.isEmpty() || line.equals("/")) {
			return;
		}
		status = "> " + line;
		reply = "";
		lastSent = System.currentTimeMillis();
		if (line.startsWith("/")) {
			player.connection.sendCommand(line.substring(1));
		} else {
			player.connection.sendChat(line);
		}
	}

	/** Placeholders for custom buttons: {x} {y} {z} {yaw} {pitch} are mine, {lx} {ly} {lz} is where I look. */
	private static String expand(String line, String bot) {
		LocalPlayer player = Minecraft.getInstance().player;
		if (player == null || line.indexOf('{') < 0) {
			return line;
		}
		Vec3 look = Bots.lookTarget(player);
		if (look == null) {
			look = player.position();
		}
		return line
				.replace("{x}", number(player.getX())).replace("{y}", number(player.getY())).replace("{z}", number(player.getZ()))
				.replace("{yaw}", number(player.getYRot())).replace("{pitch}", number(player.getXRot()))
				.replace("{lx}", number(look.x)).replace("{ly}", number(look.y)).replace("{lz}", number(look.z))
				.replace("{bot}", bot);
	}

	/** Always with decimals: Minecraft moves whole-number coordinates to the middle of the block. */
	static String number(double value) {
		return String.format(Locale.ROOT, "%.3f", value);
	}
}
