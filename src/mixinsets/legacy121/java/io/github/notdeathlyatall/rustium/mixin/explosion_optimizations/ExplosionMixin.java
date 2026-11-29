package io.github.notdeathlyatall.rustium.mixin.explosion_optimizations;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.notdeathlyatall.rustium.opt.LongObjectCache;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two removals of duplicate work from one explosion on Minecraft 1.21.1.
 *
 * <h2>Repeated block lookups</h2>
 *
 * <p>The ray march asks the level for the block state and fluid state at every
 * 0.225-block step. A radius-4 blast is about eighty thousand steps over a few
 * hundred distinct blocks, and no block can change while the march runs, so the
 * same position's answers are memoised for the duration of one explosion.
 *
 * <h2>Repeated block positions</h2>
 *
 * <p>This version appends every step that survives to {@code toBlow} without
 * checking whether the position is already there, so the list routinely holds
 * tens of thousands of entries for a few hundred blocks. The caller then shuffles
 * that list and looks up every entry again. Rustium keeps each position once,
 * in the same first-seen order, so the set of destroyed blocks and their drops are
 * unchanged; only the duplicate entries that the caller would have skipped anyway
 * are gone.
 *
 * <p>Both changes are HEAD/RETURN injection plus call-site wrapping. The field is
 * only read and mutated through its own {@code List} API — the explosion method
 * itself is never replaced.
 */
@Mixin(value = Explosion.class, priority = 2000)
public abstract class ExplosionMixin {
	@Shadow
	@Final
	private ObjectArrayList<BlockPos> toBlow;

	@Unique
	private LongObjectCache<BlockState> rustium$blockStates;

	@Unique
	private LongObjectCache<FluidState> rustium$fluidStates;

	@Unique
	private LongObjectCache<BlockPos> rustium$seenPositions;

	@Inject(method = "explode", at = @At("HEAD"))
	private void rustium$beginBlockScan(CallbackInfo callbackInfo) {
		if (this.rustium$blockStates == null) {
			this.rustium$blockStates = new LongObjectCache<BlockState>(2048);
			this.rustium$fluidStates = new LongObjectCache<FluidState>(2048);
			this.rustium$seenPositions = new LongObjectCache<BlockPos>(2048);
		} else {
			this.rustium$blockStates.clear();
			this.rustium$fluidStates.clear();
		}
	}

	@WrapOperation(
		method = "explode",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
		)
	)
	private BlockState rustium$cachedBlockState(Level level, BlockPos pos, Operation<BlockState> original) {
		LongObjectCache<BlockState> cache = this.rustium$blockStates;

		if (cache == null || pos == null) {
			return original.call(level, pos);
		}

		long key = pos.asLong();
		BlockState state = cache.get(key);

		if (state == null) {
			state = original.call(level, pos);
			cache.put(key, state);
		}

		return state;
	}

	@WrapOperation(
		method = "explode",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/world/level/Level;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"
		)
	)
	private FluidState rustium$cachedFluidState(Level level, BlockPos pos, Operation<FluidState> original) {
		LongObjectCache<FluidState> cache = this.rustium$fluidStates;

		if (cache == null || pos == null) {
			return original.call(level, pos);
		}

		long key = pos.asLong();
		FluidState state = cache.get(key);

		if (state == null) {
			state = original.call(level, pos);
			cache.put(key, state);
		}

		return state;
	}

	@Inject(method = "explode", at = @At("RETURN"))
	private void rustium$dropDuplicatePositions(CallbackInfo callbackInfo) {
		ObjectArrayList<BlockPos> positions = this.toBlow;
		LongObjectCache<BlockPos> seen = this.rustium$seenPositions;

		if (positions == null || seen == null) {
			return;
		}

		int size = positions.size();

		if (size < 2) {
			return;
		}

		seen.clear();

		ObjectArrayList<BlockPos> unique = new ObjectArrayList<BlockPos>(size);

		for (int i = 0; i < size; i++) {
			BlockPos pos = positions.get(i);

			if (pos == null) {
				continue;
			}

			long key = pos.asLong();

			if (seen.get(key) == null) {
				seen.put(key, pos);
				unique.add(pos);
			}
		}

		if (unique.size() != size) {
			positions.clear();
			positions.addAll(unique);
		}
	}
}
