package com.hzhe9.skis.client;

import com.hzhe9.skis.SkiGlide;
import com.hzhe9.skis.SkisMod;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;

/**
 * <b>「这条声音该不该响」的唯一判据</b> —— 脚步、落地、滑行切雪三条音效共用一份条件。
 *
 * <p>静音这件事本身不产生任何数值：判据只回答「脚上是不是穿着我们的板」「脚下这一格是不是雪」
 * 「现在是不是在雪面上滑」。三处 mixin 与 {@link GlideSounds} 各自只负责自己的注入点 / 播放逻辑，
 * 条件本身收在这里，避免同一个判定在四个文件里各写一遍之后慢慢走偏（比如某处漏掉「只在玩家身上」，
 * 就会把别的实体也静音）。
 *
 * <p>注入口径不受影响：{@code Entity#vibrationAndSoundEffectsFromBlock}（连 PresenceFootsteps 的钩子一起哑）、
 * {@code Player#playStepSound} 兜底、{@code LivingEntity#causeFallDamage} 整段取消、
 * {@code LivingEntity#playBlockFallSound} 兜底 —— 这些都是「判据为真就不响」。</p>
 */
public final class GlideAudioGate {
	private GlideAudioGate() {
	}

	/** 脚上穿着我们的板（双板 / 单板）；非玩家实体一律不算 —— 静音只针对玩家自己的脚步声。 */
	public static boolean isBoarded(Entity entity) {
		return entity instanceof Player player && isBoarded(player);
	}

	/** 脚上穿着我们的板（双板 / 单板）。 */
	public static boolean isBoarded(Player player) {
		return SkisMod.isSkiFeet(player.getItemBySlot(EquipmentSlot.FEET));
	}

	/**
	 * 穿板 + 脚底踩在雪面上（落地闷响与免摔伤共用同一口径，见 {@link SkiGlide#isOnSnow(Entity)}）。
	 * 只认雪；冰面按普通地面处理（没有雪面推进 / 免摔伤 / 滑行音 / 扬雪）。
	 *
	 * <p>判据读的是 {@link SkiGlide#scanGround} 那一次扫描的雪面距离（脚底离雪面上表面 ≤ 0.05 格算踩上），
	 * 不再自己查「脚下这一格」的方块 —— 与扬雪 / 滑行音 / 落地对齐同一份测量、同一 tick 内只扫一次。
	 */
	public static boolean isBoardedOnSnow(Entity entity) {
		return entity instanceof Player player
				&& isBoarded(player)
				&& SkiGlide.isOnSnow(player);
	}

	/**
	 * 在雪面上滑行：穿板 + 有速度 + <b>脚底离下方雪面不超过 {@code groundRange}</b>。
	 * 只认雪；冰面按普通地面处理（没有雪面推进 / 免摔伤 / 滑行音 / 扬雪）。
	 *
	 * <p>两条门槛由调用方给：滑行声用 {@code GlideSounds} 的 {@code MIN_SPEED} / {@code GROUND_RANGE} 1.5。
	 * 这个 1.5 与雪粒子的 {@code AIR_RANGE} 1.5 格、贴地判定的 {@code NEAR_GROUND_RANGE} 1.5 格是
	 * <b>三个独立阈值</b>（各调各的、不联动），但<b>测量方式是同一份</b>：都读
	 * {@link SkiGlide#scanGround} 那一次扫描 —— 中心列 + 3×3 邻列、每列往下 3 格、只用方块形状的上表面。
	 *
	 * <p><b>为什么读 {@link SkiGlide.GroundScan#snowGap()} 而不是「脚下这一格是不是雪」</b>：门槛是
	 * <b>「离雪面多近」</b>，不是「脚底那一格是什么」—— 人离地一两格时脚底那格是空气，按格判会立刻断声
	 * （口径：离雪面 1.5 格以内都该连着响）。落到雪面以下的石坡 / 泥坡<b>不算</b>雪面（声音只认雪），
	 * 这一点与改前一致；不同的是测量不再靠碰撞射线 —— 射线会穿过没有碰撞面的薄雪层、
	 * 也只看正下方那一列（坡上斜下方一格的雪面它看不见）。
	 */
	public static boolean isGliding(Player player, double minSpeed, double groundRange) {
		if (!SkisMod.isSkiMotionActive(player)) {
			return false;   // 没穿板 / 创造飞行：不滑行，也就没有切雪声
		}
		if (player.getDeltaMovement().horizontalDistance() < minSpeed) {
			return false;
		}
		return SkiGlide.scanGround(player).snowGap() <= groundRange;
	}
}
