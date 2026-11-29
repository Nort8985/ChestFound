package com.nort8985.chestsearch.mixin;

import net.minecraft.client.gui.Drawable;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.Selectable;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Exposes the protected child-widget management of {@link Screen} to other mixins.
 *
 * <p>{@code addDrawableChild} and {@code remove} are {@code protected}, so a mixin that targets a
 * different class cannot call them. A tiny invoker interface keeps the original control flow of
 * vanilla instead of reflecting or duplicating the child list.
 */
@Mixin(Screen.class)
public interface ScreenAccessMixin {
	@Invoker("method_37063")
	<T extends Element & Drawable & Selectable> T chestsearch$addDrawableChild(T child);

	@Invoker("method_37066")
	void chestsearch$remove(Element child);
}
