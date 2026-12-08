package com.hzhe9.skis.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.hzhe9.skis.SkisMod;
import com.hzhe9.skis.platform.SkiPlatforms;

public final class SkisConfig {
	public static final String FILE_NAME = "skis.json";

	public record Values(boolean viewFollowsSteering, boolean flipReward, boolean flipPenalty) {
	}

	private static final Values DEFAULTS = new Values(true, true, true);

	private static final Pattern ENTRY = Pattern.compile("\"([A-Za-z]+)\"\\s*:\\s*(true|false)");

	private static final Object LOCK = new Object();

	private static volatile Values current;

	private SkisConfig() {
	}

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

	public static boolean viewFollowsSteering() {
		return values().viewFollowsSteering();
	}

	public static boolean flipReward() {
		return values().flipReward();
	}

	public static boolean flipPenalty() {
		return values().flipPenalty();
	}

	public static void setViewFollowsSteering(boolean value) {
		store(new Values(value, values().flipReward(), values().flipPenalty()));
	}

	public static void setFlipReward(boolean value) {
		store(new Values(values().viewFollowsSteering(), value, values().flipPenalty()));
	}

	public static void setFlipPenalty(boolean value) {
		store(new Values(values().viewFollowsSteering(), values().flipReward(), value));
	}

	public static Path path() {
		return SkiPlatforms.get().configDir().resolve(FILE_NAME);
	}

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
				}
			}
		}
		return new Values(view, reward, penalty);
	}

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
