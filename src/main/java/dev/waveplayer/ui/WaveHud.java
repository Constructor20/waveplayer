package dev.waveplayer.ui;

import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.Track;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

public final class WaveHud implements HudElement {
	private static volatile String toastText = "";
	private static volatile long toastUntil;
	private static String lastMessage = "";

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

		if (WavePlayerClient.CONFIG.showHud && client.player != null && player.playback().hasTrack()) {
			if (WavePlayerClient.CONFIG.hudDetailed) drawDetailed(graphics, player.playback());
			else drawCompact(graphics, player.playback());
		}
		drawToast(graphics);
	}

	private static void drawCompact(GuiGraphicsExtractor g, Playback playback) {
		Minecraft client = Minecraft.getInstance();
		Track track = playback.track();
		ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		int width = 344;
		int height = 84;
		int x = x(width);
		int y = y(height);

		int top = Palette.alpha(Palette.mix(palette.deep(), 0xFF101014, 0.52f), 0.94f);
		int bottom = 0xF20A0A0D;
		Draw.shadow(g, x, y, width, height, 19);
		Draw.roundedGradient(g, x, y, width, height, 19, top, bottom);
		g.fill(x + 20, y, x + width - 20, y + 1, Palette.alpha(palette.accent(), 0.24f));

		int artSize = 50;
		int artX = x + 16;
		int artY = y + 17;
		if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY, 12, 0xFF101014);
		else Draw.artPlaceholder(g, artX, artY, artSize, 12, palette);

		int textX = x + 78;
		int textWidth = 158;
		Draw.text(g, client.font, Draw.fit(client.font, track.name(), textWidth), textX, y + 17, 0xFFF7F7FA);
		Draw.text(g, client.font, Draw.fit(client.font, track.artists(), textWidth), textX, y + 31, 0xFF9B9BA6);

		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		Draw.waveBars(g, textX, y + 49, textWidth, 12, progress, palette.accent(), 0x38FFFFFF,
				track.key(), Util.getMillis(), playback.playing() && !WavePlayerClient.CONFIG.reducedMotion);

		String elapsed = Draw.time(playback.progressNow());
		String duration = Draw.time(track.durationMs());
		Draw.text(g, client.font, elapsed, textX, y + 65, 0xFF74747E);
		Draw.text(g, client.font, duration, textX + textWidth - client.font.width(duration), y + 65, 0xFF74747E);

		int controlsX = x + width - 93;
		int cy = y + 41;
		Draw.previous(g, controlsX, cy - 7, 15, 0xFFD1D1D9);
		Draw.circle(g, controlsX + 42, cy, 16, Palette.alpha(palette.accent(), 0.96f));
		if (playback.playing()) Draw.pause(g, controlsX + 36, cy - 6, 13, 0xFF121216);
		else Draw.play(g, controlsX + 37, cy - 6, 13, 0xFF121216);
		Draw.next(g, controlsX + 70, cy - 7, 15, 0xFFD1D1D9);

		int heartX = x + width - 28;
		int heartY = y + 16;
		if (playback.saved()) Draw.heart(g, heartX, heartY, 11, palette.accent());
		else Draw.heart(g, heartX, heartY, 11, 0x55FFFFFF);
	}

	private static void drawDetailed(GuiGraphicsExtractor g, Playback playback) {
		Minecraft client = Minecraft.getInstance();
		Track track = playback.track();
		ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		int width = 372;
		int height = 132;
		int x = x(width);
		int y = y(height);

		int top = Palette.alpha(Palette.mix(palette.deep(), 0xFF111116, 0.48f), 0.95f);
		int bottom = 0xF40A0A0D;
		Draw.shadow(g, x, y, width, height, 21);
		Draw.roundedGradient(g, x, y, width, height, 21, top, bottom);
		g.fill(x + 22, y, x + width - 22, y + 1, Palette.alpha(palette.accent(), 0.26f));

		int artSize = 82;
		int artX = x + 16;
		int artY = y + 16;
		if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY, 16, 0xFF0D0D12);
		else Draw.artPlaceholder(g, artX, artY, artSize, 16, palette);

		int textX = x + 112;
		int textWidth = 152;
		boolean longTitle = client.font.width(track.name()) > textWidth;
		String title = longTitle ? track.name() : Draw.fit(client.font, track.name(), textWidth);
		if (longTitle) drawScroll(g, client, title, textX, y + 19, textWidth, 0xFFF8F8FB);
		else Draw.text(g, client.font, title, textX, y + 19, 0xFFF8F8FB);
		Draw.text(g, client.font, Draw.fit(client.font, track.artists(), textWidth), textX, y + 33, 0xFFA4A4AE);

		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		Draw.waveBars(g, textX, y + 52, textWidth, 15, progress, palette.accent(), 0x38FFFFFF,
				track.key(), Util.getMillis(), playback.playing() && !WavePlayerClient.CONFIG.reducedMotion);
		String elapsed = Draw.time(playback.progressNow());
		String duration = Draw.time(track.durationMs());
		Draw.text(g, client.font, elapsed, textX, y + 73, 0xFF777781);
		Draw.text(g, client.font, duration, textX + textWidth - client.font.width(duration), y + 73, 0xFF777781);

		int controlsX = x + width - 101;
		int cy = y + 44;
		Draw.previous(g, controlsX, cy - 8, 17, 0xFFD7D7DF);
		Draw.circle(g, controlsX + 45, cy, 18, Palette.alpha(palette.accent(), 0.98f));
		if (playback.playing()) Draw.pause(g, controlsX + 39, cy - 7, 14, 0xFF121216);
		else Draw.play(g, controlsX + 40, cy - 7, 14, 0xFF121216);
		Draw.next(g, controlsX + 75, cy - 8, 17, 0xFFD7D7DF);

		int heartX = x + width - 30;
		int heartY = y + 18;
		if (playback.saved()) Draw.heart(g, heartX, heartY, 12, palette.accent());
		else Draw.heart(g, heartX, heartY, 12, 0x66FFFFFF);

		g.fill(x + 16, y + 99, x + width - 16, y + 100, 0x1FFFFFFF);
		String next = nextTrack(playback);
		Draw.text(g, client.font, "UP NEXT", textX, y + 108, Palette.alpha(palette.accent(), 0.86f));
		if (!next.isBlank() && client.font.width("UP NEXT") + 10 < textWidth) {
			Draw.text(g, client.font, Draw.fit(client.font, next, width - 152), textX + 44, y + 108, 0xFF82828C);
		}
		Draw.logo(g, x + width - 38, y + 107, 22, 11, 0x44FFFFFF);
	}

	private static String nextTrack(Playback playback) {
		var queue = WavePlayerClient.PLAYER.queue();
		if (queue.isEmpty()) return "";
		Track next = queue.get(0);
		return next.name() + " · " + next.artists();
	}

	private static void drawScroll(GuiGraphicsExtractor g, Minecraft client, String text, int x, int y, int width, int color) {
		long elapsed = Util.getMillis() % 9000L;
		float offset = elapsed < 2200L ? 0f : Math.min(client.font.width(text) - width,
				(elapsed - 2200L) / 9000f * (client.font.width(text) + 60));
		g.enableScissor(x, y - 1, x + width, y + 11);
		Draw.text(g, client.font, text, x - (int) offset, y, color);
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
		g.fill(x + 14, y + 7, x + 16, y + 8, 0x00000000);
		g.centeredText(client.font, text, x + width / 2, y + 9, Palette.alpha(0xFFF2F2F5, alpha));
	}

	private static int x(int width) {
		int gui = Minecraft.getInstance().getWindow().getGuiScaledWidth();
		return switch (WavePlayerClient.CONFIG.hudCorner) {
			case "top_left", "bottom_left" -> 14;
			default -> gui - width - 14;
		};
	}

	private static int y(int height) {
		int gui = Minecraft.getInstance().getWindow().getGuiScaledHeight();
		return switch (WavePlayerClient.CONFIG.hudCorner) {
			case "bottom_left", "bottom_right" -> gui - height - 58;
			default -> 14;
		};
	}
}
