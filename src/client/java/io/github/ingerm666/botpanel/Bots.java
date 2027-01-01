package io.github.ingerm666.botpanel;

import io.github.ingerm666.botpanel.PanelConfig.Point;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Turns board clicks into Carpet /player commands, in the right order and at the right time. */
final class Bots {
	private static final double LOOK_RANGE = 128;
	private static final int ONLINE_TIMEOUT = 200;
	private static final int DISMOUNT_TIMEOUT = 1200;
	private static final int STEP_DELAY = 5;
	/** A bot this close already stands where it should unload. */
	private static final double NEAR = 4;
	/** How long a told-off bot may stay in the player list before it is told again. */
	private static final int LEAVE_TIMEOUT = 60;
	private static final int LEAVE_TRIES = 4;
	/** A bot that joins late must still unload and leave, but no longer holds back the others. */
	private static final int LATE_TIMEOUT = 2400;

	/** What the board last told each bot to do. This is what "save as point" stores. */
	private static final Map<String, Point> LAST = new HashMap<>();
	private static final Map<String, Deque<Step>> JOBS = new LinkedHashMap<>();

	/** Bots called a moment ago that the server has not listed yet, and how many ticks we still expect them. */
	private static final Map<String, Integer> COMING = new HashMap<>();

	private static final class Step {
		final BooleanSupplier ready;
		final Runnable action;
		String onTimeout;
		int ticksLeft;
		int delay = STEP_DELAY;
		/** Commands this step sends at once. */
		int lines = 1;
		/** The room for its commands was set aside before the bot was called, so it never has to wait for it. */
		boolean reserved;
		/** Part of an unload that is under way. */
		boolean unload;
		/** What to do instead of giving up when the time is over. */
		Runnable late;

		Step(BooleanSupplier ready, int timeout, String onTimeout, Runnable action) {
			this.ready = ready;
			this.ticksLeft = timeout;
			this.onTimeout = onTimeout;
			this.action = action;
		}
	}

	private Bots() {
	}

	static void tick(Minecraft client) {
		Sender.tick();
		if (client.player == null) {
			JOBS.clear();
			LAST.clear();
			COMING.clear();
			return;
		}
		COMING.replaceAll((bot, left) -> left - 1);
		COMING.entrySet().removeIf(e -> e.getValue() <= 0 || online(e.getKey()));
		for (Iterator<Deque<Step>> it = JOBS.values().iterator(); it.hasNext(); ) {
			Deque<Step> steps = it.next();
			Step step = steps.peek();
			if (step == null) {
				it.remove();
			} else if (step.delay > 0) {
				step.delay--;
			} else if (step.ready.getAsBoolean()) {
				if (step.reserved || Sender.canQueue(step.lines + reservedLines())) {
					steps.poll();
					step.action.run();
				}
			} else if (--step.ticksLeft <= 0) {
				if (step.late != null) {
					steps.poll();
					step.late.run();
					continue;
				}
				if (!step.onTimeout.isEmpty()) {
					Sender.info(step.onTimeout);
				}
				it.remove();
			}
		}
	}

	static boolean validName(String name) {
		return name.matches("[A-Za-z0-9_]{1,16}");
	}

	static boolean online(String bot) {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && player.connection.getPlayerInfoIgnoreCase(bot) != null;
	}

	/** The point under my crosshair, or null when I am looking at nothing within range. */
	static Vec3 lookTarget(LocalPlayer player) {
		HitResult hit = player.pick(LOOK_RANGE, 1, false);
		return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
	}

	/** My own place and view, as a pose for the given bot. */
	static Point myPose(String bot) {
		LocalPlayer player = Minecraft.getInstance().player;
		Point pose = new Point();
		pose.bot = bot;
		pose.world = BotPanelClient.worldKey();
		pose.dimension = player.level().dimension().identifier().toString();
		pose.x = player.getX();
		pose.y = player.getY();
		pose.z = player.getZ();
		pose.yaw = Mth.wrapDegrees(player.getYRot());
		pose.pitch = player.getXRot();
		pose.mount = player.isPassenger();
		return pose;
	}

	/** The pose to save: what the bot was last told, or my own pose if the board has not moved it yet. */
	static Point poseToSave(String bot) {
		Point last = LAST.get(key(bot));
		return copy(last == null ? myPose(bot) : last);
	}

