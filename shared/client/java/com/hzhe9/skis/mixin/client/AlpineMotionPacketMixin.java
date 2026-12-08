package com.hzhe9.skis.mixin.client;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowboardControl;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class AlpineMotionPacketMixin {

	@Unique
	private static double skis$pendingDirX;
	@Unique
	private static double skis$pendingDirZ;
	@Unique
	private static boolean skis$pendingDir;
	@Unique
	private static Vec3 skis$pendingVelocity = Vec3.ZERO;
	@Unique
	private static boolean skis$pendingVel;
	@Unique
	private static boolean skis$pendingBrakeRestore;

	@Inject(method = "handleSetEntityMotion", at = @At("HEAD"))
	private void skis$captureLocalHeading(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		skis$pendingDir = false;
		skis$pendingVel = false;
		skis$pendingBrakeRestore = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.getId() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self)) {
			return;
		}
		Vec3 vel = self.getDeltaMovement();
		skis$pendingVelocity = vel;
		skis$pendingVel = true;
		if (SnowboardControl.isSnowboard(self)) {
			return;
		}
		com.hzhe9.skis.util.SkiKeys keys = com.hzhe9.skis.client.SkisClient.keysOf(self);
		skis$pendingBrakeRestore = com.hzhe9.skis.AlpineSkiControl.isBrakingInput(self, keys)
				|| com.hzhe9.skis.AlpineSkiControl.isBrakeHolding(self);
		double sqr = vel.x * vel.x + vel.z * vel.z;
		if (sqr <= 1.0E-6) {
			return;
		}
		double mag = Math.sqrt(sqr);
		skis$pendingDirX = vel.x / mag;
		skis$pendingDirZ = vel.z / mag;
		skis$pendingDir = true;
	}

	@Inject(method = "handleSetEntityMotion", at = @At("RETURN"))
	private void skis$restoreLocalHeading(ClientboundSetEntityMotionPacket packet, CallbackInfo ci) {
		if (!skis$pendingVel) {
			return;
		}
		skis$pendingVel = false;
		LocalPlayer self = Minecraft.getInstance().player;
		if (self == null || packet.getId() != self.getId()) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(self)) {
			return;
		}
		boolean board = SnowboardControl.isSnowboard(self);
		com.hzhe9.skis.util.SkiKeys keys = com.hzhe9.skis.client.SkisClient.keysOf(self);
		boolean braking = board
				? SnowboardControl.isBrakingInput(self, keys, true)
				: com.hzhe9.skis.AlpineSkiControl.isBrakingInput(self, keys);
		if (braking || (!board && com.hzhe9.skis.AlpineSkiControl.isBrakeHolding(self))
				|| skis$pendingBrakeRestore) {
			self.setDeltaMovement(skis$pendingVelocity);
			skis$pendingDir = false;
			skis$pendingBrakeRestore = false;
			return;
		}
		if (board) {
			return;
		}
		if (!skis$pendingDir) {
			return;
		}
		skis$pendingDir = false;
		Vec3 vel = self.getDeltaMovement();
		double mag = Math.sqrt(vel.x * vel.x + vel.z * vel.z);
		if (mag <= 1.0E-6) {
			return;
		}
		self.setDeltaMovement(skis$pendingDirX * mag, vel.y, skis$pendingDirZ * mag);
	}
}
