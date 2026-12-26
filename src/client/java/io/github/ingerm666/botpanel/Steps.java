package io.github.ingerm666.botpanel;

import static io.github.ingerm666.botpanel.Lang.t;

import java.util.List;

/**
 * One step of a saved point is one line of text:
 * "wait 20", a Carpet action such as "use continuous", or a full command or chat line ("/..." or "!!...").
 */
final class Steps {
	private static final int MAX_WAIT = 72000;

	private Steps() {
	}

	static boolean isWait(String step) {
		return step.matches("wait \\d{1,5}");
	}

	static int waitTicks(String step) {
		return Math.min(MAX_WAIT, Integer.parseInt(step.substring(5)));
	}

	/** Lines sent as they are, instead of going to the bot through /player. */
	static boolean isRaw(String step) {
		return step.startsWith("/") || step.startsWith("!!");
	}

	/** Adds what the player just made the bot do, dropping earlier steps it replaces. */
	static void record(List<String> steps, String action) {
		String verb = action.split(" ")[0];
		switch (verb) {
			case "stop" -> steps.removeIf(Steps::keepsGoing);
			case "use", "attack" -> {
				// Single clicks are usually just trying things out. They can be added by hand.
				if (!keepsGoing(action)) {
					return;
				}
				steps.removeIf(s -> s.startsWith(verb + " ") && keepsGoing(s));
				steps.add(action);
			}
			case "hotbar" -> {
				steps.removeIf(s -> s.startsWith("hotbar "));
				// Choose the item first, then use it.
				steps.addFirst(action);
			}
			case "sneak" -> {
				steps.remove("sneak");
				steps.add(action);
			}
			case "unsneak" -> steps.remove("sneak");
			default -> {
			}
		}
	}

	private static boolean keepsGoing(String step) {
		return step.matches("(use|attack) (continuous|interval \\d+)");
	}

	static String describe(String step) {
		if (isWait(step)) {
			return t("等 ", "Wait ") + waitTicks(step) + " tick";
		}
		String[] words = step.split(" ");
		String last = words[words.length - 1];
		if (step.matches("(use|attack) interval \\d+")) {
			return t("每 ", "Every ") + last + " tick " + (words[0].equals("use") ? t("右键", "use") : t("左键", "attack"));
		}
		if (step.matches("hotbar [1-9]")) {
			return t("手持第 ", "Hold slot ") + last + t(" 格", "");
		}
		if (step.startsWith("look at ")) {
			return t("看向 ", "Look at ") + step.substring(8);
		}
		return switch (step) {
			case "use once" -> t("右键一次", "Use once");
			case "use continuous" -> t("一直右键", "Hold use");
			case "attack once" -> t("左键一次", "Attack once");
			case "attack continuous" -> t("一直左键", "Hold attack");
			case "stop" -> t("停止动作", "Stop");
			case "sneak" -> t("潜行", "Sneak");
			case "unsneak" -> t("取消潜行", "Unsneak");
			case "mount" -> t("坐上旁边的车", "Ride nearest");
			case "dismount" -> t("下车", "Dismount");
			case "jump once" -> t("跳一下", "Jump once");
			case "dropStack all" -> t("扔出所有东西", "Drop everything");
			case "dropStack mainhand" -> t("扔出手上这组", "Drop held stack");
			case "swapHands" -> t("换到副手", "Swap hands");
			case "kill" -> t("下线", "Remove from game");
			default -> step;
		};
	}

	static String summary(List<String> steps) {
		if (steps.isEmpty()) {
			return "";
		}
		return String.join(" → ", steps.stream().map(Steps::describe).toList());
	}
}