	static boolean knowsPose(String bot) {
		return LAST.containsKey(key(bot));
	}

	static void spawnLikeMe(String bot) {
		restore(myPose(bot));
	}

	/** Puts the bot at the pose. A bot that is already online is taken offline first, then respawned there. */
	static void restore(Point point) {
		Point pose = copy(point);
		String bot = pose.bot;
		if (!available()) {
			return;
		}
		Deque<Step> steps = new ArrayDeque<>();
		LAST.put(key(bot), pose);

		if (online(bot)) {
			steps.add(now(() -> player(bot, "kill")));
			steps.add(new Step(() -> !online(bot), ONLINE_TIMEOUT,
					bot + Lang.t(" 没有下线，停在这一步", " did not leave, stopped here"), () -> spawn(pose)));
		} else {
			steps.add(now(() -> spawn(pose)));
		}

		String missing = bot + Lang.t(" 没有上线，看聊天栏里服务器的回复", " did not join, check the server's reply in chat");
		if (pose.mount) {
			steps.add(new Step(() -> online(bot), ONLINE_TIMEOUT, missing, () -> {
				if (iAmRiding()) {
					Sender.info(Lang.t("你先下车，", "Get out of the seat, ") + bot + Lang.t(" 会自动坐上去", " will take it"));
				}
			}));
			steps.add(new Step(() -> !iAmRiding(), DISMOUNT_TIMEOUT,
					Lang.t("等你下车太久，没让假人上车", "Waited too long for you to dismount"), () -> player(bot, "mount")));
			steps.add(new Step(() -> true, 1, "", () -> look(bot, pose)));
		}
		if (!pose.steps.isEmpty()) {
			steps.add(new Step(() -> online(bot), ONLINE_TIMEOUT, missing, () -> {
			}));
			addSteps(steps, bot, pose.steps);
		}
		JOBS.put(key(bot), steps);
	}

	private static Step now(Runnable action) {
		Step step = new Step(() -> true, 1, "", action);
		step.delay = 0;
		return step;
	}

	/** Calls the bots to my place, wherever they were. */
	static void summon(List<String> bots) {
		if (available()) {
			bots.forEach(Bots::summon);
		}
	}

	private static void summon(String bot) {
		Point pose = myPose(bot);
		pose.mount = false;
		restore(pose);
	}

	/** Takes the bots offline, also those that are still on their way in. They keep their items. */
	static void dismiss(List<String> bots) {
		if (!available()) {
			return;
		}
		boolean any = false;
		for (String bot : bots) {
			boolean coming = JOBS.remove(key(bot)) != null || COMING.containsKey(key(bot));
			if (!coming && !online(bot)) {
				continue;
			}
			any = true;
			Deque<Step> steps = new ArrayDeque<>();
			// One that never shows up is gone, which is what was asked for.
			Step leave = new Step(() -> online(bot), ONLINE_TIMEOUT, "", () -> player(bot, "kill"));
			leave.delay = coming ? STEP_DELAY : 0;
			steps.add(leave);
			JOBS.put(key(bot), steps);
		}
		if (!any) {
			Sender.info(Lang.t("他们都不在线", "None of them is online"));
		}
	}

	/** Every bot throws out everything where it stands and stays. A bot on its way in does so once it is there. */
	static void dropAll(List<String> bots) {
		if (!available()) {
			return;
		}
		boolean any = false;
		for (String bot : bots) {
			if (!online(bot) && !JOBS.containsKey(key(bot)) && !COMING.containsKey(key(bot))) {
				continue;
			}
			any = true;
			if (unloading(bot)) {
				continue;
			}
			Step drop = new Step(() -> online(bot), ONLINE_TIMEOUT, bot + Lang.t(" 不在线", " is not online"),
					() -> player(bot, "dropStack all"));
			JOBS.computeIfAbsent(key(bot), k -> new ArrayDeque<>()).add(drop);
		}
		if (!any) {
			Sender.info(Lang.t("他们都不在线", "None of them is online"));
		}
	}

