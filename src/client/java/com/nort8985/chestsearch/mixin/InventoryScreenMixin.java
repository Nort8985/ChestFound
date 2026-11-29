package com.nort8985.chestsearch.mixin;

import com.nort8985.chestsearch.gui.ChestSearchScreen;
import com.nort8985.chestsearch.gui.widget.InventoryButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.recipebook.RecipeBookWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the ChestSearch button to the player inventory screen.
 *
 * <p>The button is positioned relative to the recipe book toggle so it does not overlap the vanilla
 * UI. It is drawn after the inventory background and handles its own click before the vanilla
 * handler sees it.
 */
@Mixin(InventoryScreen.class)
public abstract class InventoryScreenMixin {
	@Shadow
	protected int x;

	@Shadow
	protected int y;

	@Shadow
	protected int backgroundWidth;

	private InventoryButton chestsearch$button;

	@Inject(method = "init", at = @At("TAIL"))
	private void chestsearch$createButton(CallbackInfo ci) {
		var mod = com.nort8985.chestsearch.client.ChestSearchClient.get();
		if (mod == null || mod.getConfig() == null || !mod.getConfig().config.showInventoryButton) {
			chestsearch$button = null;
			return;
		}
		int buttonX = x + backgroundWidth + 2;
		int buttonY = y + 4;
		MinecraftClient client = MinecraftClient.getInstance();
		if (buttonX + 18 > client.getWindow().getScaledWidth()) {
			// Recipe book opens to the right; fall back to the left side of the inventory.
			buttonX = x - 18;
		}
		chestsearch$button = new InventoryButton(buttonX, buttonY,
				Text.translatable("chestsearch.button.open.tooltip"),
				() -> MinecraftClient.getInstance().setScreen(new ChestSearchScreen()));
	}

	@Inject(method = "drawBackground", at = @At("TAIL"))
	private void chestsearch$drawButton(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
		if (chestsearch$button == null) {
			return;
		}
		chestsearch$button.render(context, mouseX, mouseY, delta);
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void chestsearch$mouseClicked(Click click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
		if (chestsearch$button != null && chestsearch$button.mouseClicked(click, doubled)) {
			cir.setReturnValue(true);
		}
	}
}
