package dev.waveplayer.ui;

import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.lyrics.Lyrics;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.Track;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

public final class WaveHud implements HudElement {
	private static volatile String toastText = "";
	private static volatile long toastUntil;
	private static String lastMessage = "";
	private static long lastPlayingAt = Util.getMillis();
	private static long shownAt = Util.getMillis();
	private static boolean wasVisible;
	private static String lastTrackKey = "";

	public static void notify(String message) {
		notify(message, 2200L);
	}

	public static void notify(String message, long durationMs) {
		toastText = message == null ? "" : message;
		toastUntil = Util.getMillis() + durationMs;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		Minecraft client = Minecraft.getInstance();
		PlayerService player = WavePlayerClient.PLAYER;
		if (player == null) return;

		String message = player.message();
		if (!message.isBlank() && !message.equals(lastMessage)) {
			lastMessage = message;
			notify(message, 3600L);
		} else if (message.isBlank()) {
			lastMessage = "";
		}

		WaveConfig config = WavePlayerClient.CONFIG;
		Playback playback = player.playback();
		boolean visible = config.showHud && client.player != null && playback.hasTrack()
				&& visibleNow(client, playback);
		if (visible) {
			String key = playback.track().key();
			if (!wasVisible || !key.equals(lastTrackKey)) {
				shownAt = Util.getMillis();
				lastTrackKey = key;
			}
			wasVisible = true;
			drawConfigured(graphics, graphics.guiWidth(), graphics.guiHeight(), playback);
		} else {
			wasVisible = false;
		}
		if (config.karaoke && client.player != null && playback.hasTrack()
				&& !(config.karaokeHideInMenus && client.gui.screen() != null)
				&& !(config.hudHideWithHud && client.gui.hud.isHidden())) {
			drawKaraoke(graphics, graphics.guiWidth(), graphics.guiHeight(), playback, visible);
		}
		drawToast(graphics);
	}

	private static boolean visibleNow(Minecraft client, Playback playback) {
		WaveConfig config = WavePlayerClient.CONFIG;
		if (playback.playing()) lastPlayingAt = Util.getMillis();
		if (config.hudHideWhenPaused && !playback.playing()) return false;
		if (config.hudHideInMenus && client.gui.screen() != null) return false;
		if (config.hudHideInInventory && client.gui.screen() instanceof InventoryScreen) return false;
		if (config.hudHideInChat && client.gui.hud.getChat().isChatFocused()) return false;
		if (config.hudHideWithHud && client.gui.hud.isHidden()) return false;
		return config.hudAutoHideSeconds <= 0 || playback.playing()
				|| Util.getMillis() - lastPlayingAt <= config.hudAutoHideSeconds * 1000L;
	}

	public static HudRect bounds(int screenWidth, int screenHeight) {
		WaveConfig config = WavePlayerClient.CONFIG;
		boolean detailed = config.hudDetailed;
		int width = clampWidth(detailed ? config.hudWidth : config.hudCompactWidth);
		int height = clampHeight(detailed ? config.hudHeight : config.hudCompactHeight, detailed);
		int offsetX = Mth.clamp(detailed ? config.hudOffsetX : config.hudCompactOffsetX, -600, 600);
		int offsetY = Mth.clamp(detailed ? config.hudOffsetY : config.hudCompactOffsetY, -600, 600);
		String anchor = anchor(detailed);

		int x;
		int y;
		if (anchor.endsWith("_left")) {
			x = offsetX;
		} else if (anchor.endsWith("_right")) {
			x = screenWidth - width - offsetX;
		} else {
			x = (screenWidth - width) / 2 + offsetX;
		}
		if (anchor.startsWith("top")) {
			y = offsetY;
		} else if (anchor.startsWith("bottom")) {
			y = screenHeight - height - offsetY;
		} else {
			y = (screenHeight - height) / 2 + offsetY;
		}
		x = Mth.clamp(x, 0, Math.max(0, screenWidth - width));
		y = Mth.clamp(y, 0, Math.max(0, screenHeight - height));
		return new HudRect(x, y, width, height);
	}

	public static void drawConfigured(GuiGraphicsExtractor g, int screenWidth, int screenHeight, Playback playback) {
		HudRect rect = bounds(screenWidth, screenHeight);
		if (WavePlayerClient.CONFIG.hudDetailed) drawDetailed(g, playback, rect);
		else drawCompact(g, playback, rect);
	}

