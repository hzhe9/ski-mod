package com.hzhe9.skis.fabric;

import com.hzhe9.skis.Constants;
import com.hzhe9.skis.SkiBoost;
import com.hzhe9.skis.SkiFlip;
import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.SnowLanding;
import com.hzhe9.skis.PlayerInput;
import com.hzhe9.skis.SnowboardAxis;
import com.hzhe9.skis.util.SkiKeys;
import com.hzhe9.skis.registry.ModCreativeTabs;
import com.hzhe9.skis.registry.ModItems;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public class SkisFabric implements ModInitializer {
	@Override
	public void onInitialize() {
		Item modernSki = ModItems.createModernSki();
		Item snowboard = ModItems.createSnowboard();
		Item skiPole = ModItems.createSkiPole();
		Registry.register(BuiltInRegistries.ITEM, ModItems.MODERN_SKI_KEY.location(), modernSki);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SNOWBOARD_KEY.location(), snowboard);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SKI_POLE_KEY.location(), skiPole);
		ModItems.bind(modernSki, snowboard, skiPole);

		ServerPlayNetworking.registerGlobalReceiver(SkiFlip.CHANNEL, (server, player, handler, buf, sender) -> {
			float angle = buf.readFloat();
			server.execute(() -> SkiFlip.handle(player, angle));
		});
		ServerPlayNetworking.registerGlobalReceiver(PlayerInput.CHANNEL, (server, player, handler, buf, sender) -> {
			int bits = buf.readUnsignedByte();
			server.execute(() -> PlayerInput.set(player.getId(), SkiKeys.fromBits(bits)));
		});
		ServerPlayNetworking.registerGlobalReceiver(SnowboardAxis.CHANNEL, (server, player, handler, buf, sender) -> {
			float yaw = buf.readFloat();
			server.execute(() -> SnowboardAxis.handle(player, yaw));
		});

		ServerTickEvents.START_SERVER_TICK.register(SkiGlide::onServerTickStart);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			SkiGlide.onServerTickEnd(server);
			SkiBoost.onServerTickEnd(server);
			SnowLanding.onServerTickEnd(server);
		});

		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer player = handler.player;
			SkiFlip.onDisconnect(player);
			PlayerInput.forget(player.getId());
			SkiGlide.onDisconnect(player);
			SkiBoost.onDisconnect(player);
			SnowLanding.onDisconnect(player);
		});

		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SnowLanding::allowDamage);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(newPlayer, oldPlayer, alive) -> SnowLanding.onRespawn(newPlayer, oldPlayer));

		CreativeModeTab tab = ModCreativeTabs.build(FabricItemGroup::builder);
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
				new ResourceLocation(Constants.MOD_ID, "ski"), tab);

		SkisMod.logLoaded();
	}
}
