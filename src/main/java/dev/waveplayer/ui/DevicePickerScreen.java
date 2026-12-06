package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Device;
import dev.waveplayer.spotify.Playback;
import dev.waveplayer.spotify.PlayerService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

public final class DevicePickerScreen extends Screen {
	private final Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private float uiFactor = 1f;
	private int uiWidth;
	private int uiHeight;
	private int scroll;
	private int maxScroll;
	private int listX;
	private int listTop;
	private int listWidth;
	private int listBottom;

	public DevicePickerScreen(Screen parent) {
		super(Component.literal("Playback device"));
		this.parent = parent;
		WavePlayerClient.PLAYER.loadDevices();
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

		Draw.albumBackground(g, palette, width, height,
				WavePlayerClient.CONFIG.animateBackground, WavePlayerClient.CONFIG.reducedMotion);
		g.fill(0, 0, width, height, 0xB8000000);
		hits.clear();

		int panelWidth = Math.min(520, width - 36);
		int panelHeight = Math.min(440, height - 28);
		int x = (width - panelWidth) / 2;
		int y = (height - panelHeight) / 2;
		Draw.shadow(g, x, y, panelWidth, panelHeight, 24);
		Draw.roundedGradient(g, x, y, panelWidth, panelHeight, 24, 0xF41B1B22, 0xFA0C0C10);

		Draw.scaledText(g, client.font, "PLAYBACK DEVICE", x + 26, y + 22, 1.55f, 0xFFFFFFFF, false);
		Draw.text(g, client.font, "Choose where Spotify plays", x + 26, y + 46, 0x55FFFFFF);

		int closeX = x + panelWidth - 24;
		int closeY = y + 26;
		boolean closeHover = inside(mouseX, mouseY, closeX - 12, closeY - 10, 24, 24);
		Draw.circle(g, closeX, closeY, 13, closeHover ? 0x38FFFFFF : 0x20FFFFFF);
		Draw.close(g, closeX - 6, closeY - 6, 12, closeHover ? 0xFFFFFFFF : 0xE6FFFFFF);
		addHit(closeX - 12, closeY - 10, 24, 24, this::onClose);

		listX = x + 22;
		listTop = y + 78;
		listWidth = panelWidth - 44;
		listBottom = y + panelHeight - 66;

		List<Device> devices = player.devices();
		int available = Math.max(30, listBottom - listTop);
		if (player.devicesLoading() && devices.isEmpty()) {
			long millis = Util.getMillis();
			int dots = (int) ((millis / 360L) % 4);
			Draw.centered(g, client.font, "Looking for devices" + ".".repeat(dots),
					listX + listWidth / 2, listTop + available / 2, 0x88FFFFFF);
		} else if (!player.devicesMessage().isBlank() && devices.isEmpty()) {
			Draw.centered(g, client.font, Draw.fit(client.font, player.devicesMessage(), listWidth - 20),
					listX + listWidth / 2, listTop + available / 2 - 8, 0x99FFFFFF);
			Draw.centered(g, client.font, "Open Spotify on your phone, computer or TV.",
					listX + listWidth / 2, listTop + available / 2 + 8, 0x55FFFFFF);
		} else {
			int rowHeight = 50;
			maxScroll = Math.max(0, devices.size() * (rowHeight + 6) - available);
			scroll = Mth.clamp(scroll, 0, maxScroll);
			g.enableScissor(listX, listTop, listX + listWidth, listBottom);
			int rowY = listTop + 2 - scroll;
			for (Device device : devices) {
				boolean visible = rowY >= listTop && rowY + rowHeight <= listBottom;
				if (rowY + rowHeight >= listTop && rowY <= listBottom) {
					drawDevice(g, client, player, device, palette, listX, rowY, listWidth, rowHeight,
							mouseX, mouseY, visible);
				}
				rowY += rowHeight + 6;
			}
			g.disableScissor();
			if (maxScroll > 0) {
				int barX = listX + listWidth - 2;
				int barHeight = listBottom - listTop;
				Draw.roundedRect(g, barX, listTop, 3, barHeight, 1, 0x22FFFFFF);
				int thumbHeight = Math.max(22, Math.round(barHeight * (barHeight / (float) (barHeight + maxScroll))));
				int thumbY = listTop + Math.round((barHeight - thumbHeight) * (scroll / (float) maxScroll));
				Draw.roundedRect(g, barX, thumbY, 3, thumbHeight, 1, 0x88FFFFFF);
			}
		}

		int refreshW = 104;
		int refreshX = x + 26;
		int refreshY = y + panelHeight - 43;
		boolean refreshHover = inside(mouseX, mouseY, refreshX, refreshY, refreshW, 27);
		Draw.roundedRect(g, refreshX, refreshY, refreshW, 27, 8, refreshHover ? 0x33FFFFFF : 0x1CFFFFFF);
		Draw.centered(g, client.font, "REFRESH", refreshX + refreshW / 2, refreshY + 10, 0xDDDDDD);
		addHit(refreshX, refreshY, refreshW, 27, player::loadDevices);

		Draw.text(g, client.font, "Spotify Connect  ·  audio stays in your Spotify app",
				x + 146, refreshY + 9, 0x44FFFFFF);
	}

