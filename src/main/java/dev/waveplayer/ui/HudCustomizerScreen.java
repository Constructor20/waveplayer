package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.InputConstants;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.media.Palette;
import dev.waveplayer.spotify.Playback;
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
import java.util.function.IntConsumer;

public final class HudCustomizerScreen extends Screen {
	private static final String[] ANCHORS = {
			"top_left", "top_center", "top_right",
			"middle_left", "center", "middle_right",
			"bottom_left", "bottom_center", "bottom_right"
	};
	private static final String[] ANCHOR_LABELS = {
			"TL", "TC", "TR", "ML", "C", "MR", "BL", "BC", "BR"
	};
	private static final String[] TABS = {"LAYOUT", "STYLE", "CONTENT", "BEHAVIOR", "PRESETS"};
	private static final int[] ACCENTS = {
			0xFF1ED760, 0xFF4DA3FF, 0xFFFF5C8A, 0xFFFFA23A,
			0xFFB05CFF, 0xFF00D4C8, 0xFFFFD84D, 0xFFFFFFFF
	};
	private final Screen parent;
	private final List<Hit> hits = new ArrayList<>();
	private final List<SliderControl> sliders = new ArrayList<>();
	private int tab;
	private boolean draggingCard;
	private boolean draggingResize;
	private boolean draggingSlider;
	private double dragStartX;
	private double dragStartY;
	private int startRectX;
	private int startRectY;
	private int startWidth;
	private int startHeight;
	private SliderControl activeSlider;
	private String status = "";
	private long statusUntil;

	public HudCustomizerScreen(Screen parent) {
		super(Component.literal("Mini player layout"));
		this.parent = parent;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		WavePlayerClient.CONFIG.save();
		Minecraft.getInstance().gui.setScreen(parent);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		Minecraft client = Minecraft.getInstance();
		Playback playback = WavePlayerClient.PLAYER.playback();
		ArtCache.Art art = WavePlayerClient.ART.get(playback.track().artUrl());
		Palette palette = art == null ? Palette.FALLBACK : art.palette();
		WaveConfig config = WavePlayerClient.CONFIG;
		hits.clear();
		sliders.clear();

		g.fill(0, 0, g.guiWidth(), g.guiHeight(), 0xC8000000);
		int pw = Math.min(760, g.guiWidth() - 24);
		int ph = Math.min(640, g.guiHeight() - 24);
		int px = (g.guiWidth() - pw) / 2;
		int py = (g.guiHeight() - ph) / 2;
		Draw.shadow(g, px, py, pw, ph, 24);
		Draw.roundedGradient(g, px, py, pw, ph, 24, 0xF51C1C23, 0xFA0B0B0F);

		WaveHud.drawConfigured(g, g.guiWidth(), g.guiHeight(), playback);
		WaveHud.HudRect rect = WaveHud.bounds(g.guiWidth(), g.guiHeight());
		Draw.roundedOutline(g, rect.x() - 2, rect.y() - 2, rect.width() + 4, rect.height() + 4, 22,
				Palette.alpha(accent(palette, config), 0.72f));
		int handleX = rect.x() + rect.width() - 15;
		int handleY = rect.y() + rect.height() - 15;
		Draw.roundedRect(g, handleX, handleY, 11, 11, 4, Palette.alpha(accent(palette, config), 0.9f));
		g.fill(handleX + 3, handleY + 6, handleX + 8, handleY + 7, 0x88111116);
		g.fill(handleX + 6, handleY + 3, handleX + 7, handleY + 8, 0x88111116);

		int contentX = px + 24;
		int contentW = pw - 48;
		Draw.scaledText(g, client.font, "MINI PLAYER", contentX, py + 18, 1.55f, 0xFFFFFFFF, false);
		Draw.text(g, client.font, "LAYOUT", contentX + client.font.width("MINI PLAYER") + 20, py + 29,
				Palette.alpha(accent(palette, config), 0.9f));
		Draw.text(g, client.font, "Drag the card, resize from the corner, or use the tabs.", contentX,
				py + 48, 0x66FFFFFF);

		int tabY = py + 70;
		int tabW = (contentW - 4 * 6) / 5;
		for (int i = 0; i < TABS.length; i++) {
			int tx = contentX + i * (tabW + 6);
			boolean active = tab == i;
			boolean hover = inside(mouseX, mouseY, tx, tabY, tabW, 26);
			Draw.roundedRect(g, tx, tabY, tabW, 26, 8,
					active ? Palette.alpha(accent(palette, config), 0.9f) : hover ? 0x28FFFFFF : 0x14FFFFFF);
			Draw.centered(g, client.font, TABS[i], tx + tabW / 2, tabY + 9,
					active ? 0xFF121217 : hover ? 0xFFFFFFFF : 0x88FFFFFF);
			int index = i;
			addHit(tx, tabY, tabW, 26, () -> tab = index);
		}

		int contentY = py + 110;
		switch (tab) {
			case 1 -> drawStyleTab(g, client, config, palette, contentX, contentY, contentW, mouseX, mouseY);
			case 2 -> drawContentTab(g, client, config, palette, contentX, contentY, contentW, mouseX, mouseY);
			case 3 -> drawBehaviorTab(g, client, config, palette, contentX, contentY, contentW, mouseX, mouseY);
			case 4 -> drawPresetsTab(g, client, config, palette, contentX, contentY, contentW, mouseX, mouseY);
			default -> drawLayoutTab(g, client, config, palette, contentX, contentY, contentW, mouseX, mouseY);
		}

		int footerY = py + ph - 42;
		int doneW = 110;
		int doneX = px + pw - 24 - doneW;
		boolean doneHover = inside(mouseX, mouseY, doneX, footerY, doneW, 28);
		Draw.roundedRect(g, doneX, footerY, doneW, 28, 9,
				doneHover ? Palette.alpha(accent(palette, config), 1f)
						: Palette.alpha(accent(palette, config), 0.82f));
		Draw.centered(g, client.font, "DONE", doneX + doneW / 2, footerY + 10, 0xFF111115);
		addHit(doneX, footerY, doneW, 28, this::onClose);
		Draw.text(g, client.font, "Esc saves and returns", contentX, footerY + 10, 0x44FFFFFF);
		if (!status.isBlank() && Util.getMillis() < statusUntil) {
			Draw.text(g, client.font, status, contentX + 140, footerY + 10,
					Palette.alpha(accent(palette, config), 0.9f));
		}
	}

