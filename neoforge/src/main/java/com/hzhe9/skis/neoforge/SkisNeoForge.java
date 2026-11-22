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

/**
 * NeoForge 入口：把共享代码里的静态入口接到 NeoForge 的事件与网络 API 上。
 *
 * <p>与 Fabric 入口（{@code SkisFabric}）一一对应 —— 共享代码里一行 {@code net.neoforged} 都没有，
 * 两边只是「谁去调那些静态方法」不同。
 */
@Mod(SkisMod.MOD_ID)
public class SkisNeoForge {
	public SkisNeoForge(IEventBus modBus) {
		// 模组总线：网络包登记 + 创造页注册
		modBus.addListener(this::registerItems);
		modBus.addListener(this::registerPayloads);
		modBus.addListener(this::registerCreativeTab);

		// 游戏总线：tick / 断线 / 落地免伤 / 重生
		NeoForge.EVENT_BUS.addListener(this::onServerTickPre);
		NeoForge.EVENT_BUS.addListener(this::onServerTickPost);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
		NeoForge.EVENT_BUS.addListener(this::onIncomingDamage);
		NeoForge.EVENT_BUS.addListener(this::onPlayerClone);
		NeoForge.EVENT_BUS.addListener(this::onPlayerRespawn);

		SkisMod.logLoaded();
	}

	/**
	 * 物品注册：NeoForge 的注册表在模组构造阶段已冻结，必须走 {@code RegisterEvent}；
	 * 实例先造好，登记后交给共享代码（与 Fabric 入口同一套三步）。
	 */
	private void registerItems(RegisterEvent event) {
		// RegisterEvent 对每个注册表各发一次：先认表，别往别的注册表里塞（否则会留下一堆未登记的 holder）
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

	/** 两个 C2S 包：通道版本 "1"，收包逻辑在共享代码里。 */
	private void registerPayloads(RegisterPayloadHandlersEvent event) {
		PayloadRegistrar registrar = event.registrar("1");
		registrar.playToServer(SkiFlip.Payload.TYPE, SkiFlip.Payload.STREAM_CODEC,
				(payload, context) -> SkiFlip.handle((ServerPlayer) context.player(), payload.angleDegrees()));
		registrar.playToServer(SnowboardAxis.Payload.TYPE, SnowboardAxis.Payload.CODEC,
				(payload, context) -> SnowboardAxis.handle((ServerPlayer) context.player(), payload.bodyYaw()));
	}

	/** 创造页「滑雪装备」（{@code skis:ski}）。 */
	private void registerCreativeTab(RegisterEvent event) {
		if (!event.getRegistryKey().equals(Registries.CREATIVE_MODE_TAB)) {
			return;
		}
		event.register(Registries.CREATIVE_MODE_TAB,
				Identifier.fromNamespaceAndPath(Constants.MOD_ID, "ski"), ModCreativeTabs::build);
	}

	/** tick 开始：起跳必须在实体 tick 之前（与 Fabric 的 START_SERVER_TICK 同义）。 */
	private void onServerTickPre(ServerTickEvent.Pre event) {
		SkiGlide.onServerTickStart(event.getServer());
	}

	/** tick 结束：物理结算 → 冲刺衰减 → 雪面记录（顺序与 Fabric 的 END_SERVER_TICK 一致）。 */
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

	/** 落地免摔伤：共享的 {@code allowDamage} 返回 false ＝ 取消这份伤害。 */
	private void onIncomingDamage(LivingIncomingDamageEvent event) {
		if (!SnowLanding.allowDamage(event.getEntity(), event.getSource(), event.getAmount())) {
			event.setCanceled(true);
		}
	}

	/** 重生换实体：旧实体那份时间戳也要清（Fabric 的 AFTER_RESPAWN 给的是同一个新实体 + 旧实体）。 */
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