	private static void drawCompact(GuiGraphicsExtractor g, Playback playback, HudRect rect) {
		Minecraft client = Minecraft.getInstance();
		WaveConfig config = WavePlayerClient.CONFIG;
		Track track = playback.track();
		ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		int x = rect.x();
		int y = rect.y();
		int width = rect.width();
		int height = rect.height();
		float opacity = opacity();
		int accent = accent(palette);
		int radius = radius();

		Draw.shadow(g, x, y, width, height, radius, opacity);
		Draw.roundedGradient(g, x, y, width, height, radius, cardTop(palette, opacity), cardBottom(opacity));
		g.fill(x + 20, y, x + width - 20, y + 1, col(Palette.alpha(accent, 0.24f), opacity));

		int pad = Mth.clamp(Math.round(width / 21f), 10, 18);
		boolean artRight = "right".equals(config.hudArtSide);
		int artSize = config.hudShowArtwork ? Mth.clamp(height - 34, 30, Math.min(84, height - 16)) : 0;
		int playRadius = Mth.clamp(Math.round(height * 0.19f), 11, 18);
		int iconSize = Math.max(11, playRadius - 1);
		int controlsWidth = controlsWidth(playRadius, iconSize);
		int artX = artRight ? x + width - pad - artSize : x + pad;
		int artY = y + (height - artSize) / 2;
		int controlsX = artRight ? x + pad : x + width - pad - (config.hudShowControls ? controlsWidth : 0);
		int textX = artRight
				? (config.hudShowControls ? controlsX + controlsWidth + 10 : x + pad)
				: (config.hudShowArtwork ? artX + artSize + 12 : x + pad);
		int textRight = artRight
				? (config.hudShowArtwork ? artX - 10 : x + width - pad)
				: (config.hudShowControls ? controlsX - 10 : x + width - pad);
		int heartSize = config.hudShowLike ? Math.max(9, playRadius - 5) : 0;
		if (config.hudShowLike) textRight -= heartSize + 6;
		int textWidth = Math.max(40, textRight - textX);

		if (config.hudShowArtwork) {
			if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY, col(0xFFFFFFFF, opacity));
			else Draw.artPlaceholder(g, artX, artY, artSize, Math.max(5, artSize / 4), palette, opacity);
		}

		int titleY = y + Math.round(height * 0.20f);
		int lineGap = Math.max(12, Math.round(14 * textScale()));
		text(g, client.font, fit(client.font, track.name(), textWidth), textX, titleY, titleColor(opacity));
		text(g, client.font, fit(client.font, track.artists(), textWidth), textX, titleY + lineGap,
				artistColor(opacity));

		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		int progressY = y + Math.round(height * 0.58f);
		int progressH = Mth.clamp(Math.round(height * 0.143f), 8, 14);
		if (config.hudShowProgress) {
			progress(g, textX, progressY, textWidth, progressH, progress,
					col(accent, opacity), col(0x38FFFFFF, opacity), track.key(), Util.getMillis(),
					playback.playing() && !config.reducedMotion, config.hudProgressStyle);
		}
		if (config.hudShowTimes) {
			String elapsed = Draw.time(playback.progressNow());
			String duration = Draw.time(track.durationMs());
			int timesY = progressY + (config.hudShowProgress ? progressH + Math.max(3, Math.round(4 * textScale())) : 0);
			text(g, client.font, elapsed, textX, timesY, mutedColor(opacity));
			text(g, client.font, duration, textX + textWidth - measure(client.font, duration), timesY,
					mutedColor(opacity));
		}

		int cy = y + height / 2 - 1;
		if (config.hudShowControls) {
			drawControls(g, controlsX, cy, playRadius, iconSize, playRadius - 3,
					col(Palette.alpha(accent, 0.96f), opacity), playback.playing(), opacity);
		}

