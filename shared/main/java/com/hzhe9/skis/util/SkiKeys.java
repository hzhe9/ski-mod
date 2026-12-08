package com.hzhe9.skis.util;

public record SkiKeys(boolean forward, boolean backward, boolean left, boolean right, boolean jump) {
	public static final SkiKeys NONE = new SkiKeys(false, false, false, false, false);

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
