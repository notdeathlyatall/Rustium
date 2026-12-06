package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers repeated skin lookups for one player from a frame-scoped cache.
 *
 * <p>On this version {@code getSkin} resolves the player-info entry (and the
 * default skin for their UUID when there is none) on every call, and one drawn
 * player calls it from the body renderer, the cape layer, the elytra layer and
 * the name tag path within the same frame.
 *
 * <p>The cached object is the exact {@link PlayerSkin} the lookup returned, so
 * every consumer sees the same instance it would have seen anyway.
 */
@Mixin(value = AbstractClientPlayer.class, priority = 2000)
public abstract class AbstractClientPlayerMixin {
	@Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
	private void rustium$reuseSkin(CallbackInfoReturnable<PlayerSkin> callbackInfo) {
		PlayerSkin cached = (PlayerSkin) FrameMemo.skin(this);

		if (cached != null) {
			callbackInfo.setReturnValue(cached);
		}
	}

	@Inject(method = "getSkin", at = @At("RETURN"))
	private void rustium$rememberSkin(CallbackInfoReturnable<PlayerSkin> callbackInfo) {
		PlayerSkin skin = callbackInfo.getReturnValue();

		if (skin != null) {
			FrameMemo.putSkin(this, skin);
		}
	}
}
