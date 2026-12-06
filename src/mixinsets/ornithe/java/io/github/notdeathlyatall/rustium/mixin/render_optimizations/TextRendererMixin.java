package io.github.notdeathlyatall.rustium.mixin.render_optimizations;

import io.github.notdeathlyatall.rustium.opt.FrameMemo;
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
}