	private void drawLayoutTab(GuiGraphicsExtractor g, Minecraft client, WaveConfig config, Palette palette,
							   int contentX, int contentY, int contentW, int mouseX, int mouseY) {
		int leftW = Math.min(300, contentW / 2 - 12);
		int rightX = contentX + leftW + 24;
		int rightW = contentX + contentW - rightX;
		Draw.text(g, client.font, "ANCHOR", contentX, contentY, 0x77FFFFFF);
		int y = contentY + 16;
		int cellW = (leftW - 12) / 3;
		int cellH = 30;
		for (int i = 0; i < ANCHORS.length; i++) {
			int col = i % 3;
			int row = i / 3;
			int bx = contentX + col * (cellW + 6);
			int by = y + row * (cellH + 6);
			boolean active = ANCHORS[i].equals(currentAnchor());
			boolean hover = inside(mouseX, mouseY, bx, by, cellW, cellH);
			Draw.roundedRect(g, bx, by, cellW, cellH, 8,
					active ? Palette.alpha(accent(palette, config), 0.88f) : hover ? 0x2CFFFFFF : 0x18FFFFFF);
			Draw.centered(g, client.font, ANCHOR_LABELS[i], bx + cellW / 2, by + 11,
					active ? 0xFF121217 : hover ? 0xFFFFFFFF : 0x99FFFFFF);
			String anchor = ANCHORS[i];
			addHit(bx, by, cellW, cellH, () -> setAnchor(anchor));
		}
		y += 3 * (cellH + 6) + 10;

		int bw = (leftW - 8) / 2;
		button(g, client, config.hudDetailed ? "STYLE: DETAILED" : "STYLE: COMPACT", contentX, y, bw, 30,
				palette, mouseX, mouseY, () -> {
					config.hudDetailed = !config.hudDetailed;
					clampSizes(config);
				});
		button(g, client, config.showHud ? "ON IN GAME" : "HIDDEN", contentX + bw + 8, y, bw, 30,
				palette, mouseX, mouseY, () -> config.showHud = !config.showHud);
		y += 38;
		button(g, client, "RESET ALL", contentX, y, leftW, 30, palette, mouseX, mouseY, this::reset);
		y += 40;
		Draw.text(g, client.font, "Drag the card to move it.", contentX, y, 0x66FFFFFF);
		Draw.text(g, client.font, "Corner handle resizes. Arrows nudge.", contentX, y + 13, 0x44FFFFFF);

		int sy = contentY;
		boolean detailed = config.hudDetailed;
		slider(g, client, "Width", detailed ? config.hudWidth : config.hudCompactWidth,
				detailed ? 220 : 220, 720, rightX, sy, rightW, mouseX, mouseY, value -> {
					if (config.hudDetailed) config.hudWidth = value;
					else config.hudCompactWidth = value;
				});
		sy += 38;
		slider(g, client, "Height", detailed ? config.hudHeight : config.hudCompactHeight,
				detailed ? 96 : 64, detailed ? 260 : 180, rightX, sy, rightW, mouseX, mouseY, value -> {
					if (config.hudDetailed) config.hudHeight = value;
					else config.hudCompactHeight = value;
				});
		sy += 38;
		slider(g, client, "Offset X", detailed ? config.hudOffsetX : config.hudCompactOffsetX,
				-400, 400, rightX, sy, rightW, mouseX, mouseY, value -> {
					if (config.hudDetailed) config.hudOffsetX = value;
					else config.hudCompactOffsetX = value;
				});
		sy += 38;
		slider(g, client, "Offset Y", detailed ? config.hudOffsetY : config.hudCompactOffsetY,
				-400, 400, rightX, sy, rightW, mouseX, mouseY, value -> {
					if (config.hudDetailed) config.hudOffsetY = value;
					else config.hudCompactOffsetY = value;
				});
		sy += 38;
		slider(g, client, "Opacity", Math.round((detailed ? config.hudOpacity : config.hudCompactOpacity) * 100f),
				5, 100, rightX, sy, rightW, mouseX, mouseY, value -> {
					if (config.hudDetailed) config.hudOpacity = value / 100f;
					else config.hudCompactOpacity = value / 100f;
				});
	}

