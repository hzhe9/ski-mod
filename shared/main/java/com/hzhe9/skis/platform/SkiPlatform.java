package com.hzhe9.skis.platform;

public interface SkiPlatform {
	boolean isModLoaded(String modId);

	boolean isPhysicalClient();

	java.nio.file.Path configDir();
}
