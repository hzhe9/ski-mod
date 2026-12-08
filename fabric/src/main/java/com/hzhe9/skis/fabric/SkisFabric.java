package com.hzhe9.skis.fabric;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkiBoost;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowLanding;
import com.hzhe9.skis.SnowboardAxis;
import com.hzhe9.skis.registry.ModCreativeTabs;
import com.hzhe9.skis.registry.ModItems;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

public class SkisFabric implements ModInitializer {
	@Override
	public void onInitialize() {
		Item modernSki = ModItems.createModernSki();
		Item snowboard = ModItems.createSnowboard();
		Item skiPole = ModItems.createSkiPole();
		Registry.register(BuiltInRegistries.ITEM, ModItems.MODERN_SKI_KEY, modernSki);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SNOWBOARD_KEY, snowboard);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SKI_POLE_KEY, skiPole);
		ModItems.bind(modernSki, snowboard, skiPole);

		PayloadTypeRegistry.serverboundPlay().register(SkiFlip.Payload.TYPE, SkiFlip.Payload.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SkiFlip.Payload.TYPE,
				(payload, context) -> SkiFlip.handle((ServerPlayer) context.player(), payload.angleDegrees()));
		PayloadTypeRegistry.serverboundPlay().register(SnowboardAxis.Payload.TYPE, SnowboardAxis.Payload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SnowboardAxis.Payload.TYPE,
				(payload, context) -> SnowboardAxis.handle((ServerPlayer) context.player(), payload.bodyYaw()));

		ServerTickEvents.START_SERVER_TICK.register(SkiGlide::onServerTickStart);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			SkiGlide.onServerTickEnd(server);
			SkiBoost.onServerTickEnd(server);
			SnowLanding.onServerTickEnd(server);
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer player = handler.getPlayer();
			SkiFlip.onDisconnect(player);
			SkiGlide.onDisconnect(player);
			SkiBoost.onDisconnect(player);
			SnowLanding.onDisconnect(player);
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SnowLanding::allowDamage);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(newPlayer, oldPlayer, alive) -> SnowLanding.onRespawn(newPlayer, oldPlayer));

		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
				Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski"), ModCreativeTabs.build());

		SkisMod.logLoaded();
	}
}
