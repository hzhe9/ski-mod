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

/**
 * Fabric 1.20.1 入口：物品注册、两条 C2S 通道、服务端 tick / 断线 / 免伤 / 重生、创造页。
 *
 * <p>1.20.1 的网络是「{@link ResourceLocation} 通道 + 缓冲区」那一套，
 * 与 26.2 的自定义 payload 写法不同；收包一律转回主线程再动世界状态。
 */
public class SkisFabric implements ModInitializer {
	@Override
	public void onInitialize() {
		// 物品：先造实例 → 登记 → 交回共享代码
		Item modernSki = ModItems.createModernSki();
		Item snowboard = ModItems.createSnowboard();
		Item skiPole = ModItems.createSkiPole();
		Registry.register(BuiltInRegistries.ITEM, ModItems.MODERN_SKI_KEY.location(), modernSki);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SNOWBOARD_KEY.location(), snowboard);
		Registry.register(BuiltInRegistries.ITEM, ModItems.SKI_POLE_KEY.location(), skiPole);
		ModItems.bind(modernSki, snowboard, skiPole);

		// 两个 C2S 通道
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

		// 服务端 tick：起跳必须在 tick 开始前，物理在 tick 结束后
		ServerTickEvents.START_SERVER_TICK.register(SkiGlide::onServerTickStart);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			SkiGlide.onServerTickEnd(server);
			SkiBoost.onServerTickEnd(server);
			SnowLanding.onServerTickEnd(server);
		});

		// 断线：四张按 id 记的表一起清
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

		// 创造页「滑雪装备」
		CreativeModeTab tab = FabricItemGroup.builder()
				.title(Component.translatable("itemGroup.skis"))
				.icon(() -> new ItemStack(ModItems.MODERN_SKI))
				.displayItems((context, entries) -> {
					for (String variant : ModItems.VARIANTS) {
						entries.accept(ModItems.variantStack(ModItems.MODERN_SKI, "modern_ski", variant));
						entries.accept(ModItems.variantStack(ModItems.SNOWBOARD, "snowboard", variant));
					}
					entries.accept(new ItemStack(ModItems.SKI_POLE));
				})
				.build();
		Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,
				new ResourceLocation(Constants.MOD_ID, "ski"), tab);

		SkisMod.logLoaded();
	}
}