	private void drawStyleTab(GuiGraphicsExtractor g, Minecraft client, WaveConfig config, Palette palette,
							  int contentX, int contentY, int contentW, int mouseX, int mouseY) {
		int colW = (contentW - 20) / 2;
		int rightX = contentX + colW + 20;
		int y = contentY;
		slider(g, client, "Corner radius", config.hudRadius, 0, 40, contentX, y, colW, mouseX, mouseY,
				value -> config.hudRadius = value);
		y += 38;
		slider(g, client, "Background opacity", Math.round(config.hudBackgroundOpacity * 100f), 10, 100,
				contentX, y, colW, mouseX, mouseY, value -> config.hudBackgroundOpacity = value / 100f);
		y += 38;
		slider(g, client, "Text scale", Math.round(config.hudTextScale * 100f), 75, 150,
				contentX, y, colW, mouseX, mouseY, value -> config.hudTextScale = value / 100f);

		int ry = contentY;
		cycleRow(g, client, "Theme", "LIGHT".equalsIgnoreCase(config.hudTheme) ? "LIGHT" : "DARK",
				rightX, ry, colW, mouseX, mouseY, () -> config.hudTheme = lightTheme(config) ? "dark" : "light");
		ry += 34;
		cycleRow(g, client, "Accent", "custom".equals(config.hudAccentMode) ? "CUSTOM" : "ALBUM",
				rightX, ry, colW, mouseX, mouseY,
				() -> config.hudAccentMode = "custom".equals(config.hudAccentMode) ? "album" : "custom");
		ry += 34;
		cycleRow(g, client, "Artwork", "right".equals(config.hudArtSide) ? "RIGHT" : "LEFT",
				rightX, ry, colW, mouseX, mouseY,
				() -> config.hudArtSide = "right".equals(config.hudArtSide) ? "left" : "right");
		ry += 34;
		cycleRow(g, client, "Progress", progressLabel(config.hudProgressStyle), rightX, ry, colW,
				mouseX, mouseY, () -> config.hudProgressStyle = nextProgress(config.hudProgressStyle));
		ry += 42;

		Draw.text(g, client.font, "CUSTOM ACCENT", rightX, ry, 0x66FFFFFF);
		ry += 16;
		for (int i = 0; i < ACCENTS.length; i++) {
			int swatchX = rightX + i * 28;
			int color = ACCENTS[i];
			boolean selected = "custom".equals(config.hudAccentMode) && config.hudAccentColor == color;
			boolean hover = inside(mouseX, mouseY, swatchX, ry, 22, 22);
			Draw.roundedRect(g, swatchX, ry, 22, 22, 7, color);
			if (selected || hover) {
				Draw.roundedOutline(g, swatchX - 2, ry - 2, 26, 26, 9,
						selected ? 0xFFFFFFFF : 0x66FFFFFF);
			}
			addHit(swatchX, ry, 22, 22, () -> {
				config.hudAccentMode = "custom";
				config.hudAccentColor = color;
			});
		}
	}

