package com.nort8985.chestsearch.mixin;

import com.nort8985.chestsearch.gui.ChestSearchScreen;
import com.nort8985.chestsearch.gui.widget.InventoryButton;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.gui.screen.ingame.ShulkerBoxScreen;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds the ChestSearch button to container screens.
 *
 * <p>The button is placed next to the container title and drawn after the vanilla background, so it
 * follows the GUI scale and the container's own offset automatically. Clicking it opens the search
 * window without closing the container (the handler stays open, which keeps scanning active).
 */
@Mixin(HandledScreen.class)
public abstract class HandledScreenMixin {
	@Shadow
	protected int x;

	@Shadow
	protected int y;

	@Shadow
	protected int backgroundWidth;

	@Shadow
	public abstract ScreenHandler getScreenHandler();

	private InventoryButton chestsearch$button;

	@Inject(method = "init", at = @At("TAIL"))
	private void chestsearch$createButton(CallbackInfo ci) {
		HandledScreen<?> self = (HandledScreen<?>) (Object) this;
		chestsearch$button = null;
		if (self instanceof InventoryScreen) {
			// The player inventory gets its own button layout (see below).
			return;
		}
		if (!com.nort8985.chestsearch.client.ChestSearchClient.get().getConfig().config.showInventoryButton) {
			return;
		}
		// Place the button at the top right corner of the container window, clamped into the screen.
		MinecraftClient client = MinecraftClient.getInstance();
		int buttonX = x + backgroundWidth - 18;
		int buttonY = y + 4;
		if (buttonX + 16 > client.getWindow().getScaledWidth() - 2) {
			buttonX = client.getWindow().getScaledWidth() - 18;
		}
		if (buttonY < 2) {
			buttonY = 2;
		}
		chestsearch$button = new InventoryButton(buttonX, buttonY,
				Text.translatable("chestsearch.button.open"), () -> MinecraftClient.getInstance().setScreen(new ChestSearchScreen()));
	}

	@Inject(method = "drawBackground", at = @At("TAIL"))
	private void chestsearch$drawButton(DrawContext context, float delta, int mouseX, int mouseY, CallbackInfo ci) {
		if (chestsearch$button != null) {
			chestsearch$button.setPosition(x + backgroundWidth - 18, y + 4);
			chestsearch$button.render(context, mouseX, mouseY, delta);
		}
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void chestsearch$mouseClicked(Click click, boolean doubled, CallbackInfoReturnable<Boolean> cir) {
		if (chestsearch$button != null && chestsearch$button.mouseClicked(click, doubled)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "render", at = @At("HEAD"))
	private void chestsearch$ensureButton(CallbackInfo ci) {
		if (chestsearch$button == null && !((Object) this instanceof ShulkerBoxScreen)) {
			// No-op: kept for symmetry, button creation happens in init.
		}
	}
}
