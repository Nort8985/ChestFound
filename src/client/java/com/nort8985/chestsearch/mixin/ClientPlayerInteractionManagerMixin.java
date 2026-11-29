package com.nort8985.chestsearch.mixin;

import com.nort8985.chestsearch.scanner.ContainerDetector;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Remembers which block the player interacted with.
 *
 * <p>Minecraft does not tell a client which container it just opened: the packet carries only the
 * window id. The block the player right-clicked is the container the server processed, so it is
 * captured here and used by {@code ContainerDetector} when the container screen opens.
 *
 * <p>This is purely a read of the vanilla interaction result. Nothing is sent to the server and the
 * interaction is not modified.
 */
@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
	@Inject(method = "interactBlock", at = @At("RETURN"))
	private void chestsearch$rememberInteraction(ClientPlayerEntity player, Hand hand, BlockHitResult hitResult,
			CallbackInfoReturnable<ActionResult> cir) {
		ContainerDetector.rememberInteraction(hitResult);
	}
}
