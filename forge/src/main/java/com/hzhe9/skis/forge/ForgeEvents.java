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

/**
 * 服务端事件接线（与 {@code SkisFabric} 里的四条 Fabric API 注册一一对应）。
 *
 * <ul>
 *   <li>{@code ServerTickEvents.START/END_SERVER_TICK} → {@link TickEvent.ServerTickEvent} 的 START / END；</li>
 *   <li>{@code ServerPlayConnectionEvents.DISCONNECT} → {@link PlayerEvent.PlayerLoggedOutEvent}；</li>
 *   <li>{@code ServerLivingEntityEvents.ALLOW_DAMAGE} → {@link LivingDamageEvent}：
 *       那个 Fabric 事件返回 {@code false} 表示「这份伤害不准发生」，对应这里 {@code setCanceled(true)}，
 *       所以判据是 {@code !SnowLanding.allowDamage(...)}（只在它说不准的时候取消，其它一概放行）；</li>
 *   <li>{@code ServerPlayerEvents.AFTER_RESPAWN} → {@link PlayerEvent.Clone}（重生 / 从末地回来的新实体）。</li>
 * </ul>
 */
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
		// 四张按 id 记的表一起清（与 Fabric 的 DISCONNECT 逐字一致）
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
		// 死亡重生 / 从末地回来都会走 Clone：新实体 id 相同，但地点与死亡前无关，清理掉旧记录
		if (event.getEntity() instanceof ServerPlayer newPlayer
				&& event.getOriginal() instanceof ServerPlayer oldPlayer) {
			SnowLanding.onRespawn(newPlayer, oldPlayer);
		}
	}
}
