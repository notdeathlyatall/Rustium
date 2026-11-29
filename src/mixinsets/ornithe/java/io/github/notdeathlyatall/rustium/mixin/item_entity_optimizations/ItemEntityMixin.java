package io.github.notdeathlyatall.rustium.mixin.item_entity_optimizations;

import io.github.notdeathlyatall.rustium.opt.ItemMergeThrottle;
import net.minecraft.entity.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs the dropped-item merge scan for a rotating quarter of the items each tick
 * on Minecraft 1.8.9.
 *
 * <p>1.8.9 names the scan {@code mergeWithNearbyItems}; it is the same
 * merge-only helper, so the reasoning in {@link ItemMergeThrottle} applies
 * unchanged. The 1.8.9 explosion code keeps its block positions the same way but
 * through a different method layout, and Rustium deliberately does not touch it:
 * this target gets the dropped-item optimisation only.
 */
@Mixin(value = ItemEntity.class, priority = 2000)
public abstract class ItemEntityMixin {
	@Inject(method = "mergeWithNearbyItems", at = @At("HEAD"), cancellable = true)
	private void rustium$throttleMergeScan(CallbackInfo callbackInfo) {
		if (!ItemMergeThrottle.shouldScan()) {
			callbackInfo.cancel();
		}
	}
}