	private void drawContentTab(GuiGraphicsExtractor g, Minecraft client, WaveConfig config, Palette palette,
								int contentX, int contentY, int contentW, int mouseX, int mouseY) {
		int colW = (contentW - 16) / 2;
		int rightX = contentX + colW + 16;
		int y = contentY;
		toggleRow(g, client, "Artwork", config.hudShowArtwork, contentX, y, colW, palette, mouseX, mouseY,
				() -> config.hudShowArtwork = !config.hudShowArtwork);
		y += 34;
		toggleRow(g, client, "Progress", config.hudShowProgress, contentX, y, colW, palette, mouseX, mouseY,
				() -> config.hudShowProgress = !config.hudShowProgress);
		y += 34;
		toggleRow(g, client, "Times", config.hudShowTimes, contentX, y, colW, palette, mouseX, mouseY,
				() -> config.hudShowTimes = !config.hudShowTimes);
		y += 34;
		toggleRow(g, client, "Controls", config.hudShowControls, contentX, y, colW, palette, mouseX, mouseY,
				() -> config.hudShowControls = !config.hudShowControls);

		int ry = contentY;
		toggleRow(g, client, "Like button", config.hudShowLike, rightX, ry, colW, palette, mouseX, mouseY,
				() -> config.hudShowLike = !config.hudShowLike);
		ry += 34;
		toggleRow(g, client, "Up Next", config.hudShowUpNext, rightX, ry, colW, palette, mouseX, mouseY,
				() -> config.hudShowUpNext = !config.hudShowUpNext);
		ry += 34;
		toggleRow(g, client, "Logo", config.hudShowLogo, rightX, ry, colW, palette, mouseX, mouseY,
				() -> config.hudShowLogo = !config.hudShowLogo);
		ry += 34;
		cycleRow(g, client, "Progress style", progressLabel(config.hudProgressStyle), rightX, ry, colW,
				mouseX, mouseY, () -> config.hudProgressStyle = nextProgress(config.hudProgressStyle));
	}

	private void drawBehaviorTab(GuiGraphicsExtractor g, Minecraft client, WaveConfig config, Palette palette,
								 int contentX, int contentY, int contentW, int mouseX, int mouseY) {
		int colW = (contentW - 16) / 2;
		int rightX = contentX + colW + 16;
		int y = contentY;
		toggleRow(g, client, "Hide when paused", config.hudHideWhenPaused, contentX, y, colW, palette,
				mouseX, mouseY, () -> config.hudHideWhenPaused = !config.hudHideWhenPaused);
		y += 34;
		toggleRow(g, client, "Hide in menus", config.hudHideInMenus, contentX, y, colW, palette,
				mouseX, mouseY, () -> config.hudHideInMenus = !config.hudHideInMenus);
		y += 34;
		toggleRow(g, client, "Hide in inventory", config.hudHideInInventory, contentX, y, colW, palette,
				mouseX, mouseY, () -> config.hudHideInInventory = !config.hudHideInInventory);
		y += 34;
		toggleRow(g, client, "Hide in chat", config.hudHideInChat, contentX, y, colW, palette,
				mouseX, mouseY, () -> config.hudHideInChat = !config.hudHideInChat);

		int ry = contentY;
		toggleRow(g, client, "Hide with F1/HUD", config.hudHideWithHud, rightX, ry, colW, palette,
				mouseX, mouseY, () -> config.hudHideWithHud = !config.hudHideWithHud);
		ry += 34;
		toggleRow(g, client, "Fade animation", config.hudAnimate, rightX, ry, colW, palette,
				mouseX, mouseY, () -> config.hudAnimate = !config.hudAnimate);
		ry += 42;
		slider(g, client, "Auto-hide after pause", config.hudAutoHideSeconds, 0, 60, rightX, ry, colW,
				mouseX, mouseY, value -> config.hudAutoHideSeconds = value);
		Draw.text(g, client.font, "0 = never hide", rightX, ry + 22, 0x44FFFFFF);
	}

