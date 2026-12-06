package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.render.entity.EntityRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the start of a rendered frame, which is what bounds every render cache
 * Rustium keeps on Minecraft 1.8.9.
 *
 * <p>1.8.9 keeps the same per-frame entry point as later versions:
 * {@code EntityRenderDispatcher.prepare} is called once by the world renderer,
 * after the camera for the frame has been set and before any entity is drawn.
 * Being the same boundary means the reasoning in
 * {@link FrameMemo} applies unchanged, and the caches cannot outlive the frame
 * whose camera produced them.
 *
 * <p>If the hook does not apply — another mod moved the method — the caches stay
 * inactive ({@link FrameMemo#active()} is false), so the other render hooks become
 * no-ops. Nothing is served from a stale cache and nothing crashes.
 */
@Mixin(value = EntityRenderDispatcher.class, priority = 2000)
public abstract class EntityRenderDispatcherMixin {
	@Inject(method = "prepare", at = @At("HEAD"))
	private void rustium$beginFrame(CallbackInfo callbackInfo) {
		FrameMemo.beginFrame();
	}
}
