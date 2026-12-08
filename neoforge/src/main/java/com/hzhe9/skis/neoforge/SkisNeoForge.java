package com.hzhe9.skis.neoforge;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkiBoost;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowLanding;
import com.hzhe9.skis.SnowboardAxis;
import com.hzhe9.skis.registry.ModCreativeTabs;
import com.hzhe9.skis.registry.ModItems;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.RegisterEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

@Mod(SkisMod.MOD_ID)
public class SkisNeoForge {
	public SkisNeoForge(IEventBus modBus) {
		modBus.addListener(this::registerItems);
		modBus.addListener(this::registerPayloads);
		modBus.addListener(this::registerCreativeTab);

		NeoForge.EVENT_BUS.addListener(this::onServerTickPre);
		NeoForge.EVENT_BUS.addListener(this::onServerTickPost);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
		NeoForge.EVENT_BUS.addListener(this::onIncomingDamage);
		NeoForge.EVENT_BUS.addListener(this::onPlayerClone);
		NeoForge.EVENT_BUS.addListener(this::onPlayerRespawn);

		SkisMod.logLoaded();
	}

	private void registerItems(RegisterEvent event) {
		if (!event.getRegistryKey().equals(Registries.ITEM)) {
			return;
		}
		Item modernSki = ModItems.createModernSki();
		Item snowboard = ModItems.createSnowboard();
		Item skiPole = ModItems.createSkiPole();
		event.register(Registries.ITEM, ModItems.MODERN_SKI_KEY.identifier(), () -> modernSki);
		event.register(Registries.ITEM, ModItems.SNOWBOARD_KEY.identifier(), () -> snowboard);
		event.register(Registries.ITEM, ModItems.SKI_POLE_KEY.identifier(), () -> skiPole);
		ModItems.bind(modernSki, snowboard, skiPole);
	}

	private void registerPayloads(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar("1");
		registrar.playToServer(SkiFlip.Payload.TYPE, SkiFlip.Payload.STREAM_CODEC,
				(payload, context) -> SkiFlip.handle((ServerPlayer) context.player(), payload.angleDegrees()));
		registrar.playToServer(SnowboardAxis.Payload.TYPE, SnowboardAxis.Payload.CODEC,
				(payload, context) -> SnowboardAxis.handle((ServerPlayer) context.player(), payload.bodyYaw()));
	}

	private void registerCreativeTab(RegisterEvent event) {
		if (!event.getRegistryKey().equals(Registries.CREATIVE_MODE_TAB)) {
			return;
		}
		event.register(Registries.CREATIVE_MODE_TAB,
				Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski"), ModCreativeTabs::build);
	}

	private void onServerTickPre(ServerTickEvent.Pre event) {
		SkiGlide.onServerTickStart(event.getServer());
	}

	private void onServerTickPost(ServerTickEvent.Post event) {
		SkiGlide.onServerTickEnd(event.getServer());
		SkiBoost.onServerTickEnd(event.getServer());
		SnowLanding.onServerTickEnd(event.getServer());
	}

	private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SkiFlip.onDisconnect(player);
			SkiGlide.onDisconnect(player);
			SkiBoost.onDisconnect(player);
			SnowLanding.onDisconnect(player);
		}
	}

	private void onIncomingDamage(LivingIncomingDamageEvent event) {
		if (!SnowLanding.allowDamage(event.getEntity(), event.getSource(), event.getAmount())) {
			event.setCanceled(true);
		}
	}

	private void onPlayerClone(PlayerEvent.Clone event) {
		if (event.getEntity() instanceof ServerPlayer newPlayer) {
			ServerPlayer oldPlayer = event.getOriginal() instanceof ServerPlayer old ? old : null;
			SnowLanding.onRespawn(newPlayer, oldPlayer);
		}
	}

	private void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
		if (event.getEntity() instanceof ServerPlayer player) {
			SnowLanding.onRespawn(player, null);
		}
	}
}
