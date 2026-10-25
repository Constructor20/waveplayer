package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.input.WaveKeys;
import dev.waveplayer.lyrics.Lyrics;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.SpotifyAuth;
import dev.waveplayer.spotify.Track;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

public final class WaveScreen extends Screen {
	private final List<Hit> hits = new ArrayList<>();
	private final long openedAt = Util.getMillis();
	private int tab;
	private boolean settingsOpen;
	private boolean fieldFocused;
	private String clientDraft;
	private String setupNote = "";
	private long setupNoteUntil;
	private boolean draggingVolume;
	private int dragVolume = -1;
	private int volumeX1;
	private int volumeX2;
	private int volumeY1;
	private int volumeY2;
	private String lastTrackKey = "";
	private float lyricScroll;
	private long lastLyricTick = Util.getMillis();
	private int activeLyric = -1;

	public WaveScreen() {
		super(Component.literal("Wave Player"));
		this.clientDraft = WavePlayerClient.CONFIG.clientId == null ? "" : WavePlayerClient.CONFIG.clientId;
		this.tab = WavePlayerClient.CONFIG.showLyrics ? 0 : 1;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		WavePlayerClient.CONFIG.save();
		Minecraft.getInstance().gui.setScreen(null);
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Minecraft client = Minecraft.getInstance();
		PlayerService player = WavePlayerClient.PLAYER;
		Playback playback = player.playback();
		ArtCache.Art art = WavePlayerClient.ART.get(playback.track().artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		int width = g.guiWidth();
		int height = g.guiHeight();

		drawBackground(g, palette, width, height);
		hits.clear();

		if (!WavePlayerClient.CONFIG.hasToken()) {
			drawSetup(g, client, player, mouseX, mouseY, width, height, palette);
		} else {
			drawPlayer(g, client, player, playback, art, palette, mouseX, mouseY, width, height, delta);
			if (settingsOpen) drawSettings(g, client, player, mouseX, mouseY, width, height, palette);
		}
	}

	private void drawBackground(GuiGraphicsExtractor g, Palette palette, int width, int height) {
		long millis = Util.getMillis();
		boolean animate = WavePlayerClient.CONFIG.animateBackground && !WavePlayerClient.CONFIG.reducedMotion;
		float drift = animate ? 1f : 0f;
		float pulse = animate ? 0.5f + 0.5f * Mth.sin(millis / 8_500f) : 0.5f;
		int top = Palette.mix(Palette.shade(palette.deep(), 0.72f), palette.accent(), 0.10f + pulse * 0.07f);
		int bottom = Palette.mix(0xFF07070A, palette.deep(), 0.28f);
		g.fillGradient(0, 0, width, height, top, bottom);
		g.fillGradient(0, 0, width, (int) (height * 0.55f), Palette.alpha(palette.dominant(), 0.10f), 0x00000000);

		int accentX = (int) (width * 0.73f + Math.sin(millis / 9_500f) * 120 * drift);
		int accentY = (int) (height * 0.22f + Math.cos(millis / 12_500f) * 76 * drift);
		Draw.circle(g, accentX, accentY, (int) (height * (0.44f + pulse * 0.025f)),
				Palette.alpha(palette.accent(), 0.07f));

		int warmX = (int) (width * 0.12f + Math.cos(millis / 14_000f) * 96 * drift);
		int warmY = (int) (height * 0.8f + Math.sin(millis / 10_500f) * 68 * drift);
		Draw.circle(g, warmX, warmY, (int) (height * 0.38f), Palette.alpha(palette.dominant(), 0.075f));

		int softX = (int) (width * 0.48f + Math.sin(millis / 17_000f) * 150 * drift);
		int softY = (int) (height * 0.5f + Math.cos(millis / 15_500f) * 90 * drift);
		Draw.circle(g, softX, softY, (int) (height * 0.30f), Palette.alpha(palette.soft(), 0.09f));

		int lightX = (int) (width * 0.86f + Math.cos(millis / 11_000f) * 70 * drift);
		int lightY = (int) (height * 0.66f + Math.sin(millis / 13_500f) * 55 * drift);
		Draw.circle(g, lightX, lightY, (int) (height * 0.17f),
				Palette.alpha(Palette.lighten(palette.accent(), 0.28f), 0.045f));

		g.fillGradient(0, 0, width, 70, 0x78000000, 0x00000000);
		g.fillGradient(0, height - 90, width, height, 0x00000000, 0xA8000000);
		g.fill(0, 0, width, 1, 0x22FFFFFF);
	}

	private void drawPlayer(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							ArtCache.Art art, Palette palette, int mouseX, int mouseY, int width, int height, float delta) {
		PlayerLayout layout = layout(width, height);
		drawTopBar(g, client, playback, palette, mouseX, mouseY, width, layout);
		drawLeft(g, client, player, playback, art, palette, layout, mouseX, mouseY);
		drawRight(g, client, player, playback, palette, layout, mouseX, mouseY, delta);
	}

	private PlayerLayout layout(int width, int height) {
		int margin = Mth.clamp(width / 20, 20, 58);
		int top = Mth.clamp(height / 11, 46, 66);
		int bottom = height - Mth.clamp(height / 16, 24, 40);
		int available = Math.max(180, bottom - top);
		float scale = Mth.clamp(available / 440f, 0.7f, 1.08f);
		int info = Math.round(184 * scale);
		int art = Math.min(360, Math.max(94, available - info));
		int maxArt = (int) (width * 0.38f);
		art = Math.min(art, maxArt);
		int gap = Math.max(22, width / 30);
		int rightX = margin + art + gap;
		int rightWidth = Math.max(160, width - rightX - margin);
		return new PlayerLayout(top, margin, art, rightX, rightWidth, scale, bottom);
	}

	private void drawTopBar(GuiGraphicsExtractor g, Minecraft client, Playback playback, Palette palette,
							int mouseX, int mouseY, int width, PlayerLayout layout) {
		int y = Mth.clamp(layout.top() / 2 - 8, 14, 28);
		int logoX = layout.margin();
		Draw.logo(g, logoX, y - 1, 25, 15, palette.accent());
		Draw.scaledText(g, client.font, "WAVE", logoX + 34, y - 6, 1.22f, 0xFFF7F7FA, false);
		Draw.text(g, client.font, "SPOTIFY FOR MINECRAFT", logoX + 34, y + 7, 0x66FFFFFF);

		String device = playback.deviceName();
		if (!device.isBlank()) {
			String label = "PLAYING ON " + device.toUpperCase();
			Draw.centered(g, client.font, Draw.fit(client.font, label, Math.max(80, layout.rightX() - logoX - 210)),
					(logoX + layout.rightX()) / 2, y + 1, 0x70FFFFFF);
		}

		int closeX = width - layout.margin() - 14;
		int gearX = closeX - 36;
		boolean closeHover = inside(mouseX, mouseY, closeX - 12, y - 7, 24, 24);
		boolean gearHover = inside(mouseX, mouseY, gearX - 12, y - 7, 24, 24);
		Draw.circle(g, closeX, y + 5, 13, closeHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.circle(g, gearX, y + 5, 13, gearHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.close(g, closeX - 6, y - 1, 12, closeHover ? 0xFFFFFFFF : 0xE6FFFFFF);
		Draw.gear(g, gearX - 7, y - 2, 14, gearHover ? 0xFFFFFFFF : 0xD9FFFFFF);

		String account = WavePlayerClient.CONFIG.accountName;
		if (!account.isBlank()) {
			String label = Draw.fit(client.font, account, 110);
			Draw.text(g, client.font, label, gearX - 22 - client.font.width(label), y + 1, 0x77FFFFFF);
		}

		addHit(closeX - 12, y - 7, 24, 24, this::onClose);
		addHit(gearX - 12, y - 7, 24, 24, () -> {
			if (settingsOpen) WavePlayerClient.CONFIG.save();
			settingsOpen = !settingsOpen;
		});
	}

	private void drawLeft(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						  ArtCache.Art art, Palette palette, PlayerLayout layout, int mouseX, int mouseY) {
		Track track = playback.track();
		int x = layout.margin();
		int y = layout.top();
		int size = layout.art();
		float s = layout.scale();

		Draw.roundedRect(g, x - 14, y - 14, size + 28, size + 28, 28, Palette.alpha(palette.accent(), 0.055f));
		Draw.shadow(g, x, y, size, size, 20);
		if (art != null) Draw.art(g, art.coverId(), size, x, y);
		else Draw.artPlaceholder(g, x, y, size, 20, palette);

		float titleScale = 1.42f * Mth.clamp(s, 0.78f, 1.1f);
		String title = Draw.fit(client.font, track.name(), (int) (size / titleScale));
		Draw.scaledText(g, client.font, title, x, (int) (y + size + 22 * s), titleScale, 0xFFF8F8FB, false);

		String artistLine = track.artists();
		if (!track.album().isBlank() && !track.episode()) artistLine += "  ·  " + track.album();
		Draw.text(g, client.font, Draw.fit(client.font, artistLine, size), x, (int) (y + size + 43 * s), 0xFFA6A6B0);

		if (track.explicit()) {
			int badgeX = x + size - 14;
			Draw.roundedRect(g, badgeX, (int) (y + size + 42 * s), 11, 11, 3, 0x33FFFFFF);
			Draw.centered(g, client.font, "E", badgeX + 5, (int) (y + size + 44 * s), 0xAAFFFFFF);
		}

		int waveY = (int) (y + size + 64 * s);
		int waveHeight = Math.max(8, (int) (15 * s));
		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		Draw.waveBars(g, x, waveY, size, waveHeight, progress, palette.accent(), 0x36FFFFFF,
				track.key(), Util.getMillis(), playback.playing() && !WavePlayerClient.CONFIG.reducedMotion);

		int timeY = (int) (y + size + 84 * s);
		Draw.text(g, client.font, Draw.time(playback.progressNow()), x, timeY, 0xFF777781);
		String duration = Draw.time(track.durationMs());
		Draw.text(g, client.font, duration, x + size - client.font.width(duration), timeY, 0xFF777781);

		long target = track.durationMs() <= 0 ? 0L : (long) (Mth.clamp((mouseX - x) / (float) Math.max(1, size), 0f, 1f) * track.durationMs());
		addHit(x, waveY - 5, size, waveHeight + 10, () -> {
			if (track.durationMs() > 0) player.seekBy(target - playback.progressNow());
		});

		int controlY = (int) (y + size + 118 * s);
		int center = x + size / 2;
		int spacing = Math.round(44 * s);
		int iconSize = Math.max(13, Math.round(18 * s));
		int playRadius = Math.max(18, Math.round(26 * s));

		int shuffleX = center - spacing * 2;
		int previousX = center - spacing;
		int nextX = center + spacing;
		int repeatX = center + spacing * 2;

		if (inside(mouseX, mouseY, shuffleX - 12, controlY - 12, 24, 24)) Draw.circle(g, shuffleX, controlY, 13, 0x1FFFFFFF);
		if (inside(mouseX, mouseY, previousX - 13, controlY - 13, 26, 26)) Draw.circle(g, previousX, controlY, 14, 0x1FFFFFFF);
		if (inside(mouseX, mouseY, nextX - 13, controlY - 13, 26, 26)) Draw.circle(g, nextX, controlY, 14, 0x1FFFFFFF);
		if (inside(mouseX, mouseY, repeatX - 12, controlY - 12, 24, 24)) Draw.circle(g, repeatX, controlY, 13, 0x1FFFFFFF);

		Draw.shuffle(g, shuffleX - iconSize / 2, controlY - iconSize / 2, iconSize,
				playback.shuffle() ? palette.accent() : 0x99FFFFFF);
		Draw.previous(g, previousX - iconSize / 2, controlY - iconSize / 2, iconSize, 0xFFDADAE1);
		Draw.circle(g, center, controlY, playRadius, palette.accent());
		if (playback.playing()) Draw.pause(g, center - playRadius / 2 + 1, controlY - playRadius / 2, playRadius - 2, 0xFF111115);
		else Draw.play(g, center - playRadius / 2 + 2, controlY - playRadius / 2, playRadius - 3, 0xFF111115);
		Draw.next(g, nextX - iconSize / 2, controlY - iconSize / 2, iconSize, 0xFFDADAE1);
		Draw.repeat(g, repeatX - iconSize / 2, controlY - iconSize / 2, iconSize,
				playback.repeat() != Playback.RepeatMode.OFF ? palette.accent() : 0x99FFFFFF);
		if (playback.repeat() == Playback.RepeatMode.TRACK) {
			Draw.centered(g, client.font, "1", repeatX, controlY - 4, palette.accent());
		}

		addHit(shuffleX - 12, controlY - 12, 24, 24, player::toggleShuffle);
		addHit(previousX - 13, controlY - 13, 26, 26, player::previous);
		addHit(center - playRadius, controlY - playRadius, playRadius * 2, playRadius * 2, player::togglePlayPause);
		addHit(nextX - 13, controlY - 13, 26, 26, player::next);
		addHit(repeatX - 12, controlY - 12, 24, 24, player::cycleRepeat);

		int rowY = (int) (y + size + 164 * s);
		int heartSize = Math.max(13, Math.round(16 * s));
		boolean likeHover = inside(mouseX, mouseY, x - 6, rowY - 8, 28, 28);
		if (likeHover) Draw.circle(g, x + 8, rowY + 1, 14, 0x1FFFFFFF);
		Draw.heart(g, x + 1, rowY - 6, heartSize, playback.saved() ? palette.accent() : 0x77FFFFFF);
		addHit(x - 6, rowY - 8, 28, 28, player::toggleLike);

		int speakerX = x + Math.round(38 * s);
		Draw.speaker(g, speakerX, rowY - 8, 16, 0xAAFFFFFF);
		int barX1 = speakerX + 24;
		int barX2 = x + size - 36;
		int volume = draggingVolume && dragVolume >= 0 ? dragVolume : playback.volume();
		volumeX1 = barX1;
		volumeX2 = barX2;
		volumeY1 = rowY - 6;
		volumeY2 = rowY + 6;
		Draw.progressBar(g, barX1, rowY - 2, Math.max(20, barX2 - barX1), 5, volume / 100f, 0x33FFFFFF, 0xCCFFFFFF);
		String volumeLabel = volume + "%";
		Draw.text(g, client.font, volumeLabel, x + size - client.font.width(volumeLabel), rowY - 4, 0xFF888892);
	}

	private void drawRight(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						   Palette palette, PlayerLayout layout, int mouseX, int mouseY, float delta) {
		int x = layout.rightX();
		int y = layout.top();
		int width = layout.rightWidth();
		int bottom = layout.bottom();
		int tabY = y + 2;

		boolean lyricsTab = tab == 0;
		int lyricsWidth = client.font.width("LYRICS") + 2;
		int queueWidth = client.font.width("UP NEXT") + 2;
		boolean hoverLyrics = inside(mouseX, mouseY, x - 4, tabY - 6, lyricsWidth + 8, 22);
		boolean hoverQueue = inside(mouseX, mouseY, x + lyricsWidth + 24, tabY - 6, queueWidth + 8, 22);
		Draw.text(g, client.font, "LYRICS", x, tabY, lyricsTab ? 0xFFF7F7FA : (hoverLyrics ? 0xCCFFFFFF : 0x66FFFFFF));
		Draw.text(g, client.font, "UP NEXT", x + lyricsWidth + 28, tabY, !lyricsTab ? 0xFFF7F7FA : (hoverQueue ? 0xCCFFFFFF : 0x66FFFFFF));
		if (lyricsTab) Draw.roundedRect(g, x, tabY + 12, lyricsWidth, 2, 1, palette.accent());
		else Draw.roundedRect(g, x + lyricsWidth + 28, tabY + 12, queueWidth, 2, 1, palette.accent());
		g.fill(x + lyricsWidth + 16, tabY + 1, x + lyricsWidth + 17, tabY + 11, 0x22FFFFFF);

		addHit(x - 4, tabY - 6, lyricsWidth + 8, 22, () -> tab = 0);
		addHit(x + lyricsWidth + 24, tabY - 6, queueWidth + 8, 22, () -> tab = 1);

		int contentTop = tabY + 28;
		int contentHeight = bottom - contentTop;
		if (lyricsTab) drawLyrics(g, client, player, playback, palette, x, contentTop, width, contentHeight, delta);
		else drawQueue(g, client, player, palette, x, contentTop, width, contentHeight);
	}

	private void drawLyrics(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							Palette palette, int x, int top, int width, int height, float delta) {
		Lyrics lyrics = player.lyrics().current();
		if (!playback.hasTrack()) {
			drawEmptyRight(g, client, width, top, height, x, "Nothing playing", "Start a song on Spotify, then come back.");
			return;
		}
		switch (lyrics.state()) {
			case LOADING -> {
				long millis = Util.getMillis();
				int dots = (int) ((millis / 380L) % 4);
				drawEmptyRight(g, client, width, top, height, x, "Finding lyrics" + ".".repeat(dots),
						"LRCLIB is looking for a timed match.");
			}
			case NONE, EMPTY -> drawEmptyRight(g, client, width, top, height, x,
					playback.track().episode() ? "No lyrics for episodes" : "No lyrics found",
					playback.track().episode() ? "Spotify shows episode notes on the Now Playing screen."
							: "This track may be instrumental or not in LRCLIB.");
			case PLAIN -> {
				int count = Math.min(lyrics.lines().size(), 8);
				int lineHeight = Math.max(14, Math.min(24, (height - 30) / Math.max(1, count)));
				int centerY = top + Math.max(20, (height - count * lineHeight) / 2);
				for (int i = 0; i < count; i++) {
					String text = Draw.fit(client.font, lyrics.lines().get(i).text(), width - 12);
					Draw.centered(g, client.font, text, x + width / 2, centerY + i * lineHeight, 0xB8FFFFFF);
				}
				drawLyricSource(g, client, x, top + height - 12, "LRCLIB · NOT TIME-SYNCED", palette);
			}
			case SYNCED -> drawSyncedLyrics(g, client, playback, lyrics, palette, x, top, width, height, delta);
		}
	}

	private void drawSyncedLyrics(GuiGraphicsExtractor g, Minecraft client, Playback playback, Lyrics lyrics,
								  Palette palette, int x, int top, int width, int height, float delta) {
		String key = playback.track().key() + lyrics.lines().size();
		if (!key.equals(lastTrackKey)) {
			lastTrackKey = key;
			lyricScroll = Math.max(0, lyrics.activeIndex(playback.progressNow()));
			lastLyricTick = Util.getMillis();
		}
		int active = lyrics.activeIndex(playback.progressNow());
		activeLyric = active;
		long now = Util.getMillis();
		float dt = Math.min(0.1f, (now - lastLyricTick) / 1000f);
		lastLyricTick = now;
		float target = Math.max(0, active);
		float speed = WavePlayerClient.CONFIG.reducedMotion ? 1f : Math.min(1f, dt * 12f);
		lyricScroll += (target - lyricScroll) * speed;

		int centerY = top + height / 2;
		int spacing = Math.max(18, Math.min(30, height / 13));
		int first = Math.max(0, (int) Math.floor(lyricScroll) - 4);
		int last = Math.min(lyrics.lines().size() - 1, (int) Math.ceil(lyricScroll) + 4);
		for (int i = first; i <= last; i++) {
			float relative = i - lyricScroll;
			int lineY = centerY + Math.round(relative * spacing) - 5;
			boolean current = i == active;
			float fade = Mth.clamp(1f - Math.abs(relative) * 0.17f, 0.18f, 1f);
			if (current) {
				float currentScale = 1.42f * Mth.clamp(width / 440f, 0.8f, 1.1f);
				String text = Draw.fit(client.font, lyrics.lines().get(i).text(), (int) ((width - 30) / currentScale));
				Draw.scaledCenteredText(g, client.font, text, x + width / 2, lineY - 3, currentScale,
						palette.accent(), false);
			} else {
				String text = Draw.fit(client.font, lyrics.lines().get(i).text(), width - 30);
				Draw.centered(g, client.font, text, x + width / 2, lineY, Palette.alpha(0xFFF2F2F5, fade * 0.72f));
			}
		}

		if (lyrics.lines().size() > 0 && active >= 0) {
			Draw.roundedRect(g, x + width / 2 - 8, top + height - 24, 16, 2, 1,
					Palette.alpha(palette.accent(), 0.45f));
		}
		drawLyricSource(g, client, x, top + height - 12, "LYRICS · LRCLIB", palette);
	}

	private void drawLyricSource(GuiGraphicsExtractor g, Minecraft client, int x, int y, String label, Palette palette) {
		Draw.text(g, client.font, label, x, y, Palette.alpha(palette.accent(), 0.46f));
	}

	private void drawEmptyRight(GuiGraphicsExtractor g, Minecraft client, int width, int top, int height, int x,
								String title, String subtitle) {
		int center = top + height / 2;
		Draw.centered(g, client.font, Draw.fit(client.font, title, width - 20), x + width / 2, center - 10, 0xB8FFFFFF);
		Draw.centered(g, client.font, Draw.fit(client.font, subtitle, width - 20), x + width / 2, center + 4, 0x66FFFFFF);
	}

	private void drawQueue(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Palette palette,
						   int x, int top, int width, int height) {
		List<Track> queue = player.queue();
		if (queue.isEmpty()) {
			drawEmptyRight(g, client, width, top, height, x, "Up next is empty",
					"Queue a few songs in Spotify and they will appear here.");
			return;
		}
		int rowHeight = Math.max(34, Math.min(52, (height - 10) / 6));
		int count = Math.min(queue.size(), Math.max(1, (height - 10) / rowHeight));
		for (int i = 0; i < count; i++) {
			Track track = queue.get(i);
			int rowY = top + i * rowHeight;
			if (i > 0) g.fill(x, rowY - 1, x + width, rowY, 0x14FFFFFF);
			ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
			int artSize = Math.min(34, rowHeight - 10);
			int artY = rowY + (rowHeight - artSize) / 2;
			if (art != null) Draw.art(g, art.coverId(), artSize, x, artY);
			else Draw.artPlaceholder(g, x, artY, artSize, 8, palette);
			int textX = x + artSize + 12;
			int maxWidth = width - artSize - 50;
			Draw.text(g, client.font, Draw.fit(client.font, track.name(), maxWidth), textX, rowY + rowHeight / 2 - 9, 0xE6FFFFFF);
			Draw.text(g, client.font, Draw.fit(client.font, track.artists(), maxWidth), textX, rowY + rowHeight / 2 + 2, 0x77FFFFFF);
			String duration = Draw.time(track.durationMs());
			Draw.text(g, client.font, duration, x + width - client.font.width(duration), rowY + rowHeight / 2 - 3, 0x66FFFFFF);
		}
		if (queue.size() > count) {
			Draw.text(g, client.font, (queue.size() - count) + " MORE IN SPOTIFY", x, top + height - 12,
					Palette.alpha(palette.accent(), 0.48f));
		}
	}

	private void drawSetup(GuiGraphicsExtractor g, Minecraft client, PlayerService player, int mouseX, int mouseY,
						   int width, int height, Palette palette) {
		int pw = Math.min(560, width - 36);
		int ph = Math.min(336, height - 28);
		int x = (width - pw) / 2;
		int y = (height - ph) / 2;
		boolean running = player.auth().isRunning();

		Draw.shadow(g, x, y, pw, ph, 24);
		Draw.roundedGradient(g, x, y, pw, ph, 24, 0xF216161C, 0xF80B0B0E);
		g.fill(x + 34, y, x + pw - 34, y + 1, Palette.alpha(palette.accent(), 0.36f));

		Draw.logo(g, x + 30, y + 22, 26, 16, palette.accent());
		Draw.text(g, client.font, "WAVE PLAYER", x + 64, y + 24, 0xFFF4F4F8);
		Draw.text(g, client.font, "SPOTIFY CONNECT", x + 64, y + 35, 0x55FFFFFF);

		Draw.scaledText(g, client.font, "Music, without the tab.", x + 30, y + 51, 1.72f, 0xFFFFFFFF, false);
		Draw.text(g, client.font, "Album art, synced lyrics and your queue — inside Minecraft.",
				x + 30, y + 74, 0x7CFFFFFF);

		Draw.text(g, client.font, "1  REDIRECT URI", x + 30, y + 104, 0x66FFFFFF);
		int uriWidth = pw - 166;
		Draw.roundedRect(g, x + 30, y + 117, uriWidth, 28, 8, 0x22FFFFFF);
		Draw.text(g, client.font, SpotifyAuth.REDIRECT_URI, x + 40, y + 127, 0xCCFFFFFF);
		int copyX = x + 38 + uriWidth;
		boolean copyHover = inside(mouseX, mouseY, copyX, y + 117, 94, 28);
		Draw.roundedRect(g, copyX, y + 117, 94, 28, 8, copyHover ? 0x33FFFFFF : 0x1CFFFFFF);
		Draw.centered(g, client.font, "COPY", copyX + 47, y + 127, 0xCCFFFFFF);
		addHit(copyX, y + 117, 94, 28, () -> {
			client.keyboardHandler.setClipboard(SpotifyAuth.REDIRECT_URI);
			setupNote = "Redirect URI copied.";
			setupNoteUntil = Util.getMillis() + 2200L;
		});

		Draw.text(g, client.font, "2  CLIENT ID", x + 30, y + 160, 0x66FFFFFF);
		int fieldWidth = pw - 230;
		boolean fieldHover = inside(mouseX, mouseY, x + 30, y + 173, fieldWidth, 30);
		Draw.roundedRect(g, x + 30, y + 173, fieldWidth, 30, 9,
				fieldFocused ? 0x2DFFFFFF : fieldHover ? 0x22FFFFFF : 0x18FFFFFF);
		if (clientDraft.isBlank() && !fieldFocused) {
			Draw.text(g, client.font, "Paste your Spotify app Client ID", x + 40, y + 184, 0x4CFFFFFF);
		} else {
			String shown = clientDraft;
			int maxText = fieldWidth - 20;
			while (client.font.width(shown) > maxText && shown.length() > 1) shown = shown.substring(1);
			Draw.text(g, client.font, shown, x + 40, y + 184, 0xE6FFFFFF);
			if (fieldFocused && ((Util.getMillis() / 500L) % 2L == 0L)) {
				int caret = x + 40 + client.font.width(shown);
				g.fill(caret, y + 182, caret + 1, y + 194, palette.accent());
			}
		}
		addHit(x + 30, y + 173, fieldWidth, 30, () -> fieldFocused = true);

		int connectX = x + width > 0 ? x + pw - 152 : x + pw - 152;
		boolean connectedHover = inside(mouseX, mouseY, connectX, y + 173, 122, 30);
		Draw.roundedRect(g, connectX, y + 173, 122, 30, 9,
				running ? 0x33FFFFFF : (connectedHover ? Palette.alpha(palette.accent(), 0.98f) : Palette.alpha(palette.accent(), 0.86f)));
		Draw.centered(g, client.font, running ? "CANCEL" : "CONNECT", connectX + 61, y + 184,
				running ? 0xCCFFFFFF : 0xFF111115);
		addHit(connectX, y + 173, 122, 30, () -> {
			if (running) {
				player.cancelLogin();
				fieldFocused = true;
				return;
			}
			String id = clientDraft.trim();
			if (id.isBlank()) {
				setupNote = "Add your Client ID first.";
				setupNoteUntil = Util.getMillis() + 2600L;
				fieldFocused = true;
				return;
			}
			WavePlayerClient.CONFIG.clientId = id;
			WavePlayerClient.CONFIG.save();
			player.connect(id);
			fieldFocused = false;
		});

		String note = player.message();
		if (!note.isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, note, pw - 60), x + 30, y + 216,
					player.state() == PlayerService.State.ERROR ? 0xFFFF8A9A : 0x88FFFFFF);
		} else if (running) {
			String dots = ".".repeat((int) ((Util.getMillis() / 420L) % 4));
			Draw.text(g, client.font, "Waiting for your browser" + dots, x + 30, y + 216, Palette.alpha(palette.accent(), 0.9f));
		} else {
			Draw.text(g, client.font, "Your Client ID is stored locally. No password ever touches the mod.",
					x + 30, y + 216, 0x66FFFFFF);
		}

		Draw.text(g, client.font, "Playback control requires Spotify Premium. Audio still plays in your Spotify app.",
				x + 30, y + 240, 0x55FFFFFF);

		boolean dashHover = inside(mouseX, mouseY, x + 30, y + 260, 190, 26);
		Draw.roundedRect(g, x + 30, y + 260, 190, 26, 8, dashHover ? 0x28FFFFFF : 0x14FFFFFF);
		Draw.text(g, client.font, "Open Developer Dashboard", x + 40, y + 269, dashHover ? 0xE6FFFFFF : 0x99FFFFFF);
		addHit(x + 30, y + 260, 190, 26, () -> {
			try {
				net.minecraft.util.Util.getPlatform().openUri("https://developer.spotify.com/dashboard");
			} catch (Exception ignored) {
			}
		});

		if (!setupNote.isBlank() && Util.getMillis() < setupNoteUntil) {
			Draw.text(g, client.font, setupNote, x + 246, y + 268, Palette.alpha(palette.accent(), 0.9f));
		}
		Draw.text(g, client.font, "Not affiliated with Spotify. Wave Player is a controller for Spotify Connect.",
				x + 30, y + ph - 22, 0x44FFFFFF);

		int closeX = width - 28;
		int closeY = 22;
		boolean closeHover = inside(mouseX, mouseY, closeX - 11, closeY - 8, 24, 24);
		if (closeHover) Draw.circle(g, closeX, closeY, 13, 0x22FFFFFF);
		Draw.close(g, closeX - 5, closeY - 5, 10, closeHover ? 0xFFFFFFFF : 0x88FFFFFF);
		addHit(closeX - 11, closeY - 8, 24, 24, this::onClose);
	}

	private void drawSettings(GuiGraphicsExtractor g, Minecraft client, PlayerService player, int mouseX, int mouseY,
							  int width, int height, Palette palette) {
		g.fill(0, 0, width, height, 0xB8000000);
		addHit(0, 0, width, height, () -> {
			settingsOpen = false;
			WavePlayerClient.CONFIG.save();
		});
		int pw = Math.min(524, width - 28);
		int ph = Math.min(366, height - 24);
		int x = (width - pw) / 2;
		int y = (height - ph) / 2;
		Draw.shadow(g, x, y, pw, ph, 24);
		Draw.roundedGradient(g, x, y, pw, ph, 24, 0xF41B1B22, 0xFA0C0C10);
		Draw.scaledText(g, client.font, "Settings", x + 26, y + 20, 1.7f, 0xFFFFFFFF, false);
		Draw.text(g, client.font, "WAVE PLAYER", x + 26, y + 42, 0x4FFFFFFF);

		int closeX = x + pw - 24;
		int closeY = y + 26;
		boolean closeHover = inside(mouseX, mouseY, closeX - 11, closeY - 10, 24, 24);
		Draw.circle(g, closeX, closeY, 13, closeHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.close(g, closeX - 6, closeY - 6, 12, closeHover ? 0xFFFFFFFF : 0xE6FFFFFF);
		addHit(closeX - 11, closeY - 10, 24, 24, () -> {
			settingsOpen = false;
			WavePlayerClient.CONFIG.save();
		});

		int rowStart = y + 60;
		int rowHeight = Math.max(29, Math.min(36, (ph - 120) / 7));
		int rowIndex = 0;
		WaveConfig config = WavePlayerClient.CONFIG;
		rowIndex = settingToggle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Mini player",
				"Show the now-playing card in game", config.showHud, palette, mouseX, mouseY,
				() -> config.showHud = !config.showHud);
		rowIndex = settingToggle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Mini player style",
				"Compact or detailed artwork", config.hudDetailed, palette, mouseX, mouseY,
				() -> config.hudDetailed = !config.hudDetailed);
		rowIndex = settingCycle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Mini player position",
				cornerLabel(config.hudCorner), palette, mouseX, mouseY, () -> config.hudCorner = nextCorner(config.hudCorner));
		rowIndex = settingToggle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Synced lyrics",
				"Open on the lyrics tab by default", config.showLyrics, palette, mouseX, mouseY,
				() -> config.showLyrics = !config.showLyrics);
		rowIndex = settingToggle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Living background",
				"Let album colours drift behind the player", config.animateBackground, palette, mouseX, mouseY,
				() -> config.animateBackground = !config.animateBackground);
		rowIndex = settingToggle(g, client, x, rowStart, pw, rowHeight, rowIndex, "Reduce motion",
				"Stop the waving progress bars and lyric easing", config.reducedMotion, palette, mouseX, mouseY,
				() -> config.reducedMotion = !config.reducedMotion);
		settingValue(g, client, x, rowStart, pw, rowHeight, rowIndex, "Spotify account",
				config.accountName.isBlank() ? "Connected" : config.accountName, palette);

		int footerY = y + ph - 43;
		int reconnectWidth = 96;
		int disconnectWidth = 100;
		int disconnectX = x + pw - 26 - disconnectWidth;
		int reconnectX = disconnectX - 10 - reconnectWidth;
		boolean reHover = inside(mouseX, mouseY, reconnectX, footerY, reconnectWidth, 27);
		boolean disHover = inside(mouseX, mouseY, disconnectX, footerY, disconnectWidth, 27);
		Draw.roundedRect(g, reconnectX, footerY, reconnectWidth, 27, 8, reHover ? 0x33FFFFFF : 0x1CFFFFFF);
		Draw.centered(g, client.font, "RECONNECT", reconnectX + reconnectWidth / 2, footerY + 10, 0xDDDDDD);
		Draw.roundedRect(g, disconnectX, footerY, disconnectWidth, 27, 8, disHover ? 0x33FFD6DC : 0x16FF9AA7);
		Draw.centered(g, client.font, "DISCONNECT", disconnectX + disconnectWidth / 2, footerY + 10, 0xFFFFA7B2);
		addHit(reconnectX, footerY, reconnectWidth, 27, () -> {
			if (config.clientId == null || config.clientId.isBlank()) {
				settingsOpen = false;
				fieldFocused = true;
				return;
			}
			player.connect(config.clientId);
			settingsOpen = false;
		});
		addHit(disconnectX, footerY, disconnectWidth, 27, () -> {
			player.disconnect();
			settingsOpen = false;
			fieldFocused = true;
		});

		Draw.text(g, client.font, "Esc to close  ·  keys can be changed in Minecraft Controls",
				x + 26, footerY + 9, 0x44FFFFFF);
	}

	private int settingToggle(GuiGraphicsExtractor g, Minecraft client, int x, int start, int width, int rowHeight,
							  int index, String label, String subtitle, boolean value, Palette palette,
							  int mouseX, int mouseY, Runnable action) {
		int rowY = start + index * rowHeight;
		boolean hover = inside(mouseX, mouseY, x + 14, rowY, width - 28, rowHeight);
		if (hover) Draw.roundedRect(g, x + 14, rowY + 1, width - 28, rowHeight - 2, 8, 0x0FFFFFFF);
		Draw.text(g, client.font, label, x + 26, rowY + 7, 0xE1FFFFFF);
		Draw.text(g, client.font, subtitle, x + 26, rowY + 18, 0x55FFFFFF);
		int pillW = 30;
		int pillH = 16;
		int pillX = x + width - 26 - pillW;
		int pillY = rowY + (rowHeight - pillH) / 2;
		Draw.roundedRect(g, pillX, pillY, pillW, pillH, 8, value ? Palette.alpha(palette.accent(), 0.9f) : 0x2AFFFFFF);
		Draw.circle(g, pillX + (value ? pillW - 8 : 8), pillY + pillH / 2, 6,
				value ? 0xFF15151A : 0xCC8A8A94);
		addHit(x + 14, rowY, width - 28, rowHeight, action);
		return index + 1;
	}

	private int settingCycle(GuiGraphicsExtractor g, Minecraft client, int x, int start, int width, int rowHeight,
							 int index, String label, String value, Palette palette, int mouseX, int mouseY, Runnable action) {
		int rowY = start + index * rowHeight;
		boolean hover = inside(mouseX, mouseY, x + 14, rowY, width - 28, rowHeight);
		if (hover) Draw.roundedRect(g, x + 14, rowY + 1, width - 28, rowHeight - 2, 8, 0x0FFFFFFF);
		Draw.text(g, client.font, label, x + 26, rowY + 13, 0xE1FFFFFF);
		int valueWidth = client.font.width(value) + 16;
		int valueX = x + width - 26 - valueWidth;
		Draw.roundedRect(g, valueX, rowY + (rowHeight - 19) / 2, valueWidth, 19, 7, 0x18FFFFFF);
		Draw.centered(g, client.font, value, valueX + valueWidth / 2, rowY + (rowHeight - 8) / 2, 0x99FFFFFF);
		addHit(x + 14, rowY, width - 28, rowHeight, action);
		return index + 1;
	}

	private void settingValue(GuiGraphicsExtractor g, Minecraft client, int x, int start, int width, int rowHeight,
							  int index, String label, String value, Palette palette) {
		int rowY = start + index * rowHeight;
		if (index % 2 == 1) Draw.roundedRect(g, x + 14, rowY + 1, width - 28, rowHeight - 2, 8, 0x08FFFFFF);
		Draw.text(g, client.font, label, x + 26, rowY + 13, 0xE1FFFFFF);
		String fit = Draw.fit(client.font, value, width - 180);
		Draw.text(g, client.font, fit, x + width - 26 - client.font.width(fit), rowY + 13,
				Palette.alpha(palette.accent(), 0.8f));
	}

	private static String cornerLabel(String corner) {
		return switch (corner) {
			case "top_left" -> "Top left";
			case "bottom_left" -> "Bottom left";
			case "bottom_right" -> "Bottom right";
			default -> "Top right";
		};
	}

	private static String nextCorner(String corner) {
		return switch (corner) {
			case "top_left" -> "top_right";
			case "top_right" -> "bottom_right";
			case "bottom_right" -> "bottom_left";
			default -> "top_left";
		};
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (settingsOpen) {
			clickHits(event.x(), event.y());
			return true;
		}
		if (!WavePlayerClient.CONFIG.hasToken()) {
			if (!inside(event.x(), event.y(), 0, 0, width, height)) return false;
			clickHits(event.x(), event.y());
			return true;
		}
		if (inside(event.x(), event.y(), volumeX1 - 6, volumeY1 - 5, volumeX2 - volumeX1 + 12, volumeY2 - volumeY1 + 10)) {
			draggingVolume = true;
			dragVolume = volumeFrom(event.x());
			return true;
		}
		if (fieldFocused) fieldFocused = false;
		clickHits(event.x(), event.y());
		return true;
	}

	private void clickHits(double mouseX, double mouseY) {
		List<Hit> copy = List.copyOf(hits);
		for (int i = copy.size() - 1; i >= 0; i--) {
			Hit hit = copy.get(i);
			if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.w(), hit.h())) {
				hit.action().run();
				return;
			}
		}
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingVolume) {
			dragVolume = volumeFrom(event.x());
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (draggingVolume) {
			draggingVolume = false;
			if (dragVolume >= 0) WavePlayerClient.PLAYER.setVolume(dragVolume);
			dragVolume = -1;
			return true;
		}
		return super.mouseReleased(event);
	}

	private int volumeFrom(double mouseX) {
		if (volumeX2 <= volumeX1) return 50;
		return (int) Math.round(Mth.clamp((mouseX - volumeX1) / (double) (volumeX2 - volumeX1), 0, 1) * 100);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (!WavePlayerClient.CONFIG.hasToken() && fieldFocused && !WavePlayerClient.PLAYER.auth().isRunning()) {
			String typed = event.codepointAsString();
			if (!typed.isBlank() && typed.chars().allMatch(c -> Character.isLetterOrDigit(c)) && clientDraft.length() < 64) {
				clientDraft += typed;
				return true;
			}
		}
		return super.charTyped(event);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		PlayerService player = WavePlayerClient.PLAYER;
		if (key == InputConstants.KEY_ESCAPE) {
			if (settingsOpen) {
				settingsOpen = false;
				WavePlayerClient.CONFIG.save();
				return true;
			}
			if (fieldFocused) {
				fieldFocused = false;
				return true;
			}
			onClose();
			return true;
		}
		if (!WavePlayerClient.CONFIG.hasToken()) {
			if (fieldFocused && !player.auth().isRunning()) {
				if ((event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0 && key == InputConstants.KEY_V) {
					String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
					if (clipboard != null) {
						String filtered = clipboard.replaceAll("[^A-Za-z0-9]", "");
						clientDraft = (clientDraft + filtered).substring(0, Math.min(64, clientDraft.length() + filtered.length()));
					}
					return true;
				}
				if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
					if (!clientDraft.isEmpty()) clientDraft = clientDraft.substring(0, clientDraft.length() - 1);
					return true;
				}
				if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
					String id = clientDraft.trim();
					if (!id.isBlank()) {
						WavePlayerClient.CONFIG.clientId = id;
						WavePlayerClient.CONFIG.save();
						player.connect(id);
						fieldFocused = false;
					}
					return true;
				}
			}
			return super.keyPressed(event);
		}
		if (settingsOpen) return super.keyPressed(event);
		switch (key) {
			case InputConstants.KEY_SPACE, InputConstants.KEY_K -> player.togglePlayPause();
			case InputConstants.KEY_LEFT -> player.seekBy(-10_000L);
			case InputConstants.KEY_RIGHT -> player.seekBy(10_000L);
			case InputConstants.KEY_UP -> player.changeVolume(5);
			case InputConstants.KEY_DOWN -> player.changeVolume(-5);
			case InputConstants.KEY_N -> player.next();
			case InputConstants.KEY_B -> player.previous();
			case InputConstants.KEY_L -> player.toggleLike();
			case InputConstants.KEY_O -> player.toggleShuffle();
			case InputConstants.KEY_R -> player.cycleRepeat();
			case InputConstants.KEY_M -> player.toggleMute();
			case InputConstants.KEY_H -> WaveKeys.toggleHud();
			case InputConstants.KEY_TAB -> tab = tab == 0 ? 1 : 0;
			case InputConstants.KEY_P -> onClose();
			default -> {
				return super.keyPressed(event);
			}
		}
		return true;
	}

	private void addHit(int x, int y, int width, int height, Runnable action) {
		hits.add(new Hit(x, y, width, height, action));
	}

	private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}

	private record PlayerLayout(int top, int margin, int art, int rightX, int rightWidth, float scale, int bottom) {
	}
}
