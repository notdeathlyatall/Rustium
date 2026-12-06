package io.github.notdeathlyatall.rustium.mixin.rust_mods;

import io.github.notdeathlyatall.rustium.rustmods.RustMods;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives third-party Rust mods their per-frame callback.
 *
 * <p>The same once-per-frame entry point Rustium uses for its own render caches:
 * {@code prepare} runs after the frame's camera exists and before any entity is
 * drawn, so a mod sees every frame exactly once. When no mod is loaded the call is
 * a single field read, and when the {@code rust_mods} feature is off this mixin is
 * not applied at all.
 *
 * <p>Nothing here exposes game state to the mod: the callback receives no
 * arguments and can only use the host functions documented in
 * {@code docs/RUST_MODS.md}.
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 2000)
public abstract class RustModsFrameMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void rustium$rustModFrame(CallbackInfo callbackInfo) {
		RustMods.frame();
	}
}