		if (config.hudShowLike) {
			Draw.heart(g, textX + textWidth + 6, titleY - 1, heartSize,
					col(playback.saved() ? accent : heartOff(), opacity));
		}
		if (config.hudShowLogo) {
			Draw.logo(g, x + width - pad - 18, y + height - 11, 18, 6, col(0x44FFFFFF, opacity));
		}
	}

	private static void drawDetailed(GuiGraphicsExtractor g, Playback playback, HudRect rect) {
		Minecraft client = Minecraft.getInstance();
		WaveConfig config = WavePlayerClient.CONFIG;
		Track track = playback.track();
		ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		int x = rect.x();
		int y = rect.y();
		int width = rect.width();
		int height = rect.height();
		float opacity = opacity();
		int accent = accent(palette);
		int radius = radius();

		Draw.shadow(g, x, y, width, height, radius, opacity);
		Draw.roundedGradient(g, x, y, width, height, radius, cardTop(palette, opacity), cardBottom(opacity));
		g.fill(x + 22, y, x + width - 22, y + 1, col(Palette.alpha(accent, 0.26f), opacity));

		int pad = Mth.clamp(Math.round(width / 23f), 12, 20);
		boolean artRight = "right".equals(config.hudArtSide);
		int artSize = config.hudShowArtwork
				? Mth.clamp(Math.round(height * 0.62f), 48, Math.min(112, width / 3))
				: 0;
		int gap = Math.max(10, pad - 2);
		int playRadius = Mth.clamp(Math.round(height * 0.136f), 12, 20);
		int iconSize = Math.max(12, playRadius - 1);
		int controlsWidth = controlsWidth(playRadius, iconSize);
		int artX = artRight ? x + width - pad - artSize : x + pad;
		int artY = y + Mth.clamp(Math.round(height * 0.12f), 8, 22);
		int controlsX = artRight ? x + pad : x + width - pad - (config.hudShowControls ? controlsWidth : 0);
		int textX = artRight
				? (config.hudShowControls ? controlsX + controlsWidth + gap : x + pad)
				: (config.hudShowArtwork ? artX + artSize + gap : x + pad);
		int textRight = artRight
				? (config.hudShowArtwork ? artX - gap : x + width - pad)
				: (config.hudShowControls ? controlsX - gap : x + width - pad);
		int heartSize = config.hudShowLike ? Math.max(10, playRadius - 6) : 0;
		if (config.hudShowLike) textRight -= heartSize + 8;
		int textWidth = Math.max(44, textRight - textX);

		if (config.hudShowArtwork) {
			if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY, col(0xFFFFFFFF, opacity));
			else Draw.artPlaceholder(g, artX, artY, artSize, Math.max(6, artSize / 5), palette, opacity);
		}

		int titleY = y + Mth.clamp(Math.round(height * 0.145f), 13, 26);
		float textScale = textScale();
		if (client.font.width(track.name()) * textScale > textWidth) {
			drawScroll(g, client, track.name(), textX, titleY, textWidth, titleColor(opacity), textScale);
		} else {
			text(g, client.font, fit(client.font, track.name(), textWidth), textX, titleY, titleColor(opacity));
		}
		int lineGap = Math.max(12, Math.round(14 * textScale));
		text(g, client.font, fit(client.font, track.artists(), textWidth), textX, titleY + lineGap,
				artistColor(opacity));

		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		int progressY = y + Mth.clamp(Math.round(height * 0.394f), 30, Math.max(30, height - 40));
		int progressH = Mth.clamp(Math.round(height * 0.114f), 8, 18);
		if (config.hudShowProgress) {
			progress(g, textX, progressY, textWidth, progressH, progress,
					col(accent, opacity), col(0x38FFFFFF, opacity), track.key(), Util.getMillis(),
					playback.playing() && !config.reducedMotion, config.hudProgressStyle);
		}
		if (config.hudShowTimes) {
			String elapsed = Draw.time(playback.progressNow());
			String duration = Draw.time(track.durationMs());
			int timesY = progressY + (config.hudShowProgress ? progressH + Math.max(4, Math.round(6 * textScale())) : 0);
			text(g, client.font, elapsed, textX, timesY, mutedColor(opacity));
			text(g, client.font, duration, textX + textWidth - measure(client.font, duration), timesY,
					mutedColor(opacity));
		}

		int cy = y + Math.round(height * 0.333f);
		if (config.hudShowControls) {
			drawControls(g, controlsX, cy, playRadius, iconSize, playRadius - 4,
					col(Palette.alpha(accent, 0.98f), opacity), playback.playing(), opacity);
		}

		if (config.hudShowLike) {
			Draw.heart(g, textX + textWidth + 8, titleY - 1, heartSize,
					col(playback.saved() ? accent : heartOff(), opacity));
		}

		if (config.hudShowUpNext && height >= 116) {
			int separatorY = y + height - 33;
			g.fill(x + 16, separatorY, x + width - 16, separatorY + 1, col(0x1FFFFFFF, opacity));
			String next = nextTrack(playback);
			int nextY = y + height - 24;
			text(g, client.font, "UP NEXT", textX, nextY, col(Palette.alpha(accent, 0.86f), opacity));
			if (!next.isBlank() && measure(client.font, "UP NEXT") + 10 < textWidth) {
				text(g, client.font, fit(client.font, next, x + width - textX - 44), textX + 44,
						nextY, artistColor(opacity));
			}
			if (config.hudShowLogo) {
				Draw.logo(g, x + width - 38, nextY - 1, 22, 11, col(0x44FFFFFF, opacity));
			}
		}
	}

	private static void progress(GuiGraphicsExtractor g, int x, int y, int width, int height, float progress,
								 int accent, int dim, String seed, long millis, boolean animate, String style) {
		if ("line".equals(style)) {
			Draw.progressBar(g, x, y + height / 2 - 2, width, 4, progress, dim, accent);
		} else if ("both".equals(style)) {
			Draw.waveBars(g, x, y, width, Math.max(4, height - 4), progress, accent, dim, seed, millis, animate);
			Draw.progressBar(g, x, y + height - 3, width, 3, progress, dim, accent);
		} else {
			Draw.waveBars(g, x, y, width, height, progress, accent, dim, seed, millis, animate);
		}
	}

	private static String nextTrack(Playback playback) {
		var queue = WavePlayerClient.PLAYER.queue();
		if (queue.isEmpty()) return "";
		Track next = queue.get(0);
		return next.name() + " · " + next.artists();
	}

	private static void drawScroll(GuiGraphicsExtractor g, Minecraft client, String text, int x, int y, int width,
								   int color, float scale) {
		if (width < 24) return;
		int fullWidth = Math.round(client.font.width(text) * scale);
		long elapsed = Util.getMillis() % 9000L;
		float offset = elapsed < 2200L ? 0f : Math.min(fullWidth - width,
				(elapsed - 2200L) / 9000f * (fullWidth + 60));
		g.enableScissor(x, y - 1, x + width, y + Math.round(11 * scale));
		if (scale == 1f) Draw.text(g, client.font, text, x - (int) offset, y, color);
		else Draw.scaledText(g, client.font, text, x - (int) offset, y, scale, color, false);
		g.disableScissor();
	}

	private static void drawToast(GuiGraphicsExtractor g) {
		if (toastText.isBlank() || Util.getMillis() > toastUntil) return;
		Minecraft client = Minecraft.getInstance();
		long remaining = toastUntil - Util.getMillis();
		float alpha = Math.min(1f, remaining / 260f);
		String text = Draw.fit(client.font, toastText, 260);
		int width = client.font.width(text) + 28;
		int height = 25;
		int x = (g.guiWidth() - width) / 2;
		int y = g.guiHeight() - 66;
		Draw.roundedGradient(g, x, y, width, height, 12, Palette.alpha(0xF216161C, alpha),
				Palette.alpha(0xF20C0C10, alpha));
		g.centeredText(client.font, text, x + width / 2, y + 9, Palette.alpha(0xFFF2F2F5, alpha));
	}

	private static float opacity() {
		WaveConfig config = WavePlayerClient.CONFIG;
		float base = config.hudDetailed ? config.hudOpacity : config.hudCompactOpacity;
		return Mth.clamp(base, 0.05f, 1f) * animationAlpha();
	}

	private static float animationAlpha() {
		if (!WavePlayerClient.CONFIG.hudAnimate) return 1f;
		return Mth.clamp((Util.getMillis() - shownAt) / 240f, 0f, 1f);
	}

	private static float textScale() {
		return Mth.clamp(WavePlayerClient.CONFIG.hudTextScale, 0.75f, 1.5f);
	}

	private static int radius() {
		return Mth.clamp(WavePlayerClient.CONFIG.hudRadius, 0, 60);
	}

	private static int accent(Palette palette) {
		WaveConfig config = WavePlayerClient.CONFIG;
		return "custom".equals(config.hudAccentMode) ? config.hudAccentColor : palette.accent();
	}

	private static boolean light() {
		return "light".equals(WavePlayerClient.CONFIG.hudTheme);
	}

	private static int cardTop(Palette palette, float opacity) {
		int top = light() ? 0xFFF8F8FC : Palette.alpha(Palette.mix(palette.deep(), 0xFF111116, 0.48f), 0.95f);
		return col(background(top), opacity);
	}

	private static int cardBottom(float opacity) {
		int bottom = light() ? 0xFFE6E6EE : 0xF40A0A0D;
		return col(background(bottom), opacity);
	}

	private static int background(int color) {
		return Draw.mulAlpha(color, Mth.clamp(WavePlayerClient.CONFIG.hudBackgroundOpacity, 0.05f, 1f));
	}

	private static int titleColor(float opacity) {
		return col(light() ? 0xFF17171C : 0xFFF8F8FB, opacity);
	}

	private static int artistColor(float opacity) {
		return col(light() ? 0xFF555560 : 0xFFA4A4AE, opacity);
	}

	private static int mutedColor(float opacity) {
		return col(light() ? 0xFF777781 : 0xFF777781, opacity);
	}

	private static int controlColor(float opacity) {
		return col(light() ? 0xFF2B2B32 : 0xFFD7D7DF, opacity);
	}

	private static int heartOff() {
		return light() ? 0x55303038 : 0x66FFFFFF;
	}

	private static void text(GuiGraphicsExtractor g, Font font, String value, int x, int y, int color) {
		float scale = textScale();
		if (scale == 1f) Draw.text(g, font, value, x, y, color);
		else Draw.scaledText(g, font, value, x, y, scale, color, false);
	}

	private static int measure(Font font, String value) {
		return Math.round(font.width(value) * textScale());
	}

	private static String fit(Font font, String value, int width) {
		float scale = textScale();
		return Draw.fit(font, value, Math.max(1, Math.round(width / scale)));
	}

	private static int controlsWidth(int playRadius, int iconSize) {
		return 2 * playRadius + 2 * iconSize + 2 * controlsGap(playRadius);
	}

	private static int controlsGap(int playRadius) {
		return Math.max(7, playRadius / 2 + 3);
	}

	/** Previous / play-pause / next, evenly spaced, with the glyph centred inside the play circle. */
	private static void drawControls(GuiGraphicsExtractor g, int controlsX, int cy, int playRadius, int iconSize,
									 int glyphSize, int circleColor, boolean playing, float opacity) {
		int gap = controlsGap(playRadius);
		Draw.previous(g, controlsX, cy - iconSize / 2, iconSize, controlColor(opacity));
		int center = controlsX + iconSize + gap + playRadius;
		Draw.circle(g, center, cy, playRadius, circleColor);
		int glyphColor = col(0xFF121216, opacity);
		if (playing) Draw.pauseCentered(g, center, cy, glyphSize, glyphColor);
		else Draw.playCentered(g, center, cy, glyphSize, glyphColor);
		Draw.next(g, center + playRadius + gap, cy - iconSize / 2, iconSize, controlColor(opacity));
	}

	private static int col(int color, float opacity) {
		return Draw.mulAlpha(color, opacity);
	}

	private static int clampWidth(int width) {
		return Mth.clamp(width, 220, 720);
	}

	private static int clampHeight(int height, boolean detailed) {
		return Mth.clamp(height, detailed ? 96 : 64, detailed ? 260 : 180);
	}

	private static String anchor(boolean detailed) {
		WaveConfig config = WavePlayerClient.CONFIG;
		String corner = detailed ? config.hudCorner : config.hudCompactCorner;
		return switch (corner == null ? "" : corner) {
			case "top_left", "top_center", "top_right", "middle_left", "center", "middle_right",
				 "bottom_left", "bottom_center", "bottom_right" -> corner;
			default -> "top_right";
		};
	}

	// ---- Karaoke --------------------------------------------------------------------------------------------

	public static int karaokeColor(Palette palette) {
		WaveConfig config = WavePlayerClient.CONFIG;
		return switch (config.karaokeColorMode) {
			case "green" -> 0xFF1ED760;
			case "white" -> 0xFFFFFFFF;
			case "pink" -> 0xFFFF6FB5;
			case "gold" -> 0xFFFFC94D;
			case "cyan" -> 0xFF4DE1FF;
			default -> palette.accent();
		};
	}

	/**
	 * Synced lyrics in game: the current line highlighted (optionally filling from left to right as it is sung),
	 * then the next lines dimmed. Position, size, line count, colour and background come from the config.
	 */
	private static void drawKaraoke(GuiGraphicsExtractor g, int screenWidth, int screenHeight, Playback playback,
									boolean hudShown) {
		WaveConfig config = WavePlayerClient.CONFIG;
		Lyrics lyrics = WavePlayerClient.PLAYER.lyrics().current();
		if (!lyrics.synced() || lyrics.lines().isEmpty()) return;
		Minecraft client = Minecraft.getInstance();
		Font font = client.font;
		long progress = playback.progressNow();
		int active = lyrics.activeIndex(progress);
		int count = Mth.clamp(config.karaokeLines, 1, 3);
		float scale = Mth.clamp(config.karaokeScale, 0.7f, 2.0f);
		float nextScale = scale * 0.82f;

		String[] texts = new String[count];
		for (int i = 0; i < count; i++) {
			int index = (active < 0 ? 0 : active) + i;
			if (active < 0 && i == 0) {
				texts[i] = "♪";
				continue;
			}
			if (active < 0) index = i - 1;
			texts[i] = index < lyrics.lines().size() ? lyrics.lines().get(index).text() : "";
			if (texts[i] == null || texts[i].isBlank()) texts[i] = i == 0 ? "♪" : "";
		}

		int maxText = Math.max(80, Math.min(screenWidth - 40, Math.round(460 * scale)));
		int boxW = 0;
		for (int i = 0; i < count; i++) {
			float s = i == 0 ? scale : nextScale;
			texts[i] = Draw.fit(font, texts[i], Math.round(maxText / s));
			boxW = Math.max(boxW, Math.round(font.width(texts[i]) * s));
		}
		boxW += 24;
		int firstH = Math.round(font.lineHeight * scale);
		int nextH = Math.round(font.lineHeight * nextScale);
		int boxH = 12 + firstH + (count - 1) * (nextH + 4);

		int x;
		int y;
		switch (config.karaokePosition) {
			case "top" -> {
				x = (screenWidth - boxW) / 2;
				y = 10;
			}
			case "bottom" -> {
				x = (screenWidth - boxW) / 2;
				y = screenHeight - 64 - boxH;
			}
			default -> {
				if (hudShown) {
					HudRect rect = bounds(screenWidth, screenHeight);
					x = rect.x() + (rect.width() - boxW) / 2;
					boolean below = rect.y() + rect.height() / 2 < screenHeight / 2;
					y = below ? rect.y() + rect.height() + 6 : rect.y() - boxH - 6;
				} else {
					x = (screenWidth - boxW) / 2;
					y = 10;
				}
			}
		}
		y += config.karaokeOffsetY;
		x = Mth.clamp(x, 2, Math.max(2, screenWidth - boxW - 2));
		y = Mth.clamp(y, 2, Math.max(2, screenHeight - boxH - 2));

		int background = Math.round(Mth.clamp(config.karaokeBackground, 0f, 1f) * 0xE6);
		if (background > 0) Draw.roundedRect(g, x, y, boxW, boxH, 9, background << 24 | 0x0B0B0E);
		boolean shadow = background < 0x60;

		ArtCache.Art art = WavePlayerClient.ART.get(playback.track().artUrl());
		int color = karaokeColor(art == null ? Palette.FALLBACK : art.palette());
		int textY = y + 6;
		String line = texts[0];
		int lineW = Math.round(font.width(line) * scale);
		int lineX = x + (boxW - lineW) / 2;
		if (config.karaokeFill && active >= 0 && !"♪".equals(line)) {
			long start = lyrics.lines().get(active).timeMs();
			long end = active + 1 < lyrics.lines().size() ? lyrics.lines().get(active + 1).timeMs()
					: Math.min(start + 6_000L, Math.max(start + 1, playback.track().durationMs()));
			// Most of a line is sung before the next timestamp: fill over 85% of the gap.
			float fraction = Mth.clamp((progress - start) / (float) Math.max(1L, (long) ((end - start) * 0.85f)), 0f, 1f);
			Draw.scaledText(g, font, line, lineX, textY, scale, 0xB0FFFFFF, shadow);
			int fillW = Math.round(lineW * fraction);
			if (fillW > 0) {
				g.enableScissor(lineX, textY - 2, lineX + fillW, textY + firstH + 2);
				Draw.scaledText(g, font, line, lineX, textY, scale, color, shadow);
				g.disableScissor();
			}
		} else {
			Draw.scaledText(g, font, line, lineX, textY, scale, color, shadow);
		}
		textY += firstH + 4;
		for (int i = 1; i < count; i++) {
			int w = Math.round(font.width(texts[i]) * nextScale);
			Draw.scaledText(g, font, texts[i], x + (boxW - w) / 2, textY, nextScale, i == 1 ? 0x99FFFFFF : 0x66FFFFFF,
					shadow);
			textY += nextH + 4;
		}
	}

	public record HudRect(int x, int y, int width, int height) {
	}
}
