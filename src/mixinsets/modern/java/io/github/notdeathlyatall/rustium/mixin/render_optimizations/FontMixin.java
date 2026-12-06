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
 * <p>Measuring text walks its characters and looks up the advance of every glyph,
 * so it is not free, and the same object is measured more than once in a frame:
 * a name tag measures itself for its background box and again for the text it
 * places, and the same lines are measured by the GUI pass.
 *
 * <p>Two injections on one method: one before it runs, to return a cached answer,
 * and one at its return, to remember the answer the font itself produced. The
 * value is always the font's own result, so nothing downstream can tell whether
 * it was measured now or earlier in the same frame.
 *
 * <p>The argument is keyed by identity, so this only ever reuses the answer for
 * the exact same text object, never for a different object that happens to read
 * the same.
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
