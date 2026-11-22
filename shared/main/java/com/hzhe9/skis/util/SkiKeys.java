package com.hzhe9.skis.util;

/**
 * 一份「玩家这一 tick 按了什么」的快照。
 *
 * <p>1.20.1 没有 1.21.3+ 的 {@code ServerPlayer#getLastClientInput()}（也没有那个 {@code Input} 记录），
 * 服务端拿不到本地按键。所以由客户端每 tick 发一条 {@code skis:input} 上来，服务端按 id 存成这个快照，
 * 需要时读（滑行转向、起跳、单板姿态都按它判定）。
 *
 * @param forward  前进
 * @param backward 后退
 * @param left     左移
 * @param right    右移
 * @param jump     空格（起跳 / 空翻）
 */
public record SkiKeys(boolean forward, boolean backward, boolean left, boolean right, boolean jump) {
	public static final SkiKeys NONE = new SkiKeys(false, false, false, false, false);

	/** 一个字节的位掩码（网络用）。 */
	public int toBits() {
		int bits = 0;
		if (forward) bits |= 1;
		if (backward) bits |= 2;
		if (left) bits |= 4;
		if (right) bits |= 8;
		if (jump) bits |= 16;
		return bits;
	}

	public static SkiKeys fromBits(int bits) {
		return new SkiKeys((bits & 1) != 0, (bits & 2) != 0, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0);
	}
}
