package dev.waveplayer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class WaveConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("waveplayer.json");

	public String clientId = "";
	public String accessToken = "";
	public String refreshToken = "";
	public long expiresAt = 0L;
	public String accountName = "";
	public boolean showHud = true;
	public boolean hudDetailed = true;
	public boolean showLyrics = true;
	public boolean animateBackground = true;
	public boolean reducedMotion = false;
	public String hudCorner = "top_right";

	public static WaveConfig load() {
		if (!Files.exists(PATH)) {
			return new WaveConfig();
		}
		try {
			String json = Files.readString(PATH, StandardCharsets.UTF_8);
			WaveConfig config = GSON.fromJson(json, WaveConfig.class);
			return config == null ? new WaveConfig() : config;
		} catch (Exception ignored) {
			return new WaveConfig();
		}
	}

	public synchronized void save() {
		try {
			Files.createDirectories(PATH.getParent());
			Files.writeString(PATH, GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
		}
	}

	public boolean hasToken() {
		return accessToken != null && !accessToken.isBlank();
	}

	public synchronized void setTokens(String accessToken, String refreshToken, long expiresAt) {
		this.accessToken = accessToken == null ? "" : accessToken;
		if (refreshToken != null && !refreshToken.isBlank()) {
			this.refreshToken = refreshToken;
		}
		this.expiresAt = expiresAt;
		save();
	}

	public synchronized void clearTokens() {
		accessToken = "";
		refreshToken = "";
		expiresAt = 0L;
		accountName = "";
		save();
	}
}
