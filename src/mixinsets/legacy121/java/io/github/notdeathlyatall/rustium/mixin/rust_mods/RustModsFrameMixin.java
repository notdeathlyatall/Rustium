package io.github.notdeathlyatall.rustium.mixin.rust_mods;

import io.github.notdeathlyatall.rustium.rustmods.RustMods;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gives third-party Rust mods their per-frame callback on this version.
 *
 * <p>{@code prepare} is called once per frame before any entity is drawn; on
 * 1.21.1 it also takes the level, which does not change the injection point.
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 2000)
public abstract class RustModsFrameMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void rustium$rustModFrame(CallbackInfo callbackInfo) {
		RustMods.frame();
	}
}
