package io.github.notdeathlyatall.rustium.mixin.explosion_optimizations;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import io.github.notdeathlyatall.rustium.opt.LongObjectCache;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Removes repeated block lookups from a single explosion's ray march.
 *
 * <p>Vanilla walks 16&times;16&times;16 rays and steps along each of them in
 * 0.225-block increments, asking the level for the block state and fluid state at
 * every step. A radius-4 blast is roughly eighty thousand steps over only a few
 * hundred distinct blocks, so the great majority of those asks return a value the
 * same explosion has already read. Nothing can change a block between the two
 * reads: {@code calculateExplodedPositions} only reads, and the blocks are removed
 * afterwards by the caller.
 *
 * <p>Rustium therefore memoises the state and fluid state per position for the
 * duration of one explosion, and clears the memo at the start of the next one. The
 * values are the level's own {@link BlockState}/{@link FluidState} instances, so
 * every consumer sees exactly what it would have seen without the memo; this is a
 * cache of identical answers, not a change of answer.
 *
 * <p>This covers every explosion source in the game — TNT, end crystals, beds,
 * respawn anchors, creepers, ghast fireballs, wither skulls and anything else that
 * goes through {@code ServerExplosion}.
 *
 * <p>HEAD injection plus a call-site wrap only. If the method or either call site
 * is moved by another mod, the corresponding injector is simply not applied
 * ({@code require = 0}), and the null checks below keep the explosion correct.
 */
@Mixin(value = ServerExplosion.class, priority = 2000)
public abstract class ServerExplosionMixin {
	@Unique
	private LongObjectCache<BlockState> rustium$blockStates;

	@Unique
	private LongObjectCache<FluidState> rustium$fluidStates;

	@Inject(method = "calculateExplodedPositions", at = @At("HEAD"))
	private void rustium$beginBlockScan(CallbackInfo callbackInfo) {
		if (this.rustium$blockStates == null) {
			this.rustium$blockStates = new LongObjectCache<BlockState>(2048);
			this.rustium$fluidStates = new LongObjectCache<FluidState>(2048);
		} else {
			this.rustium$blockStates.clear();
			this.rustium$fluidStates.clear();
		}
	}

	@WrapOperation(
		method = "calculateExplodedPositions",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"
		)
	)
	private BlockState rustium$cachedBlockState(ServerLevel level, BlockPos pos, Operation<BlockState> original) {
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
		method = "calculateExplodedPositions",
		at = @At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/level/ServerLevel;getFluidState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/material/FluidState;"
		)
	)
	private FluidState rustium$cachedFluidState(ServerLevel level, BlockPos pos, Operation<FluidState> original) {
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
}