	/**
	 * Calls the bots to my place; each one throws out everything it carries and leaves at once. A bot that lingers
	 * picks up what the others threw, so none is called before all of its commands can be sent without waiting.
	 */
	static void unload(List<String> bots) {
		if (!available()) {
			return;
		}
		for (String bot : bots) {
			if (unloading(bot)) {
				continue;
			}
			Point pose = myPose(bot);
			pose.mount = false;
			Deque<Step> steps = new ArrayDeque<>();
			Step start = new Step(() -> Sender.canBurst(unloadLines(pose) + reservedLines()), Integer.MAX_VALUE, "", () -> startUnload(steps, pose));
			start.delay = 0;
			start.reserved = true;
			start.lines = 0;
			start.unload = true;
			steps.add(start);
			JOBS.put(key(bot), steps);
		}
	}

	private static boolean unloading(String bot) {
		Deque<Step> steps = JOBS.get(key(bot));
		return steps != null && !steps.isEmpty() && steps.peekLast().unload;
	}

	/** Commands that bots already called will still send. */
	private static int reservedLines() {
		return JOBS.values().stream().flatMap(Deque::stream).filter(s -> s.reserved).mapToInt(s -> s.lines).sum();
	}

	private static int unloadLines(Point pose) {
		return near(pose) ? 2 : online(pose.bot) ? 4 : 3;
	}

	private static boolean near(Point pose) {
		LocalPlayer me = Minecraft.getInstance().player;
		return online(pose.bot) && me.level().dimension().identifier().toString().equals(pose.dimension)
				&& me.level().players().stream().anyMatch(p -> p.getScoreboardName().equalsIgnoreCase(pose.bot)
				&& p.position().distanceTo(new Vec3(pose.x, pose.y, pose.z)) < NEAR);
	}

	private static void startUnload(Deque<Step> steps, Point pose) {
		String bot = pose.bot;
		if (near(pose)) {
			dropAndLeave(steps, bot, LEAVE_TRIES);
			return;
		}
		LAST.put(key(bot), pose);
		if (online(bot)) {
			player(bot, "kill");
			Step again = unloadStep(() -> !online(bot), ONLINE_TIMEOUT, () -> spawn(pose));
			again.onTimeout = bot + Lang.t(" 没有下线，停在这一步", " did not leave, stopped here");
			again.reserved = true;
			steps.add(again);
		} else {
			spawn(pose);
		}
		// The server lists a bot in the same go in which it loads its items and places it, so listed means ready.
		Step drop = unloadStep(() -> online(bot), ONLINE_TIMEOUT, () -> dropAndLeave(steps, bot, LEAVE_TRIES));
		drop.lines = 2;
		drop.reserved = true;
		drop.late = () -> {
			Sender.info(bot + Lang.t(" 没有上线，看聊天栏里服务器的回复", " did not join, check the server's reply in chat"));
			Step later = unloadStep(() -> online(bot), LATE_TIMEOUT, () -> dropAndLeave(steps, bot, LEAVE_TRIES));
			later.lines = 2;
			steps.add(later);
		};
		steps.add(drop);
	}

	/** Both at once, and again as long as the server still lists the bot. */
	private static void dropAndLeave(Deque<Step> steps, String bot, int tries) {
		player(bot, "dropStack all");
		player(bot, "kill");
		Step gone = unloadStep(() -> !online(bot), LEAVE_TIMEOUT, () -> {
		});
		gone.lines = 0;
		gone.reserved = true;
		if (tries > 1) {
			gone.late = () -> {
				Step retry = unloadStep(() -> true, 1, () -> {
					if (online(bot)) {
						dropAndLeave(steps, bot, tries - 1);
					}
				});
				retry.lines = 2;
				steps.add(retry);
			};
		} else {
			gone.onTimeout = bot + Lang.t(" 还在线，没走掉", " is still online");
		}
		steps.add(gone);
	}

	private static Step unloadStep(BooleanSupplier ready, int timeout, Runnable action) {
		Step step = new Step(ready, timeout, "", action);
		step.delay = 0;
		step.unload = true;
		return step;
	}

	/** The server only tells the client about commands it may use, so a missing /player means it cannot work here. */
	private static boolean available() {
		LocalPlayer me = Minecraft.getInstance().player;
		if (me.connection.getCommands().getRoot().getChild("player") != null) {
			return true;
		}
		Sender.info(Lang.t("这里用不了 /player：没装 Carpet，或者你没有权限", "/player is not available here: no Carpet, or no permission"));
		return false;
	}

