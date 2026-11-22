package com.hzhe9.skis;

import com.hzhe9.skis.util.IdMap;
import com.hzhe9.skis.util.SkiKeys;

import net.minecraft.world.entity.Entity;

/**
 * 服务端按实体 id 记的「最后一次收到的按键快照」（客户端每 tick 发 {@code skis:input} 更新）。
 *
 * <p>断线 / 重生要清：id 会被复用，旧的一份按键会让新玩家凭空起跳。
 */
public final class PlayerInput {
	/** 客户端每 tick 上报按键的通道：{@code skis:input}（一个字节位掩码）。 */
	public static final net.minecraft.resources.ResourceLocation CHANNEL =
			new net.minecraft.resources.ResourceLocation(Constants.MOD_ID, "input");

	private static final IdMap<SkiKeys> KEYS = new IdMap<>();

	private PlayerInput() {
	}

	public static void set(int entityId, SkiKeys keys) {
		KEYS.put(entityId, keys);
	}

	public static SkiKeys get(Entity entity) {
		SkiKeys keys = entity == null ? null : KEYS.get(entity.getId());
		return keys != null ? keys : SkiKeys.NONE;
	}

	public static void forget(int entityId) {
		KEYS.remove(entityId);
	}
}
