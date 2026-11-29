package io.github.notdeathlyatall.rustium.mixin.item_entity_optimizations;

import io.github.notdeathlyatall.rustium.opt.ItemMergeThrottle;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs the dropped-item merge scan for a rotating quarter of the items each tick.
 *
 * <p>Every item asks its level for the item entities in a box around itself on
 * every tick, so a pile of {@code n} items performs {@code n} such queries per
 * tick, each walking the surrounding entity sections. The scan only combines
 * stacks: it does not move, age, damage, despawn or save anything, and the item's
 * own tick still runs in full. Skipping three out of four scans therefore leaves
 * every resulting stack and its contents identical and only delays the moment two
 * stacks combine by at most three ticks.
 *
 * <p>HEAD injection only; the method itself is untouched, so any other mixin that
 * targets it still applies normally, and the feature is off whenever Lithium (or
 * the config) says so.
 */
@Mixin(value = ItemEntity.class, priority = 2000)
public abstract class ItemEntityMixin {
	@Inject(method = "mergeWithNeighbours", at = @At("HEAD"), cancellable = true)
	private void rustium$throttleMergeScan(CallbackInfo callbackInfo) {
		if (!ItemMergeThrottle.shouldScan()) {
			callbackInfo.cancel();
		}
	}
}
