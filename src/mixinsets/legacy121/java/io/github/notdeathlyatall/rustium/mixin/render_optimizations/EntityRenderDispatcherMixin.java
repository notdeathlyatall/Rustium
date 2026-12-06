package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the start of a rendered frame, which is what bounds every render cache
 * Rustium keeps. On this version {@code prepare} takes the level as well as the
 * camera; the method name is the same, so the same injection point applies.
 *
 * <p>If the hook does not apply, the caches stay inactive and the other render
 * hooks become no-ops: nothing is served stale, nothing crashes.
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 2000)
public abstract class EntityRenderDispatcherMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void rustium$beginFrame(CallbackInfo callbackInfo) {
		FrameMemo.beginFrame();
	}
}