	/** Runs the steps of a point on a bot that is already in the game. */
	static void runSteps(Point point) {
		if (!available()) {
			return;
		}
		if (!online(point.bot)) {
			Sender.info(point.bot + Lang.t(" 不在线", " is not online"));
			return;
		}
		Deque<Step> steps = new ArrayDeque<>();
		addSteps(steps, point.bot, point.steps);
		JOBS.put(key(point.bot), steps);
	}

	private static void addSteps(Deque<Step> queue, String bot, List<String> lines) {
		int extraDelay = 0;
		for (String line : List.copyOf(lines)) {
			if (Steps.isWait(line)) {
				extraDelay += Steps.waitTicks(line);
				continue;
			}
			Step step = new Step(() -> true, 1, "", () -> {
				if (Steps.isRaw(line)) {
					Sender.sendAll(List.of(line), bot);
				} else {
					player(bot, line);
				}
			});
			step.delay += extraDelay;
			extraDelay = 0;
			queue.add(step);
		}
	}

	/** "look at x y z" for the point under my crosshair, or null when there is none. */
	static String lookStep() {
		Vec3 target = lookTarget(Minecraft.getInstance().player);
		return target == null ? null
				: "look at " + Sender.number(target.x) + " " + Sender.number(target.y) + " " + Sender.number(target.z);
	}

	static void lookWhereILook(String bot) {
		if (!available()) {
			return;
		}
		LocalPlayer me = Minecraft.getInstance().player;
		Vec3 target = lookTarget(me);
		Point pose = LAST.get(key(bot));
		if (target == null) {
			if (pose != null) {
				pose.yaw = Mth.wrapDegrees(me.getYRot());
				pose.pitch = me.getXRot();
			}
			player(bot, "look " + Sender.number(Mth.wrapDegrees(me.getYRot())) + " " + Sender.number(me.getXRot()));
			return;
		}
		if (pose != null) {
			aim(pose, target);
		}
		player(bot, "look at " + Sender.number(target.x) + " " + Sender.number(target.y) + " " + Sender.number(target.z));
	}

	static void act(String bot, String action) {
		if (!available()) {
			return;
		}
		Point pose = LAST.get(key(bot));
		if (pose != null) {
			Steps.record(pose.steps, action);
			if (action.equals("mount")) {
				pose.mount = true;
			} else if (action.equals("dismount")) {
				pose.mount = false;
			}
		}
		if (action.equals("kill") || action.equals("stop")) {
			JOBS.remove(key(bot));
		}
		player(bot, action);
	}

	private static void spawn(Point pose) {
		COMING.put(key(pose.bot), ONLINE_TIMEOUT);
		player(pose.bot, "spawn at " + Sender.number(pose.x) + " " + Sender.number(pose.y) + " " + Sender.number(pose.z)
				+ " facing " + Sender.number(pose.yaw) + " " + Sender.number(pose.pitch)
				+ " in " + pose.dimension);
	}

	private static void look(String bot, Point pose) {
		player(bot, "look " + Sender.number(pose.yaw) + " " + Sender.number(pose.pitch));
	}

	private static void player(String bot, String rest) {
		Sender.send("/player " + bot + " " + rest);
	}

	private static boolean iAmRiding() {
		LocalPlayer me = Minecraft.getInstance().player;
		return me != null && me.isPassenger();
	}

	/** Stores the direction from the bot's eyes to the target, so that a saved point looks at the same spot. */
	private static void aim(Point pose, Vec3 target) {
		double dx = target.x - pose.x;
		double dy = target.y - (pose.y + 1.62);
		double dz = target.z - pose.z;
		pose.yaw = (float) Mth.wrapDegrees(Math.toDegrees(Math.atan2(dz, dx)) - 90);
		pose.pitch = (float) Mth.wrapDegrees(-Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz))));
	}

	private static String key(String bot) {
		return bot.toLowerCase(Locale.ROOT);
	}

	private static Point copy(Point from) {
		Point to = new Point();
		to.name = from.name;
		to.world = from.world;
		to.bot = from.bot;
		to.dimension = from.dimension;
		to.x = from.x;
		to.y = from.y;
		to.z = from.z;
		to.yaw = from.yaw;
		to.pitch = from.pitch;
		to.mount = from.mount;
		to.steps = new ArrayList<>(from.steps);
		return to;
	}
}
