package com.hzhe9.skis.mixin;

import com.hzhe9.skis.SkisMod;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PowderSnowBlock.class)
public abstract class PowderSnowWalkMixin {
	@Inject(method = "canEntityWalkOnPowderSnow", at = @At("HEAD"), cancellable = true)
	private static void skis$boardWalksOnPowderSnow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		if (!(entity instanceof LivingEntity living)) {
			return;
		}
		if (!SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		cir.setReturnValue(true);
	}

	@Inject(
			method = "getCollisionShape(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
			at = @At("RETURN"), cancellable = true)
	private void skis$stepUpOntoPowderSnow(BlockState state, BlockGetter level, BlockPos pos,
			CollisionContext context, CallbackInfoReturnable<VoxelShape> cir) {
		VoxelShape shape = cir.getReturnValue();
		if (shape == null || !shape.isEmpty()) {
			return;
		}
		if (!(context instanceof EntityCollisionContext entityContext)) {
			return;
		}
		Entity entity = entityContext.getEntity();
		if (!(entity instanceof LivingEntity living)) {
			return;
		}
		if (!SkisMod.isSkiFeet(living.getItemBySlot(EquipmentSlot.FEET))) {
			return;
		}
		if (entity.fallDistance > 2.5D) {
			return;
		}
		if (entityContext.isDescending()) {
			return;
		}
		double gap = (pos.getY() + 1.0D) - entity.getY();
		if (gap <= 0.0D || gap > entity.maxUpStep() + 1.0E-4D) {
			return;
		}
		AABB box = entity.getBoundingBox();
		double eps = 1.0E-4D;
		if (box.maxX > pos.getX() + eps && box.minX < pos.getX() + 1.0D - eps
				&& box.maxZ > pos.getZ() + eps && box.minZ < pos.getZ() + 1.0D - eps) {
			return;
		}
		cir.setReturnValue(Shapes.block());
	}
}
