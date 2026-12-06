package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers repeated text measurements from a frame-scoped cache.
 *
 * <p>On this version name tags are still drawn immediately, and a single name tag
 * measures its text for the background box and again for the text itself, while
 * the chat and list overlays measure the same line objects every frame.
 *
 * <p>The value returned is the font's own result, remembered at the method's
 * return, so the cache can only remove the measurement, never change its answer.
 */
@Mixin(value = Font.class, priority = 2000)
public abstract class FontMixin {
	@Inject(
		method = "width(Lnet/minecraft/network/chat/FormattedText;)I",
		at = @At("HEAD"),
		cancellable = true
	)
	private void rustium$reuseWidth(FormattedText text, CallbackInfoReturnable<Integer> callbackInfo) {
		int cached = FrameMemo.width(text);

		if (cached != FrameMemo.MISS) {
			callbackInfo.setReturnValue(Integer.valueOf(cached));
		}
	}

	@Inject(method = "width(Lnet/minecraft/network/chat/FormattedText;)I", at = @At("RETURN"))
	private void rustium$rememberWidth(FormattedText text, CallbackInfoReturnable<Integer> callbackInfo) {
		Integer width = callbackInfo.getReturnValue();

		if (width != null) {
			FrameMemo.putWidth(text, width.intValue());
		}
	}
}
