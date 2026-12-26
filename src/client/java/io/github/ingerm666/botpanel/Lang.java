package io.github.ingerm666.botpanel;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** Two-language UI text. The board can stay Chinese while the game itself runs in English. */
final class Lang {
	private Lang() {
	}

	static boolean chinese() {
		String language = BotPanelClient.config().language;
		if (language.isBlank() || language.equals("auto")) {
			language = Minecraft.getInstance().options.languageCode;
		}
		return language.startsWith("zh");
	}

	static String t(String zh, String en) {
		return chinese() ? zh : en;
	}

	static Component c(String zh, String en) {
		return Component.literal(t(zh, en));
	}
}
