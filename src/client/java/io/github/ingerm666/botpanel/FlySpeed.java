package io.github.ingerm666.botpanel;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Abilities;

/** How fast I fly in creative in my own worlds. Lives on the client only, nothing is written into the world. */
final class FlySpeed {
	static final double MIN = 0.1;
	static final double MAX = 20;
	private static final float NORMAL = 0.05f;

	private static boolean changed;

	private FlySpeed() {
	}

	/** The server sends the normal speed again on every change of game mode or world, so this keeps checking. */
	static void tick(Minecraft client) {
		if (client.player == null) {
			changed = false;
			return;
		}
		Abilities abilities = client.player.getAbilities();
		double times = BotPanelClient.config().flySpeed;
		// Only creative: a spectator sets the speed with the mouse wheel.
		if (client.hasSingleplayerServer() && abilities.instabuild && times != 1) {
			abilities.setFlyingSpeed((float) (NORMAL * times));
			changed = true;
		} else if (changed) {
			abilities.setFlyingSpeed(NORMAL);
			changed = false;
		}
	}
}
