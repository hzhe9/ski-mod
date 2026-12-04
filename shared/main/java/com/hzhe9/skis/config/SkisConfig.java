package com.hzhe9.skis.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.platform.SkiPlatforms;

/**
 * <b>模组的三个开关</b>（{@code config/skis.json}，纯手写 JSON，不引第三方库）。
 *
 * <table>
 *   <tr><th>字段</th><th>默认</th><th>作用</th></tr>
 *   <tr><td>{@code viewFollowsSteering}</td><td>{@code true}</td><td>双板 / 单板按 A / D 转身时视角是否跟着转
 *       （{@code client/SkisClient} 只在开的时候才调 {@code SkiViewSmoothing#noteBodyInputTurn}；
 *       第三人称不限位、第一人称 ±120° 的限位逻辑与它无关，照旧生效）</td></tr>
 *   <tr><td>{@code flipReward}</td><td>{@code true}</td><td>空翻净落是否给奖励（倍率 1.3、2 秒褪掉）</td></tr>
 *   <tr><td>{@code flipPenalty}</td><td>{@code true}</td><td>空翻摔倒是否降速 / 扣血</td></tr>
 * </table>
 *
 * <p><b>读写口径</b>：文件不存在 ＝ 首次启动，<b>顺手写出默认文件</b>；读 / 解析失败（坏 JSON、乱码、没权限）
 * 一律退回默认值，绝不让模组因为一个配置文件起不来。手写解析只认 {@code "键": true|false} 这种形式
 * （我们自己写出来的就是这种），缺的键取默认值 —— 玩家手改时删掉一行也不会翻车。
 *
 * <p><b>两端读同一份</b>：单人游戏里集成服务端与客户端在同一个 JVM，{@link #values()} 是一份懒加载的
 * 静态快照，两端读到的必然一致；专用服务端读到的是服务端自己的 {@code config/skis.json}。
 * 设置页改完立刻写盘并替换快照 —— 三个开关都是「下次判定时读」的，所以<b>即时生效</b>，不用重启。
 *
 * <p><b>1.20.1 的入口</b>：{@code client/SkisConfigScreen} 是加载器无关的原版控件页 ——
 * Forge 在 {@code ModLoadingContext#registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory)}
 * 里把它挂到「Mods」列表的 Config 按钮上（不需要 ModMenu）；Fabric 走 Mod Menu 的
 * {@code ModMenuApi}（没装 Mod Menu 时那个类根本不会被加载，也就没有入口，但不会报错）。
 */
public final class SkisConfig {
	/** 配置文件名（放在加载器给出的 config 目录下）。 */
	public static final String FILE_NAME = "skis.json";

	/** 三个开关的快照（不可变；改一项就整份换掉，读的人不会看到半个状态）。 */
	public record Values(boolean viewFollowsSteering, boolean flipReward, boolean flipPenalty) {
	}

	/** 默认值：三个都开（与用户口径一致）。 */
	private static final Values DEFAULTS = new Values(true, true, true);

	/** 解析用：只认我们自己写出来的 {@code "键": true|false}（键是字母，值只有 true / false）。 */
	private static final Pattern ENTRY = Pattern.compile("\"([A-Za-z]+)\"\\s*:\\s*(true|false)");

	private static final Object LOCK = new Object();

	/** 当前快照（懒加载：第一次问的时候才读盘；{@code null} ＝ 还没读过）。 */
	private static volatile Values current;

	private SkisConfig() {
	}

	/** 三个开关的当前值（首次调用会读盘 / 生成默认文件）。 */
	public static Values values() {
		Values snapshot = current;
		if (snapshot != null) {
			return snapshot;
		}
		synchronized (LOCK) {
			if (current == null) {
				current = read();
			}
			return current;
		}
	}

	/** 按 A / D 转身时视角是否跟着转（默认开）。 */
	public static boolean viewFollowsSteering() {
		return values().viewFollowsSteering();
	}