	private void drawDevice(GuiGraphicsExtractor g, Minecraft client, PlayerService player, Device device,
							Palette palette, int x, int y, int width, int height, int mouseX, int mouseY,
							boolean clickable) {
		boolean hover = clickable && inside(mouseX, mouseY, x, y, width, height);
		if (device.active()) {
			Draw.roundedRect(g, x, y, width, height, 11, Palette.alpha(palette.accent(), 0.13f));
		} else {
			Draw.roundedRect(g, x, y, width, height, 11, hover ? 0x1FFFFFFF : 0x0DFFFFFF);
		}
		int iconX = x + 15;
		int iconY = y + 15;
		Draw.circle(g, iconX + 10, iconY + 10, 16, device.active()
				? Palette.alpha(palette.accent(), 0.22f) : 0x18FFFFFF);
		Draw.speaker(g, iconX + 3, iconY + 2, 14, device.active() ? 0xFFFFFFFF : 0xAAFFFFFF);

		String name = Draw.fit(client.font, device.name(), width - 170);
		Draw.text(g, client.font, name, x + 50, y + 12, 0xFFF2F2F6);
		Draw.text(g, client.font, device.detail(), x + 50, y + 27, 0x77FFFFFF);

		if (device.active()) {
			String active = "ACTIVE";
			int pillW = client.font.width(active) + 14;
			int pillX = x + width - pillW - 14;
			Draw.roundedRect(g, pillX, y + 17, pillW, 17, 8, Palette.alpha(palette.accent(), 0.85f));
			Draw.centered(g, client.font, active, pillX + pillW / 2, y + 22, 0xFF111115);
		} else {
			String use = "USE";
			int pillW = 40;
			int pillX = x + width - pillW - 14;
			Draw.roundedRect(g, pillX, y + 17, pillW, 17, 8, hover ? 0x33FFFFFF : 0x16FFFFFF);
			Draw.centered(g, client.font, use, pillX + pillW / 2, y + 22, 0xCCFFFFFF);
		}

		if (clickable) {
			addHit(x, y, width, height, () -> {
				player.selectDevice(device);
				onClose();
			});
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		event = UiScale.event(event, uiFactor);
		clickHits(event.x(), event.y());
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		mouseX /= uiFactor;
		mouseY /= uiFactor;
		if (inside(mouseX, mouseY, listX, listTop, listWidth, listBottom - listTop)) {
			scroll = Mth.clamp(scroll - (int) Math.round(verticalAmount * 42), 0, maxScroll);
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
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

	private void addHit(int x, int y, int width, int height, Runnable action) {
		hits.add(new Hit(x, y, width, height, action));
	}

	private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}
}
