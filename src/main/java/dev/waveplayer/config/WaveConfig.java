package dev.waveplayer.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashMap;
import java.util.Map;

public final class WaveConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("waveplayer.json");
	/** Spotify credentials live apart from the settings so the config folder can be shared safely. */
	private static final Path AUTH_PATH = FabricLoader.getInstance().getConfigDir().resolve("waveplayer-auth.json");
	private static final int HUD_VERSION = 2;

	public String clientId = "";
	// Stored in waveplayer-auth.json, never in waveplayer.json (transient = skipped by Gson).
	public transient String accessToken = "";
	public transient String refreshToken = "";
	public transient long expiresAt = 0L;
	public transient String accountName = "";
	public transient String grantedScopes = "";
	public boolean showHud = true;
	public boolean hudDetailed = true;
	public boolean showLyrics = true;
	public boolean animateBackground = true;
	public boolean reducedMotion = false;
	/** Wave Player screens' own scale (real pixels per unit); 0 follows Minecraft's GUI scale. */
	public int uiScale = 0;
	public boolean muteGameMusic = true;
	public int afkPauseMinutes = 0;
	public boolean pauseWhenUnfocused = false;
	public boolean resumeOnReturn = true;
	public boolean karaoke = false;
	public String karaokePosition = "under_hud";
	public float karaokeScale = 1.0f;
	public int karaokeLines = 2;
	public String karaokeColorMode = "album";
	public int karaokeColor = 0xFF1ED760;
	public float karaokeBackground = 0.55f;
	public boolean karaokeFill = true;
	public boolean karaokeHideInMenus = true;
	public int karaokeOffsetY = 0;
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
		WaveConfig config = new WaveConfig();
		JsonObject raw = null;
		if (Files.exists(PATH)) {
			try {
				String json = Files.readString(PATH, StandardCharsets.UTF_8);
				WaveConfig parsed = GSON.fromJson(json, WaveConfig.class);
				if (parsed != null) config = parsed;
				JsonElement element = JsonParser.parseString(json);
				if (element.isJsonObject()) raw = element.getAsJsonObject();
			} catch (Exception ignored) {
				config = new WaveConfig();
			}
		}
		config.normalize();
		boolean authLoaded = config.loadAuth();
		if (raw != null && hasLegacyAuth(raw)) {
			// Older configs kept tokens in waveplayer.json: move them out and rewrite both files,
			// so the settings file never carries credentials again.
			if (!authLoaded) config.migrateLegacyAuth(raw);
			config.save();
		}
		return config;
	}

	public synchronized void save() {
		try {
			Files.createDirectories(PATH.getParent());
			Files.writeString(PATH, GSON.toJson(this), StandardCharsets.UTF_8);
		} catch (IOException ignored) {
		}
		saveAuth();
	}

	private boolean loadAuth() {
		if (!Files.exists(AUTH_PATH)) return false;
		try {
			AuthData data = GSON.fromJson(Files.readString(AUTH_PATH, StandardCharsets.UTF_8), AuthData.class);
			if (data == null) return false;
			accessToken = nullToEmpty(data.accessToken);
			refreshToken = nullToEmpty(data.refreshToken);
			expiresAt = data.expiresAt;
			accountName = nullToEmpty(data.accountName);
			grantedScopes = nullToEmpty(data.grantedScopes);
			return true;
		} catch (Exception ignored) {
			return false;
		}
	}

	private static boolean hasLegacyAuth(JsonObject raw) {
		return raw.has("accessToken") || raw.has("refreshToken") || raw.has("expiresAt") || raw.has("accountName");
	}

	private void migrateLegacyAuth(JsonObject raw) {
		try {
			accessToken = stringOf(raw, "accessToken");
			refreshToken = stringOf(raw, "refreshToken");
			expiresAt = raw.has("expiresAt") ? raw.get("expiresAt").getAsLong() : 0L;
			accountName = stringOf(raw, "accountName");
		} catch (Exception ignored) {
			accessToken = "";
			refreshToken = "";
			expiresAt = 0L;
			accountName = "";
		}
	}

	private void saveAuth() {
		try {
			if (accessToken.isBlank() && refreshToken.isBlank() && accountName.isBlank()) {
				Files.deleteIfExists(AUTH_PATH);
				return;
			}
			AuthData data = new AuthData();
			data.accessToken = accessToken;
			data.refreshToken = refreshToken;
			data.expiresAt = expiresAt;
			data.accountName = accountName;
			data.grantedScopes = grantedScopes;
			Files.createDirectories(AUTH_PATH.getParent());
			Files.writeString(AUTH_PATH, GSON.toJson(data), StandardCharsets.UTF_8);
			restrictToOwner(AUTH_PATH);
		} catch (IOException ignored) {
		}
	}

	private static void restrictToOwner(Path path) {
		try {
			Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
		} catch (UnsupportedOperationException | IOException ignored) {
			// Windows has no POSIX permissions; the user profile ACL already protects .minecraft.
		}
	}

	private static String stringOf(JsonObject raw, String key) {
		JsonElement value = raw.get(key);
		return value == null || value.isJsonNull() ? "" : value.getAsString();
	}

	private static String nullToEmpty(String value) {
		return value == null ? "" : value;
	}

	private static final class AuthData {
		String accessToken = "";
		String refreshToken = "";
		long expiresAt = 0L;
		String accountName = "";
		String grantedScopes = "";
	}

	public boolean hasToken() {
		return accessToken != null && !accessToken.isBlank();
	}

	public synchronized void setTokens(String accessToken, String refreshToken, long expiresAt) {
		setTokens(accessToken, refreshToken, expiresAt, "");
	}

	/** {@code scope} is what Spotify reports as granted; a blank value keeps the previous one. */
	public synchronized void setTokens(String accessToken, String refreshToken, long expiresAt, String scope) {
		if (scope != null && !scope.isBlank()) this.grantedScopes = scope;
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
		grantedScopes = "";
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
