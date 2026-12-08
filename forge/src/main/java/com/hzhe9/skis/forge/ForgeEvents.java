package com.hzhe9.skis.forge;

import com.hzhe9.skis.PlayerInput;
import com.hzhe9.skis.SkiBoost;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SnowLanding;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

public final class ForgeEvents {
	private ForgeEvents() {
	}

	public static void register() {
		MinecraftForge.EVENT_BUS.register(ForgeEvents.class);
	}

	@SubscribeEvent
	public static void onServerTick(TickEvent.ServerTickEvent event) {
		if (event.phase == TickEvent.Phase.START) {
			SkiGlide.onServerTickStart(event.getServer());
		} else {
			SkiGlide.onServerTickEnd(event.getServer());
			SkiBoost.onServerTickEnd(event.getServer());
			SnowLanding.onServerTickEnd(event.getServer());
		}
	}

	@SubscribeEvent
	public static void onLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (!(event.getEntity() instanceof ServerPlayer player)) {
			return;
		}
		SkiFlip.onDisconnect(player);
		PlayerInput.forget(player.getId());
		SkiGlide.onDisconnect(player);
		SkiBoost.onDisconnect(player);
		SnowLanding.onDisconnect(player);
	}

	@SubscribeEvent
	public static void onLivingDamage(LivingDamageEvent event) {
		LivingEntity entity = event.getEntity();
		if (!SnowLanding.allowDamage(entity, event.getSource(), event.getAmount())) {
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onClone(PlayerEvent.Clone event) {
		if (event.getEntity() instanceof ServerPlayer newPlayer
				&& event.getOriginal() instanceof ServerPlayer oldPlayer) {
			SnowLanding.onRespawn(newPlayer, oldPlayer);
		}
	}
}
