package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.client.GlideAudioGate;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Entity.class)
public abstract class EntityStepSoundMixin {
	@WrapOperation(
			method = "vibrationAndSoundEffectsFromBlock",
			at = @At(
					value = "INVOKE",
					target = "Lnet/minecraft/world/entity/Entity;walkingStepSound(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;)V"
			)
	)
	private void skis$silenceStepSound(Entity self, BlockPos pos, BlockState state, Operation<Void> original) {
		if (GlideAudioGate.isBoarded(self)) {
			return;
		}
		original.call(self, pos, state);
	}
}