	/** 空翻净落是否给奖励（默认开）。 */
	public static boolean flipReward() {
		return values().flipReward();
	}

	/** 空翻摔倒是否降速 / 扣血（默认开）。 */
	public static boolean flipPenalty() {
		return values().flipPenalty();
	}

	/** 设置页：改「视角跟随转向」并立刻写盘。 */
	public static void setViewFollowsSteering(boolean value) {
		store(new Values(value, values().flipReward(), values().flipPenalty()));
	}

	/** 设置页：改「空翻成功奖励」并立刻写盘。 */
	public static void setFlipReward(boolean value) {
		store(new Values(values().viewFollowsSteering(), value, values().flipPenalty()));
	}

	/** 设置页：改「空翻失败惩罚」并立刻写盘。 */
	public static void setFlipPenalty(boolean value) {
		store(new Values(values().viewFollowsSteering(), values().flipReward(), value));
	}

	/** 配置文件的完整路径（{@code <config 目录>/skis.json}）—— 目录由加载器给，不写死本机路径。 */
	public static Path path() {
		return SkiPlatforms.get().configDir().resolve(FILE_NAME);
	}

	/** 强制重读（目前只有设置页 / 调试用；正常情况下懒加载一次就够）。 */
	public static void reload() {
		synchronized (LOCK) {
			current = read();
		}
	}

	private static void store(Values values) {
		synchronized (LOCK) {
			current = values;
			write(values);
		}
	}

	/** 读盘；文件不存在就写一份默认的。任何异常都退回默认值。 */
	private static Values read() {
		Path file = path();
		if (!Files.exists(file)) {
			write(DEFAULTS);
			return DEFAULTS;
		}
		try {
			String text = Files.readString(file, StandardCharsets.UTF_8);
			return parse(text);
		} catch (IOException | RuntimeException e) {
			SkisMod.LOGGER.warn("[skis] 读 {} 失败，改用默认配置（三个开关全开）：{}", file, e.toString());
			return DEFAULTS;
		}
	}

	/**
	 * 解析：从默认值出发，只覆盖文件里出现的键 —— 缺键 / 只写了一部分也照样能用。
	 * 一个键都没认出来（文件被清空 / 格式完全不对）时同样是默认值，但不报错。
	 */
	private static Values parse(String text) {
		boolean view = DEFAULTS.viewFollowsSteering();
		boolean reward = DEFAULTS.flipReward();
		boolean penalty = DEFAULTS.flipPenalty();
		Matcher matcher = ENTRY.matcher(text);
		while (matcher.find()) {
			boolean value = Boolean.parseBoolean(matcher.group(2));
			switch (matcher.group(1)) {
				case "viewFollowsSteering" -> view = value;
				case "flipReward" -> reward = value;
				case "flipPenalty" -> penalty = value;
				default -> {
					// 不认识的键（玩家自己加的注释项 / 旧版本残留）：忽略，不报错
				}
			}
		}
		return new Values(view, reward, penalty);
	}

	/** 写盘（固定键序、两空格缩进、LF 结尾）；失败只打一行日志，不影响游戏。 */
	private static void write(Values values) {
		Path file = path();
		String text = "{\n"
				+ "  \"viewFollowsSteering\": " + values.viewFollowsSteering() + ",\n"
				+ "  \"flipReward\": " + values.flipReward() + ",\n"
				+ "  \"flipPenalty\": " + values.flipPenalty() + "\n"
				+ "}\n";
		try {
			Path dir = file.getParent();
			if (dir != null) {
				Files.createDirectories(dir);
			}
			Files.writeString(file, text, StandardCharsets.UTF_8);
		} catch (IOException | RuntimeException e) {
			SkisMod.LOGGER.warn("[skis] 写 {} 失败（这次改动只在本次运行里生效）：{}", file, e.toString());
		}
	}
}
