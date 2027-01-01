package io.github.ingerm666.botpanel.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A tick rate below 20 slows the whole client down, and with it the player. In my own world only the world should
 * slow down, so the client keeps its normal speed.
 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@ModifyReturnValue(method = "getTickTargetMillis", at = @At("RETURN"))
	private float botpanel$keepMySpeed(float millis, float normal) {
		return ((Minecraft) (Object) this).hasSingleplayerServer() ? Math.min(millis, normal) : millis;
	}
}
