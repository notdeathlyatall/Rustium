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
 * <p>Measuring and wrapping text walks its characters and looks up the advance of
 * every glyph, so neither is free, and both are asked for the same object more than
 * once in a frame: a name tag measures itself for its background box and again for
 * the text it places, a hovered tooltip is re-wrapped to the same width on every
 * frame it is visible, and the chat, list and scoreboard overlays measure the same
 * lines again each frame.
 *
 * <p>Every injection is a HEAD/RETURN pair: the HEAD returns a remembered answer and
 * the RETURN remembers the one the font itself produced. The values are always the
 * font's own, so nothing downstream can tell whether it was computed now or earlier
 * in the same frame.
 *
 * <p>Keys are object identity, never {@code equals}, so an answer is only ever reused
 * for the exact same text object. Wrapped lines are stored as a private copy and
 * handed out as a fresh list, exactly like the font returns, so a caller that adds to
 * its list cannot affect the next caller.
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

	/**
	 * The already-composed form of the same measurement: HUD elements that keep their
	 * text as a sequence (boss bars, titles, the tab list's prepared names) measure it
	 * every frame without touching the {@code FormattedText} overload.
	 */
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
