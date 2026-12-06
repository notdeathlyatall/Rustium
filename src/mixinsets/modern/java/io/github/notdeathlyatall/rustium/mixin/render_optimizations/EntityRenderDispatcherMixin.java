package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the start of a rendered frame, which is what bounds every render cache
 * Rustium keeps.
 *
 * <p>{@code prepare} is called once per frame by the level renderer, after the
 * camera for the frame has been set and before any entity is drawn. Using it as
 * the boundary means a cache entry cannot outlive the frame whose camera and
 * resource state produced it.
 *
 * <p>This is the only place that decides a frame has begun. If the hook does not
 * apply — another mod moved the method, or a target's renderer differs — the
 * caches stay inactive (see {@link FrameMemo#active()}) and the other render
 * hooks become no-ops. Nothing is served from a stale cache and nothing crashes.
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 2000)
public abstract class EntityRenderDispatcherMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void rustium$beginFrame(CallbackInfo callbackInfo) {
		FrameMemo.beginFrame();
	}
}
