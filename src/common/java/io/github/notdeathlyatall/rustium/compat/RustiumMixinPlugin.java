package io.github.notdeathlyatall.rustium.compat;

import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Rustium's mixin config plugin: the single point where a mixin can be skipped.
 *
 * <p>Nothing here throws. If the feature gate cannot be evaluated, the mixin is
 * skipped rather than applied, because a skipped optimisation is always better
 * than a broken launch.
 *
 * <p>The matching mixin config also sets {@code "required": false} and
 * {@code "injectors": {"defaultRequire": 0}}, so a target method that another
 * mod has moved or removed is silently skipped instead of becoming a crash.
 */
public final class RustiumMixinPlugin implements IMixinConfigPlugin {
	@Override
	public void onLoad(String mixinPackage) {
		RustiumCompat.bootstrap();
	}

	@Override
	public String getRefMapperConfig() {
		return null;
	}

	@Override
	public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
		return RustiumCompat.shouldApplyMixin(mixinClassName);
	}

	@Override
	public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
		// Rustium adds no targets of its own.
	}

	@Override
	public List<String> getMixins() {
		return null;
	}

	@Override
	public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
		// No class rewriting before other mixins run.
	}

	@Override
	public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
		// No class rewriting after other mixins run.
	}
}
