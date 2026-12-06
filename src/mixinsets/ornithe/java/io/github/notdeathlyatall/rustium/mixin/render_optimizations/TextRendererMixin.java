package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.render.TextRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Answers repeated text measurements from a frame-scoped cache on Minecraft
 * 1.8.9.
 *
 * <p>1.8.9 measures text by walking its characters and looking up each glyph's
 * advance in the font's width table, and it does that for the same strings over
 * and over: the chat and the tab list measure their lines every frame, the debug
 * overlay measures its own, and every name tag measures its name. A string's
 * width cannot change inside one frame — the font, its unicode setting and the
 * resource pack are fixed for the frame — so the answer can be reused.
 *
 * <p>Only the {@code String} overload is hooked; {@code getWidth(char)} is a
 * single table lookup and not worth a map probe.
 *
 * <p>The value stored is always the one the font itself returned, and the key is
 * the exact string instance (identity, never {@code equals}), so nothing
 * downstream can tell whether the text was measured now or earlier in the same
 * frame. If the frame boundary hook did not apply, {@link FrameMemo} is inactive
 * and both injections do nothing.
 */
@Mixin(value = TextRenderer.class, priority = 2000)
public abstract class TextRendererMixin {
	@Inject(
		method = "getWidth(Ljava/lang/String;)I",
		at = @At("HEAD"),
		cancellable = true
	)
	private void rustium$reuseWidth(String text, CallbackInfoReturnable<Integer> callbackInfo) {
		int cached = FrameMemo.width(text);

		if (cached != FrameMemo.MISS) {
			callbackInfo.setReturnValue(Integer.valueOf(cached));
		}
	}

	@Inject(method = "getWidth(Ljava/lang/String;)I", at = @At("RETURN"))
	private void rustium$rememberWidth(String text, CallbackInfoReturnable<Integer> callbackInfo) {
		Integer width = callbackInfo.getReturnValue();

		if (width != null) {
			FrameMemo.putWidth(text, width.intValue());
		}
	}

	/**
	 * Wrapped lines, the other half of the text work: the chat, books and the
	 * server list wrap the same string to the same width every time it is drawn.
	 * 1.8.9 wraps by walking the string and measuring runs of characters, which is
	 * far more expensive than the width of the whole line, so remembering the
	 * result for the rest of the frame removes real work rather than a lookup.
	 *
	 * <p>The width is part of the key: the same string wrapped for the chat is not
	 * the answer for the same string wrapped in a book. A private copy is stored and
	 * a fresh list is returned, exactly like the font does, so a caller that edits
	 * its list cannot affect the next caller.
	 */
	@SuppressWarnings("unchecked")
	@Inject(
		method = "split(Ljava/lang/String;I)Ljava/util/List;",
		at = @At("HEAD"),
		cancellable = true
	)
	private void rustium$reuseLines(String text, int width, CallbackInfoReturnable<List<String>> callbackInfo) {
		List<String> cached = (List<String>) FrameMemo.lines(text, width);

		if (cached != null) {
			callbackInfo.setReturnValue(new ArrayList<String>(cached));
		}
	}

	@Inject(method = "split(Ljava/lang/String;I)Ljava/util/List;", at = @At("RETURN"))
	private void rustium$rememberLines(String text, int width, CallbackInfoReturnable<List<String>> callbackInfo) {
		List<String> lines = callbackInfo.getReturnValue();

		if (lines != null) {
			FrameMemo.putLines(text, width, new ArrayList<String>(lines));
		}
	}
}