	private void drawPresetsTab(GuiGraphicsExtractor g, Minecraft client, WaveConfig config, Palette palette,
								int contentX, int contentY, int contentW, int mouseX, int mouseY) {
		int bw = (contentW - 12) / 2;
		actionButton(g, client, "MINIMAL", "Artwork off, compact", contentX, contentY, bw, 42,
				palette, mouseX, mouseY, () -> applyPreset("minimal"));
		actionButton(g, client, "COMPACT", "Small top-right card", contentX + bw + 12, contentY, bw, 42,
				palette, mouseX, mouseY, () -> applyPreset("compact"));
		actionButton(g, client, "DETAILED", "Full card, bottom left", contentX, contentY + 50, bw, 42,
				palette, mouseX, mouseY, () -> applyPreset("detailed"));
		actionButton(g, client, "KARAOKE", "Wide bottom-center card", contentX + bw + 12, contentY + 50, bw, 42,
				palette, mouseX, mouseY, () -> applyPreset("karaoke"));

		int y = contentY + 108;
		actionButton(g, client, "SAVE CUSTOM", "Store current layout", contentX, y, bw, 36,
				palette, mouseX, mouseY, () -> {
					config.hudSavedPreset = config.hudSnapshot();
					setStatus("Custom preset saved");
				});
		actionButton(g, client, "LOAD CUSTOM", config.hudSavedPreset.isBlank() ? "Nothing saved yet" : "Restore saved layout",
				contentX + bw + 12, y, bw, 36, palette, mouseX, mouseY, () -> {
					if (config.hudRestore(config.hudSavedPreset)) setStatus("Custom preset loaded");
					else setStatus("No custom preset");
				});
		y += 44;
		actionButton(g, client, "COPY CONFIG", "To clipboard", contentX, y, bw, 36,
				palette, mouseX, mouseY, () -> {
					Minecraft.getInstance().keyboardHandler.setClipboard(config.hudSnapshot());
					setStatus("Config copied");
				});
		actionButton(g, client, "PASTE CONFIG", "From clipboard", contentX + bw + 12, y, bw, 36,
				palette, mouseX, mouseY, () -> {
					if (config.hudRestore(Minecraft.getInstance().keyboardHandler.getClipboard())) {
						setStatus("Config pasted");
					} else {
						setStatus("Invalid config");
					}
				});
	}

	private void slider(GuiGraphicsExtractor g, Minecraft client, String label, int value, int min, int max,
						int x, int y, int width, int mouseX, int mouseY, IntConsumer setter) {
		Draw.text(g, client.font, label, x, y, 0xD8FFFFFF);
		String valueText = label.equals("Opacity") || label.contains("opacity") || label.equals("Text scale")
				? value + "%" : Integer.toString(value);
		Draw.text(g, client.font, valueText, x + width - client.font.width(valueText), y, 0x88FFFFFF);
		int trackY = y + 17;
		int trackH = 6;
		float progress = max <= min ? 0f : (value - min) / (float) (max - min);
		Draw.progressBar(g, x, trackY, width, trackH, progress, 0x20FFFFFF,
				Palette.alpha(0xFF1ED760, 0.85f));
		sliders.add(new SliderControl(x, trackY - 5, width, 18, min, max, setter));
	}

