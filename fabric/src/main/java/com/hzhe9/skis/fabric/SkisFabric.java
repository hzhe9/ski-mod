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

/**
 * Fabric 入口：把共享代码里的静态入口接到 Fabric 的事件与网络 API 上。
 *
 * <p>共享代码（{@code shared/}）只带逻辑，一行 {@code net.fabricmc} 都没有；两边的差别全部收在
 * 这个类里（对应 NeoForge 的 {@code SkisNeoForge}）。
 */
public class SkisFabric implements ModInitializer {
	@Override
	public void onInitialize() {
		// 物品：先造实例 → 登记 → 交回共享代码（NeoForge 那边同样的三步，只是走 RegisterEvent）
		Item modernSki = ModItems.createModernSki();
		Item snowboard = ModItems.createSnowboard();
		Item skiPole = ModItems.createSkiPole();
		Registry.register(BuiltInRegistries.ITEM, ModItems.MODERN_SKI_KEY, modernSki);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SNOWBOARD_KEY, snowboard);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SKI_POLE_KEY, skiPole);
		ModItems.bind(modernSki, snowboard, skiPole);

		// 两个 C2S 包：编解码表与接收器都在主源码集登记（客户端发包要靠这里登记的编解码表）
		PayloadTypeRegistry.serverboundPlay().register(SkiFlip.Payload.TYPE, SkiFlip.Payload.STREAM_CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SkiFlip.Payload.TYPE,
				(payload, context) -> SkiFlip.handle((ServerPlayer) context.player(), payload.angleDegrees()));
		PayloadTypeRegistry.serverboundPlay().register(SnowboardAxis.Payload.TYPE, SnowboardAxis.Payload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(SnowboardAxis.Payload.TYPE,
				(payload, context) -> SnowboardAxis.handle((ServerPlayer) context.player(), payload.bodyYaw()));

		// 服务端 tick：起跳必须在 tick 开始前，物理在 tick 结束后
		ServerTickEvents.START_SERVER_TICK.register(SkiGlide::onServerTickStart);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			SkiGlide.onServerTickEnd(server);
			SkiBoost.onServerTickEnd(server);
			SnowLanding.onServerTickEnd(server);
		});

		// 断线：四张按 id 记的表一起清
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			ServerPlayer player = handler.getPlayer();
			SkiFlip.onDisconnect(player);
			SkiGlide.onDisconnect(player);
			SkiBoost.onDisconnect(player);
			SnowLanding.onDisconnect(player);
		});

		// 落到雪面上免摔伤 + 重生清时间戳
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(SnowLanding::allowDamage);
		ServerPlayerEvents.AFTER_RESPAWN.register(
				(newPlayer, oldPlayer, alive) -> SnowLanding.onRespawn(newPlayer, oldPlayer));

		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
				Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski"), ModCreativeTabs.build());

		SkisMod.logLoaded();
	}
}
