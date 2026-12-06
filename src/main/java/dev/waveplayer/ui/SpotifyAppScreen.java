package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.input.WaveKeys;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.ArtistPage;
import dev.waveplayer.spotify.LibraryCollection;
import dev.waveplayer.spotify.LibraryItem;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.SearchItem;
import dev.waveplayer.spotify.SearchResults;
import dev.waveplayer.spotify.SpotifyAuth;
import dev.waveplayer.spotify.StatsService;
import dev.waveplayer.spotify.Track;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import org.lwjgl.glfw.GLFW;

import java.time.LocalTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.function.IntConsumer;

public final class SpotifyAppScreen extends Screen {
	private static final int SPOTIFY = 0xFF1ED760;
	private static final int PLAY_DARK = 0xFF07140B;
	private static final int TEXT = 0xF2FFFFFF;
	private static final int MUTED = 0x8CFFFFFF;
	private static final int FAINT = 0x4DFFFFFF;
	private final List<Hit> hits = new ArrayList<>();
	private float uiFactor = 1f;
	private int uiWidth;
	private int uiHeight;
	private final List<LibraryItem> itemScratch = new ArrayList<>();
	private Page page = Page.HOME;
	private int filter;
	private int scroll;
	private final Deque<Nav> history = new ArrayDeque<>();
	private final List<LibraryItem> sidebarScratch = new ArrayList<>();
	private int sidebarFilter;
	private int sidebarScroll;
	private int sidebarMaxScroll;
	private int sidebarX;
	private int sidebarW;
	private int sidebarListTop;
	private int sidebarListBottom;
	private String query = WavePlayerClient.PLAYER.searchQuery();
	private String lastSubmitted = query;
	private boolean searchFocused;
	private long searchTypedAt;
	private int maxScroll;
	private boolean sawToken;
	private boolean draggingVolume;
	private boolean contentHits;
	private int dragVolume = -1;
	private int mainX;
	private int mainY;
	private int mainW;
	private int mainH;
	private int contentX;
	private int contentTop;
	private int contentW;
	private int contentBottom;
	private int volumeX1;
	private int volumeX2;
	private int volumeY1;
	private int volumeY2;
	private String lastMessage = "";
	private volatile String notice = "";
	private volatile long noticeUntil;
	private volatile boolean noticeInfo;
	private final List<ContextHit> contextHits = new ArrayList<>();
	private final List<Hit> menuHits = new ArrayList<>();
	private Track menuTrack;
	private int menuX;
	private int menuY;
	private boolean menuPlaylists;
	private int menuScroll;
	private int menuBoxX;
	private int menuBoxY;
	private int menuBoxW;
	private int menuBoxH;
	private StatsService.Range topsRange = StatsService.Range.SHORT;
	private int topsTab;
	private boolean topsBySongs;

	public SpotifyAppScreen() {
		super(Component.literal("Spotify"));
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return true;
	}

	@Override
	public void onClose() {
		WavePlayerClient.CONFIG.save();
		Minecraft.getInstance().gui.setScreen(null);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		uiFactor = UiScale.factor();
		g.pose().pushMatrix();
		g.pose().scale(uiFactor, uiFactor);
		uiWidth = Math.round(g.guiWidth() / uiFactor);
		uiHeight = Math.round(g.guiHeight() / uiFactor);
		extractScaled(g, (int) (mouseX / uiFactor), (int) (mouseY / uiFactor), delta, uiWidth, uiHeight);
		g.pose().popMatrix();
	}

	private void extractScaled(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, int width, int height) {
		Minecraft client = Minecraft.getInstance();
		PlayerService player = WavePlayerClient.PLAYER;
		Playback playback = player.playback();
		ArtCache.Art art = WavePlayerClient.ART.get(playback.track().artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		hits.clear();
		contextHits.clear();
		menuHits.clear();

		g.fillGradient(0, 0, width, height, 0xFF141419, 0xFF070709);
		Draw.glow(g, width - 40, -70, 280, Palette.alpha(palette.accent(), 0.10f));
		Draw.glow(g, -80, height + 30, 240, 0x10FFFFFF);

		boolean token = WavePlayerClient.CONFIG.hasToken();
		if (token && !sawToken) WavePlayerClient.BROWSE.load(true);
		sawToken = token;
		if (!token) {
			drawDisconnected(g, client, width, height, mouseX, mouseY);
			return;
		}
		WavePlayerClient.BROWSE.ensureLoaded();

		int barHeight = height < 380 ? 68 : 78;
		int sidebarWidth = width < 560 ? 58 : Mth.clamp(width / 5, 168, 224);
		mainX = sidebarWidth + 6;
		mainY = 6;
		mainW = Math.max(140, width - mainX - 6);
		mainH = Math.max(120, height - barHeight - mainY - 5);

		if (page == Page.SEARCH && searchTypedAt > 0 && Util.getMillis() - searchTypedAt > 400L) {
			searchTypedAt = 0;
			if (!query.trim().equals(lastSubmitted)) submitSearch();
		}
		drawSidebar(g, client, player, playback, sidebarWidth, width, height, barHeight, mouseX, mouseY);
		drawMain(g, client, player, playback, palette, mouseX, mouseY);
		drawPlayerBar(g, client, player, playback, art, palette, width, height, barHeight, mouseX, mouseY);
		drawNotice(g, client, player, width, height, barHeight);
		drawMenu(g, client, width, height, mouseX, mouseY);
	}

	private void drawNotice(GuiGraphicsExtractor g, Minecraft client, PlayerService player, int width, int height,
							int barHeight) {
		String message = player.message();
		if (!message.isBlank() && !message.equals(lastMessage)) {
			notice = message;
			noticeInfo = false;
			noticeUntil = Util.getMillis() + 6_000L;
		}
		lastMessage = message.isBlank() ? "" : message;
		if (notice.isBlank() || Util.getMillis() >= noticeUntil) return;

		String text = Draw.fit(client.font, notice, Math.min(500, width - 40));
		int noticeWidth = client.font.width(text) + 28;
		int x = (width - noticeWidth) / 2;
		int y = height - barHeight - 34;
		Draw.roundedGradient(g, x, y, noticeWidth, 26, 12, 0xF2202027, 0xF2101014);
		Draw.centered(g, client.font, text, x + noticeWidth / 2, y + 9, noticeInfo ? TEXT : 0xFFFFD7D7);
	}

	private void drawDisconnected(GuiGraphicsExtractor g, Minecraft client, int width, int height,
							  int mouseX, int mouseY) {
		int panelWidth = Math.min(470, width - 36);
		int panelHeight = Math.min(360, height - 32);
		int x = (width - panelWidth) / 2;
		int y = (height - panelHeight) / 2;
		boolean running = WavePlayerClient.PLAYER.auth().isRunning();
		boolean configured = WavePlayerClient.CONFIG.clientId != null
				&& !WavePlayerClient.CONFIG.clientId.isBlank();

		Draw.shadow(g, x, y, panelWidth, panelHeight, 22);
		Draw.roundedGradient(g, x, y, panelWidth, panelHeight, 22, 0xFA191919, 0xFA090909);
		g.fillGradient(x + 1, y + 1, x + panelWidth - 1, y + 110, 0x1A1ED760, 0x00000000);

		Draw.logo(g, x + 30, y + 30, 28, 20, SPOTIFY);
		Draw.scaledText(g, client.font, "Spotify", x + 66, y + 26, 1.55f, TEXT, false);
		Draw.text(g, client.font, "WAVE PLAYER", x + 67, y + 47, SPOTIFY);

		String heading = configured ? "Log in to Spotify" : "Set up Spotify";
		Draw.scaledText(g, client.font, heading, x + 30, y + 82, 1.75f, TEXT, false);
		String subtitle = configured
				? "Use your Spotify account to browse your music."
				: "Add your Spotify app Client ID once, then log in with your account.";
		Draw.text(g, client.font, Draw.fit(client.font, subtitle, panelWidth - 60),
				x + 30, y + 110, MUTED);

		int buttonWidth = panelWidth - 60;
		int buttonX = x + 30;
		int buttonY = y + 144;
		String buttonLabel = running ? "CANCEL" : configured ? "LOG IN WITH SPOTIFY" : "SET UP SPOTIFY";
		boolean hover = inside(mouseX, mouseY, buttonX, buttonY, buttonWidth, 42);
		int buttonColor = running ? 0x24FFFFFF : hover ? 0xFF3BEA79 : SPOTIFY;
		Draw.roundedRect(g, buttonX, buttonY, buttonWidth, 42, 21, buttonColor);
		if (configured && !running) Draw.logo(g, buttonX + 18, buttonY + 12, 18, 18, PLAY_DARK);
		Draw.centered(g, client.font, buttonLabel, buttonX + buttonWidth / 2 + (configured && !running ? 8 : 0),
				buttonY + 17, running ? 0xCCFFFFFF : PLAY_DARK);
		addHit(buttonX, buttonY, buttonWidth, 42, () -> {
			if (running) {
				WavePlayerClient.PLAYER.cancelLogin();
			} else if (configured) {
				WavePlayerClient.PLAYER.connect(WavePlayerClient.CONFIG.clientId);
			} else {
				openSettings(false);
			}
		});

		int linkY = buttonY + 56;
		boolean linkHover = inside(mouseX, mouseY, buttonX, linkY, buttonWidth, 20);
		Draw.centered(g, client.font, configured ? "Change Client ID or use another account"
				: "How to create a Spotify app", buttonX + buttonWidth / 2, linkY, linkHover ? TEXT : FAINT);
		addHit(buttonX, linkY - 4, buttonWidth, 24, () -> openSettings(false));

		String note = WavePlayerClient.PLAYER.message();
		if (!note.isBlank()) {
			int color = WavePlayerClient.PLAYER.state() == PlayerService.State.ERROR ? 0xFFFF8A9A : 0x99FFFFFF;
			Draw.centered(g, client.font, Draw.fit(client.font, note, panelWidth - 60),
					buttonX + buttonWidth / 2, y + 226, color);
		} else if (running) {
			String dots = ".".repeat((int) ((Util.getMillis() / 420L) % 4));
			Draw.centered(g, client.font, "Waiting for your browser" + dots,
					buttonX + buttonWidth / 2, y + 226, SPOTIFY);
		} else {
			Draw.centered(g, client.font, "Your Client ID stays on this computer. No password is stored.",
					buttonX + buttonWidth / 2, y + 226, FAINT);
		}

		g.fill(x + 30, y + 252, x + panelWidth - 30, y + 253, 0x1FFFFFFF);
		Draw.centered(g, client.font, "Playback needs Spotify Premium and an open Spotify device.",
				x + panelWidth / 2, y + 266, MUTED);
		Draw.centered(g, client.font, "Not affiliated with Spotify.", x + panelWidth / 2, y + 282, FAINT);

		Draw.centered(g, client.font, "Esc to close", x + panelWidth / 2, y + panelHeight - 24, FAINT);
	}

	private void drawSidebar(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							 int sidebarWidth, int width, int height, int barHeight, int mouseX, int mouseY) {
		if (sidebarWidth < 100) {
			sidebarW = 0;
			drawCompactSidebar(g, client, sidebarWidth, height, barHeight, mouseX, mouseY);
			return;
		}
		int x = 6;
		int y = 6;
		int w = sidebarWidth - 2;
		int h = height - barHeight - 11;
		Draw.roundedGradient(g, x, y, w, h, 14, 0xF21A1A1F, 0xF20C0C0F);
		Draw.logo(g, x + 14, y + 14, 24, 24, SPOTIFY);
		Draw.scaledText(g, client.font, "Spotify", x + 47, y + 11, 1.32f, TEXT, false);
		Draw.text(g, client.font, "WAVE PLAYER", x + 48, y + 29, SPOTIFY);

		int navY = y + 50;
		navButton(g, client, "Home", 0, page == Page.HOME, false, x + 8, navY, w - 16,
				mouseX, mouseY, () -> goTo(Page.HOME));
		navButton(g, client, "Search", 3, page == Page.SEARCH, false, x + 8, navY + 30, w - 16,
				mouseX, mouseY, this::openSearch);
		navButton(g, client, "Your Tops", 4, page == Page.TOPS, false, x + 8, navY + 60, w - 16,
				mouseX, mouseY, () -> goTo(Page.TOPS));

		// Library panel: header, filter chips and a scrollable list, like Spotify's sidebar.
		int panelY = navY + 96;
		g.fill(x + 12, panelY - 6, x + w - 12, panelY - 5, 0x12FFFFFF);
		navButton(g, client, "Your Library", 1, page == Page.LIBRARY, false, x + 8, panelY, w - 16,
				mouseX, mouseY, () -> {
					goTo(Page.LIBRARY);
					WavePlayerClient.BROWSE.load(true);
				});

		String[] chips = {"Playlists", "Artists", "Albums"};
		int chipY = panelY + 34;
		int chipH = 18;
		int textWidth = 0;
		for (String chip : chips) textWidth += client.font.width(chip);
		int pad = Mth.clamp((w - 24 - textWidth - 8) / chips.length, 6, 14);
		int chipX = x + 12;
		for (int i = 0; i < chips.length; i++) {
			int chipW = client.font.width(chips[i]) + pad;
			boolean active = sidebarFilter == i;
			boolean hover = inside(mouseX, mouseY, chipX, chipY, chipW, chipH);
			Draw.roundedRect(g, chipX, chipY, chipW, chipH, 9, active ? 0xF2FFFFFF : hover ? 0x2AFFFFFF : 0x1AFFFFFF);
			Draw.text(g, client.font, chips[i], chipX + pad / 2, chipY + 5, active ? 0xFF111114 : 0xCCFFFFFF);
			int target = i;
			addHit(chipX, chipY, chipW, chipH, () -> {
				sidebarFilter = target;
				sidebarScroll = 0;
			});
			chipX += chipW + 4;
		}

		int footer = y + h - 10;
		int listTop = chipY + chipH + 8;
		int listBottom = footer - 64;
		sidebarX = x;
		sidebarW = w;
		sidebarListTop = listTop;
		sidebarListBottom = listBottom;
		List<LibraryItem> items = sidebarItems();
		int rowH = 32;
		sidebarMaxScroll = Math.max(0, items.size() * rowH - (listBottom - listTop));
		sidebarScroll = Mth.clamp(sidebarScroll, 0, sidebarMaxScroll);
		if (listBottom - listTop >= rowH) {
			g.enableScissor(x + 2, listTop, x + w - 2, listBottom);
			int first = Math.max(0, sidebarScroll / rowH);
			int last = Math.min(items.size() - 1, (sidebarScroll + listBottom - listTop) / rowH);
			for (int i = first; i <= last; i++) {
				LibraryItem item = items.get(i);
				int rowY = listTop + i * rowH - sidebarScroll;
				boolean visible = rowY >= listTop && rowY + rowH <= listBottom;
				boolean open = isOpen(item);
				boolean playingFrom = WavePlayerClient.PLAYER.isPlayingFrom(item);
				boolean hover = visible && inside(mouseX, mouseY, x + 8, rowY + 1, w - 16, rowH - 2);
				if (open || hover) {
					Draw.roundedRect(g, x + 8, rowY + 1, w - 16, rowH - 2, 6, open ? 0x1FFFFFFF : 0x14FFFFFF);
				}
				drawCover(g, item.artUrl(), 24, x + 12, rowY + 4, 4, Palette.FALLBACK,
						item.kind() == LibraryItem.Kind.LIKED);
				int textW = w - 56 - (playingFrom ? 16 : 0);
				Draw.text(g, client.font, Draw.fit(client.font, item.name(), textW), x + 42, rowY + 7,
						playingFrom ? SPOTIFY : open || hover ? TEXT : 0xD8FFFFFF);
				if (playingFrom) {
					// Spotify marks the context that is playing with a green speaker, whatever page is open.
					Draw.speaker(g, x + w - 30, rowY + 10, 11, SPOTIFY);
				}
				Draw.text(g, client.font, Draw.fit(client.font, sidebarSubtitle(item), textW), x + 42, rowY + 18,
						FAINT);
				if (visible) addHit(x + 8, rowY + 1, w - 16, rowH - 2, () -> openItem(item));
			}
			g.disableScissor();
			if (items.isEmpty()) {
				boolean busy = WavePlayerClient.BROWSE.loading();
				Draw.text(g, client.font, busy ? "Loading..." : "Nothing here yet.", x + 18, listTop + 6, FAINT);
			}
			if (sidebarMaxScroll > 0) {
				int trackH = listBottom - listTop;
				int thumb = Math.max(18, Math.round(trackH * (trackH / (float) (trackH + sidebarMaxScroll))));
				int thumbY = listTop + Math.round((trackH - thumb) * (sidebarScroll / (float) sidebarMaxScroll));
				Draw.roundedRect(g, x + w - 6, thumbY, 2, thumb, 1, 0x55FFFFFF);
			}
		}

		boolean settingsHover = inside(mouseX, mouseY, x + 8, footer - 26, w - 16, 26);
		if (settingsHover) Draw.roundedRect(g, x + 8, footer - 26, w - 16, 26, 7, 0x18FFFFFF);
		Draw.gear(g, x + 14, footer - 21, 15, settingsHover ? TEXT : MUTED);
		Draw.text(g, client.font, "Settings", x + 37, footer - 17, settingsHover ? TEXT : MUTED);
		addHit(x + 8, footer - 26, w - 16, 26, () -> openSettings(true));

		g.fill(x + 12, footer - 62, x + w - 12, footer - 61, 0x12FFFFFF);
		boolean deviceHover = inside(mouseX, mouseY, x + 8, footer - 58, w - 16, 28);
		if (deviceHover) Draw.roundedRect(g, x + 8, footer - 58, w - 16, 28, 7, 0x18FFFFFF);
		Draw.speaker(g, x + 14, footer - 52, 15, deviceHover ? TEXT : MUTED);
		String device = playback.deviceName();
		String shownDevice = Draw.fit(client.font, device == null || device.isBlank() ? "No device" : device,
				w - 64);
		Draw.text(g, client.font, "Listening on", x + 37, footer - 54, FAINT);
		Draw.text(g, client.font, shownDevice, x + 37, footer - 43, deviceHover ? TEXT : MUTED);
		addHit(x + 8, footer - 58, w - 16, 28, this::openDevices);
	}

	private List<LibraryItem> sidebarItems() {
		return switch (sidebarFilter) {
			case 1 -> WavePlayerClient.BROWSE.artists();
			case 2 -> WavePlayerClient.BROWSE.albums();
			default -> {
				sidebarScratch.clear();
				sidebarScratch.add(WavePlayerClient.BROWSE.likedItem());
				sidebarScratch.addAll(WavePlayerClient.BROWSE.playlists());
				yield sidebarScratch;
			}
		};
	}

	private static String sidebarSubtitle(LibraryItem item) {
		if (item.kind() == LibraryItem.Kind.ARTIST) return "Artist";
		if (item.kind() == LibraryItem.Kind.LIKED) return "Playlist";
		return item.subtitle() == null ? "" : item.subtitle();
	}

	/** Glyph + label for the 92x32 hero play pill, vertically centred on the pill. */
	private static void playPauseLabel(GuiGraphicsExtractor g, Minecraft client, int x, int y, boolean pause, int color) {
		int cy = y + 16;
		if (pause) Draw.pauseCentered(g, x + 22, cy, 14, color);
		else Draw.playCentered(g, x + 22, cy, 14, color);
		Draw.text(g, client.font, pause ? "Pause" : "Play", x + 37, cy - client.font.lineHeight / 2, color);
	}

	private boolean isOpen(LibraryItem item) {
		if (page == Page.ARTIST) {
			LibraryItem source = WavePlayerClient.BROWSE.artist().source();
			return source != null && item.kind() == LibraryItem.Kind.ARTIST && source.id().equals(item.id());
		}
		if (page == Page.COLLECTION) {
			LibraryItem source = WavePlayerClient.BROWSE.collection().source();
			return source != null && source.kind() == item.kind() && source.id().equals(item.id());
		}
		return false;
	}

	private void drawCompactSidebar(GuiGraphicsExtractor g, Minecraft client, int sidebarWidth,
								  int height, int barHeight, int mouseX, int mouseY) {
		int x = 6;
		int y = 6;
		int w = sidebarWidth - 2;
		int h = height - barHeight - 11;
		Draw.roundedGradient(g, x, y, w, h, 14, 0xF21A1A1F, 0xF20C0C0F);
		Draw.logo(g, x + 16, y + 14, 24, 24, SPOTIFY);

		int navY = y + 52;
		compactNav(g, 0, page == Page.HOME, x + 8, navY, w - 16, mouseX, mouseY, () -> goTo(Page.HOME));
		compactNav(g, 3, page == Page.SEARCH, x + 8, navY + 34, w - 16, mouseX, mouseY, this::openSearch);
		compactNav(g, 1, page == Page.LIBRARY, x + 8, navY + 68, w - 16, mouseX, mouseY, () -> {
			goTo(Page.LIBRARY);
			WavePlayerClient.BROWSE.load(true);
		});
		compactNav(g, 4, page == Page.TOPS, x + 8, navY + 102, w - 16, mouseX, mouseY, () -> goTo(Page.TOPS));

		if (h >= 260) {
			int deviceY = y + h - 70;
			boolean deviceHover = inside(mouseX, mouseY, x + 8, deviceY, w - 16, 28);
			if (deviceHover) Draw.roundedRect(g, x + 8, deviceY, w - 16, 28, 7, 0x18FFFFFF);
			Draw.speaker(g, x + (w - 15) / 2, deviceY + 7, 15, deviceHover ? TEXT : MUTED);
			addHit(x + 8, deviceY, w - 16, 28, this::openDevices);

			int settingsY = y + h - 36;
			boolean settingsHover = inside(mouseX, mouseY, x + 8, settingsY, w - 16, 26);
			if (settingsHover) Draw.roundedRect(g, x + 8, settingsY, w - 16, 26, 7, 0x18FFFFFF);
			Draw.gear(g, x + (w - 15) / 2, settingsY + 6, 15, settingsHover ? TEXT : MUTED);
			addHit(x + 8, settingsY, w - 16, 26, () -> openSettings(true));
		} else if (h >= 226) {
			int settingsY = y + h - 34;
			boolean settingsHover = inside(mouseX, mouseY, x + 8, settingsY, w - 16, 26);
			if (settingsHover) Draw.roundedRect(g, x + 8, settingsY, w - 16, 26, 7, 0x18FFFFFF);
			Draw.gear(g, x + (w - 15) / 2, settingsY + 6, 15, settingsHover ? TEXT : MUTED);
			addHit(x + 8, settingsY, w - 16, 26, () -> openSettings(true));
		}
	}

	private void compactNav(GuiGraphicsExtractor g, int icon, boolean active, int x, int y, int w,
						 int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, w, 30);
		if (active) Draw.roundedRect(g, x, y, w, 30, 8, 0x1FFFFFFF);
		else if (hover) Draw.roundedRect(g, x, y, w, 30, 8, 0x12FFFFFF);
		int color = active ? TEXT : hover ? 0xE0FFFFFF : MUTED;
		if (active) Draw.roundedRect(g, x, y + 9, 2, 12, 1, SPOTIFY);
		int iconX = x + (w - 13) / 2;
		int iconY = y + 8;
		switch (icon) {
			case 0 -> Draw.home(g, iconX, iconY, 13, color);
			case 1 -> Draw.library(g, iconX, iconY, 13, color);
			case 4 -> Draw.chart(g, iconX, iconY, 13, color);
			default -> Draw.search(g, iconX, iconY, 13, color);
		}
		addHit(x, y, w, 30, action);
	}

