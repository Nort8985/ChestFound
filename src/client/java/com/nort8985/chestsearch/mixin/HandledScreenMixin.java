package com.nort8985.chestsearch.mixin;

import com.nort8985.chestsearch.client.ChestSearchClient;
import com.nort8985.chestsearch.gui.ChestSearchScreen;
import com.nort8985.chestsearch.gui.widget.InventoryButton;
import com.nort8985.chestsearch.scanner.StorageKind;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.nort8985.chestsearch.util.RenderGuard;

/**
 * Adds the ChestSearch button to the player inventory and to every container window the mod can
 * index.
 *
 * <p>Design notes:
 * <ul>
 *     <li>The button is registered as a regular child widget of the screen
 *         ({@code addDrawableChild}). Vanilla then renders it on top of the container background,
 *         dispatches clicks to it and handles hover/tooltip — no additional injections needed.</li>
 *     <li>The injection point is {@code handledScreenTick}, the only hook the whole feature needs.
 *         It is a method that {@code HandledScreen} declares itself, which is what Mixin supports;
 *         injecting into inherited methods is not reliable and is avoided.</li>
 *     <li>{@code init()} discards children on resize, so the tick hook re-adds the button whenever
 *         it is missing and repositions it from the screen's current {@code x}/{@code y}.</li>
 * </ul>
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

	/** After this many failures the button stops being maintained in this session. */
	private static final int MAX_FAILURES = 3;
	/** Rate limited log, so a broken tick cannot flood the log once per tick. */
	private static final RenderGuard guardedFailures = new RenderGuard("inventory-button");
	private static int failures;
	private static boolean disabledAfterError;
	private InventoryButton chestsearch$button;

	/**
	 * Runs inside <em>vanilla's</em> screen tick, not inside a ChestSearch screen. An exception here
	 * would propagate through {@code Screen#tick} into the client tick loop, where the game answers
	 * with a crash report — and anything half applied (a widget list, a field) can leave the screen
	 * in a state that never renders again. The button is a convenience, so it is guarded and gives up
	 * after a few failures instead of breaking every container window.
	 */
	@Inject(method = "method_37432", at = @At("TAIL"))
	private void chestsearch$maintainButton(CallbackInfo ci) {
		if (disabledAfterError) {
			return;
		}
		try {
			chestsearch$maintainButtonUnsafe();
		} catch (RuntimeException | LinkageError e) {
			if (++failures >= MAX_FAILURES) {
				disabledAfterError = true;
			}
			guardedFailures.fail(ChestSearchClient.LOGGER,
					"ChestSearch button in the container window failed; it is skipped", e);
		}
	}

	private void chestsearch$maintainButtonUnsafe() {
		ChestSearchClient mod = ChestSearchClient.get();
		if (mod == null || mod.getConfig() == null) {
			return;
		}
		Screen self = (Screen) (Object) this;
		ScreenAccessMixin access = (ScreenAccessMixin) (Object) this;
		if (!mod.getConfig().config.showInventoryButton) {
			if (chestsearch$button != null) {
				access.chestsearch$remove(chestsearch$button);
				chestsearch$button = null;
			}
			return;
		}
		if (!chestsearch$shouldShow(self)) {
			if (chestsearch$button != null) {
				access.chestsearch$remove(chestsearch$button);
				chestsearch$button = null;
			}
			return;
		}
		if (chestsearch$button == null || !chestsearch$isChild(self)) {
			chestsearch$attach(self, access);
			return;
		}
		chestsearch$button.setPosition(chestsearch$buttonX(self), chestsearch$buttonY(self));
	}

	/** The inventory always gets a button; containers only when the mod can index them. */
	private boolean chestsearch$shouldShow(Screen self) {
		if (self instanceof InventoryScreen) {
			return true;
		}
		ScreenHandler handler = getScreenHandler();
		if (handler == null) {
			return false;
		}
		StorageKind kind = StorageKind.detect(handler);
		return kind != null && kind.isSupported();
	}

	private boolean chestsearch$isChild(Screen self) {
		for (Element child : self.children()) {
			if (child == chestsearch$button) {
				return true;
			}
		}
		return false;
	}

	private void chestsearch$attach(Screen self, ScreenAccessMixin access) {
		if (chestsearch$button != null) {
			access.chestsearch$remove(chestsearch$button);
		}
		chestsearch$button = new InventoryButton(chestsearch$buttonX(self), chestsearch$buttonY(self),
				Text.translatable("chestsearch.button.open"), () -> ChestSearchScreen.openFrom(self));
		access.chestsearch$addDrawableChild(chestsearch$button);
	}

	/**
	 * Places the button just outside the top-right corner of the window so it never covers a slot,
	 * clamped into the visible area for small GUI scales and large container windows.
	 */
	private int chestsearch$buttonX(Screen self) {
		MinecraftClient client = MinecraftClient.getInstance();
		int scaledWidth = client.getWindow().getScaledWidth();
		int preferred = x + backgroundWidth + 2;
		if (preferred + 16 > scaledWidth - 2) {
			// Not enough room on the right (recipe book, narrow window): sit on the title bar.
			preferred = x + backgroundWidth - 18;
		}
		return Math.max(2, Math.min(preferred, scaledWidth - 18));
	}

	private int chestsearch$buttonY(Screen self) {
		return Math.max(2, y + 4);
	}
}
