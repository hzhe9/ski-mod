package com.hzhe9.skis;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/**
 * <b>单板板轴同步包</b>（C2S，只传一个 float＝本机锁定的板轴角，度）。
 *
 * <p>板轴只有客户端一份权威：本机把锁定的轴发上来，服务端这张表被<b>覆盖式</b>写入
 * （见 {@link SnowboardControl#acceptClientAxis}），两端从此用同一个数。
 */
public final class SnowboardAxis {
	/** 通道名：{@code skis:board_axis}。 */
	public static final ResourceLocation CHANNEL = new ResourceLocation(Constants.MOD_ID, "board_axis");

	private SnowboardAxis() {
	}

	/** 服务端收到一份板轴：校验后覆盖式写接收者自己那张表。 */
	public static void handle(ServerPlayer player, float yaw) {
		if (!Float.isFinite(yaw)) {
			return;
		}
		if (!SkisMod.isSkiMotionActive(player) || !SnowboardControl.isSnowboard(player)) {
			return;
		}
		SnowboardControl.acceptClientAxis(player.getId(), yaw, player.level().getGameTime());
	}
}
