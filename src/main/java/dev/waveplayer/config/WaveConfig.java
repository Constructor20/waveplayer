package dev.waveplayer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

public final class WaveConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("waveplayer.json");
	private static final int HUD_VERSION = 2;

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
	public int hudOffsetX = 14;
	public int hudOffsetY = 14;
	public int hudWidth = 372;
	public int hudHeight = 132;
	public int hudCompactWidth = 344;
	public int hudCompactHeight = 84;
	public float hudOpacity = 1.0f;
	public int hudConfigVersion = HUD_VERSION;
	public String hudCompactCorner = "top_right";
	public int hudCompactOffsetX = 14;
	public int hudCompactOffsetY = 14;
	public float hudCompactOpacity = 1.0f;
	public int hudRadius = 21;
	public float hudBackgroundOpacity = 1.0f;
	public String hudAccentMode = "album";
	public int hudAccentColor = 0xFF1ED760;
	public String hudTheme = "dark";
	public float hudTextScale = 1.0f;
	public String hudProgressStyle = "wave";
	public String hudArtSide = "left";
	public boolean hudShowArtwork = true;
	public boolean hudShowProgress = true;
	public boolean hudShowTimes = true;
	public boolean hudShowControls = true;
	public boolean hudShowLike = true;
	public boolean hudShowUpNext = true;
	public boolean hudShowLogo = true;
	public boolean hudHideWhenPaused = false;
	public boolean hudHideInMenus = false;
	public boolean hudHideInInventory = false;
	public boolean hudHideInChat = false;
	public boolean hudHideWithHud = false;
	public int hudAutoHideSeconds = 0;
	public boolean hudAnimate = true;
	public String hudSavedPreset = "";

	public static WaveConfig load() {
		if (!Files.exists(PATH)) {
			return new WaveConfig();
		}
		try {
			String json = Files.readString(PATH, StandardCharsets.UTF_8);
			WaveConfig config = GSON.fromJson(json, WaveConfig.class);
			if (config == null) config = new WaveConfig();
			config.normalize();
			return config;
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

	public synchronized String hudSnapshot() {
		return "showHud=" + showHud
				+ ";detailed=" + hudDetailed
				+ ";corner=" + hudCorner
				+ ";compactCorner=" + hudCompactCorner
				+ ";offsetX=" + hudOffsetX
				+ ";offsetY=" + hudOffsetY
				+ ";compactOffsetX=" + hudCompactOffsetX
				+ ";compactOffsetY=" + hudCompactOffsetY
				+ ";width=" + hudWidth
				+ ";height=" + hudHeight
				+ ";compactWidth=" + hudCompactWidth
				+ ";compactHeight=" + hudCompactHeight
				+ ";opacity=" + hudOpacity
				+ ";compactOpacity=" + hudCompactOpacity
				+ ";radius=" + hudRadius
				+ ";backgroundOpacity=" + hudBackgroundOpacity
				+ ";accentMode=" + hudAccentMode
				+ ";accentColor=" + hudAccentColor
				+ ";theme=" + hudTheme
				+ ";textScale=" + hudTextScale
				+ ";progressStyle=" + hudProgressStyle
				+ ";artSide=" + hudArtSide
				+ ";showArtwork=" + hudShowArtwork
				+ ";showProgress=" + hudShowProgress
				+ ";showTimes=" + hudShowTimes
				+ ";showControls=" + hudShowControls
				+ ";showLike=" + hudShowLike
				+ ";showUpNext=" + hudShowUpNext
				+ ";showLogo=" + hudShowLogo
				+ ";hideWhenPaused=" + hudHideWhenPaused
				+ ";hideInMenus=" + hudHideInMenus
				+ ";hideInInventory=" + hudHideInInventory
				+ ";hideInChat=" + hudHideInChat
				+ ";hideWithHud=" + hudHideWithHud
				+ ";autoHideSeconds=" + hudAutoHideSeconds
				+ ";animate=" + hudAnimate;
	}

	public synchronized boolean hudRestore(String snapshot) {
		if (snapshot == null || snapshot.isBlank()) return false;
		Map<String, String> values = new HashMap<>();
		for (String part : snapshot.split(";")) {
			int split = part.indexOf('=');
			if (split > 0) values.put(part.substring(0, split), part.substring(split + 1));
		}
		try {
			hudConfigVersion = HUD_VERSION;
			showHud = booleanValue(values, "showHud", showHud);
			hudDetailed = booleanValue(values, "detailed", hudDetailed);
			hudCorner = stringValue(values, "corner", hudCorner);
			hudCompactCorner = stringValue(values, "compactCorner", hudCompactCorner);
			hudOffsetX = intValue(values, "offsetX", hudOffsetX);
			hudOffsetY = intValue(values, "offsetY", hudOffsetY);
			hudCompactOffsetX = intValue(values, "compactOffsetX", hudCompactOffsetX);
			hudCompactOffsetY = intValue(values, "compactOffsetY", hudCompactOffsetY);
			hudWidth = intValue(values, "width", hudWidth);
			hudHeight = intValue(values, "height", hudHeight);
			hudCompactWidth = intValue(values, "compactWidth", hudCompactWidth);
			hudCompactHeight = intValue(values, "compactHeight", hudCompactHeight);
			hudOpacity = floatValue(values, "opacity", hudOpacity);
			hudCompactOpacity = floatValue(values, "compactOpacity", hudCompactOpacity);
			hudRadius = intValue(values, "radius", hudRadius);
			hudBackgroundOpacity = floatValue(values, "backgroundOpacity", hudBackgroundOpacity);
			hudAccentMode = stringValue(values, "accentMode", hudAccentMode);
			hudAccentColor = intValue(values, "accentColor", hudAccentColor);
			hudTheme = stringValue(values, "theme", hudTheme);
			hudTextScale = floatValue(values, "textScale", hudTextScale);
			hudProgressStyle = stringValue(values, "progressStyle", hudProgressStyle);
			hudArtSide = stringValue(values, "artSide", hudArtSide);
			hudShowArtwork = booleanValue(values, "showArtwork", hudShowArtwork);
			hudShowProgress = booleanValue(values, "showProgress", hudShowProgress);
			hudShowTimes = booleanValue(values, "showTimes", hudShowTimes);
			hudShowControls = booleanValue(values, "showControls", hudShowControls);
			hudShowLike = booleanValue(values, "showLike", hudShowLike);
			hudShowUpNext = booleanValue(values, "showUpNext", hudShowUpNext);
			hudShowLogo = booleanValue(values, "showLogo", hudShowLogo);
			hudHideWhenPaused = booleanValue(values, "hideWhenPaused", hudHideWhenPaused);
			hudHideInMenus = booleanValue(values, "hideInMenus", hudHideInMenus);
			hudHideInInventory = booleanValue(values, "hideInInventory", hudHideInInventory);
			hudHideInChat = booleanValue(values, "hideInChat", hudHideInChat);
			hudHideWithHud = booleanValue(values, "hideWithHud", hudHideWithHud);
			hudAutoHideSeconds = intValue(values, "autoHideSeconds", hudAutoHideSeconds);
			hudAnimate = booleanValue(values, "animate", hudAnimate);
			normalize();
			return true;
		} catch (Exception ignored) {
			return false;
		}
	}

	private void normalize() {
		if (hudConfigVersion < HUD_VERSION) {
			String oldCorner = validAnchor(hudCorner) ? hudCorner : "top_right";
			hudCompactCorner = oldCorner;
			hudCompactOffsetX = hudOffsetX;
			hudCompactOffsetY = hudOffsetY;
			hudCompactOpacity = hudOpacity <= 0f || Float.isNaN(hudOpacity) ? 1f : hudOpacity;
			hudRadius = 21;
			hudBackgroundOpacity = 1f;
			hudAccentMode = "album";
			hudAccentColor = 0xFF1ED760;
			hudTheme = "dark";
			hudTextScale = 1f;
			hudProgressStyle = "wave";
			hudArtSide = "left";
			hudShowArtwork = true;
			hudShowProgress = true;
			hudShowTimes = true;
			hudShowControls = true;
			hudShowLike = true;
			hudShowUpNext = true;
			hudShowLogo = true;
			hudHideWhenPaused = false;
			hudHideInMenus = false;
			hudHideInInventory = false;
			hudHideInChat = false;
			hudHideWithHud = false;
			hudAutoHideSeconds = 0;
			hudAnimate = true;
			hudSavedPreset = "";
			hudConfigVersion = HUD_VERSION;
		}
		if (!validAnchor(hudCorner)) hudCorner = "top_right";
		if (!validAnchor(hudCompactCorner)) hudCompactCorner = hudCorner;
		if (hudWidth < 220 || hudWidth > 720) hudWidth = 372;
		if (hudHeight < 96 || hudHeight > 260) hudHeight = 132;
		if (hudCompactWidth < 220 || hudCompactWidth > 720) hudCompactWidth = 344;
		if (hudCompactHeight < 64 || hudCompactHeight > 180) hudCompactHeight = 84;
		if (hudOpacity <= 0f || Float.isNaN(hudOpacity)) hudOpacity = 1f;
		if (hudCompactOpacity <= 0f || Float.isNaN(hudCompactOpacity)) hudCompactOpacity = 1f;
		if (hudRadius < 0 || hudRadius > 60) hudRadius = 21;
		if (hudBackgroundOpacity <= 0f || hudBackgroundOpacity > 1f || Float.isNaN(hudBackgroundOpacity)) {
			hudBackgroundOpacity = 1f;
		}
		if (!"custom".equals(hudAccentMode) && !"album".equals(hudAccentMode)) hudAccentMode = "album";
		if (hudAccentColor == 0) hudAccentColor = 0xFF1ED760;
		if (!"light".equals(hudTheme)) hudTheme = "dark";
		if (hudTextScale < 0.75f || hudTextScale > 1.5f || Float.isNaN(hudTextScale)) hudTextScale = 1f;
		if (!"line".equals(hudProgressStyle) && !"both".equals(hudProgressStyle)) hudProgressStyle = "wave";
		if (!"right".equals(hudArtSide)) hudArtSide = "left";
		if (hudAutoHideSeconds < 0 || hudAutoHideSeconds > 60) hudAutoHideSeconds = 0;
		if (hudSavedPreset == null) hudSavedPreset = "";
	}

	private static boolean validAnchor(String anchor) {
		return switch (anchor == null ? "" : anchor) {
			case "top_left", "top_center", "top_right", "middle_left", "center", "middle_right",
				 "bottom_left", "bottom_center", "bottom_right" -> true;
			default -> false;
		};
	}

	private static String stringValue(Map<String, String> values, String key, String fallback) {
		String value = values.get(key);
		return value == null ? fallback : value;
	}

	private static int intValue(Map<String, String> values, String key, int fallback) {
		String value = values.get(key);
		return value == null ? fallback : Integer.parseInt(value);
	}

	private static float floatValue(Map<String, String> values, String key, float fallback) {
		String value = values.get(key);
		return value == null ? fallback : Float.parseFloat(value);
	}

	private static boolean booleanValue(Map<String, String> values, String key, boolean fallback) {
		String value = values.get(key);
		return value == null ? fallback : Boolean.parseBoolean(value);
	}
}
