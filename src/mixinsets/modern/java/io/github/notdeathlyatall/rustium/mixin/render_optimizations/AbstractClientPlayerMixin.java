package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers repeated skin lookups for one player from a frame-scoped cache.
 *
 * <p>A player's skin is not a field read: it goes through the player-info lookup
 * (and, without player info, through the default-skin lookup for their UUID), and
 * one drawn player asks for it several times in the same frame — the body
 * texture, the cape layer, the elytra layer and the name tag path each ask
 * separately. The answer cannot change between two draws of the same frame.
 *
 * <p>The cached object is the very {@link PlayerSkin} the lookup returned, so
 * every consumer sees exactly the same instance it would have seen without the
 * cache. Only the player object is used as the key, by identity.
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
