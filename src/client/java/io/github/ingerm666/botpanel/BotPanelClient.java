package io.github.ingerm666.botpanel;

import com.mojang.blaze3d.platform.InputConstants;
import java.io.IOException;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BotPanelClient implements ClientModInitializer {
	public static final String MOD_ID = "bot-panel";
	static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private static PanelConfig config = new PanelConfig();
	/** False while the file on disk could not be read, so that a typo never costs the player their buttons. */
	private static boolean mayOverwrite;
	private static KeyMapping openKey;

	@Override
	public void onInitializeClient() {
		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		openKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.bot-panel.open", InputConstants.Type.KEYBOARD, InputConstants.KEY_V, category));
		reload();

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Bots.tick(client);
			FlySpeed.tick(client);
			while (openKey.consumeClick()) {
				if (client.player != null && client.gui.screen() == null) {
					open(client);
				}
			}
		});
		ClientSendMessageEvents.COMMAND.register(command -> Sender.onSent());
		ClientSendMessageEvents.CHAT.register(message -> Sender.onSent());
		ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
			if (!overlay) {
				Sender.onReply(message.getString());
			}
		});
	}

	static void open(Minecraft client) {
		// Reading the file on every opening is what makes hand edits show up without a restart.
		reload();
		client.gui.setScreen(new PanelScreen());
	}

	static KeyMapping openKey() {
		return openKey;
	}

	static PanelConfig config() {
		return config;
	}

	private static void reload() {
		try {
			config = PanelConfig.load();
			mayOverwrite = true;
		} catch (IOException e) {
			mayOverwrite = false;
			LOGGER.error("Could not read bot-panel.json", e);
			Sender.info(Lang.t("配置文件有错，先不保存改动：", "Config file is broken, changes are not saved: ") + e.getMessage());
		}
	}

	static void save() {
		if (!mayOverwrite) {
			Sender.info(Lang.t("没保存：先修好 bot-panel.json", "Not saved: fix bot-panel.json first"));
			return;
		}
		try {
			config.save();
		} catch (IOException e) {
			LOGGER.error("Could not save bot-panel.json", e);
			Sender.info(Lang.t("保存失败：", "Could not save: ") + e.getMessage());
		}
	}

	/** Identifies the world or server, so that bots and points from one never show up in another. */
	static String worldKey() {
		Minecraft client = Minecraft.getInstance();
		if (client.hasSingleplayerServer()) {
			return PanelConfig.SINGLEPLAYER + "/" + client.getSingleplayerServer().getWorldData().getLevelName();
		}
		ServerData server = client.getCurrentServer();
		return server == null ? "unknown" : server.ip;
	}
}
