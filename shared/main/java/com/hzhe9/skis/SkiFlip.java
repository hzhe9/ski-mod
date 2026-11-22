package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * <b>空翻落地包</b>（C2S，只传一个 float＝落地瞬间的最终角度）。
 *
 * <p>1.20.1 用的是老的通道接口：{@link ResourceLocation} 命名通道 + {@code FriendlyByteBuf}，
 * 收包接线在加载器入口里（Fabric {@code ServerPlayNetworking.registerGlobalReceiver}）。
 *
 * <p><b>合法性</b>（网络来的数一律当不可信，任何一条不过就丢弃、不结算）：
 * 角度必须是有限值且在 {@link SkiAir#MAX_NET_ANGLE_DEGREES} 内；这一刻脚上要有本模组的板；
 * 必须真落地（{@code onGround()}）；同一个 id 两次结算至少隔该板的 {@code CRASH_STUN_TICKS}。
 */
public final class SkiFlip {
	/** 通道名：{@code skis:flip_landing}。 */
	public static final ResourceLocation CHANNEL = new ResourceLocation(Constants.MOD_ID, "flip_landing");

	private static final IdMap<Long> LAST_SETTLED_TICK = new IdMap<>();

	private SkiFlip() {
	}

	/** 服务端收到一个落地包：校验 + 结算。 */
	public static void handle(ServerPlayer player, float angle) {
		if (!Float.isFinite(angle) || angle < 0.0F || angle > (float) SkiAir.MAX_NET_ANGLE_DEGREES) {
			return;   // 非法角度：丢弃，不结算
		}
		SkiAir.Tuning tuning = SkiAir.tuning(player);
		if (tuning == null) {
			return;   // 这一刻脚上没有本模组的板：不结算
		}
		if (!player.onGround()) {
			return;   // 没落地：丢弃
		}
		long now = player.level().getGameTime();
		Long last = LAST_SETTLED_TICK.get(player.getId());
		if (last != null) {
			long elapsed = now - last;
			if (elapsed >= 0L && elapsed < tuning.crashStunTicks()) {
				return;   // 频率门
			}
		}
		LAST_SETTLED_TICK.put(player.getId(), now);
		SkiAir.applyLanding(player, angle, tuning);
	}

	/** 断线就忘掉时间戳，别让复用的 id 继承它。 */
	public static void onDisconnect(ServerPlayer player) {
		LAST_SETTLED_TICK.remove(player.getId());
	}
}
