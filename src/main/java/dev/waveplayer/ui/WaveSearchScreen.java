package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.LibraryItem;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.SearchItem;
import dev.waveplayer.spotify.SearchResults;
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

public final class WaveSearchScreen extends Screen {
	private final Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private String query;
	private boolean focused;
	private int scroll;
	private int maxScroll;
	private int contentX;
	private int contentTop;
	private int contentBottom;
	private int contentWidth;
	private int fieldX;
	private int fieldY;
	private int fieldW;
	private int fieldH;

	public WaveSearchScreen(Screen parent) {
		super(Component.literal("Search Spotify"));
		this.parent = parent;
		this.query = WavePlayerClient.PLAYER.searchQuery();
		this.focused = this.query.isBlank();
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
		Minecraft.getInstance().gui.setScreen(parent);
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

		Draw.albumBackground(g, palette, width, height,
				WavePlayerClient.CONFIG.animateBackground, WavePlayerClient.CONFIG.reducedMotion);
		hits.clear();

		int margin = Mth.clamp(width / 20, 20, 58);
		int headerY = 22;
		boolean backHover = inside(mouseX, mouseY, margin - 11, headerY - 9, 24, 24);
		Draw.circle(g, margin, headerY, 13, backHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.back(g, margin - 7, headerY - 7, 14, backHover ? 0xFFFFFFFF : 0xE6FFFFFF);
		addHit(margin - 11, headerY - 9, 24, 24, this::onClose);

		Draw.scaledText(g, client.font, "SEARCH", margin + 28, headerY - 7, 1.45f, 0xFFF7F7FA, false);
		if (width >= 620) {
			Draw.text(g, client.font, "SPOTIFY FOR MINECRAFT", margin + 125, headerY - 2, 0x55FFFFFF);
		}

		String device = playback.deviceName();
		String deviceLabel = device.isBlank() ? "NO ACTIVE DEVICE" : device.toUpperCase();
		String shownDevice = Draw.fit(client.font, deviceLabel,
				Math.max(70, Math.min(190, width - margin * 2 - 300)));
		int deviceX = width - margin - client.font.width(shownDevice);
		boolean deviceHover = inside(mouseX, mouseY, deviceX - 7, headerY - 9, client.font.width(shownDevice) + 14, 20);
		Draw.text(g, client.font, shownDevice, deviceX, headerY - 2,
				deviceHover ? 0xFFFFFFFF : (device.isBlank() ? 0x99FFFFFF : 0x77FFFFFF));
		addHit(deviceX - 7, headerY - 9, client.font.width(shownDevice) + 14, 20, this::openDevices);

		int boxY = headerY + 38;
		int boxH = 42;
		int buttonW = 88;
		int gap = 10;
		int boxW = Math.max(140, width - margin * 2 - buttonW - gap);
		int boxX = margin;
		fieldX = boxX;
		fieldY = boxY;
		fieldW = boxW;
		fieldH = boxH;
		boolean fieldHover = inside(mouseX, mouseY, boxX, boxY, boxW, boxH);
		Draw.roundedRect(g, boxX, boxY, boxW, boxH, 12,
				focused ? Palette.alpha(palette.accent(), 0.13f) : (fieldHover ? 0x22FFFFFF : 0x14FFFFFF));
		Draw.search(g, boxX + 15, boxY + 13, 16, focused ? 0xE6FFFFFF : 0x77FFFFFF);
		String visible = query.isBlank() ? "Search songs, podcasts, albums, artists..." : query;
		String shown = Draw.fit(client.font, visible, boxW - 58);
		Draw.text(g, client.font, shown, boxX + 42, boxY + 16, query.isBlank() ? 0x55FFFFFF : 0xFFF4F4F8);
		if (focused && Util.getMillis() % 1_000L < 520L) {
			int cursorX = boxX + 42 + client.font.width(shown) + 1;
			g.fill(cursorX, boxY + 13, cursorX + 1, boxY + 29, Palette.alpha(palette.accent(), 0.9f));
		}

		int buttonX = boxX + boxW + gap;
		boolean buttonHover = inside(mouseX, mouseY, buttonX, boxY, buttonW, boxH);
		Draw.roundedRect(g, buttonX, boxY, buttonW, boxH, 12,
				Palette.alpha(palette.accent(), buttonHover ? 1f : 0.82f));
		Draw.centered(g, client.font, "SEARCH", buttonX + buttonW / 2, boxY + 17, 0xFF111115);
		addHit(buttonX, boxY, buttonW, boxH, this::submitSearch);

		contentX = margin;
		contentTop = boxY + boxH + 26;
		contentBottom = height - 30;
		contentWidth = width - margin * 2;
		drawResults(g, client, player, palette, mouseX, mouseY);

		String message = player.message();
		if (!message.isBlank()) {
			Draw.text(g, client.font, Draw.fit(client.font, message, contentWidth - 220),
					contentX, height - 21, Palette.alpha(palette.accent(), 0.9f));
		}
		Draw.text(g, client.font, "ENTER to search  ·  ESC to go back", width - margin - 186,
				height - 21, 0x55FFFFFF);
	}

	private void drawResults(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Palette palette,
							 int mouseX, int mouseY) {
		SearchResults results = player.searchResults();
		int available = Math.max(40, contentBottom - contentTop);
		if (player.searchLoading()) {
			maxScroll = 0;
			scroll = 0;
			long millis = Util.getMillis();
			int dots = (int) ((millis / 360L) % 4);
			Draw.centered(g, client.font, "Searching" + ".".repeat(dots), contentX + contentWidth / 2,
					contentTop + available / 2, 0x88FFFFFF);
			return;
		}
		if (!player.searchMessage().isBlank()) {
			maxScroll = 0;
			scroll = 0;
			Draw.centered(g, client.font, Draw.fit(client.font, player.searchMessage(), contentWidth - 20),
					contentX + contentWidth / 2, contentTop + available / 2, 0x99FFFFFF);
			return;
		}
		if (results.isEmpty()) {
			maxScroll = 0;
			scroll = 0;
			String title = results.query().isBlank() ? "Find something to play" : "No results";
			String subtitle = results.query().isBlank()
					? "Search songs, podcasts, albums, artists and playlists."
					: "Try another spelling or a shorter query.";
			Draw.centered(g, client.font, title, contentX + contentWidth / 2,
					contentTop + available / 2 - 12, 0xCCFFFFFF);
			Draw.centered(g, client.font, subtitle, contentX + contentWidth / 2,
					contentTop + available / 2 + 4, 0x66FFFFFF);
			return;
		}

		int rowHeight = 38;
		int rowGap = 6;
		int sectionHeight = 23;
		int total = 0;
		SearchItem.Kind previous = null;
		for (SearchItem item : results.items()) {
			if (item.kind() != previous) {
				total += sectionHeight;
				previous = item.kind();
			}
			total += rowHeight + rowGap;
		}
		maxScroll = Math.max(0, total - available);
		scroll = Mth.clamp(scroll, 0, maxScroll);

		g.enableScissor(contentX, contentTop, contentX + contentWidth, contentBottom);
		int cursorY = contentTop + 2 - scroll;
		previous = null;
		for (SearchItem item : results.items()) {
			if (item.kind() != previous) {
				if (cursorY + sectionHeight > contentTop && cursorY < contentBottom) {
					drawSection(g, client, item.kind(), cursorY, palette);
				}
				cursorY += sectionHeight;
				previous = item.kind();
			}
			boolean fullyVisible = cursorY >= contentTop && cursorY + rowHeight <= contentBottom;
			if (cursorY + rowHeight >= contentTop && cursorY <= contentBottom) {
				drawRow(g, client, player, item, palette, cursorY, rowHeight, mouseX, mouseY, fullyVisible);
			}
			cursorY += rowHeight + rowGap;
		}
		g.disableScissor();

		if (maxScroll > 0) {
			int trackX = contentX + contentWidth - 3;
			int height = contentBottom - contentTop;
			Draw.roundedRect(g, trackX, contentTop, 3, height, 1, 0x22FFFFFF);
			int thumbHeight = Math.max(24, Math.round(height * (height / (float) (height + maxScroll))));
			int thumbY = contentTop + Math.round((height - thumbHeight) * (scroll / (float) maxScroll));
			Draw.roundedRect(g, trackX, thumbY, 3, thumbHeight, 1, 0x88FFFFFF);
		}
	}

	private void drawSection(GuiGraphicsExtractor g, Minecraft client, SearchItem.Kind kind, int y, Palette palette) {
		String label = kind.section();
		Draw.text(g, client.font, label, contentX, y + 6, 0x77FFFFFF);
		int lineX = contentX + client.font.width(label) + 10;
		g.fill(lineX, y + 11, contentX + contentWidth, y + 12, 0x18FFFFFF);
	}

	private void drawRow(GuiGraphicsExtractor g, Minecraft client, PlayerService player, SearchItem item,
						 Palette palette, int y, int height, int mouseX, int mouseY, boolean clickable) {
		boolean hover = clickable && inside(mouseX, mouseY, contentX, y, contentWidth, height);
		if (hover) {
			Draw.roundedRect(g, contentX, y, contentWidth, height, 9, 0x18FFFFFF);
		}
		int artSize = 30;
		int artX = contentX + 4;
		int artY = y + 4;
		ArtCache.Art art = WavePlayerClient.ART.get(item.artUrl());
		if (art != null) Draw.art(g, art.coverId(), artSize, artX, artY);
		else Draw.artPlaceholder(g, artX, artY, artSize, 7, palette);

		int textX = contentX + 44;
		int right = contentX + contentWidth - 8;
		int reserve = item.track() ? 132 : 68;
		Draw.text(g, client.font, Draw.fit(client.font, item.title(), contentWidth - 44 - reserve),
				textX, y + 7, 0xFFF2F2F6);
		Draw.text(g, client.font, Draw.fit(client.font, item.subtitle(), contentWidth - 44 - reserve),
				textX, y + 20, 0x88FFFFFF);

		if (item.explicit()) {
			int badgeX = textX + Math.min(client.font.width(item.title()), contentWidth - 44 - reserve) + 6;
			Draw.roundedRect(g, badgeX, y + 7, 9, 9, 2, 0x33FFFFFF);
			Draw.centered(g, client.font, "E", badgeX + 4, y + 8, 0xAAFFFFFF);
		}

		if (item.track()) {
			String duration = Draw.time(item.durationMs());
			Draw.text(g, client.font, duration, right - 64 - client.font.width(duration), y + 14, 0x66FFFFFF);
			int queueX = right - 54;
			int queueY = y + 9;
			boolean queueHover = clickable && inside(mouseX, mouseY, queueX, queueY, 54, 20);
			Draw.roundedRect(g, queueX, queueY, 54, 20, 7, queueHover ? 0x2FFFFFFF : 0x14FFFFFF);
			Draw.plus(g, queueX + 6, queueY + 6, 8, queueHover ? 0xFFFFFFFF : 0xAAFFFFFF);
			Draw.text(g, client.font, "QUEUE", queueX + 19, queueY + 6, queueHover ? 0xE6FFFFFF : 0x88FFFFFF);
			if (clickable) {
				addHit(contentX, y, contentWidth, height, () -> play(player, item));
				addHit(queueX, queueY, 54, 20, () -> player.addToQueue(item.uri()));
			}
		} else {
			int actionX = right - 54;
			boolean actionHover = clickable && inside(mouseX, mouseY, actionX, y + 9, 54, 20);
			Draw.roundedRect(g, actionX, y + 9, 54, 20, 7, actionHover ? 0x2FFFFFFF : 0x14FFFFFF);
			Draw.play(g, actionX + 8, y + 14, 8, actionHover ? 0xFFFFFFFF : 0xAAFFFFFF);
			Draw.text(g, client.font, "PLAY", actionX + 21, y + 15, actionHover ? 0xE6FFFFFF : 0x88FFFFFF);
			if (clickable && item.kind() == SearchItem.Kind.ARTIST) {
				addHit(contentX, y, contentWidth, height, () -> openArtist(item));
				addHit(actionX, y + 9, 54, 20, () -> play(player, item));
			} else if (clickable) {
				addHit(contentX, y, contentWidth, height, () -> play(player, item));
			}
		}
	}

	private void openArtist(SearchItem item) {
		String uri = item.uri() == null ? "" : item.uri();
		String id = uri.startsWith("spotify:artist:") ? uri.substring("spotify:artist:".length()) : "";
		if (id.isBlank()) return;
		SpotifyAppScreen app = parent instanceof SpotifyAppScreen screen ? screen : new SpotifyAppScreen();
		app.openArtist(new LibraryItem(LibraryItem.Kind.ARTIST, id, uri, item.title(), "Artist", item.artUrl()));
		Minecraft.getInstance().gui.setScreen(app);
	}

	private static void play(PlayerService player, SearchItem item) {
		player.playUri(item.uri(), item.context());
	}

	private void submitSearch() {
		String q = query.trim();
		if (q.isBlank()) {
			WavePlayerClient.PLAYER.clearSearch();
			return;
		}
		query = q;
		scroll = 0;
		WavePlayerClient.PLAYER.search(q);
	}

	private void openDevices() {
		Minecraft.getInstance().gui.setScreen(new DevicePickerScreen(this));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mouseX = event.x();
		double mouseY = event.y();
		if (inside(mouseX, mouseY, fieldX, fieldY, fieldW, fieldH)) {
			focused = true;
			return true;
		}
		focused = false;
		clickHits(mouseX, mouseY);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (inside(mouseX, mouseY, contentX, contentTop, contentWidth, contentBottom - contentTop)) {
			scroll = Mth.clamp(scroll - (int) Math.round(verticalAmount * 42), 0, maxScroll);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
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
	public boolean charTyped(CharacterEvent event) {
		if (!focused) return super.charTyped(event);
		String typed = event.codepointAsString();
		if (typed.isEmpty() || query.length() >= 80) return true;
		int codepoint = event.codepoint();
		if (codepoint < 32 || codepoint == 127) return true;
		query += typed;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		int key = event.key();
		if (key == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		if (focused) {
			if (key == InputConstants.KEY_RETURN || key == InputConstants.KEY_NUMPADENTER) {
				submitSearch();
				return true;
			}
			if (key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
				if (!query.isEmpty()) query = query.substring(0, query.length() - 1);
				return true;
			}
			if ((event.modifiers() & GLFW.GLFW_MOD_CONTROL) != 0 && key == InputConstants.KEY_V) {
				String clipboard = Minecraft.getInstance().keyboardHandler.getClipboard();
				if (clipboard != null) {
					String filtered = clipboard.replaceAll("[\\p{Cntrl}]", "");
					query = (query + filtered).substring(0, Math.min(80, query.length() + filtered.length()));
				}
				return true;
			}
			return true;
		}
		return super.keyPressed(event);
	}

	private void addHit(int x, int y, int width, int height, Runnable action) {
		hits.add(new Hit(x, y, width, height, action));
	}

	private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}
}
