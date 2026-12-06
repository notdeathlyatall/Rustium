package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers repeated text measurements and wraps from a frame-scoped cache.
 *
 * <p>On this version name tags are still drawn immediately, and a single name tag
 * measures its text for the background box and again for the text itself, while the
 * chat and list overlays measure the same line objects every frame. A hovered tooltip
 * is re-wrapped to the same width on every frame it stays open, and the HUD measures
 * its prepared sequences just as often.
 *
 * <p>Every value returned is the font's own result, remembered at the method's return,
 * so the cache can only remove the measurement, never change its answer. Keys are
 * object identity, and wrapped lines are stored as a private copy that is handed out
 * as a fresh list, exactly like the font returns, so a caller that edits its list
 * cannot affect the next caller.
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

	@Inject(
		method = "width(Lnet/minecraft/util/FormattedCharSequence;)I",
		at = @At("HEAD"),
		cancellable = true
	)
	private void rustium$reuseSequenceWidth(FormattedCharSequence text, CallbackInfoReturnable<Integer> callbackInfo) {
		int cached = FrameMemo.width(text);

		if (cached != FrameMemo.MISS) {
			callbackInfo.setReturnValue(Integer.valueOf(cached));
		}
	}

	@Inject(method = "width(Lnet/minecraft/util/FormattedCharSequence;)I", at = @At("RETURN"))
	private void rustium$rememberSequenceWidth(FormattedCharSequence text, CallbackInfoReturnable<Integer> callbackInfo) {
		Integer width = callbackInfo.getReturnValue();

		if (width != null) {
			FrameMemo.putWidth(text, width.intValue());
		}
	}

	@SuppressWarnings("unchecked")
	@Inject(
		method = "split(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;",
		at = @At("HEAD"),
		cancellable = true
	)
	private void rustium$reuseLines(FormattedText text, int width, CallbackInfoReturnable<List<FormattedCharSequence>> callbackInfo) {
		List<FormattedCharSequence> cached = (List<FormattedCharSequence>) FrameMemo.lines(text, width);

		if (cached != null) {
			callbackInfo.setReturnValue(new ArrayList<FormattedCharSequence>(cached));
		}
	}

	@Inject(
		method = "split(Lnet/minecraft/network/chat/FormattedText;I)Ljava/util/List;",
		at = @At("RETURN")
	)
	private void rustium$rememberLines(FormattedText text, int width, CallbackInfoReturnable<List<FormattedCharSequence>> callbackInfo) {
		List<FormattedCharSequence> lines = callbackInfo.getReturnValue();

		if (lines != null) {
			FrameMemo.putLines(text, width, new ArrayList<FormattedCharSequence>(lines));
		}
	}
}