	private void toggleRow(GuiGraphicsExtractor g, Minecraft client, String label, boolean value, int x, int y,
						   int width, Palette palette, int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, width, 30);
		Draw.roundedRect(g, x, y, width, 30, 8, hover ? 0x24FFFFFF : 0x12FFFFFF);
		Draw.text(g, client.font, label, x + 12, y + 10, 0xD8FFFFFF);
		int pillW = 32;
		int pillH = 16;
		int pillX = x + width - 14 - pillW;
		int pillY = y + 7;
		Draw.roundedRect(g, pillX, pillY, pillW, pillH, 8,
				value ? Palette.alpha(accent(palette, WavePlayerClient.CONFIG), 0.9f) : 0x2AFFFFFF);
		Draw.circle(g, pillX + (value ? pillW - 8 : 8), pillY + pillH / 2, 6,
				value ? 0xFF15151A : 0xCC8A8A94);
		addHit(x, y, width, 30, action);
	}

	private void cycleRow(GuiGraphicsExtractor g, Minecraft client, String label, String value, int x, int y,
						  int width, int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, width, 30);
		Draw.roundedRect(g, x, y, width, 30, 8, hover ? 0x24FFFFFF : 0x12FFFFFF);
		Draw.text(g, client.font, label, x + 12, y + 10, 0xD8FFFFFF);
		int valueWidth = client.font.width(value) + 16;
		int valueX = x + width - 14 - valueWidth;
		Draw.roundedRect(g, valueX, y + 6, valueWidth, 18, 7, 0x18FFFFFF);
		Draw.centered(g, client.font, value, valueX + valueWidth / 2, y + 10, 0x99FFFFFF);
		addHit(x, y, width, 30, action);
	}

	private void button(GuiGraphicsExtractor g, Minecraft client, String label, int x, int y, int width, int height,
						Palette palette, int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, width, height);
		Draw.roundedRect(g, x, y, width, height, 9, hover ? 0x30FFFFFF : 0x1CFFFFFF);
		Draw.centered(g, client.font, label, x + width / 2, y + (height - 8) / 2, 0xD6FFFFFF);
		addHit(x, y, width, height, action);
	}

	private void actionButton(GuiGraphicsExtractor g, Minecraft client, String label, String subtitle, int x, int y,
							  int width, int height, Palette palette, int mouseX, int mouseY, Runnable action) {
		boolean hover = inside(mouseX, mouseY, x, y, width, height);
		Draw.roundedRect(g, x, y, width, height, 10, hover ? 0x2CFFFFFF : 0x16FFFFFF);
		Draw.text(g, client.font, label, x + 14, y + 10, 0xE6FFFFFF);
		Draw.text(g, client.font, subtitle, x + 14, y + 23, 0x55FFFFFF);
		addHit(x, y, width, height, action);
	}

	private void applyPreset(String preset) {
		WaveConfig config = WavePlayerClient.CONFIG;
		switch (preset) {
			case "minimal" -> {
				config.hudDetailed = false;
				config.hudCompactWidth = 300;
				config.hudCompactHeight = 76;
				config.hudCompactCorner = "top_right";
				config.hudCompactOffsetX = 14;
				config.hudCompactOffsetY = 14;
				config.hudCompactOpacity = 0.92f;
				config.hudRadius = 16;
				config.hudBackgroundOpacity = 0.72f;
				config.hudShowArtwork = false;
				config.hudShowProgress = true;
				config.hudShowTimes = false;
				config.hudShowControls = true;
				config.hudShowLike = false;
				config.hudShowUpNext = false;
				config.hudShowLogo = false;
			}
			case "compact" -> {
				config.hudDetailed = false;
				config.hudCompactWidth = 344;
				config.hudCompactHeight = 84;
				config.hudCompactCorner = "top_right";
				config.hudCompactOffsetX = 14;
				config.hudCompactOffsetY = 14;
				config.hudCompactOpacity = 1f;
				config.hudRadius = 19;
				config.hudBackgroundOpacity = 1f;
				config.hudShowArtwork = true;
				config.hudShowProgress = true;
				config.hudShowTimes = true;
				config.hudShowControls = true;
				config.hudShowLike = true;
				config.hudShowUpNext = false;
				config.hudShowLogo = true;
			}
			case "detailed" -> {
				config.hudDetailed = true;
				config.hudWidth = 372;
				config.hudHeight = 132;
				config.hudCorner = "bottom_left";
				config.hudOffsetX = 14;
				config.hudOffsetY = 14;
				config.hudOpacity = 1f;
				config.hudRadius = 21;
				config.hudBackgroundOpacity = 1f;
				config.hudShowArtwork = true;
				config.hudShowProgress = true;
				config.hudShowTimes = true;
				config.hudShowControls = true;
				config.hudShowLike = true;
				config.hudShowUpNext = true;
				config.hudShowLogo = true;
			}
			case "karaoke" -> {
				config.hudDetailed = true;
				config.hudWidth = 520;
				config.hudHeight = 140;
				config.hudCorner = "bottom_center";
				config.hudOffsetX = 0;
				config.hudOffsetY = 18;
				config.hudOpacity = 1f;
				config.hudRadius = 24;
				config.hudBackgroundOpacity = 0.9f;
				config.hudTheme = "dark";
				config.hudAccentMode = "custom";
				config.hudAccentColor = 0xFFFF5C8A;
				config.hudTextScale = 1.1f;
				config.hudShowArtwork = true;
				config.hudShowProgress = true;
				config.hudShowTimes = true;
				config.hudShowControls = true;
				config.hudShowLike = true;
				config.hudShowUpNext = true;
				config.hudShowLogo = true;
			}
			default -> {
			}
		}
		config.hudConfigVersion = 2;
		clampSizes(config);
		setStatus("Preset applied");
	}

	private void reset() {
		WaveConfig config = WavePlayerClient.CONFIG;
		config.hudCorner = "top_right";
		config.hudOffsetX = 14;
		config.hudOffsetY = 14;
		config.hudWidth = 372;
		config.hudHeight = 132;
		config.hudCompactCorner = "top_right";
		config.hudCompactOffsetX = 14;
		config.hudCompactOffsetY = 14;
		config.hudCompactWidth = 344;
		config.hudCompactHeight = 84;
		config.hudOpacity = 1f;
		config.hudCompactOpacity = 1f;
		config.hudRadius = 21;
		config.hudBackgroundOpacity = 1f;
		config.hudAccentMode = "album";
		config.hudAccentColor = 0xFF1ED760;
		config.hudTheme = "dark";
		config.hudTextScale = 1f;
		config.hudProgressStyle = "wave";
		config.hudArtSide = "left";
		config.hudShowArtwork = true;
		config.hudShowProgress = true;
		config.hudShowTimes = true;
		config.hudShowControls = true;
		config.hudShowLike = true;
		config.hudShowUpNext = true;
		config.hudShowLogo = true;
		config.hudHideWhenPaused = false;
		config.hudHideInMenus = false;
		config.hudHideInInventory = false;
		config.hudHideInChat = false;
		config.hudHideWithHud = false;
		config.hudAutoHideSeconds = 0;
		config.hudAnimate = true;
		config.hudDetailed = true;
		config.showHud = true;
		config.hudConfigVersion = 2;
		setStatus("Reset");
	}

	private static void clampSizes(WaveConfig config) {
		config.hudWidth = Mth.clamp(config.hudWidth, 220, 720);
		config.hudHeight = Mth.clamp(config.hudHeight, 96, 260);
		config.hudCompactWidth = Mth.clamp(config.hudCompactWidth, 220, 720);
		config.hudCompactHeight = Mth.clamp(config.hudCompactHeight, 64, 180);
		config.hudOpacity = Mth.clamp(config.hudOpacity, 0.05f, 1f);
		config.hudCompactOpacity = Mth.clamp(config.hudCompactOpacity, 0.05f, 1f);
		config.hudRadius = Mth.clamp(config.hudRadius, 0, 60);
		config.hudBackgroundOpacity = Mth.clamp(config.hudBackgroundOpacity, 0.05f, 1f);
		config.hudTextScale = Mth.clamp(config.hudTextScale, 0.75f, 1.5f);
		config.hudAutoHideSeconds = Mth.clamp(config.hudAutoHideSeconds, 0, 60);
	}

	private static boolean lightTheme(WaveConfig config) {
		return "light".equals(config.hudTheme);
	}

	private static String progressLabel(String style) {
		return switch (style == null ? "" : style) {
			case "line" -> "LINE";
			case "both" -> "BOTH";
			default -> "WAVE";
		};
	}

	private static String nextProgress(String style) {
		return switch (style == null ? "" : style) {
			case "line" -> "both";
			case "both" -> "wave";
			default -> "line";
		};
	}

	private static int accent(Palette palette, WaveConfig config) {
		return "custom".equals(config.hudAccentMode) ? config.hudAccentColor : palette.accent();
	}

	private void setStatus(String message) {
		status = message;
		statusUntil = Util.getMillis() + 2500L;
	}

	private void addHit(int x, int y, int width, int height, Runnable action) {
		hits.add(new Hit(x, y, width, height, action));
	}

	private String currentAnchor() {
		WaveConfig config = WavePlayerClient.CONFIG;
		String corner = config.hudDetailed ? config.hudCorner : config.hudCompactCorner;
		for (String anchor : ANCHORS) {
			if (anchor.equals(corner)) return anchor;
		}
		return "top_right";
	}

	private void setAnchor(String anchor) {
		WaveConfig config = WavePlayerClient.CONFIG;
		if (config.hudDetailed) config.hudCorner = anchor;
		else config.hudCompactCorner = anchor;
	}

	private void setSize(int width, int height) {
		WaveConfig config = WavePlayerClient.CONFIG;
		if (config.hudDetailed) {
			config.hudWidth = width;
			config.hudHeight = height;
		} else {
			config.hudCompactWidth = width;
			config.hudCompactHeight = height;
		}
	}

	private void applyPosition(int targetX, int targetY, int width, int height) {
		Minecraft client = Minecraft.getInstance();
		int screenWidth = client.getWindow().getGuiScaledWidth();
		int screenHeight = client.getWindow().getGuiScaledHeight();
		String anchor = currentAnchor();
		int offsetX = anchor.endsWith("_right")
				? screenWidth - width - targetX
				: anchor.endsWith("_left") ? targetX : targetX - (screenWidth - width) / 2;
		int offsetY = anchor.startsWith("bottom")
				? screenHeight - height - targetY
				: anchor.startsWith("top") ? targetY : targetY - (screenHeight - height) / 2;
		WaveConfig config = WavePlayerClient.CONFIG;
		if (config.hudDetailed) {
			config.hudOffsetX = Mth.clamp(offsetX, -600, 600);
			config.hudOffsetY = Mth.clamp(offsetY, -600, 600);
		} else {
			config.hudCompactOffsetX = Mth.clamp(offsetX, -600, 600);
			config.hudCompactOffsetY = Mth.clamp(offsetY, -600, 600);
		}
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mouseX = event.x();
		double mouseY = event.y();
		for (SliderControl slider : sliders) {
			if (inside(mouseX, mouseY, slider.x(), slider.y(), slider.width(), slider.height())) {
				activeSlider = slider;
				draggingSlider = true;
				applySlider(slider, mouseX);
				return true;
			}
		}
		for (Hit hit : List.copyOf(hits)) {
			if (inside(mouseX, mouseY, hit.x(), hit.y(), hit.w(), hit.h())) {
				hit.action().run();
				return true;
			}
		}
		WaveHud.HudRect rect = WaveHud.bounds(Minecraft.getInstance().getWindow().getGuiScaledWidth(),
				Minecraft.getInstance().getWindow().getGuiScaledHeight());
		if (inside(mouseX, mouseY, rect.x() + rect.width() - 16, rect.y() + rect.height() - 16, 18, 18)) {
			draggingResize = true;
			dragStartX = mouseX;
			dragStartY = mouseY;
			startWidth = rect.width();
			startHeight = rect.height();
			startRectX = rect.x();
			startRectY = rect.y();
			return true;
		}
		if (inside(mouseX, mouseY, rect.x(), rect.y(), rect.width(), rect.height())) {
			draggingCard = true;
			dragStartX = mouseX;
			dragStartY = mouseY;
			startRectX = rect.x();
			startRectY = rect.y();
			startWidth = rect.width();
			startHeight = rect.height();
			return true;
		}
		return true;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
		if (draggingResize) {
			WaveConfig config = WavePlayerClient.CONFIG;
			int dx = (int) Math.round(event.x() - dragStartX);
			int dy = (int) Math.round(event.y() - dragStartY);
			int minW = 220;
			int maxW = 720;
			int minH = config.hudDetailed ? 96 : 64;
			int maxH = config.hudDetailed ? 260 : 180;
			int newW = Mth.clamp(startWidth + dx, minW, maxW);
			int newH = Mth.clamp(startHeight + dy, minH, maxH);
			setSize(newW, newH);
			applyPosition(startRectX, startRectY, newW, newH);
			return true;
		}
		if (draggingCard) {
			Minecraft client = Minecraft.getInstance();
			int dx = (int) Math.round(event.x() - dragStartX);
			int dy = (int) Math.round(event.y() - dragStartY);
			int targetX = snapX(startRectX + dx, startWidth, client.getWindow().getGuiScaledWidth());
			int targetY = snapY(startRectY + dy, startHeight, client.getWindow().getGuiScaledHeight());
			applyPosition(targetX, targetY, startWidth, startHeight);
			return true;
		}
		if (draggingSlider && activeSlider != null) {
			applySlider(activeSlider, event.x());
			return true;
		}
		return super.mouseDragged(event, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		draggingCard = false;
		draggingResize = false;
		draggingSlider = false;
		activeSlider = null;
		return super.mouseReleased(event);
	}

	private static void applySlider(SliderControl slider, double mouseX) {
		double t = Mth.clamp((mouseX - slider.x()) / (double) slider.width(), 0d, 1d);
		int value = slider.min() + Math.round((float) (t * (slider.max() - slider.min())));
		slider.setter().accept(value);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == InputConstants.KEY_ESCAPE) {
			onClose();
			return true;
		}
		int step = event.hasShiftDown() ? 10 : 1;
		if (event.key() == InputConstants.KEY_LEFT) {
			nudge(-step, 0);
			return true;
		}
		if (event.key() == InputConstants.KEY_RIGHT) {
			nudge(step, 0);
			return true;
		}
		if (event.key() == InputConstants.KEY_UP) {
			nudge(0, -step);
			return true;
		}
		if (event.key() == InputConstants.KEY_DOWN) {
			nudge(0, step);
			return true;
		}
		return super.keyPressed(event);
	}

	private void nudge(int dx, int dy) {
		WaveConfig config = WavePlayerClient.CONFIG;
		String anchor = currentAnchor();
		int offsetDx = anchor.endsWith("_right") ? -dx : dx;
		int offsetDy = anchor.startsWith("bottom") ? -dy : dy;
		if (config.hudDetailed) {
			config.hudOffsetX = Mth.clamp(config.hudOffsetX + offsetDx, -600, 600);
			config.hudOffsetY = Mth.clamp(config.hudOffsetY + offsetDy, -600, 600);
		} else {
			config.hudCompactOffsetX = Mth.clamp(config.hudCompactOffsetX + offsetDx, -600, 600);
			config.hudCompactOffsetY = Mth.clamp(config.hudCompactOffsetY + offsetDy, -600, 600);
		}
	}

	private static int snapX(int x, int width, int screenWidth) {
		int center = (screenWidth - width) / 2;
		if (Math.abs(x) < 10) return 0;
		if (Math.abs(x + width - screenWidth) < 10) return screenWidth - width;
		if (Math.abs(x - center) < 10) return center;
		return x;
	}

	private static int snapY(int y, int height, int screenHeight) {
		int center = (screenHeight - height) / 2;
		if (Math.abs(y) < 10) return 0;
		if (Math.abs(y + height - screenHeight) < 10) return screenHeight - height;
		if (Math.abs(y - center) < 10) return center;
		return y;
	}

	private static boolean inside(double mouseX, double mouseY, int x, int y, int width, int height) {
		return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + height;
	}

	private record Hit(int x, int y, int w, int h, Runnable action) {
	}

	private record SliderControl(int x, int y, int width, int height, int min, int max, IntConsumer setter) {
	}
}
