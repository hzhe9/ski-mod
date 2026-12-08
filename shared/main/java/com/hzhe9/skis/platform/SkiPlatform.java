package com.hzhe9.skis.platform;

public interface SkiPlatform {
	boolean isModLoaded(String modId);

	boolean isPhysicalClient();

	default java.nio.file.Path configDir() {
		return java.nio.file.Paths.get("config");
	}
}