	private void navButton(GuiGraphicsExtractor g, Minecraft client, String label, int icon, boolean active,
						   boolean searched, int x, int y, int w, int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, w, 28);
		if (active) Draw.roundedRect(g, x, y, w, 28, 8, 0x1FFFFFFF);
		else if (hover) Draw.roundedRect(g, x, y, w, 28, 8, 0x12FFFFFF);
		int color = active ? TEXT : hover ? 0xE0FFFFFF : MUTED;
		if (active) Draw.roundedRect(g, x, y + 8, 2, 12, 1, SPOTIFY);
		switch (icon) {
			case 0 -> Draw.home(g, x + 12, y + 8, 13, color);
			case 1 -> Draw.library(g, x + 12, y + 8, 13, color);
			case 4 -> Draw.chart(g, x + 12, y + 8, 13, color);
			default -> Draw.search(g, x + 12, y + 8, 13, color);
		}
		Draw.text(g, client.font, label, x + 34, y + 10, color);
		addHit(x, y, w, 28, action);
	}

	private void drawMain(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						  Palette palette, int mouseX, int mouseY) {
		Draw.roundedGradient(g, mainX, mainY, mainW, mainH, 14, 0xF41B1B21, 0xF40D0D10);
		drawMainHeader(g, client, playback, mouseX, mouseY);
		contentX = mainX + 16;
		contentTop = mainY + 62;
		contentW = mainW - 32;
		contentBottom = mainY + mainH - 10;

		if (page == Page.COLLECTION && WavePlayerClient.BROWSE.collection().source() == null) {
			page = Page.LIBRARY;
		}
		if (page == Page.ARTIST && WavePlayerClient.BROWSE.artist().source() == null) {
			page = Page.LIBRARY;
		}
		g.enableScissor(mainX + 1, contentTop, mainX + mainW - 1, contentBottom);
		contentHits = true;
		if (page == Page.HOME) {
			drawHome(g, client, player, playback, palette, mouseX, mouseY);
		} else if (page == Page.LIBRARY) {
			drawLibrary(g, client, player, playback, palette, mouseX, mouseY);
		} else if (page == Page.ARTIST) {
			drawArtist(g, client, player, playback, palette, mouseX, mouseY);
		} else if (page == Page.SEARCH) {
			drawSearch(g, client, player, playback, mouseX, mouseY);
		} else if (page == Page.SETTINGS) {
			drawSettingsPage(g, client, player, playback, mouseX, mouseY);
		} else if (page == Page.QUEUE) {
			drawQueuePage(g, client, player, playback, mouseX, mouseY);
		} else if (page == Page.TOPS) {
			drawTopsPage(g, client, player, playback, mouseX, mouseY);
		} else {
			drawCollection(g, client, player, playback, palette, mouseX, mouseY);
		}
		contentHits = false;
		g.disableScissor();
		drawScrollbar(g);
	}

	private void drawMainHeader(GuiGraphicsExtractor g, Minecraft client, Playback playback, int mouseX, int mouseY) {
		int closeX = mainX + mainW - 24;
		int closeY = mainY + 27;
		int titleX = mainX + 20;
		if (!history.isEmpty() || page == Page.COLLECTION || page == Page.ARTIST) {
			int backX = mainX + 23;
			boolean backHover = inside(mouseX, mouseY, backX - 13, closeY - 13, 26, 26);
			Draw.circle(g, backX, closeY, 13, backHover ? 0x2EFFFFFF : 0x1AFFFFFF);
			Draw.back(g, backX - 5, closeY - 5, 10, TEXT);
			addHit(backX - 13, closeY - 13, 26, 26, this::goBack);
			titleX = mainX + 44;
		}

		boolean closeHover = inside(mouseX, mouseY, closeX - 12, closeY - 12, 24, 24);
		Draw.circle(g, closeX, closeY, 12, closeHover ? 0x2EFFFFFF : 0x12FFFFFF);
		Draw.close(g, closeX - 5, closeY - 5, 10, closeHover ? TEXT : MUTED);
		addHit(closeX - 12, closeY - 12, 24, 24, this::onClose);

		boolean searchPage = page == Page.SEARCH;
		boolean wideSearch = !searchPage && mainW > 520;
		int searchX = closeX - 34;
		int titleRight = mainX + mainW / 2;
		if (searchPage) {
			// no search button: the header itself becomes the search field
		} else if (wideSearch) {
			int pillWidth = Math.min(280, Math.max(150, mainW / 3));
			int pillX = mainX + (mainW - pillWidth) / 2;
			int pillY = closeY - 12;
			boolean pillHover = inside(mouseX, mouseY, pillX, pillY, pillWidth, 24);
			Draw.roundedRect(g, pillX, pillY, pillWidth, 24, 12, pillHover ? 0x33FFFFFF : 0x1FFFFFFF);
			Draw.search(g, pillX + 10, pillY + 6, 12, pillHover ? TEXT : MUTED);
			Draw.text(g, client.font, "Search", pillX + 30, pillY + 8, pillHover ? TEXT : MUTED);
			String hint = "Ctrl+F";
			Draw.text(g, client.font, hint, pillX + pillWidth - 12 - client.font.width(hint), pillY + 8, FAINT);
			addHit(pillX, pillY, pillWidth, 24, this::openSearch);
			titleRight = pillX - 12;
		} else {
			boolean searchHover = inside(mouseX, mouseY, searchX - 12, closeY - 12, 24, 24);
			Draw.circle(g, searchX, closeY, 12, searchHover ? 0x2EFFFFFF : 0x12FFFFFF);
			Draw.search(g, searchX - 5, closeY - 5, 10, searchHover ? TEXT : MUTED);
			addHit(searchX - 12, closeY - 12, 24, 24, this::openSearch);
		}

		int settingsX = (wideSearch || searchPage ? closeX : searchX) - 34;
		boolean settingsHover = inside(mouseX, mouseY, settingsX - 12, closeY - 12, 24, 24);
		Draw.circle(g, settingsX, closeY, 12, settingsHover ? 0x2EFFFFFF : 0x12FFFFFF);
		Draw.gear(g, settingsX - 5, closeY - 5, 10, settingsHover ? TEXT : MUTED);
		addHit(settingsX - 12, closeY - 12, 24, 24, () -> openSettings(true));

		if (searchPage) {
			drawSearchField(g, client, titleX, closeY - 13, settingsX - 20 - titleX, mouseX, mouseY);
		} else {
			if (!wideSearch) titleRight = settingsX - 20;
			String title = switch (page) {
				case HOME -> "Home";
				case LIBRARY -> "Your Library";
				case COLLECTION -> collectionTitle();
				case ARTIST -> WavePlayerClient.BROWSE.artist().name();
				case SEARCH -> "Search";
				case SETTINGS -> "Settings";
				case QUEUE -> "Queue";
				case TOPS -> "Your Tops";
			};
			float scale = 1.35f;
			int titleY = closeY - Math.round(client.font.lineHeight * scale / 2f) + 1;
			Draw.scaledText(g, client.font,
					Draw.fit(client.font, title, Math.max(40, (int) ((titleRight - titleX) / scale))), titleX,
					titleY, scale, TEXT, false);
		}

		if (!searchPage && mainW > 760) {
			String device = playback.deviceName();
			String shown = Draw.fit(client.font, device == null || device.isBlank() ? "No device" : device, 110);
			int deviceX = settingsX - 26 - client.font.width(shown);
			boolean deviceHover = inside(mouseX, mouseY, deviceX - 20, closeY - 12, client.font.width(shown) + 30, 24);
			Draw.speaker(g, deviceX - 17, closeY - 6, 12, deviceHover ? TEXT : MUTED);
			Draw.text(g, client.font, shown, deviceX, closeY - 4, deviceHover ? TEXT : MUTED);
			addHit(deviceX - 20, closeY - 12, client.font.width(shown) + 30, 24, this::openDevices);
		}

		g.fill(mainX + 12, mainY + 54, mainX + mainW - 12, mainY + 55, 0x12FFFFFF);
	}

	private void drawSearchField(GuiGraphicsExtractor g, Minecraft client, int x, int y, int w, int mouseX, int mouseY) {
		w = Math.max(100, w);
		int h = 26;
		boolean hover = inside(mouseX, mouseY, x, y, w, h);
		Draw.roundedRect(g, x, y, w, h, 13, searchFocused ? 0x30FFFFFF : hover ? 0x26FFFFFF : 0x1CFFFFFF);
		if (searchFocused) Draw.roundedOutline(g, x, y, w, h, 13, 0x70FFFFFF);
		Draw.search(g, x + 10, y + 7, 12, searchFocused ? TEXT : MUTED);
		boolean clearable = !query.isEmpty();
		int textW = w - 40 - (clearable ? 22 : 0);
		String shown = query.isEmpty() ? "What do you want to play?" : fitTail(client, query, textW);
		Draw.text(g, client.font, shown, x + 30, y + 9, query.isEmpty() ? FAINT : TEXT);
		if (searchFocused && Util.getMillis() % 1_000L < 520L) {
			int caretX = x + 30 + (query.isEmpty() ? 0 : client.font.width(shown)) + 1;
			g.fill(caretX, y + 7, caretX + 1, y + 19, SPOTIFY);
		}
		addHit(x, y, w, h, () -> searchFocused = true);
		if (clearable) {
			int cx = x + w - 15;
			int cy = y + h / 2;
			boolean clearHover = inside(mouseX, mouseY, cx - 9, cy - 9, 18, 18);
			if (clearHover) Draw.circle(g, cx, cy, 9, 0x26FFFFFF);
			Draw.close(g, cx - 4, cy - 4, 8, clearHover ? TEXT : MUTED);
			addHit(cx - 9, cy - 9, 18, 18, () -> {
				query = "";
				searchFocused = true;
				searchTypedAt = 0;
				submitSearch();
			});
		}
	}

	private static String fitTail(Minecraft client, String text, int width) {
		if (client.font.width(text) <= width) return text;
		String tail = text;
		while (tail.length() > 1 && client.font.width("..." + tail) > width) tail = tail.substring(1);
		return "..." + tail;
	}

	private String collectionTitle() {
		LibraryCollection collection = WavePlayerClient.BROWSE.collection();
		if (collection.source() == null) return "Collection";
		return collection.source().kind() == LibraryItem.Kind.LIKED ? "Liked Songs" : collection.name();
	}

	private void drawHome(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						  Palette palette, int mouseX, int mouseY) {
		int y = contentTop + 7 - scroll;
		String greeting = switch (LocalTime.now().getHour()) {
			case 5, 6, 7, 8, 9, 10, 11 -> "Good morning";
			case 12, 13, 14, 15, 16, 17 -> "Good afternoon";
			default -> "Good evening";
		};
		Draw.scaledText(g, client.font, greeting, contentX, y, 1.85f, TEXT, false);
		y += 38;

		if (!WavePlayerClient.BROWSE.message().isBlank()) {
			y = messageBanner(g, client, y, mouseX, mouseY);
		}
		if (WavePlayerClient.BROWSE.loading() && WavePlayerClient.BROWSE.playlists().isEmpty()
				&& WavePlayerClient.BROWSE.recent().isEmpty()) {
			loading(g, client, "Loading your library");
			maxScroll = 0;
			return;
		}

		List<LibraryItem> playlists = WavePlayerClient.BROWSE.playlists();
		int quickCount = 1 + Math.min(6, playlists.size());
		int gap = 8;
		int cardWidth = Math.min(300, (contentW - gap) / 2);
		for (int i = 0; i < quickCount; i++) {
			int column = i % 2;
			int row = i / 2;
			int cardX = contentX + column * (cardWidth + gap);
			int cardY = y + row * 60;
			if (cardY + 60 > contentTop && cardY < contentBottom) {
				LibraryItem item = i == 0 ? WavePlayerClient.BROWSE.likedItem() : playlists.get(i - 1);
				quickCard(g, client, item, cardX, cardY, cardWidth, mouseX, mouseY);
			}
		}
		y += ((quickCount + 1) / 2) * 60 + 16;

		if (!WavePlayerClient.BROWSE.recent().isEmpty()) {
			section(g, client, "Recently played", y);
			y += 28;
			int columns = Math.max(2, Math.min(6, Math.max(1, (contentW + 10) / 155)));
			int cardW = (contentW - 10 * (columns - 1)) / columns;
			int shown = Math.min(WavePlayerClient.BROWSE.recent().size(), columns * 2);
			for (int i = 0; i < shown; i++) {
				int column = i % columns;
				int row = i / columns;
				int cardX = contentX + column * (cardW + 10);
				int cardY = y + row * (cardW + 56);
				if (cardY + cardW + 56 > contentTop && cardY < contentBottom) {
					trackCard(g, client, player, WavePlayerClient.BROWSE.recent().get(i), cardX, cardY,
							cardW, mouseX, mouseY);
				}
			}
			y += ((shown + columns - 1) / columns) * (cardW + 56) + 10;
		}

		if (!WavePlayerClient.BROWSE.playlists().isEmpty()) {
			section(g, client, "Your playlists", y);
			y += 28;
			int columns = Math.max(2, Math.min(6, Math.max(1, (contentW + 10) / 155)));
			int cardW = (contentW - 10 * (columns - 1)) / columns;
			int shown = Math.min(WavePlayerClient.BROWSE.playlists().size(), columns * 2);
			for (int i = 0; i < shown; i++) {
				int column = i % columns;
				int row = i / columns;
				int cardX = contentX + column * (cardW + 10);
				int cardY = y + row * (cardW + 58);
				if (cardY + cardW + 58 > contentTop && cardY < contentBottom) {
					libraryCard(g, client, player, WavePlayerClient.BROWSE.playlists().get(i), cardX, cardY,
							cardW, mouseX, mouseY);
				}
			}
			y += ((shown + columns - 1) / columns) * (cardW + 58) + 10;
		}

		if (!WavePlayerClient.BROWSE.albums().isEmpty()) {
			section(g, client, "Saved albums", y);
			y += 28;
			int columns = Math.max(2, Math.min(6, Math.max(1, (contentW + 10) / 155)));
			int cardW = (contentW - 10 * (columns - 1)) / columns;
			int shown = Math.min(WavePlayerClient.BROWSE.albums().size(), columns * 2);
			for (int i = 0; i < shown; i++) {
				int column = i % columns;
				int row = i / columns;
				int cardX = contentX + column * (cardW + 10);
				int cardY = y + row * (cardW + 58);
				if (cardY + cardW + 58 > contentTop && cardY < contentBottom) {
					libraryCard(g, client, player, WavePlayerClient.BROWSE.albums().get(i), cardX, cardY,
							cardW, mouseX, mouseY);
				}
			}
			y += ((shown + columns - 1) / columns) * (cardW + 58) + 10;
		}

		List<LibraryItem> podcasts = new ArrayList<>();
		LibraryItem savedEpisodes = WavePlayerClient.BROWSE.episodesItem();
		if (savedEpisodes != null) podcasts.add(savedEpisodes);
		podcasts.addAll(WavePlayerClient.BROWSE.shows());
		if (!podcasts.isEmpty()) {
			section(g, client, "Your podcasts", y);
			y += 28;
			int columns = Math.max(2, Math.min(6, Math.max(1, (contentW + 10) / 155)));
			int cardW = (contentW - 10 * (columns - 1)) / columns;
			int shown = Math.min(podcasts.size(), columns * 2);
			for (int i = 0; i < shown; i++) {
				int column = i % columns;
				int row = i / columns;
				int cardX = contentX + column * (cardW + 10);
				int cardY = y + row * (cardW + 58);
				if (cardY + cardW + 58 > contentTop && cardY < contentBottom) {
					libraryCard(g, client, player, podcasts.get(i), cardX, cardY, cardW, mouseX, mouseY);
				}
			}
			y += ((shown + columns - 1) / columns) * (cardW + 58) + 10;
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private void drawLibrary(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							 Palette palette, int mouseX, int mouseY) {
		int y = contentTop + 6 - scroll;
		String[] labels = {"Playlists", "Albums", "Artists", "Podcasts", "Songs"};
		int pillGap = 6;
		int pillPadding = 18;
		int rows = 1;
		int layoutX = contentX + 8;
		for (String label : labels) {
			int pillWidth = client.font.width(label) + pillPadding;
			if (layoutX + pillWidth > contentX + contentW - 8 && layoutX > contentX + 8) {
				rows++;
				layoutX = contentX + 8;
			}
			layoutX += pillWidth + pillGap;
		}
		int barHeight = 8 + rows * 28 + (rows - 1) * 6 + 6;
		Draw.roundedRect(g, contentX, y, contentW, barHeight, 10, 0x0CFFFFFF);
		int pillX = contentX + 8;
		int pillY = y + 7;
		for (int i = 0; i < labels.length; i++) {
			int pillWidth = client.font.width(labels[i]) + pillPadding;
			if (pillX + pillWidth > contentX + contentW - 8 && pillX > contentX + 8) {
				pillX = contentX + 8;
				pillY += 34;
			}
			boolean active = filter == i;
			boolean hover = inside(mouseX, mouseY, pillX, pillY, pillWidth, 28);
			Draw.roundedRect(g, pillX, pillY, pillWidth, 28, 14,
					active ? 0xF2FFFFFF : hover ? 0x2AFFFFFF : 0x1AFFFFFF);
			Draw.text(g, client.font, labels[i], pillX + pillPadding / 2, pillY + 10,
					active ? 0xFF111114 : 0xCCFFFFFF);
			int target = i;
			addHit(pillX, pillY, pillWidth, 28, () -> {
				filter = target;
				scroll = 0;
			});
			pillX += pillWidth + pillGap;
		}
		y += barHeight + 8;

		if (!WavePlayerClient.BROWSE.message().isBlank()) {
			y = messageBanner(g, client, y, mouseX, mouseY);
		}
		if (WavePlayerClient.BROWSE.loading() && WavePlayerClient.BROWSE.playlists().isEmpty()
				&& WavePlayerClient.BROWSE.albums().isEmpty() && WavePlayerClient.BROWSE.artists().isEmpty()
				&& WavePlayerClient.BROWSE.liked().isEmpty() && !WavePlayerClient.BROWSE.hasPodcasts()) {
			loading(g, client, "Loading your library");
			maxScroll = 0;
			return;
		}

		if (filter == 0) {
			itemScratch.clear();
			itemScratch.add(WavePlayerClient.BROWSE.likedItem());
			itemScratch.addAll(WavePlayerClient.BROWSE.playlists());
			y = itemGrid(g, client, player, itemScratch, y, mouseX, mouseY);
		} else if (filter == 1) {
			y = itemGrid(g, client, player, WavePlayerClient.BROWSE.albums(), y, mouseX, mouseY);
		} else if (filter == 2) {
			y = itemGrid(g, client, player, WavePlayerClient.BROWSE.artists(), y, mouseX, mouseY);
		} else if (filter == 3) {
			itemScratch.clear();
			LibraryItem episodes = WavePlayerClient.BROWSE.episodesItem();
			if (episodes != null) itemScratch.add(episodes);
			itemScratch.addAll(WavePlayerClient.BROWSE.shows());
			y = itemGrid(g, client, player, itemScratch, y, mouseX, mouseY);
		} else {
			List<Track> tracks = WavePlayerClient.BROWSE.liked();
			if (tracks.isEmpty()) {
				Draw.centered(g, client.font, "Songs you like will appear here.",
						contentX + contentW / 2, y + 30, MUTED);
				y += 60;
			} else {
				int first = Math.max(0, (contentTop - y) / 44);
				int last = Math.min(tracks.size() - 1, (contentBottom - y) / 44 + 1);
				for (int i = first; i <= last; i++) {
					int rowY = y + i * 44;
					int index = i;
					trackRow(g, client, player, playback, tracks.get(i), i, contentX, rowY, contentW,
							rowVisible(rowY),
							() -> player.playLiked(uris(tracks), index), mouseX, mouseY);
				}
				y += tracks.size() * 44;
			}
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private void drawCollection(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
								Palette palette, int mouseX, int mouseY) {
		LibraryCollection collection = WavePlayerClient.BROWSE.collection();
		if (collection.source() == null) {
			Draw.centered(g, client.font, "Choose a playlist or album from your library.",
					contentX + contentW / 2, contentTop + 80, MUTED);
			maxScroll = 0;
			return;
		}

		boolean liked = collection.source().kind() == LibraryItem.Kind.LIKED;
		int artSize = Math.min(152, Math.max(86, contentW / 4));
		int artX = contentX + 8;
		int artY = contentTop + 10 - scroll;
		drawCover(g, collection.artUrl(), artSize, artX, artY, 10, palette, liked);

		int infoX = artX + artSize + 22;
		int infoW = Math.max(80, contentX + contentW - infoX - 8);
		Draw.text(g, client.font, liked ? "LIKED SONGS" : collection.source().kind().label(),
				infoX, artY + 4, 0xB8FFFFFF);
		float scale = 2.1f;
		String fittedName = Draw.fit(client.font, collection.name(), Math.max(30, (int) (infoW / scale)));
		Draw.scaledText(g, client.font, fittedName, infoX, artY + 20, scale, TEXT, false);
		int subtitleY = artY + 24 + Math.round(client.font.lineHeight * scale);
		int total = Math.max(WavePlayerClient.BROWSE.collectionTotal(), collection.tracks().size());
		String subtitle = liked ? String.format(java.util.Locale.ROOT, "%,d songs", total).replace(',', ' ')
				: collection.subtitle();
		Draw.text(g, client.font, Draw.fit(client.font, subtitle == null ? "" : subtitle, infoW),
				infoX, subtitleY, MUTED);

		int buttonY = artY + artSize + 10;
		boolean episodes = collection.source().kind() == LibraryItem.Kind.EPISODES;
		boolean canPlay = liked || episodes ? !collection.tracks().isEmpty() : collection.playableContext();
		boolean playHover = inside(mouseX, mouseY, artX, buttonY, 92, 32);
		boolean active = player.isPlayingFrom(collection.source());
		Draw.roundedRect(g, artX, buttonY, 92, 32, 16, canPlay ? (playHover ? 0xFF42EC85 : SPOTIFY) : 0x22FFFFFF);
		playPauseLabel(g, client, artX, buttonY, active && playback.playing(), canPlay ? PLAY_DARK : 0x66FFFFFF);
		if (canPlay) {
			addHit(artX, buttonY, 92, 32, active ? player::togglePlayPause : () -> playCollection(player, collection, 0));
		}

		int listY = buttonY + 46;
		if (WavePlayerClient.BROWSE.collectionLoading()) {
			Draw.text(g, client.font, "Loading tracks...", contentX + 8, listY + 8, MUTED);
			maxScroll = Math.max(0, listY + 40 + scroll - contentBottom);
			return;
		}
		String message = collection.message();
		if (message.isBlank()) message = WavePlayerClient.BROWSE.collectionMessage();
		int rowsY = listY;
		if (!message.isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, message, contentW - 20),
					contentX + 8, listY + 8, 0xCCFF9E9E);
			rowsY += 24;
		}
		List<Track> tracks = collection.tracks();
		if (tracks.isEmpty()) {
			if (message.isBlank()) {
				Draw.text(g, client.font, canPlay
						? "Spotify will start this collection on your active device."
						: "No playable tracks were returned for this collection.",
						contentX + 8, rowsY + 8, MUTED);
			}
			maxScroll = Math.max(0, rowsY + 40 + scroll - contentBottom);
			scroll = Mth.clamp(scroll, 0, maxScroll);
			return;
		}

		boolean uriContext = collection.source().kind() == LibraryItem.Kind.PLAYLIST
				|| collection.source().kind() == LibraryItem.Kind.ALBUM
				|| collection.source().kind() == LibraryItem.Kind.ARTIST;
		int first = Math.max(0, (contentTop - rowsY) / 44);
		int last = Math.min(tracks.size() - 1, (contentBottom - rowsY) / 44 + 1);
		for (int i = first; i <= last; i++) {
			int rowY = rowsY + i * 44;
			Track track = tracks.get(i);
			int index = i;
			Runnable play = liked ? () -> player.playLiked(uris(tracks), index)
					: uriContext ? () -> player.playContextAt(collection.uri(), track.uri())
					: () -> player.playUri(track.uri(), false);
			trackRow(g, client, player, playback, track, i, contentX, rowY, contentW,
					rowVisible(rowY), play, mouseX, mouseY);
		}
		int end = rowsY + tracks.size() * 44;
		if (WavePlayerClient.BROWSE.collectionHasMore()) {
			int moreWidth = 140;
			int moreX = contentX + (contentW - moreWidth) / 2;
			int moreY = end + 10;
			boolean moreHover = inside(mouseX, mouseY, moreX, moreY, moreWidth, 30);
			boolean busy = WavePlayerClient.BROWSE.collectionLoadingMore();
			Draw.roundedRect(g, moreX, moreY, moreWidth, 30, 15,
					busy ? 0x12FFFFFF : moreHover ? 0x38FFFFFF : 0x20FFFFFF);
			Draw.centered(g, client.font, busy ? "Loading..." : "Load more",
					moreX + moreWidth / 2, moreY + 11, busy ? MUTED : TEXT);
			if (!busy) addHit(moreX, moreY, moreWidth, 30, WavePlayerClient.BROWSE::loadMoreCollection);
			end = moreY + 36;
		}
		maxScroll = Math.max(0, end + scroll - contentBottom + 16);
		scroll = Mth.clamp(scroll, 0, maxScroll);
		// Infinite scroll: fetch the next page once the last rows come into view.
		if (WavePlayerClient.BROWSE.collectionHasMore() && !WavePlayerClient.BROWSE.collectionLoadingMore()
				&& WavePlayerClient.BROWSE.collectionMessage().isBlank()
				&& rowsY + tracks.size() * 44 < contentBottom + 44 * 8) {
			WavePlayerClient.BROWSE.loadMoreCollection();
		}
	}

	private void drawArtist(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							Palette palette, int mouseX, int mouseY) {
		ArtistPage artist = WavePlayerClient.BROWSE.artist();
		int artSize = Math.min(152, Math.max(86, contentW / 4));
		int artX = contentX + 8;
		int artY = contentTop + 10 - scroll;
		drawCover(g, artist.artUrl(), artSize, artX, artY, 10, palette, false);

		int infoX = artX + artSize + 22;
		int infoW = Math.max(80, contentX + contentW - infoX - 8);
		Draw.text(g, client.font, "ARTIST", infoX, artY + 4, 0xB8FFFFFF);
		float scale = 2.1f;
		String fittedName = Draw.fit(client.font, artist.name(), Math.max(30, (int) (infoW / scale)));
		Draw.scaledText(g, client.font, fittedName, infoX, artY + 20, scale, TEXT, false);
		int subtitleY = artY + 24 + Math.round(client.font.lineHeight * scale);
		int releases = artist.albums().size() + artist.singles().size() + artist.compilations().size();
		String subtitle = artist.genres().isBlank() ? "" : artist.genres();
		if (releases > 0) subtitle += (subtitle.isBlank() ? "" : "  ·  ") + releases + (releases == 1 ? " release" : " releases");
		Draw.text(g, client.font, Draw.fit(client.font, subtitle, infoW), infoX, subtitleY, MUTED);

		int buttonY = artY + artSize + 10;
		boolean playHover = inside(mouseX, mouseY, artX, buttonY, 92, 32);
		boolean active = player.isPlayingFrom(artist.source());
		Draw.roundedRect(g, artX, buttonY, 92, 32, 16, playHover ? 0xFF42EC85 : SPOTIFY);
		playPauseLabel(g, client, artX, buttonY, active && playback.playing(), PLAY_DARK);
		// The artist context plays the artist's popular tracks (top-tracks endpoint is unavailable).
		addHit(artX, buttonY, 92, 32, active ? player::togglePlayPause : () -> player.playUri(artist.uri(), true));

		if (artist.followKnown()) {
			String label = artist.following() ? "Following" : "Follow";
			int followW = client.font.width(label) + 28;
			int followX = artX + 102;
			boolean busy = WavePlayerClient.BROWSE.followBusy();
			boolean followHover = !busy && inside(mouseX, mouseY, followX, buttonY, followW, 32);
			Draw.roundedRect(g, followX, buttonY, followW, 32, 16, followHover ? 0x80FFFFFF : 0x4DFFFFFF);
			Draw.roundedRect(g, followX + 1, buttonY + 1, followW - 2, 30, 15, followHover ? 0xFF26262D : 0xFF18181D);
			Draw.centered(g, client.font, label, followX + followW / 2, buttonY + 12, artist.following() ? SPOTIFY : TEXT);
			if (!busy) addHit(followX, buttonY, followW, 32, WavePlayerClient.BROWSE::toggleFollow);
		}

		int y = buttonY + 48;
		if (!artist.message().isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, artist.message(), contentW - 20),
					contentX + 8, y, 0xCCFF9E9E);
			y += 22;
		}
		if (WavePlayerClient.BROWSE.artistLoading()) {
			Draw.text(g, client.font, "Loading discography...", contentX + 8, y + 4, MUTED);
			y += 30;
		} else if (!artist.hasReleases() && artist.popular().isEmpty() && artist.message().isBlank()) {
			Draw.text(g, client.font, "Press Play to hear this artist's popular tracks.", contentX + 8, y + 4, MUTED);
			y += 30;
		} else {
			List<Track> popular = artist.popular();
			if (!popular.isEmpty()) {
				section(g, client, "Popular", y);
				y += 26;
				for (int i = 0; i < popular.size(); i++) {
					int rowY = y + i * 44;
					int index = i;
					trackRow(g, client, player, playback, popular.get(i), i, contentX, rowY, contentW,
							rowVisible(rowY),
							() -> player.playUris(uris(popular), index), mouseX, mouseY);
				}
				y += popular.size() * 44 + 18;
			}
			y = artistSection(g, client, player, "Albums", artist.albums(), y, mouseX, mouseY);
			y = artistSection(g, client, player, "Singles and EPs", artist.singles(), y, mouseX, mouseY);
			y = artistSection(g, client, player, "Compilations", artist.compilations(), y, mouseX, mouseY);
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private void drawSearch(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							int mouseX, int mouseY) {
		int y = contentTop + 8 - scroll;
		SearchResults results = player.searchResults();
		if (player.searchLoading()) {
			loading(g, client, "Searching");
			maxScroll = 0;
			return;
		}
		if (!player.searchMessage().isBlank()) {
			Draw.centered(g, client.font, Draw.fit(client.font, player.searchMessage(), contentW - 20),
					contentX + contentW / 2, contentTop + 70, MUTED);
			maxScroll = 0;
			return;
		}
		if (results.isEmpty()) {
			Draw.scaledCenteredText(g, client.font, "Search Spotify", contentX + contentW / 2, contentTop + 56, 1.4f,
					TEXT, false);
			Draw.centered(g, client.font, "Songs, artists, albums, playlists and podcasts.",
					contentX + contentW / 2, contentTop + 80, MUTED);
			Draw.centered(g, client.font, "Type to search  ·  Esc to go back", contentX + contentW / 2,
					contentTop + 96, FAINT);
			maxScroll = 0;
			return;
		}

		List<Track> songs = results.tracks();
		SearchItem top = topResult(results);
		boolean wide = contentW >= 520;
		int topW = wide ? Math.min(380, (contentW - 18) * 2 / 5) : contentW;
		int blockH = 4 * 44;
		sectionAt(g, client, "Top result", contentX, topW, y);
		if (wide && !songs.isEmpty()) sectionAt(g, client, "Songs", contentX + topW + 18, contentW - topW - 18, y);
		y += 26;
		if (top != null) topResultCard(g, client, player, top, contentX, y, topW, blockH, mouseX, mouseY);
		int songsX = wide ? contentX + topW + 18 : contentX;
		int songsW = wide ? contentW - topW - 18 : contentW;
		int songsY = wide ? y : y + blockH + 16;
		if (!wide && !songs.isEmpty()) {
			sectionAt(g, client, "Songs", contentX, contentW, songsY);
			songsY += 26;
		}
		int shownSongs = Math.min(4, songs.size());
		for (int i = 0; i < shownSongs; i++) {
			int rowY = songsY + i * 44;
			Track track = songs.get(i);
			trackRow(g, client, player, playback, track, i, songsX, rowY, songsW,
					rowVisible(rowY), () -> player.playUri(track.uri(), false),
					mouseX, mouseY);
		}
		y = Math.max(y + blockH, songsY + shownSongs * 44) + 18;

		y = searchGrid(g, client, player, "Artists", results.of(SearchItem.Kind.ARTIST), y, mouseX, mouseY);
		y = searchGrid(g, client, player, "Albums", results.of(SearchItem.Kind.ALBUM), y, mouseX, mouseY);
		y = searchGrid(g, client, player, "Playlists", results.of(SearchItem.Kind.PLAYLIST), y, mouseX, mouseY);
		y = searchGrid(g, client, player, "Podcasts", results.of(SearchItem.Kind.SHOW), y, mouseX, mouseY);

		List<SearchItem> episodes = results.of(SearchItem.Kind.EPISODE);
		if (!episodes.isEmpty()) {
			section(g, client, "Episodes", y);
			y += 26;
			for (int i = 0; i < episodes.size(); i++) {
				SearchItem item = episodes.get(i);
				int rowY = y + i * 44;
				Track episode = new Track("", item.uri(), item.title(), item.subtitle(), "", item.artUrl(),
						item.durationMs(), true, item.explicit());
				trackRow(g, client, player, playback, episode, i, contentX, rowY, contentW,
						rowVisible(rowY), () -> player.playUri(item.uri(), false),
						mouseX, mouseY);
			}
			y += episodes.size() * 44 + 18;
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private SearchItem topResult(SearchResults results) {
		String q = results.query().toLowerCase(Locale.ROOT).trim();
		List<SearchItem> artists = results.of(SearchItem.Kind.ARTIST);
		for (SearchItem artist : artists) {
			if (artist.title().toLowerCase(Locale.ROOT).equals(q)) return artist;
		}
		for (SearchItem item : results.items()) {
			if (item.title().toLowerCase(Locale.ROOT).equals(q)) return item;
		}
		if (!artists.isEmpty() && artists.get(0).title().toLowerCase(Locale.ROOT).contains(q)) return artists.get(0);
		return results.items().isEmpty() ? null : results.items().get(0);
	}

	private void topResultCard(GuiGraphicsExtractor g, Minecraft client, PlayerService player, SearchItem item,
							   int x, int y, int w, int h, int mouseX, int mouseY) {
		boolean visible = y >= contentTop && y + h <= contentBottom;
		boolean hover = visible && inside(mouseX, mouseY, x, y, w, h);
		Draw.roundedRect(g, x, y, w, h, 10, hover ? 0x26FFFFFF : 0x16FFFFFF);
		int artSize = Math.min(92, h - 76);
		drawCover(g, item.artUrl(), artSize, x + 16, y + 16, 8, Palette.FALLBACK, false);
		float scale = 1.8f;
		int titleY = y + 16 + artSize + 12;
		String title = Draw.fit(client.font, item.title(), (int) ((w - 32) / scale));
		Draw.scaledText(g, client.font, title, x + 16, titleY, scale, TEXT, false);
		int labelY = titleY + Math.round(client.font.lineHeight * scale) + 6;
		String kind = switch (item.kind()) {
			case TRACK -> "Song";
			case EPISODE -> "Episode";
			case ALBUM -> "Album";
			case ARTIST -> "Artist";
			case PLAYLIST -> "Playlist";
			case SHOW -> "Podcast";
		};
		String detail = item.kind() == SearchItem.Kind.ARTIST ? "" : item.subtitle();
		int pillW = client.font.width(kind) + 12;
		Draw.roundedRect(g, x + 16, labelY - 3, pillW, 14, 7, 0x40000000);
		Draw.text(g, client.font, kind, x + 22, labelY, TEXT);
		if (detail != null && !detail.isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, detail, w - pillW - 90), x + 24 + pillW, labelY, MUTED);
		}
		if (!visible) return;
		Runnable open = item.kind() == SearchItem.Kind.TRACK || item.kind() == SearchItem.Kind.EPISODE
				? () -> player.playUri(item.uri(), false)
				: () -> openItem(toLibraryItem(item));
		addHit(x, y, w, h, open);
		if (hover) {
			int cx = x + w - 34;
			int cy = y + h - 34;
			boolean playHover = inside(mouseX, mouseY, cx - 20, cy - 20, 40, 40);
			Draw.circle(g, cx, cy, 21, 0xE6000000);
			Draw.circle(g, cx, cy, 19, playHover ? 0xFF42EC85 : SPOTIFY);
			Draw.playCentered(g, cx, cy, 16, PLAY_DARK);
			addHit(cx - 20, cy - 20, 40, 40, () -> player.playUri(item.uri(), item.context()));
		}
	}

	private int searchGrid(GuiGraphicsExtractor g, Minecraft client, PlayerService player, String title,
						   List<SearchItem> found, int y, int mouseX, int mouseY) {
		if (found.isEmpty()) return y;
		List<LibraryItem> items = new ArrayList<>();
		int limit = gridColumns() * 2;
		for (SearchItem item : found) {
			if (items.size() >= limit) break;
			LibraryItem converted = toLibraryItem(item);
			if (converted != null) items.add(converted);
		}
		return artistSection(g, client, player, title, items, y, mouseX, mouseY);
	}

	private static LibraryItem toLibraryItem(SearchItem item) {
		String uri = item.uri() == null ? "" : item.uri();
		String id = uri.substring(uri.lastIndexOf(':') + 1);
		if (id.isBlank()) return null;
		LibraryItem.Kind kind = switch (item.kind()) {
			case ARTIST -> LibraryItem.Kind.ARTIST;
			case ALBUM -> LibraryItem.Kind.ALBUM;
			case PLAYLIST -> LibraryItem.Kind.PLAYLIST;
			case SHOW -> LibraryItem.Kind.SHOW;
			default -> null;
		};
		if (kind == null) return null;
		return new LibraryItem(kind, id, uri, item.title(), item.subtitle(), item.artUrl());
	}

	private int gridColumns() {
		return Math.max(2, Math.min(7, (contentW + 10) / 140));
	}

	private void sectionAt(GuiGraphicsExtractor g, Minecraft client, String title, int x, int width, int y) {
		Draw.scaledText(g, client.font, title, x, y + 2, 1.2f, TEXT, false);
		int lineX = x + Math.round(client.font.width(title) * 1.2f) + 12;
		if (lineX < x + width) g.fill(lineX, y + 10, x + width, y + 11, 0x12FFFFFF);
	}

	private int artistSection(GuiGraphicsExtractor g, Minecraft client, PlayerService player, String title,
							  List<LibraryItem> items, int y, int mouseX, int mouseY) {
		if (items.isEmpty()) return y;
		section(g, client, title, y);
		return itemGrid(g, client, player, items, y + 26, mouseX, mouseY) + 18;
	}

	private int itemGrid(GuiGraphicsExtractor g, Minecraft client, PlayerService player, List<LibraryItem> items,
						 int startY, int mouseX, int mouseY) {
		if (items.isEmpty()) {
			Draw.centered(g, client.font, "Nothing here yet.", contentX + contentW / 2, startY + 28, MUTED);
			return startY + 60;
		}
		int gap = 10;
		int columns = gridColumns();
		int cardW = (contentW - gap * (columns - 1)) / columns;
		int cardH = cardW + 48;
		int rows = (items.size() + columns - 1) / columns;
		int firstRow = Math.max(0, (contentTop - startY) / (cardH + 12));
		int lastRow = Math.min(rows - 1, (contentBottom - startY) / (cardH + 12) + 1);
		for (int row = firstRow; row <= lastRow; row++) {
			int y = startY + row * (cardH + 12);
			for (int column = 0; column < columns; column++) {
				int index = row * columns + column;
				if (index >= items.size()) break;
				int x = contentX + column * (cardW + gap);
				libraryCard(g, client, player, items.get(index), x, y, cardW, mouseX, mouseY);
			}
		}
		return startY + rows * (cardH + 12) - 4;
	}

	private void quickCard(GuiGraphicsExtractor g, Minecraft client, LibraryItem item, int x, int y, int width,
						   int mouseX, int mouseY) {
		boolean hover = inside(mouseX, mouseY, x, y, width, 54);
		Draw.roundedRect(g, x, y, width, 54, 8, hover ? 0x38FFFFFF : 0x25FFFFFF);
		boolean liked = item.kind() == LibraryItem.Kind.LIKED;
		drawCover(g, item.artUrl(), 54, x, y, 8, Palette.FALLBACK, liked);
		String title = Draw.fit(client.font, item.name(), width - 110);
		Draw.text(g, client.font, title, x + 64, y + 20, TEXT);
		if (hover) {
			int cx = x + width - 28;
			int cy = y + 27;
			Draw.circle(g, cx, cy, 18, 0xE6000000);
			Draw.circle(g, cx, cy, 16, SPOTIFY);
			Draw.playCentered(g, cx, cy, 13, PLAY_DARK);
			addHit(cx - 18, cy - 18, 36, 36, () -> playLibraryItem(WavePlayerClient.PLAYER, item));
		}
		addHit(x, y, width, 54, () -> openItem(item));
	}

	private void libraryCard(GuiGraphicsExtractor g, Minecraft client, PlayerService player, LibraryItem item,
							 int x, int y, int width, int mouseX, int mouseY) {
		int height = width + 48;
		boolean hover = inside(mouseX, mouseY, x, y, width, height);
		if (hover) Draw.roundedRect(g, x - 6, y - 6, width + 12, height + 10, 10, 0x16FFFFFF);
		boolean liked = item.kind() == LibraryItem.Kind.LIKED;
		drawCover(g, item.artUrl(), width, x, y, 8, Palette.FALLBACK, liked);
		String title = Draw.fit(client.font, item.name(), width - 4);
		Draw.text(g, client.font, title, x + 2, y + width + 9, TEXT);
		String subtitle = item.kind() == LibraryItem.Kind.ARTIST
				&& (item.subtitle() == null || !item.subtitle().startsWith("#")) ? "Artist" : item.subtitle();
		String shown = Draw.fit(client.font, subtitle == null ? "" : subtitle, width - 4);
		Draw.text(g, client.font, shown, x + 2, y + width + 23, MUTED);
		if (hover) {
			int cx = x + width - 24;
			int cy = y + width - 24;
			Draw.circle(g, cx, cy, 17, 0xE6000000);
			Draw.circle(g, cx, cy, 15, SPOTIFY);
			Draw.playCentered(g, cx, cy, 13, PLAY_DARK);
			addHit(cx - 17, cy - 17, 34, 34, () -> playLibraryItem(player, item));
		}
		addHit(x, y, width, height, () -> openItem(item));
	}

	private void trackCard(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Track track, int x, int y,
						   int width, int mouseX, int mouseY) {
		boolean hover = inside(mouseX, mouseY, x, y, width, width + 46);
		if (hover) Draw.roundedRect(g, x - 6, y - 6, width + 12, width + 56, 10, 0x16FFFFFF);
		drawCover(g, track.artUrl(), width, x, y, 8, Palette.FALLBACK, false);
		Draw.text(g, client.font, Draw.fit(client.font, track.name(), width - 4), x + 2, y + width + 8, TEXT);
		Draw.text(g, client.font, Draw.fit(client.font, track.shortArtists(), width - 4),
				x + 2, y + width + 22, MUTED);
		if (hover) {
			int cx = x + width - 24;
			int cy = y + width - 24;
			Draw.circle(g, cx, cy, 17, 0xE6000000);
			Draw.circle(g, cx, cy, 15, SPOTIFY);
			Draw.playCentered(g, cx, cy, 13, PLAY_DARK);
		}
		addHit(x, y, width, width + 46, () -> player.playUri(track.uri(), false));
	}

	private void trackRow(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						  Track track, int index, int x, int y, int width, boolean fullyVisible, Runnable play,
						  int mouseX, int mouseY) {
		boolean hover = fullyVisible && mouseY >= contentTop && mouseY < contentBottom
				&& inside(mouseX, mouseY, x, y, width, 44);
		if (hover) Draw.roundedRect(g, x, y, width, 44, 7, 0x16FFFFFF);
		boolean current = playback.hasTrack() && playback.track().uri().equals(track.uri());
		String number = String.valueOf(index + 1);
		if (hover) Draw.play(g, x + 12, y + 16, 11, TEXT);
		else Draw.text(g, client.font, number, x + 18 - client.font.width(number) / 2, y + 18, current ? SPOTIFY : FAINT);
		drawCover(g, track.artUrl(), 32, x + 30, y + 6, 5, Palette.FALLBACK, false);

		String duration = Draw.time(track.durationMs());
		int durationWidth = client.font.width(duration);
		int right = x + width - 10;
		int queueX = right - 16;
		int dotsX = queueX - 16;
		int durationX = dotsX - 16 - durationWidth;
		boolean showAlbum = width > 620 && track.album() != null && !track.album().isBlank();
		int albumX = x + Math.round(width * 0.64f);
		int textRight = showAlbum ? albumX - 10 : durationX - 8;
		int titleWidth = Math.max(40, textRight - (x + 72));
		String artists = track.shortArtists();
		boolean hasArtist = artists != null && !artists.isBlank();
		String title = Draw.fit(client.font, track.name(), titleWidth);
		Draw.text(g, client.font, title, x + 72, hasArtist ? y + 9 : y + 18, current ? SPOTIFY : TEXT);
		if (track.explicit()) {
			int badgeX = x + 72 + client.font.width(title) + 5;
			if (badgeX + 9 < textRight) {
				Draw.roundedRect(g, badgeX, y + 8, 9, 9, 2, 0x40FFFFFF);
				Draw.text(g, client.font, "E", badgeX + 2, y + 9, 0xDD111114);
			}
		}
		if (hasArtist) Draw.text(g, client.font, Draw.fit(client.font, artists, titleWidth), x + 72, y + 23, MUTED);
		if (showAlbum) {
			Draw.text(g, client.font, Draw.fit(client.font, track.album(), durationX - albumX - 12),
					albumX, y + 18, MUTED);
		}
		Draw.text(g, client.font, duration, durationX, y + 18, MUTED);
		boolean queueHover = hover && inside(mouseX, mouseY, queueX - 8, y + 10, 26, 26);
		if (queueHover) Draw.circle(g, queueX + 6, y + 22, 11, 0x20FFFFFF);
		Draw.queue(g, queueX, y + 16, 12, queueHover ? TEXT : hover ? MUTED : FAINT);
		boolean dotsHover = hover && inside(mouseX, mouseY, dotsX - 11, y + 11, 22, 22);
		if (dotsHover) Draw.circle(g, dotsX, y + 22, 11, 0x20FFFFFF);
		if (hover) Draw.dots(g, dotsX, y + 22, dotsHover ? TEXT : MUTED);
		if (fullyVisible) {
			addHit(x, y, width, 44, play);
			addContextHit(x, y, width, 44, track);
			if (hover) addHit(dotsX - 11, y + 11, 22, 22, () -> openMenu(track, dotsX - 180, y + 34));
			addHit(queueX - 8, y + 10, 26, 26, () -> {
				player.addToQueue(track.uri());
				WaveHud.notify("Added to queue");
			});
		}
	}

	private void drawPlayerBar(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							   ArtCache.Art art, Palette palette, int width, int height, int barHeight,
							   int mouseX, int mouseY) {
		int x = 6;
		int y = height - barHeight + 3;
		int w = width - 12;
		int h = barHeight - 9;
		Draw.roundedGradient(g, x, y, w, h, 13, 0xF216161A, 0xF20A0A0D);
		Draw.roundedOutline(g, x, y, w, h, 13, 0x12FFFFFF);

		if (width < 430) {
			drawCompactPlayerBar(g, client, player, playback, palette, x, y, w, h, mouseX, mouseY);
			return;
		}

		int artSize = Math.min(48, h - 14);
		int artX = x + 11;
		int artY = y + (h - artSize) / 2;
		Track track = playback.track();
		if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY);
		else Draw.artPlaceholder(g, artX, artY, artSize, 7, palette);
		if (playback.hasTrack() && inside(mouseX, mouseY, artX, artY, artSize, artSize)) {
			// Like Spotify: hovering the cover offers to expand into the big now-playing view.
			Draw.roundedRect(g, artX, artY, artSize, artSize, 6, 0x99000000);
			Draw.circle(g, artX + artSize / 2, artY + artSize / 2, 11, 0xE6FFFFFF);
			Draw.chevron(g, artX + artSize / 2 - 6, artY + artSize / 2 - 6, 12, PLAY_DARK, false);
		}

		int leftWidth = Math.min(270, Math.max(150, width / 3));
		int textX = artX + artSize + 11;
		int titleWidth = Math.max(50, leftWidth - artSize - 58);
		String title = Draw.fit(client.font, track.name(), titleWidth);
		String artistText = Draw.fit(client.font, track.shortArtists(), titleWidth);
		Draw.text(g, client.font, title, textX, y + h / 2 - 11, playback.hasTrack() ? TEXT : MUTED);
		addHit(artX, y + 4, leftWidth, h - 8, this::openNowPlaying);
		LibraryItem artistItem = playback.hasTrack() ? track.artistItem() : null;
		int artistW = client.font.width(artistText);
		boolean artistHover = artistItem != null && inside(mouseX, mouseY, textX - 2, y + h / 2 + 1, artistW + 4, 12);
		Draw.text(g, client.font, artistText, textX, y + h / 2 + 3, artistHover ? TEXT : MUTED);
		if (artistHover) g.fill(textX, y + h / 2 + 12, textX + artistW, y + h / 2 + 13, 0xAAFFFFFF);
		if (artistItem != null) addHit(textX - 2, y + h / 2 + 1, artistW + 4, 12, () -> openArtist(artistItem));

		if (width > 650) {
			int textEnd = textX + Math.max(client.font.width(title), artistW);
			int heartX = Math.min(x + leftWidth - 14, textEnd + 18);
			int heartY = y + h / 2;
			boolean heartHover = inside(mouseX, mouseY, heartX - 12, heartY - 12, 24, 24);
			if (heartHover) Draw.circle(g, heartX, heartY, 12, 0x20FFFFFF);
			Draw.heart(g, heartX - 6, heartY - 6, 12, playback.saved() ? SPOTIFY : MUTED);
			addHit(heartX - 12, heartY - 12, 24, 24, player::toggleLike);
		}

		int center = x + w / 2;
		int controlY = y + 19;
		int offset = width < 760 ? 42 : 50;
		int outer = width < 760 ? 72 : 86;
		boolean shuffleHover = inside(mouseX, mouseY, center - outer - 10, controlY - 10, 20, 20);
		boolean prevHover = inside(mouseX, mouseY, center - offset - 12, controlY - 12, 24, 24);
		boolean nextHover = inside(mouseX, mouseY, center + offset - 12, controlY - 12, 24, 24);
		boolean repeatHover = inside(mouseX, mouseY, center + outer - 10, controlY - 10, 20, 20);
		if (shuffleHover) Draw.circle(g, center - outer, controlY, 11, 0x18FFFFFF);
		if (prevHover) Draw.circle(g, center - offset, controlY, 12, 0x18FFFFFF);
		if (nextHover) Draw.circle(g, center + offset, controlY, 12, 0x18FFFFFF);
		if (repeatHover) Draw.circle(g, center + outer, controlY, 11, 0x18FFFFFF);
		Draw.shuffle(g, center - outer - 7, controlY - 7, 14, playback.shuffle() ? SPOTIFY : MUTED);
		Draw.previous(g, center - offset - 7, controlY - 7, 14, TEXT);
		boolean playHover = inside(mouseX, mouseY, center - 17, controlY - 17, 34, 34);
		Draw.circle(g, center, controlY, 17, playHover ? 0xFFFFFFFF : 0xF2FFFFFF);
		if (playback.playing()) Draw.pauseCentered(g, center, controlY, 13, PLAY_DARK);
		else Draw.playCentered(g, center, controlY, 13, PLAY_DARK);
		Draw.next(g, center + offset - 7, controlY - 7, 14, TEXT);
		Draw.repeat(g, center + outer - 7, controlY - 7, 14,
				playback.repeat() != Playback.RepeatMode.OFF ? SPOTIFY : MUTED);
		if (playback.repeat() == Playback.RepeatMode.TRACK) {
			Draw.repeatOneBadge(g, client.font, center + outer - 7, controlY - 7, 14, SPOTIFY, 0xFF0B0B0E);
		}
		// Spotify marks an active shuffle / repeat with a small dot under the icon.
		if (playback.shuffle()) Draw.circle(g, center - outer, controlY + 11, 2, SPOTIFY);
		if (playback.repeat() != Playback.RepeatMode.OFF) Draw.circle(g, center + outer, controlY + 11, 2, SPOTIFY);
		addHit(center - outer - 10, controlY - 10, 20, 20, player::toggleShuffle);
		addHit(center - offset - 12, controlY - 12, 24, 24, player::previous);
		addHit(center - 17, controlY - 17, 34, 34, player::togglePlayPause);
		addHit(center + offset - 12, controlY - 12, 24, 24, player::next);
		addHit(center + outer - 10, controlY - 10, 20, 20, player::cycleRepeat);

		int progressWidth = Mth.clamp(width / 3, 130, 250);
		int progressX = center - progressWidth / 2;
		int progressY = y + h - 18;
		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		Draw.progressBar(g, progressX, progressY, progressWidth, 4, progress, 0x33FFFFFF,
				playback.hasTrack() ? 0xE6FFFFFF : 0x33FFFFFF);
		String elapsed = Draw.time(playback.progressNow());
		String duration = Draw.time(track.durationMs());
		Draw.text(g, client.font, elapsed, progressX - client.font.width(elapsed) - 8, progressY - 2, FAINT);
		Draw.text(g, client.font, duration, progressX + progressWidth + 8, progressY - 2, FAINT);
		addHit(progressX - 5, progressY - 6, progressWidth + 10, 16, () -> {
			if (!playback.hasTrack()) return;
			long target = Math.round(Mth.clamp((mouseX - progressX) / (double) progressWidth, 0, 1)
					* track.durationMs());
			player.seekBy(target - playback.progressNow());
		});

		int right = x + w - 14;
		int volumeWidth = Mth.clamp(width / 12, 48, 88);
		volumeX1 = right - volumeWidth;
		volumeX2 = right;
		volumeY1 = y + h / 2 - 2;
		volumeY2 = y + h / 2 + 2;
		boolean volumeHover = inside(mouseX, mouseY, volumeX1 - 5, volumeY1 - 7, volumeWidth + 10, 18);
		Draw.progressBar(g, volumeX1, volumeY1, volumeWidth, 4, playback.volume() / 100f, 0x33FFFFFF,
				volumeHover ? 0xFFFFFFFF : 0xB8FFFFFF);
		Draw.speaker(g, volumeX1 - 21, y + h / 2 - 7, 14, volumeHover ? TEXT : MUTED);
		addHit(volumeX1 - 6, volumeY1 - 8, volumeWidth + 12, 20, () -> {
			draggingVolume = true;
			dragVolume = volumeFrom(mouseX);
			player.setVolume(dragVolume);
		});

		int queueX = volumeX1 - 42;
		boolean queueHover = inside(mouseX, mouseY, queueX - 10, y + h / 2 - 10, 20, 20);
		if (queueHover) Draw.circle(g, queueX, y + h / 2, 10, 0x18FFFFFF);
		Draw.queue(g, queueX - 7, y + h / 2 - 7, 14, queueHover ? TEXT : page == Page.QUEUE ? SPOTIFY : MUTED);
		addHit(queueX - 10, y + h / 2 - 10, 20, 20, this::openQueue);

		// Big now-playing view (cover, synced lyrics, up next): the full-screen player from before.
		if (width >= 560) {
			int expandX = queueX - 30;
			boolean expandHover = inside(mouseX, mouseY, expandX - 10, y + h / 2 - 10, 20, 20);
			if (expandHover) Draw.circle(g, expandX, y + h / 2, 10, 0x18FFFFFF);
			Draw.chevron(g, expandX - 6, y + h / 2 - 6, 12, expandHover ? TEXT : MUTED, false);
			addHit(expandX - 10, y + h / 2 - 10, 20, 20, this::openNowPlaying);
		}
	}

	private void drawCompactPlayerBar(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
									  Palette palette, int x, int y, int w, int h, int mouseX, int mouseY) {
		volumeX1 = 0;
		volumeX2 = 0;
		int artSize = Math.min(48, h - 14);
		int artX = x + 11;
		int artY = y + (h - artSize) / 2;
		Track track = playback.track();
		ArtCache.Art art = WavePlayerClient.ART.get(track.artUrl());
		if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY);
		else Draw.artPlaceholder(g, artX, artY, artSize, 7, palette);
		addHit(artX, y + 4, artSize + 6, h - 8, this::openNowPlaying);

		int center = x + w / 2;
		int controlY = y + 19;
		int offset = 34;
		boolean prevHover = inside(mouseX, mouseY, center - offset - 12, controlY - 12, 24, 24);
		boolean nextHover = inside(mouseX, mouseY, center + offset - 12, controlY - 12, 24, 24);
		if (prevHover) Draw.circle(g, center - offset, controlY, 12, 0x18FFFFFF);
		if (nextHover) Draw.circle(g, center + offset, controlY, 12, 0x18FFFFFF);
		Draw.previous(g, center - offset - 7, controlY - 7, 14, TEXT);
		boolean playHover = inside(mouseX, mouseY, center - 17, controlY - 17, 34, 34);
		Draw.circle(g, center, controlY, 17, playHover ? 0xFFFFFFFF : 0xF2FFFFFF);
		if (playback.playing()) Draw.pauseCentered(g, center, controlY, 13, PLAY_DARK);
		else Draw.playCentered(g, center, controlY, 13, PLAY_DARK);
		Draw.next(g, center + offset - 7, controlY - 7, 14, TEXT);
		addHit(center - offset - 12, controlY - 12, 24, 24, player::previous);
		addHit(center - 17, controlY - 17, 34, 34, player::togglePlayPause);
		addHit(center + offset - 12, controlY - 12, 24, 24, player::next);

		int progressX = artX + artSize + 18;
		int progressWidth = Math.max(80, Math.min(250, x + w - progressX - 18));
		int progressY = y + h - 18;
		float progress = track.durationMs() <= 0 ? 0f : playback.progressNow() / (float) track.durationMs();
		Draw.progressBar(g, progressX, progressY, progressWidth, 4, progress, 0x33FFFFFF,
				playback.hasTrack() ? 0xE6FFFFFF : 0x33FFFFFF);
		addHit(progressX - 5, progressY - 6, progressWidth + 10, 16, () -> {
			if (!playback.hasTrack()) return;
			long target = Math.round(Mth.clamp((mouseX - progressX) / (double) progressWidth, 0, 1)
					* track.durationMs());
			player.seekBy(target - playback.progressNow());
		});
	}

	private void drawScrollbar(GuiGraphicsExtractor g) {
		if (maxScroll <= 0) return;
		int x = mainX + mainW - 7;
		int height = contentBottom - contentTop;
		Draw.roundedRect(g, x, contentTop, 3, height, 1, 0x1AFFFFFF);
		int thumb = Math.max(26, Math.round(height * (height / (float) (height + maxScroll))));
		int thumbY = contentTop + Math.round((height - thumb) * (scroll / (float) maxScroll));
		Draw.roundedRect(g, x, thumbY, 3, thumb, 1, 0x88FFFFFF);
	}

	private int messageBanner(GuiGraphicsExtractor g, Minecraft client, int y, int mouseX, int mouseY) {
		String message = WavePlayerClient.BROWSE.message();
		Draw.roundedRect(g, contentX, y, contentW, 30, 7, 0x26FF6666);
		Draw.text(g, client.font, Draw.fit(client.font, message, contentW - 80), contentX + 10, y + 11,
				0xDDFFDFDF);
		int retryX = contentX + contentW - 58;
		boolean hover = inside(mouseX, mouseY, retryX, y + 5, 48, 20);
		Draw.roundedRect(g, retryX, y + 5, 48, 20, 10, hover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.centered(g, client.font, "Retry", retryX + 24, y + 11, TEXT);
		addHit(retryX, y + 5, 48, 20, () -> WavePlayerClient.BROWSE.load(true));
		return y + 38;
	}

	private void loading(GuiGraphicsExtractor g, Minecraft client, String label) {
		long millis = Util.getMillis();
		String dots = ".".repeat((int) ((millis / 360L) % 4));
		Draw.centered(g, client.font, label + dots, contentX + contentW / 2, contentTop + 60, MUTED);
	}

	private void section(GuiGraphicsExtractor g, Minecraft client, String title, int y) {
		Draw.scaledText(g, client.font, title, contentX, y + 2, 1.2f, TEXT, false);
		int lineX = contentX + Math.round(client.font.width(title) * 1.2f) + 12;
		g.fill(lineX, y + 10, contentX + contentW, y + 11, 0x12FFFFFF);
	}

	private void drawCover(GuiGraphicsExtractor g, String url, int size, int x, int y, int radius,
						   Palette palette, boolean liked) {
		if (liked) {
			Draw.roundedGradient(g, x, y, size, size, radius, 0xFF4B2A83, 0xFF191025);
			Draw.heart(g, x + size / 2 - size / 5, y + size / 2 - size / 6, Math.max(8, size * 2 / 5),
					0xF2FFFFFF);
			return;
		}
		ArtCache.Art art = WavePlayerClient.ART.get(url);
		if (art != null) Draw.art(g, art.coverId(), size, x, y);
		else Draw.artPlaceholder(g, x, y, size, radius, palette);
	}

	private void openItem(LibraryItem item) {
		if (item == null) return;
		if (item.kind() == LibraryItem.Kind.ARTIST) {
			openArtist(item);
			return;
		}
		if (!item.collection()) {
			playLibraryItem(WavePlayerClient.PLAYER, item);
			return;
		}
		pushHistory();
		WavePlayerClient.BROWSE.open(item);
		page = Page.COLLECTION;
		scroll = 0;
		searchFocused = false;
	}

	/** Opens an artist page; also used by the search screen. */
	public void openArtist(LibraryItem item) {
		if (item == null || item.kind() != LibraryItem.Kind.ARTIST) return;
		pushHistory();
		WavePlayerClient.BROWSE.openArtist(item);
		page = Page.ARTIST;
		scroll = 0;
		searchFocused = false;
	}

	/** Opens the in-app search page with the field focused; also used by the now-playing screen. */
	public void showSearch() {
		openSearch();
	}

	private void pushHistory() {
		LibraryItem source = switch (page) {
			case COLLECTION -> WavePlayerClient.BROWSE.collection().source();
			case ARTIST -> WavePlayerClient.BROWSE.artist().source();
			default -> null;
		};
		history.push(new Nav(page, scroll, source));
		while (history.size() > 24) history.removeLast();
	}

	/** Top-level navigation (sidebar): resets the back stack. */
	private void goTo(Page target) {
		history.clear();
		WavePlayerClient.BROWSE.closeCollection();
		WavePlayerClient.BROWSE.closeArtist();
		page = target;
		scroll = 0;
		searchFocused = target == Page.SEARCH;
	}

	private void goBack() {
		searchFocused = false;
		Nav previous = history.poll();
		if (previous == null) {
			goTo(page == Page.LIBRARY || page == Page.HOME ? Page.HOME : Page.LIBRARY);
			return;
		}
		if (previous.page() == Page.COLLECTION && previous.source() != null) {
			LibraryItem open = WavePlayerClient.BROWSE.collection().source();
			if (open == null || !open.id().equals(previous.source().id()) || open.kind() != previous.source().kind()) {
				WavePlayerClient.BROWSE.open(previous.source());
			}
		} else if (previous.page() == Page.ARTIST && previous.source() != null) {
			LibraryItem open = WavePlayerClient.BROWSE.artist().source();
			if (open == null || !open.id().equals(previous.source().id())) {
				WavePlayerClient.BROWSE.openArtist(previous.source());
			}
		}
		page = previous.page();
		scroll = previous.scroll();
	}

	private void playLibraryItem(PlayerService player, LibraryItem item) {
		if (item.kind() == LibraryItem.Kind.LIKED) {
			List<Track> liked = WavePlayerClient.BROWSE.liked();
			if (!liked.isEmpty()) player.playLiked(uris(liked), 0);
		} else if (item.kind() == LibraryItem.Kind.EPISODES) {
			List<Track> episodes = WavePlayerClient.BROWSE.episodes();
			if (!episodes.isEmpty()) player.playUris(uris(episodes), 0);
		} else if (item.kind() == LibraryItem.Kind.SHOW) {
			player.playShow(item.uri());
		} else if (item.uri() != null && !item.uri().isBlank()) {
			player.playUri(item.uri(), true);
		}
	}

	private void playCollection(PlayerService player, LibraryCollection collection, int index) {
		if (collection == null || collection.source() == null) return;
		if (collection.source().kind() == LibraryItem.Kind.LIKED) {
			if (!collection.tracks().isEmpty()) player.playLiked(uris(collection.tracks()), Math.max(0, index));
		} else if (collection.source().kind() == LibraryItem.Kind.EPISODES) {
			if (!collection.tracks().isEmpty()) player.playUris(uris(collection.tracks()), Math.max(0, index));
		} else if (collection.source().kind() == LibraryItem.Kind.SHOW) {
			player.playShow(collection.uri());
		} else if (collection.playableContext()) {
			if (collection.tracks().isEmpty()) player.playUri(collection.uri(), true);
			else player.playContextAt(collection.uri(), collection.tracks().get(Math.max(0, index)).uri());
		} else if (!collection.tracks().isEmpty()) {
			player.playUri(collection.tracks().get(Math.max(0, index)).uri(), false);
		}
	}


	private void openSearch() {
		if (page != Page.SEARCH) {
			pushHistory();
			page = Page.SEARCH;
			scroll = 0;
		}
		searchFocused = true;
	}

	private void submitSearch() {
		String q = query.trim();
		lastSubmitted = q;
		searchTypedAt = 0;
		scroll = 0;
		if (q.isBlank()) WavePlayerClient.PLAYER.clearSearch();
		else WavePlayerClient.PLAYER.search(q);
	}

	private void openDevices() {
		Minecraft.getInstance().gui.setScreen(new DevicePickerScreen(this));
	}

	private void openNowPlaying() {
		Minecraft.getInstance().gui.setScreen(new WaveScreen(this, 0, false));
	}

	private void openQueue() {
		if (page != Page.QUEUE) {
			pushHistory();
			page = Page.QUEUE;
			scroll = 0;
		}
		searchFocused = false;
	}

	/** {@code true}: the in-app settings page. {@code false}: the Client ID / connection setup screen. */
	private void openSettings(boolean openSettings) {
		if (openSettings) {
			showSettings();
			return;
		}
		Minecraft.getInstance().gui.setScreen(new WaveScreen(this, 0, false));
	}

	public void showSettings() {
		if (page != Page.SETTINGS) {
			pushHistory();
			page = Page.SETTINGS;
			scroll = 0;
		}
		searchFocused = false;
	}

	// ---- Context menu --------------------------------------------------------------------------------------

	private void addContextHit(int x, int y, int width, int height, Track track) {
		if (track == null || track.uri().isBlank()) return;
		if (contentHits) {
			int top = Math.max(y, contentTop);
			int bottom = Math.min(y + height, contentBottom);
			if (bottom - top < 6) return;
			y = top;
			height = bottom - top;
		}
		contextHits.add(new ContextHit(x, y, width, height, track));
	}

	private void openMenu(Track track, int x, int y) {
		menuTrack = track;
		menuX = x;
		menuY = y;
		menuPlaylists = false;
		menuScroll = 0;
	}

	private void closeMenu() {
		menuTrack = null;
		menuPlaylists = false;
	}

	private void toast(String message) {
		if (message == null || message.isBlank()) return;
		notice = message;
		noticeInfo = !message.startsWith("Couldn't") && !message.startsWith("Reconnect");
		noticeUntil = Util.getMillis() + 3_500L;
		WaveHud.notify(message);
	}

	private List<MenuItem> menuItems() {
		Track track = menuTrack;
		PlayerService player = WavePlayerClient.PLAYER;
		List<MenuItem> items = new ArrayList<>();
		if (menuPlaylists) {
			items.add(new MenuItem("< Add to playlist", () -> {
				menuPlaylists = false;
				menuScroll = 0;
			}, true, MUTED));
			items.add(new MenuItem("+ New playlist", () -> WavePlayerClient.BROWSE.createPlaylistWith(track.name(),
					track.uri(), this::toast), false, SPOTIFY));
			List<LibraryItem> playlists = WavePlayerClient.BROWSE.editablePlaylists();
			if (playlists.isEmpty()) {
				items.add(new MenuItem("No playlists you can edit", () -> {
				}, true, FAINT));
			}
			int visible = 9;
			menuScroll = Mth.clamp(menuScroll, 0, Math.max(0, playlists.size() - visible));
			for (int i = menuScroll; i < Math.min(playlists.size(), menuScroll + visible); i++) {
				LibraryItem playlist = playlists.get(i);
				items.add(new MenuItem(playlist.name(),
						() -> WavePlayerClient.BROWSE.addToPlaylist(playlist, track.uri(), this::toast), false, TEXT));
			}
			return items;
		}
		items.add(new MenuItem("Add to queue", () -> {
			player.addToQueue(track.uri());
			toast("Added to queue");
		}, false, TEXT));
		items.add(new MenuItem("Add to playlist  >", () -> {
			menuPlaylists = true;
			menuScroll = 0;
		}, true, TEXT));
		if (!track.episode()) {
			items.add(new MenuItem("Save to Liked Songs",
					() -> WavePlayerClient.BROWSE.saveTrack(track.uri(), this::toast), false, TEXT));
		}
		LibraryItem artist = track.artistItem();
		if (artist != null) items.add(new MenuItem("Go to artist", () -> openArtist(artist), false, TEXT));
		LibraryItem album = track.albumItem();
		if (album != null) items.add(new MenuItem("Go to album", () -> openItem(album), false, TEXT));
		String link = track.webUrl();
		if (!link.isBlank()) {
			items.add(new MenuItem("Copy song link", () -> {
				Minecraft.getInstance().keyboardHandler.setClipboard(link);
				toast("Link copied");
			}, false, TEXT));
		}
		return items;
	}

	private void drawMenu(GuiGraphicsExtractor g, Minecraft client, int width, int height, int mouseX, int mouseY) {
		if (menuTrack == null) return;
		List<MenuItem> items = menuItems();
		int rowH = 22;
		int w = 196;
		int headerH = 30;
		int h = headerH + items.size() * rowH + 6;
		int x = Mth.clamp(menuX, 6, Math.max(6, width - w - 6));
		int y = Mth.clamp(menuY, 6, Math.max(6, height - h - 6));
		menuBoxX = x;
		menuBoxY = y;
		menuBoxW = w;
		menuBoxH = h;
		Draw.shadow(g, x, y, w, h, 10);
		Draw.roundedRect(g, x, y, w, h, 8, 0xFA28282E);
		drawCover(g, menuTrack.artUrl(), 20, x + 7, y + 5, 3, Palette.FALLBACK, false);
		Draw.text(g, client.font, Draw.fit(client.font, menuTrack.name(), w - 40), x + 33, y + 11, TEXT);
		g.fill(x + 6, y + headerH - 1, x + w - 6, y + headerH, 0x1AFFFFFF);
		int rowY = y + headerH + 3;
		for (MenuItem item : items) {
			boolean hover = inside(mouseX, mouseY, x + 3, rowY, w - 6, rowH);
			if (hover) Draw.roundedRect(g, x + 3, rowY, w - 6, rowH, 5, 0x22FFFFFF);
			Draw.text(g, client.font, Draw.fit(client.font, item.label(), w - 24), x + 12, rowY + 7,
					hover && item.color() == MUTED ? TEXT : item.color());
			menuHits.add(new Hit(x + 3, rowY, w - 6, rowH, () -> {
				item.action().run();
				if (!item.keepOpen()) closeMenu();
			}));
			rowY += rowH;
		}
		if (menuPlaylists && WavePlayerClient.BROWSE.editablePlaylists().size() > 9) {
			Draw.text(g, client.font, "scroll", x + w - 10 - client.font.width("scroll"), y + 11, FAINT);
		}
	}

	private void clickMenu(double mouseX, double mouseY) {
		for (int i = menuHits.size() - 1; i >= 0; i--) {
			Hit hit = menuHits.get(i);
			if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.w(), hit.h())) {
				hit.action().run();
				return;
			}
		}
		if (!inside(mouseX, mouseY, menuBoxX, menuBoxY, menuBoxW, menuBoxH)) closeMenu();
	}

	// ---- Queue page ----------------------------------------------------------------------------------------

	private void drawQueuePage(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							   int mouseX, int mouseY) {
		int y = contentTop + 8 - scroll;
		section(g, client, "Now playing", y);
		y += 28;
		if (playback.hasTrack()) {
			trackRow(g, client, player, playback, playback.track(), 0, contentX, y, contentW, rowVisible(y),
					player::togglePlayPause, mouseX, mouseY);
			y += 46;
		} else {
			Draw.text(g, client.font, "Nothing is playing.", contentX + 8, y + 8, MUTED);
			y += 30;
		}

		y += 14;
		section(g, client, "Next up", y);
		y += 28;
		List<Track> queue = player.queue();
		if (queue.isEmpty()) {
			Draw.text(g, client.font, "Nothing queued. Right-click any song and choose Add to queue.",
					contentX + 8, y + 8, MUTED);
			y += 30;
		} else {
			for (int i = 0; i < queue.size(); i++) {
				int index = i;
				trackRow(g, client, player, playback, queue.get(i), i, contentX, y, contentW, rowVisible(y),
						() -> {
							player.skipTo(index);
							toast(index == 0 ? "Skipping to the next song" : "Jumping " + (index + 1) + " songs ahead");
						}, mouseX, mouseY);
				y += 44;
			}
		}
		Draw.text(g, client.font, Draw.fit(client.font,
				"Click a song to jump to it. Spotify doesn't let apps remove or reorder queued songs.",
				contentW - 16), contentX + 8, y + 8, FAINT);
		y += 34;

		List<Track> recent = WavePlayerClient.BROWSE.recent();
		if (!recent.isEmpty()) {
			section(g, client, "Recently played", y);
			y += 28;
			for (int i = 0; i < Math.min(10, recent.size()); i++) {
				Track track = recent.get(i);
				trackRow(g, client, player, playback, track, i, contentX, y, contentW, rowVisible(y),
						() -> player.playUri(track.uri(), false), mouseX, mouseY);
				y += 44;
			}
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	// ---- Tops page -----------------------------------------------------------------------------------------

	private void drawTopsPage(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							  int mouseX, int mouseY) {
		WaveConfig config = WavePlayerClient.CONFIG;
		int x = contentX;
		int w = contentW;
		int y = contentTop + 8 - scroll;

		StatsService.Range[] ranges = StatsService.Range.values();
		List<String> rangeLabels = new ArrayList<>();
		for (StatsService.Range range : ranges) rangeLabels.add(range.label());
		y = chipRow(g, client, x, y, rangeLabels, topsRange.ordinal(), mouseX, mouseY, index -> {
			topsRange = ranges[index];
			scroll = 0;
		});
		y = chipRow(g, client, x, y + 6,
				List.of("Overview", "Songs", "Artists", "Albums", "Genres", "Recently played"), topsTab,
				mouseX, mouseY, index -> {
					topsTab = index;
					scroll = 0;
				});
		y += 10;

		boolean missingScope = !config.grantedScopes.isBlank() && !SpotifyAuth.hasAllScopes(config.grantedScopes);
		StatsService.Stats stats = WavePlayerClient.STATS.get(topsRange);
		if (missingScope) {
			y = reconnectBanner(g, client, x, w, y,
					"New permission needed to read your tops and edit playlists.", mouseX, mouseY, player);
		} else if (stats != null && !stats.message().isBlank()) {
			y = reconnectBanner(g, client, x, w, y, stats.message(), mouseX, mouseY, player);
		}
		if (stats == null) {
			Draw.text(g, client.font, "Loading your tops" + ".".repeat((int) ((Util.getMillis() / 360L) % 4)),
					x + 8, y + 10, MUTED);
			maxScroll = 0;
			return;
		}
		if (stats.topTracks().isEmpty() && stats.topArtists().isEmpty() && topsTab != 5) {
			if (stats.message().isBlank()) {
				Draw.text(g, client.font, "Not enough listening yet for " + topsRange.label() + ". Try a longer range.",
						x + 8, y + 10, MUTED);
			}
			maxScroll = Math.max(0, y + 40 + scroll - contentBottom);
			scroll = Mth.clamp(scroll, 0, maxScroll);
			return;
		}

		switch (topsTab) {
			case 1 -> y = topSongs(g, client, player, playback, stats, stats.topTracks().size(), y, mouseX, mouseY);
			case 2 -> y = topArtists(g, client, stats, Integer.MAX_VALUE, y, mouseX, mouseY, true);
			case 3 -> y = topAlbums(g, client, stats, Integer.MAX_VALUE, y, mouseX, mouseY);
			case 4 -> y = topGenres(g, client, stats, Integer.MAX_VALUE, x, w, y);
			case 5 -> y = recentlyPlayed(g, client, player, playback, stats, y, mouseX, mouseY);
			default -> y = topsOverview(g, client, player, playback, stats, y, mouseX, mouseY);
		}
		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private int topsOverview(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							 StatsService.Stats stats, int y, int mouseX, int mouseY) {
		StatsService.Summary summary = stats.summary();
		String[][] cards = {
				{duration(summary.totalMs()), "Playtime of your top " + summary.songs()},
				{String.valueOf(summary.artists()), "Artists in your top songs"},
				{summary.topDecade() > 0 ? summary.topDecade() + "s" : "-", "Favourite decade"},
				{summary.explicitPercent() + "%", "Explicit songs"}
		};
		int columns = contentW >= 520 ? 4 : 2;
		int gap = 10;
		int cardW = (contentW - gap * (columns - 1)) / columns;
		for (int i = 0; i < cards.length; i++) {
			int cx = contentX + (i % columns) * (cardW + gap);
			int cy = y + (i / columns) * 62;
			Draw.roundedGradient(g, cx, cy, cardW, 54, 10, 0x2A1ED760, 0x101ED760);
			Draw.scaledText(g, client.font, Draw.fit(client.font, cards[i][0], (int) ((cardW - 20) / 1.6f)),
					cx + 10, cy + 10, 1.6f, TEXT, false);
			Draw.text(g, client.font, Draw.fit(client.font, cards[i][1], cardW - 20), cx + 10, cy + 36, MUTED);
		}
		y += ((cards.length + columns - 1) / columns) * 62 + 12;

		y = sectionWithLink(g, client, "Top songs", y, mouseX, mouseY, () -> topsTab = 1);
		y = topSongs(g, client, player, playback, stats, 5, y, mouseX, mouseY) + 10;

		y = sectionWithLink(g, client, "Top artists", y, mouseX, mouseY, () -> topsTab = 2);
		List<LibraryItem> artists = new ArrayList<>();
		for (int i = 0; i < Math.min(gridColumns(), stats.topArtists().size()); i++) {
			LibraryItem artist = stats.topArtists().get(i);
			artists.add(new LibraryItem(artist.kind(), artist.id(), artist.uri(), artist.name(),
					"#" + (i + 1) + " · " + artist.subtitle(), artist.artUrl()));
		}
		y = itemGrid(g, client, player, artists, y, mouseX, mouseY) + 18;

		if (!stats.topAlbums().isEmpty()) {
			y = sectionWithLink(g, client, "Top albums", y, mouseX, mouseY, () -> topsTab = 3);
			List<LibraryItem> albums = new ArrayList<>();
			for (int i = 0; i < Math.min(gridColumns(), stats.topAlbums().size()); i++) {
				StatsService.Ranked ranked = stats.topAlbums().get(i);
				LibraryItem album = ranked.item();
				albums.add(new LibraryItem(album.kind(), album.id(), album.uri(), album.name(),
						"#" + (i + 1) + " · " + ranked.count() + (ranked.count() == 1 ? " song" : " songs"),
						album.artUrl()));
			}
			y = itemGrid(g, client, player, albums, y, mouseX, mouseY) + 18;
		}

		if (!stats.genres().isEmpty()) {
			y = sectionWithLink(g, client, "Top genres", y, mouseX, mouseY, () -> topsTab = 4);
			y = topGenres(g, client, stats, 5, contentX, contentW, y) + 14;
		}

		section(g, client, "Fun facts", y);
		y += 28;
		List<String> facts = new ArrayList<>();
		if (summary.topYear() > 0) facts.add("Your top songs come mostly from " + summary.topYear() + ".");
		if (summary.oldestTrack() != null) {
			facts.add("Oldest in your top: " + summary.oldestTrack().name() + " - "
					+ summary.oldestTrack().shortArtists() + " (" + summary.oldestYear() + ")");
		}
		if (summary.newestTrack() != null && summary.newestYear() != summary.oldestYear()) {
			facts.add("Newest in your top: " + summary.newestTrack().name() + " - "
					+ summary.newestTrack().shortArtists() + " (" + summary.newestYear() + ")");
		}
		if (summary.averageMs() > 0) facts.add("Average song length: " + Draw.time(summary.averageMs()));
		if (!stats.artistsBySongs().isEmpty()) {
			StatsService.Ranked loyal = stats.artistsBySongs().get(0);
			facts.add("Most present artist: " + loyal.item().name() + " with " + loyal.count() + " songs in your top "
					+ summary.songs() + ".");
		}
		for (String fact : facts) {
			Draw.text(g, client.font, Draw.fit(client.font, fact, contentW - 30), contentX + 18, y + 4, MUTED);
			Draw.circle(g, contentX + 9, y + 8, 2, SPOTIFY);
			y += 18;
		}
		return y + 10;
	}

	private int topSongs(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
						 StatsService.Stats stats, int limit, int y, int mouseX, int mouseY) {
		List<Track> tracks = stats.topTracks();
		int count = Math.min(limit, tracks.size());
		for (int i = 0; i < count; i++) {
			int index = i;
			if (y + 44 > contentTop - 44 && y < contentBottom + 44) {
				trackRow(g, client, player, playback, tracks.get(i), i, contentX, y, contentW, rowVisible(y),
						() -> player.playUris(uris(tracks), index), mouseX, mouseY);
			}
			y += 44;
		}
		return y;
	}

	private int topArtists(GuiGraphicsExtractor g, Minecraft client, StatsService.Stats stats, int limit, int y,
						   int mouseX, int mouseY, boolean switcher) {
		if (switcher) {
			y = chipRow(g, client, contentX, y, List.of("Spotify ranking", "Songs in your top"), topsBySongs ? 1 : 0,
					mouseX, mouseY, index -> topsBySongs = index == 1) + 8;
		}
		if (topsBySongs && switcher) {
			List<StatsService.Ranked> ranked = stats.artistsBySongs();
			for (int i = 0; i < Math.min(limit, ranked.size()); i++) {
				StatsService.Ranked entry = ranked.get(i);
				LibraryItem artist = artistWithArt(entry.item(), stats);
				y = rankedRow(g, client, i + 1, artist.artUrl(), artist.name(), "Artist",
						entry.count() + (entry.count() == 1 ? " song" : " songs"), y, mouseX, mouseY,
						() -> openArtist(artist));
			}
			return y;
		}
		List<LibraryItem> artists = stats.topArtists();
		for (int i = 0; i < Math.min(limit, artists.size()); i++) {
			LibraryItem artist = artists.get(i);
			y = rankedRow(g, client, i + 1, artist.artUrl(), artist.name(), artist.subtitle(), "", y, mouseX, mouseY,
					() -> openArtist(artist));
		}
		return y;
	}

	/** Track artists have no image; borrow it from the top-artists list when the artist is there. */
	private static LibraryItem artistWithArt(LibraryItem artist, StatsService.Stats stats) {
		for (LibraryItem known : stats.topArtists()) {
			if (known.id().equals(artist.id())) return known;
		}
		return artist;
	}

	private int topAlbums(GuiGraphicsExtractor g, Minecraft client, StatsService.Stats stats, int limit, int y,
						  int mouseX, int mouseY) {
		List<StatsService.Ranked> albums = stats.topAlbums();
		for (int i = 0; i < Math.min(limit, albums.size()); i++) {
			StatsService.Ranked entry = albums.get(i);
			LibraryItem album = entry.item();
			y = rankedRow(g, client, i + 1, album.artUrl(), album.name(), album.subtitle().replace("Album · ", ""),
					entry.count() + (entry.count() == 1 ? " song" : " songs"), y, mouseX, mouseY,
					() -> openItem(album));
		}
		return y;
	}

	private int topGenres(GuiGraphicsExtractor g, Minecraft client, StatsService.Stats stats, int limit, int x, int w,
						  int y) {
		List<StatsService.Genre> genres = stats.genres();
		if (genres.isEmpty()) {
			Draw.text(g, client.font, "Spotify didn't return genres for your top artists.", x + 8, y + 8, MUTED);
			return y + 28;
		}
		int max = Math.max(1, genres.get(0).score());
		int labelW = Math.min(180, w / 3);
		for (int i = 0; i < Math.min(limit, genres.size()); i++) {
			StatsService.Genre genre = genres.get(i);
			String rank = String.valueOf(i + 1);
			Draw.text(g, client.font, rank, x + 12 - client.font.width(rank) / 2, y + 8, i < 3 ? SPOTIFY : FAINT);
			Draw.text(g, client.font, Draw.fit(client.font, titleCase(genre.name()), labelW - 8), x + 28, y + 8, TEXT);
			int barX = x + 28 + labelW;
			int barW = Math.max(4, Math.round((w - 40 - labelW) * genre.score() / (float) max));
			Draw.roundedRect(g, barX, y + 6, w - 40 - labelW, 10, 5, 0x12FFFFFF);
			Draw.roundedRect(g, barX, y + 6, barW, 10, 5, i < 3 ? SPOTIFY : 0x881ED760);
			y += 24;
		}
		return y;
	}

	private int recentlyPlayed(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
							   StatsService.Stats stats, int y, int mouseX, int mouseY) {
		List<StatsService.Played> recent = stats.recent();
		if (recent.isEmpty()) {
			Draw.text(g, client.font, "Nothing played recently.", contentX + 8, y + 8, MUTED);
			return y + 30;
		}
		for (int i = 0; i < recent.size(); i++) {
			StatsService.Played played = recent.get(i);
			Track source = played.track();
			// Show when it was played where the album usually goes.
			Track shown = new Track(source.id(), source.uri(), source.name(), source.artists(),
					StatsService.ago(played.playedAt()), source.artUrl(), source.durationMs(), source.episode(),
					source.explicit(), source.artistId(), source.albumId());
			if (y + 44 > contentTop - 44 && y < contentBottom + 44) {
				trackRow(g, client, player, playback, shown, i, contentX, y, contentW, rowVisible(y),
						() -> player.playUri(source.uri(), false), mouseX, mouseY);
			}
			y += 44;
		}
		return y;
	}

	private int rankedRow(GuiGraphicsExtractor g, Minecraft client, int rank, String art, String title,
						  String subtitle, String right, int y, int mouseX, int mouseY, Runnable open) {
		int h = 50;
		int x = contentX;
		int w = contentW;
		if (y + h < contentTop - h || y > contentBottom + h) return y + h;
		boolean hover = rowVisible(y) && settingsHover(mouseX, mouseY, x, y, w, h);
		if (hover) Draw.roundedRect(g, x, y, w, h, 7, 0x16FFFFFF);
		String number = String.valueOf(rank);
		Draw.text(g, client.font, number, x + 16 - client.font.width(number) / 2, y + 21, rank <= 3 ? SPOTIFY : FAINT);
		drawCover(g, art, 40, x + 34, y + 5, 6, Palette.FALLBACK, false);
		int rightW = right == null || right.isBlank() ? 0 : client.font.width(right) + 16;
		int textW = Math.max(40, w - 96 - rightW);
		Draw.text(g, client.font, Draw.fit(client.font, title, textW), x + 84, y + 13, TEXT);
		Draw.text(g, client.font, Draw.fit(client.font, subtitle == null ? "" : subtitle, textW), x + 84, y + 27, MUTED);
		if (rightW > 0) Draw.text(g, client.font, right, x + w - 12 - client.font.width(right), y + 21, MUTED);
		if (rowVisible(y)) addHit(x, y, w, h, open);
		return y + h;
	}

	private int chipRow(GuiGraphicsExtractor g, Minecraft client, int x, int y, List<String> labels, int selected,
						int mouseX, int mouseY, IntConsumer pick) {
		int chipX = x;
		int rowY = y;
		for (int i = 0; i < labels.size(); i++) {
			String label = labels.get(i);
			int chipW = client.font.width(label) + 22;
			if (chipX + chipW > x + contentW && chipX > x) {
				chipX = x;
				rowY += 30;
			}
			boolean active = i == selected;
			boolean hover = !active && settingsHover(mouseX, mouseY, chipX, rowY, chipW, 24);
			Draw.roundedRect(g, chipX, rowY, chipW, 24, 12, active ? 0xF2FFFFFF : hover ? 0x2AFFFFFF : 0x1AFFFFFF);
			Draw.centered(g, client.font, label, chipX + chipW / 2, rowY + 8, active ? 0xFF111114 : TEXT);
			int index = i;
			if (!active) addHit(chipX, rowY, chipW, 24, () -> pick.accept(index));
			chipX += chipW + 6;
		}
		return rowY + 30;
	}

	private int sectionWithLink(GuiGraphicsExtractor g, Minecraft client, String title, int y, int mouseX, int mouseY,
								Runnable seeAll) {
		String label = "Show all";
		int labelW = client.font.width(label);
		int lx = contentX + contentW - labelW;
		Draw.scaledText(g, client.font, title, contentX, y + 2, 1.2f, TEXT, false);
		int lineX = contentX + Math.round(client.font.width(title) * 1.2f) + 12;
		if (lineX < lx - 12) g.fill(lineX, y + 10, lx - 12, y + 11, 0x12FFFFFF);
		boolean hover = settingsHover(mouseX, mouseY, lx - 6, y - 2, labelW + 12, 18);
		Draw.text(g, client.font, label, lx, y + 6, hover ? TEXT : MUTED);
		if (hover) g.fill(lx, y + 15, lx + labelW, y + 16, TEXT);
		addHit(lx - 6, y - 2, labelW + 12, 18, () -> {
			seeAll.run();
			scroll = 0;
		});
		return y + 28;
	}

	private int reconnectBanner(GuiGraphicsExtractor g, Minecraft client, int x, int w, int y, String message,
								int mouseX, int mouseY, PlayerService player) {
		Draw.roundedRect(g, x, y, w, 32, 8, 0x22FFB347);
		Draw.text(g, client.font, Draw.fit(client.font, message, w - 110), x + 12, y + 12, 0xFFFFD9A8);
		int buttonW = client.font.width("Reconnect") + 22;
		int bx = x + w - buttonW - 6;
		boolean hover = settingsHover(mouseX, mouseY, bx, y + 5, buttonW, 22);
		Draw.roundedRect(g, bx, y + 5, buttonW, 22, 11, hover ? 0xFFFFC46B : 0xFFFFB347);
		Draw.centered(g, client.font, "Reconnect", bx + buttonW / 2, y + 12, 0xFF1A1206);
		addHit(bx, y + 5, buttonW, 22, () -> {
			WaveConfig config = WavePlayerClient.CONFIG;
			if (config.clientId == null || config.clientId.isBlank()) {
				openSettings(false);
			} else {
				WavePlayerClient.STATS.invalidate();
				player.connect(config.clientId);
			}
		});
		return y + 42;
	}

	private static String duration(long millis) {
		long minutes = millis / 60_000L;
		if (minutes < 60) return minutes + " min";
		return minutes / 60 + " h " + minutes % 60 + " min";
	}

	// ---- Settings page -------------------------------------------------------------------------------------

	private void drawSettingsPage(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Playback playback,
								  int mouseX, int mouseY) {
		WaveConfig config = WavePlayerClient.CONFIG;
		int w = Math.min(contentW, 760);
		int x = contentX + (contentW - w) / 2;
		int y = contentTop + 10 - scroll;

		sectionAt(g, client, "Interface", x, w, y);
		y += 30;
		int maxFit = UiScale.maxFit();
		int guiScale = client.getWindow().getGuiScale();
		List<String> labels = new ArrayList<>();
		List<Integer> values = new ArrayList<>();
		for (int choice : UiScale.CHOICES) {
			if (choice > Math.max(maxFit, config.uiScale)) continue;
			labels.add(UiScale.label(choice));
			values.add(choice);
		}
		String sizeNote = config.uiScale <= 0
				? "Follows Minecraft's GUI scale (" + guiScale + "x)"
				: "Independent from Minecraft's GUI scale (" + guiScale + "x) · now " + UiScale.effective() + "x";
		y = settingsSegmented(g, client, x, w, y, "Interface size", sizeNote, labels,
				Math.max(0, values.indexOf(config.uiScale)), mouseX, mouseY, index -> {
					config.uiScale = values.get(index);
					scroll = 0;
				});
		y = settingsToggle(g, client, x, w, y, "Living background",
				"Album colours drift behind the now-playing screen", config.animateBackground, mouseX, mouseY,
				() -> config.animateBackground = !config.animateBackground);
		y = settingsToggle(g, client, x, w, y, "Reduce motion",
				"Stop the waving progress bars and lyric easing", config.reducedMotion, mouseX, mouseY,
				() -> config.reducedMotion = !config.reducedMotion);
		y = settingsToggle(g, client, x, w, y, "Lyrics first",
				"Open the now-playing screen on the lyrics tab", config.showLyrics, mouseX, mouseY,
				() -> config.showLyrics = !config.showLyrics);

		y += 16;
		sectionAt(g, client, "Mini player", x, w, y);
		y += 30;
		y = settingsToggle(g, client, x, w, y, "Show mini player",
				"Now-playing card while you play · " + keyName(WaveKeys.HUD) + " toggles it", config.showHud,
				mouseX, mouseY, () -> config.showHud = !config.showHud);
		y = settingsSegmented(g, client, x, w, y, "Style", "Detailed shows artwork, progress and up next",
				List.of("Compact", "Detailed"), config.hudDetailed ? 1 : 0, mouseX, mouseY,
				index -> config.hudDetailed = index == 1);
		y = settingsToggle(g, client, x, w, y, "Hide when paused", "Only show the card while music plays",
				config.hudHideWhenPaused, mouseX, mouseY, () -> config.hudHideWhenPaused = !config.hudHideWhenPaused);
		y = settingsButtonRow(g, client, x, w, y, "Layout and look",
				"Position, size, colours, progress style and more", "Customize", false, mouseX, mouseY, () -> {
					config.save();
					Minecraft.getInstance().gui.setScreen(new HudCustomizerScreen(this));
				});

		y += 16;
		sectionAt(g, client, "Karaoke", x, w, y);
		y += 30;
		y = settingsToggle(g, client, x, w, y, "Karaoke in game",
				"Synced lyrics on screen while you play (when the song has them)", config.karaoke, mouseX, mouseY,
				() -> config.karaoke = !config.karaoke);
		if (config.karaoke) {
			List<String> positions = List.of("under_hud", "top", "bottom");
			y = settingsSegmented(g, client, x, w, y, "Position", "Under the mini player, or centred",
					List.of("Mini player", "Top", "Bottom"), Math.max(0, positions.indexOf(config.karaokePosition)),
					mouseX, mouseY, index -> config.karaokePosition = positions.get(index));
			float[] sizes = {0.85f, 1.0f, 1.3f, 1.6f};
			y = settingsSegmented(g, client, x, w, y, "Text size", "", List.of("S", "M", "L", "XL"),
					nearest(sizes, config.karaokeScale), mouseX, mouseY, index -> config.karaokeScale = sizes[index]);
			y = settingsSegmented(g, client, x, w, y, "Lines", "Current line, plus what comes next",
					List.of("1", "2", "3"), Mth.clamp(config.karaokeLines, 1, 3) - 1, mouseX, mouseY,
					index -> config.karaokeLines = index + 1);
			List<String> colors = List.of("album", "green", "white", "pink", "gold", "cyan");
			y = settingsSegmented(g, client, x, w, y, "Colour", "Album uses the cover's accent",
					List.of("Album", "Green", "White", "Pink", "Gold", "Cyan"),
					Math.max(0, colors.indexOf(config.karaokeColorMode)), mouseX, mouseY,
					index -> config.karaokeColorMode = colors.get(index));
			float[] backgrounds = {0f, 0.35f, 0.7f};
			y = settingsSegmented(g, client, x, w, y, "Background", "None draws text with a shadow",
					List.of("None", "Soft", "Solid"), nearest(backgrounds, config.karaokeBackground), mouseX, mouseY,
					index -> config.karaokeBackground = backgrounds[index]);
			y = settingsToggle(g, client, x, w, y, "Fill as it's sung",
					"The current line fills with colour from left to right", config.karaokeFill, mouseX, mouseY,
					() -> config.karaokeFill = !config.karaokeFill);
			y = settingsToggle(g, client, x, w, y, "Hide in menus", "Only show lyrics while playing the game",
					config.karaokeHideInMenus, mouseX, mouseY,
					() -> config.karaokeHideInMenus = !config.karaokeHideInMenus);
			int[] offsets = {-40, -20, 0, 20, 40};
			y = settingsSegmented(g, client, x, w, y, "Nudge", "Move the lyrics up or down a little",
					List.of("-40", "-20", "0", "+20", "+40"), nearestInt(offsets, config.karaokeOffsetY), mouseX,
					mouseY, index -> config.karaokeOffsetY = offsets[index]);
		}

		y += 16;
		sectionAt(g, client, "Game audio", x, w, y);
		y += 30;
		y = settingsToggle(g, client, x, w, y, "Mute Minecraft music",
				"Stop the game's soundtrack while Spotify plays", config.muteGameMusic, mouseX, mouseY,
				() -> config.muteGameMusic = !config.muteGameMusic);
		int[] afk = {0, 2, 5, 10, 20};
		y = settingsSegmented(g, client, x, w, y, "Pause when AFK", "No mouse or movement for this long",
				List.of("Off", "2 min", "5 min", "10 min", "20 min"), nearestInt(afk, config.afkPauseMinutes), mouseX,
				mouseY, index -> config.afkPauseMinutes = afk[index]);
		y = settingsToggle(g, client, x, w, y, "Pause when the game loses focus",
				"Alt-tab or minimize pauses Spotify", config.pauseWhenUnfocused, mouseX, mouseY,
				() -> config.pauseWhenUnfocused = !config.pauseWhenUnfocused);
		y = settingsToggle(g, client, x, w, y, "Resume when you're back",
				"Only resumes what Wave Player paused", config.resumeOnReturn, mouseX, mouseY,
				() -> config.resumeOnReturn = !config.resumeOnReturn);

		y += 16;
		sectionAt(g, client, "Spotify", x, w, y);
		y += 30;
		y = settingsInfoRow(g, client, x, w, y, "Account",
				config.accountName.isBlank() ? "Connected" : config.accountName);
		String device = playback.deviceName();
		y = settingsButtonRow(g, client, x, w, y, "Playback device",
				device == null || device.isBlank() ? "No active device" : device, "Change", false, mouseX, mouseY,
				this::openDevices);
		y = settingsButtonRow(g, client, x, w, y, "Reconnect", "Sign in again if Spotify stops responding",
				"Reconnect", false, mouseX, mouseY, () -> {
					if (config.clientId == null || config.clientId.isBlank()) openSettings(false);
					else player.connect(config.clientId);
				});
		y = settingsButtonRow(g, client, x, w, y, "Disconnect", "Forget the Spotify tokens on this computer",
				"Disconnect", true, mouseX, mouseY, player::disconnect);

		y += 16;
		sectionAt(g, client, "Keyboard shortcuts", x, w, y);
		y += 30;
		KeyMapping[] keys = {WaveKeys.OPEN, WaveKeys.PLAY_PAUSE, WaveKeys.NEXT, WaveKeys.PREVIOUS, WaveKeys.LIKE,
				WaveKeys.SHUFFLE, WaveKeys.REPEAT, WaveKeys.HUD, WaveKeys.VOLUME_UP, WaveKeys.VOLUME_DOWN};
		String[] names = {"Open Wave Player", "Play / pause", "Next", "Previous", "Like", "Shuffle", "Repeat",
				"Mini player", "Volume up", "Volume down"};
		int columns = w >= 520 ? 2 : 1;
		int colW = (w - (columns - 1) * 12) / columns;
		for (int i = 0; i < keys.length; i++) {
			int col = i % columns;
			int rowY = y + (i / columns) * 26;
			int cellX = x + col * (colW + 12);
			Draw.text(g, client.font, Draw.fit(client.font, names[i], colW - 90), cellX + 14, rowY + 8, MUTED);
			String key = keyName(keys[i]);
			int chipW = client.font.width(key) + 14;
			Draw.roundedRect(g, cellX + colW - 10 - chipW, rowY + 3, chipW, 18, 5, 0x1AFFFFFF);
			Draw.centered(g, client.font, key, cellX + colW - 10 - chipW / 2, rowY + 8, TEXT);
		}
		y += ((keys.length + columns - 1) / columns) * 26 + 6;
		Draw.text(g, client.font, Draw.fit(client.font, "In game, Alt + Space / N / B / L / O / R / M / H also work.",
				w - 150), x + 14, y + 8, FAINT);
		int editW = client.font.width("Edit keys") + 26;
		int editX = x + w - 10 - editW;
		boolean editHover = inside(mouseX, mouseY, editX, y + 1, editW, 22);
		Draw.roundedRect(g, editX, y + 1, editW, 22, 11, editHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.centered(g, client.font, "Edit keys", editX + editW / 2, y + 8, TEXT);
		addHit(editX, y + 1, editW, 22, () -> {
			config.save();
			Minecraft.getInstance().gui.setScreen(new KeyBindsScreen(this, Minecraft.getInstance().options));
		});
		y += 34;

		maxScroll = Math.max(0, y + scroll - contentBottom + 14);
		scroll = Mth.clamp(scroll, 0, maxScroll);
	}

	private static int nearest(float[] values, float value) {
		int best = 0;
		for (int i = 1; i < values.length; i++) {
			if (Math.abs(values[i] - value) < Math.abs(values[best] - value)) best = i;
		}
		return best;
	}

	private static int nearestInt(int[] values, int value) {
		int best = 0;
		for (int i = 1; i < values.length; i++) {
			if (Math.abs(values[i] - value) < Math.abs(values[best] - value)) best = i;
		}
		return best;
	}

	private static String keyName(KeyMapping mapping) {
		if (mapping.isUnbound()) return mapping == WaveKeys.LIKE ? "Alt + L" : "Not set";
		return mapping.getTranslatedKeyMessage().getString();
	}

	private boolean settingsHover(int mouseX, int mouseY, int x, int y, int w, int h) {
		return mouseY >= contentTop && mouseY < contentBottom && inside(mouseX, mouseY, x, y, w, h);
	}

	private void settingsLabel(GuiGraphicsExtractor g, Minecraft client, int x, int y, int h, String label,
							   String subtitle, int maxW) {
		if (subtitle == null || subtitle.isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, label, maxW), x + 14, y + (h - 8) / 2, TEXT);
			return;
		}
		Draw.text(g, client.font, Draw.fit(client.font, label, maxW), x + 14, y + h / 2 - 10, TEXT);
		Draw.text(g, client.font, Draw.fit(client.font, subtitle, maxW), x + 14, y + h / 2 + 2, FAINT);
	}

	private int settingsToggle(GuiGraphicsExtractor g, Minecraft client, int x, int w, int y, String label,
							   String subtitle, boolean value, int mouseX, int mouseY, Runnable flip) {
		int h = 40;
		boolean hover = settingsHover(mouseX, mouseY, x, y, w, h);
		if (hover) Draw.roundedRect(g, x, y, w, h, 8, 0x0DFFFFFF);
		int pillW = 32;
		int pillH = 18;
		int pillX = x + w - 14 - pillW;
		int pillY = y + (h - pillH) / 2;
		settingsLabel(g, client, x, y, h, label, subtitle, pillX - x - 30);
		Draw.roundedRect(g, pillX, pillY, pillW, pillH, 9, value ? SPOTIFY : 0x2AFFFFFF);
		Draw.circle(g, pillX + (value ? pillW - 9 : 9), pillY + pillH / 2, 7, value ? 0xFF101014 : 0xFFB4B4BC);
		addHit(x, y, w, h, () -> {
			flip.run();
			WavePlayerClient.CONFIG.save();
		});
		return y + h + 2;
	}

	private int settingsSegmented(GuiGraphicsExtractor g, Minecraft client, int x, int w, int y, String label,
								  String subtitle, List<String> options, int selected, int mouseX, int mouseY,
								  IntConsumer pick) {
		int h = 40;
		int segH = 20;
		int[] widths = new int[options.size()];
		int total = 4;
		for (int i = 0; i < options.size(); i++) {
			widths[i] = Math.max(30, client.font.width(options.get(i)) + 16);
			total += widths[i];
		}
		int controlX = x + w - 14 - total;
		int controlY = y + (h - segH - 4) / 2;
		settingsLabel(g, client, x, y, h, label, subtitle, controlX - x - 30);
		Draw.roundedRect(g, controlX, controlY, total, segH + 4, 12, 0x14FFFFFF);
		int segX = controlX + 2;
		for (int i = 0; i < options.size(); i++) {
			boolean active = i == selected;
			boolean hover = !active && settingsHover(mouseX, mouseY, segX, controlY + 2, widths[i], segH);
			if (active) Draw.roundedRect(g, segX, controlY + 2, widths[i], segH, 10, SPOTIFY);
			else if (hover) Draw.roundedRect(g, segX, controlY + 2, widths[i], segH, 10, 0x1FFFFFFF);
			Draw.centered(g, client.font, options.get(i), segX + widths[i] / 2, controlY + 8,
					active ? PLAY_DARK : hover ? TEXT : MUTED);
			int index = i;
			if (!active) {
				addHit(segX, controlY + 2, widths[i], segH, () -> {
					pick.accept(index);
					WavePlayerClient.CONFIG.save();
				});
			}
			segX += widths[i];
		}
		return y + h + 2;
	}

	private int settingsButtonRow(GuiGraphicsExtractor g, Minecraft client, int x, int w, int y, String label,
								  String subtitle, String button, boolean danger, int mouseX, int mouseY,
								  Runnable action) {
		int h = 40;
		int buttonW = client.font.width(button) + 26;
		int buttonX = x + w - 14 - buttonW;
		int buttonY = y + (h - 22) / 2;
		settingsLabel(g, client, x, y, h, label, subtitle, buttonX - x - 30);
		boolean hover = settingsHover(mouseX, mouseY, buttonX, buttonY, buttonW, 22);
		int background = danger ? (hover ? 0x40FF6B7D : 0x22FF6B7D) : (hover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.roundedRect(g, buttonX, buttonY, buttonW, 22, 11, background);
		Draw.centered(g, client.font, button, buttonX + buttonW / 2, buttonY + 7, danger ? 0xFFFF9AA7 : TEXT);
		addHit(buttonX, buttonY, buttonW, 22, action);
		return y + h + 2;
	}

	private int settingsInfoRow(GuiGraphicsExtractor g, Minecraft client, int x, int w, int y, String label,
								String value) {
		int h = 34;
		String shown = Draw.fit(client.font, value, w / 2);
		settingsLabel(g, client, x, y, h, label, "", w - client.font.width(shown) - 50);
		Draw.text(g, client.font, shown, x + w - 14 - client.font.width(shown), y + (h - 8) / 2, SPOTIFY);
		return y + h + 2;
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		event = UiScale.event(event, uiFactor);
		if (!WavePlayerClient.CONFIG.hasToken()) {
			clickHits(event.x(), event.y());
			return true;
		}
		if (volumeX2 > volumeX1
				&& inside(event.x(), event.y(), volumeX1 - 6, volumeY1 - 8, volumeX2 - volumeX1 + 12, 22)) {
			draggingVolume = true;
			dragVolume = volumeFrom(event.x());
			WavePlayerClient.PLAYER.setVolume(dragVolume);
			return true;
		}
		if (menuTrack != null) {
			clickMenu(event.x(), event.y());
			return true;
		}
		searchFocused = false;
		if (event.button() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			for (int i = contextHits.size() - 1; i >= 0; i--) {
				ContextHit hit = contextHits.get(i);
				if (inside(event.x(), event.y(), hit.x(), hit.y(), hit.w(), hit.h())) {
					openMenu(hit.track(), (int) event.x(), (int) event.y());
					return true;
				}
			}
			return true;
		}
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
		event = UiScale.event(event, uiFactor);
		if (draggingVolume) {
			dragVolume = volumeFrom(event.x());
			WavePlayerClient.PLAYER.setVolume(dragVolume);
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		event = UiScale.event(event, uiFactor);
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
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		mouseX /= uiFactor;
		mouseY /= uiFactor;
		if (menuTrack != null) {
			if (menuPlaylists) menuScroll = Math.max(0, menuScroll - (int) Math.signum(verticalAmount));
			return true;
		}
		if (sidebarW > 0 && inside(mouseX, mouseY, sidebarX, sidebarListTop, sidebarW, sidebarListBottom - sidebarListTop)) {
			sidebarScroll = (int) Mth.clamp(sidebarScroll - verticalAmount * 32, 0, sidebarMaxScroll);
			return true;
		}
		if (inside(mouseX, mouseY, mainX, contentTop, mainW, contentBottom - contentTop)) {
			scroll = (int) Mth.clamp(scroll - verticalAmount * 32, 0, maxScroll);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean charTyped(CharacterEvent event) {
		if (page != Page.SEARCH || !searchFocused) return super.charTyped(event);
		int codepoint = event.codepoint();
		if (codepoint < 32 || codepoint == 127 || query.length() >= 80) return true;
		query += event.codepointAsString();
		searchTypedAt = Util.getMillis();
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		PlayerService player = WavePlayerClient.PLAYER;
		boolean control = (event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0;
		if (menuTrack != null && key == InputConstants.KEY_ESCAPE) {
			if (menuPlaylists) menuPlaylists = false;
			else closeMenu();
			return true;
		}
		if (page == Page.SEARCH && searchFocused && WavePlayerClient.CONFIG.hasToken()) {
			switch (key) {
				case InputConstants.KEY_ESCAPE -> searchFocused = false;
				case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> submitSearch();
				case InputConstants.KEY_BACKSPACE -> {
					if (control) query = "";
					else if (!query.isEmpty()) query = query.substring(0, query.offsetByCodePoints(query.length(), -1));
					searchTypedAt = Util.getMillis();
				}
				case InputConstants.KEY_V -> {
					if (control) {
						String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
						if (clipboard != null) {
							String filtered = clipboard.replaceAll("\\p{Cntrl}", "");
							query = (query + filtered).substring(0, Math.min(80, query.length() + filtered.length()));
							searchTypedAt = Util.getMillis();
						}
					}
				}
				default -> {
				}
			}
			return true;
		}
		if (control && key == InputConstants.KEY_F) {
			openSearch();
			return true;
		}
		if (key == InputConstants.KEY_ESCAPE) {
			if (page != Page.HOME && page != Page.LIBRARY || !history.isEmpty()) {
				goBack();
				return true;
			}
			onClose();
			return true;
		}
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
			case InputConstants.KEY_F -> openSearch();
			case InputConstants.KEY_V -> openDevices();
			case InputConstants.KEY_TAB -> {
				if (page != Page.LIBRARY) goTo(Page.LIBRARY);
				filter = (filter + 1) % 5;
				scroll = 0;
			}
			case InputConstants.KEY_P -> onClose();
			default -> {
				return super.keyPressed(event);
			}
		}
		return true;
	}

	private void addHit(int x, int y, int width, int height, Runnable action) {
		if (contentHits) {
			// Clip to the scrolling viewport so a partly visible card stays clickable on its visible part.
			int top = Math.max(y, contentTop);
			int bottom = Math.min(y + height, contentBottom);
			if (bottom - top < 6) return;
			y = top;
			height = bottom - top;
		}
		hits.add(new Hit(x, y, width, height, action));
	}

	/** A 44px track row counts as interactive as soon as a usable slice of it is on screen. */
	private boolean rowVisible(int rowY) {
		return rowY + 44 > contentTop + 8 && rowY < contentBottom - 8;
	}

	private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private static String titleCase(String value) {
		if (value == null || value.isBlank()) return "Collection";
		String lower = value.toLowerCase();
		return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
	}

	private static List<String> uris(List<Track> tracks) {
		List<String> uris = new ArrayList<>();
		for (Track track : tracks) {
			if (track.uri() != null && !track.uri().isBlank()) uris.add(track.uri());
		}
		return uris;
	}

	private enum Page {
		HOME,
		LIBRARY,
		COLLECTION,
		ARTIST,
		SEARCH,
		SETTINGS,
		QUEUE,
		TOPS
	}

	private record Nav(Page page, int scroll, LibraryItem source) {
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}

	private record ContextHit(int x, int y, int w, int h, Track track) {
	}

	private record MenuItem(String label, Runnable action, boolean keepOpen, int color) {
	}
}
