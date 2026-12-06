package dev.waveplayer.ui;

import dev.waveplayer.media.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;

public final class Draw {
	private static final String MOD_ID = "waveplayer";
	private static final Identifier GLOW = texture("glow");
	private static final Identifier CIRCLE = texture("circle");
	private static final Identifier SHUFFLE = icon("shuffle");
	private static final Identifier REPEAT = icon("repeat");
	private static final Identifier PREVIOUS = icon("previous");
	private static final Identifier NEXT = icon("next");
	private static final Identifier PLAY = icon("play");
	private static final Identifier PAUSE = icon("pause");
	private static final Identifier HEART = icon("heart");
	private static final Identifier QUEUE = icon("queue");
	private static final Identifier SPEAKER = icon("speaker");
	private static final Identifier SEARCH = icon("search");
	private static final Identifier GEAR = icon("gear");
	private static final Identifier CLOSE = icon("close");
	private static final Identifier BACK = icon("back");
	private static final Identifier CHEVRON_DOWN = icon("chevron_down");
	private static final Identifier CHEVRON_UP = icon("chevron_up");
	private static final Identifier HOME = icon("home");
	private static final Identifier LIBRARY = icon("library");
	private static final Identifier PLUS = icon("plus");

	private Draw() {
	}

	public static void albumBackground(GuiGraphicsExtractor g, Palette palette, int width, int height,
									   boolean animate, boolean reducedMotion) {
		long millis = Util.getMillis();
		boolean moving = animate && !reducedMotion;
		float drift = moving ? 1f : 0f;
		float pulse = moving ? 0.5f + 0.5f * Mth.sin(millis / 8_500f) : 0.5f;
		int top = Palette.mix(Palette.shade(palette.deep(), 0.72f), palette.accent(), 0.10f + pulse * 0.07f);
		int bottom = Palette.mix(0xFF07070A, palette.deep(), 0.28f);
		g.fillGradient(0, 0, width, height, top, bottom);
		g.fillGradient(0, 0, width, (int) (height * 0.55f), Palette.alpha(palette.dominant(), 0.10f), 0x00000000);

		int accentX = (int) (width * 0.73f + Math.sin(millis / 9_500f) * 120 * drift);
		int accentY = (int) (height * 0.22f + Math.cos(millis / 12_500f) * 76 * drift);
		glow(g, accentX, accentY, (int) (height * (0.44f + pulse * 0.025f)),
				Palette.alpha(palette.accent(), 0.14f));

		int warmX = (int) (width * 0.12f + Math.cos(millis / 14_000f) * 96 * drift);
		int warmY = (int) (height * 0.8f + Math.sin(millis / 10_500f) * 68 * drift);
		glow(g, warmX, warmY, (int) (height * 0.38f), Palette.alpha(palette.dominant(), 0.14f));

		int softX = (int) (width * 0.48f + Math.sin(millis / 17_000f) * 150 * drift);
		int softY = (int) (height * 0.5f + Math.cos(millis / 15_500f) * 90 * drift);
		glow(g, softX, softY, (int) (height * 0.30f), Palette.alpha(palette.soft(), 0.16f));

		int lightX = (int) (width * 0.86f + Math.cos(millis / 11_000f) * 70 * drift);
		int lightY = (int) (height * 0.66f + Math.sin(millis / 13_500f) * 55 * drift);
		glow(g, lightX, lightY, (int) (height * 0.17f),
				Palette.alpha(Palette.lighten(palette.accent(), 0.28f), 0.09f));

		g.fillGradient(0, 0, width, 70, 0x78000000, 0x00000000);
		g.fillGradient(0, height - 90, width, height, 0x00000000, 0xA8000000);
		g.fill(0, 0, width, 1, 0x22FFFFFF);
	}

	public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int color) {
		roundedGradient(g, x, y, width, height, radius, color, color);
	}

	public static void roundedGradient(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int top, int bottom) {
		if (width <= 0 || height <= 0) return;
		int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
		if (r == 0) {
			if (top == bottom) g.fill(x, y, x + width, y + height, top);
			else g.fillGradient(x, y, x + width, y + height, top, bottom);
			return;
		}
		if (height <= r * 2) {
			for (int row = 0; row < height; row++) {
				int inset = inset(row, height, r);
				g.fill(x + inset, y + row, x + width - inset, y + row + 1, rowColor(row, height, top, bottom));
			}
			return;
		}

		int innerTop = y + r;
		int innerBottom = y + height - r;
		if (top == bottom) {
			g.fill(x, innerTop, x + width, innerBottom, top);
		} else {
			float t0 = r / (float) (height - 1);
			float t1 = (height - r - 1) / (float) (height - 1);
			g.fillGradient(x, innerTop, x + width, innerBottom,
					ARGB.srgbLerp(t0, top, bottom), ARGB.srgbLerp(t1, top, bottom));
		}
		for (int row = 0; row < r; row++) {
			int inset = inset(row, height, r);
			g.fill(x + inset, y + row, x + width - inset, y + row + 1, rowColor(row, height, top, bottom));
			int other = height - 1 - row;
			int otherInset = inset(other, height, r);
			g.fill(x + otherInset, y + other, x + width - otherInset, y + other + 1,
					rowColor(other, height, top, bottom));
		}
	}

	public static void roundedOutline(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int color) {
		if (width <= 0 || height <= 0) return;
		int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
		if (r == 0) {
			g.fill(x, y, x + width, y + 1, color);
			g.fill(x, y + height - 1, x + width, y + height, color);
			g.fill(x, y, x + 1, y + height, color);
			g.fill(x + width - 1, y, x + width, y + height, color);
			return;
		}
		for (int row = 0; row < height; row++) {
			int outer = inset(row, height, r);
			if (row == 0 || row == height - 1) {
				g.fill(x + outer, y + row, x + width - outer, y + row + 1, color);
				continue;
			}
			int inner = inset(row - 1, height - 2, Math.max(0, r - 1));
			g.fill(x + outer, y + row, x + 1 + inner, y + row + 1, color);
			g.fill(x + width - 1 - inner, y + row, x + width - outer, y + row + 1, color);
		}
	}

	public static void circle(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
		if (radius <= 0) return;
		int size = radius * 2;
		sprite(g, CIRCLE, cx - radius, cy - radius, size, size, color);
	}

	public static void glow(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
		if (radius <= 0) return;
		int size = radius * 2;
		sprite(g, GLOW, cx - radius, cy - radius, size, size, color);
	}

	public static void play(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, PLAY, x, y, size, color);
	}

	public static void pause(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, PAUSE, x, y, size, color);
	}

	/** Play glyph centred on (cx, cy), nudged right a touch so the triangle looks optically centred. */
	public static void playCentered(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		icon(g, PLAY, cx - size / 2 + Math.max(1, size / 10), cy - size / 2, size, color);
	}

	public static void pauseCentered(GuiGraphicsExtractor g, int cx, int cy, int size, int color) {
		icon(g, PAUSE, cx - size / 2, cy - size / 2, size, color);
	}

	public static void next(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, NEXT, x, y, size, color);
	}

	public static void previous(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, PREVIOUS, x, y, size, color);
	}

	public static void shuffle(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, SHUFFLE, x, y, size, color);
	}

	public static void repeat(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, REPEAT, x, y, size, color);
	}

	/** Spotify's "repeat one" marker: a small filled badge with a 1 on the icon's top-right corner. */
	public static void repeatOneBadge(GuiGraphicsExtractor g, Font font, int iconX, int iconY, int size, int color,
									  int background) {
		int cx = iconX + size;
		int cy = iconY + 1;
		circle(g, cx, cy, 6, background);
		circle(g, cx, cy, 5, color);
		g.text(font, "1", cx - font.width("1") / 2 + 1, cy - 3, 0xFF101014, false);
	}

	public static void heart(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, HEART, x, y, size, color);
	}

	public static void speaker(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, SPEAKER, x, y, size, color);
	}

	public static void close(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, CLOSE, x, y, size, color);
	}

	public static void back(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, BACK, x, y, size, color);
	}

	public static void search(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, SEARCH, x, y, size, color);
	}

	public static void plus(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, PLUS, x, y, size, color);
	}

	public static void chevron(GuiGraphicsExtractor g, int x, int y, int size, int color, boolean down) {
		icon(g, down ? CHEVRON_DOWN : CHEVRON_UP, x, y, size, color);
	}

	public static void home(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, HOME, x, y, size, color);
	}

	public static void library(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, LIBRARY, x, y, size, color);
	}

	public static void queue(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, QUEUE, x, y, size, color);
	}

	/** Three rising bars, used for "Your tops". */
	public static void chart(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		int bar = Math.max(2, size / 4);
		int gap = Math.max(1, (size - bar * 3) / 2);
		int[] heights = {size * 5 / 12, size * 3 / 4, size};
		for (int i = 0; i < 3; i++) {
			int bx = x + i * (bar + gap);
			roundedRect(g, bx, y + size - heights[i], bar, heights[i], 1, color);
		}
	}

	/** Horizontal "more" dots. */
	public static void dots(GuiGraphicsExtractor g, int cx, int cy, int color) {
		for (int i = -1; i <= 1; i++) {
			circle(g, cx + i * 5, cy, 2, color);
		}
	}

	public static void gear(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		icon(g, GEAR, x, y, size, color);
	}

	public static void logo(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
		int bars = 5;
		int gap = Math.max(1, width / (bars * 3));
		int bar = Math.max(2, (width - gap * (bars - 1)) / bars);
		float[] heights = {0.45f, 0.74f, 1f, 0.62f, 0.38f};
		for (int i = 0; i < bars; i++) {
			int h = Math.max(2, Math.round(height * heights[i]));
			roundedRect(g, x + i * (bar + gap), y + (height - h) / 2, bar, h, Math.max(1, bar / 2), color);
		}
	}

	public static void waveBars(GuiGraphicsExtractor g, int x, int y, int width, int height, float progress,
								int accent, int dim, String seed, long millis, boolean animate) {
		int bars = Math.max(8, width / 5);
		int gap = 2;
		int barWidth = Math.max(1, (width - gap * (bars - 1)) / bars);
		int seedHash = seed.hashCode();
		for (int i = 0; i < bars; i++) {
			float t = i / (float) Math.max(1, bars - 1);
			int hash = seedHash * 31 + i * 1837;
			hash ^= hash >>> 13;
			float noise = ((hash & 1023) / 1023f);
			float baseline = 0.28f + noise * 0.72f;
			if (animate) {
				float bob = Mth.sin((millis / 900f) + i * 0.55f) * 0.08f;
				baseline = Mth.clamp(baseline + bob, 0.18f, 1f);
			}
			int h = Math.max(2, Math.round(height * baseline));
			int color = t <= progress ? accent : dim;
			int barX = x + i * (barWidth + gap);
			g.fill(barX, y + (height - h) / 2, barX + barWidth, y + (height + h) / 2, color);
		}
	}

	public static void progressBar(GuiGraphicsExtractor g, int x, int y, int width, int height, float progress, int track, int fill) {
		roundedRect(g, x, y, width, height, height / 2, track);
		int filled = Math.round(width * Mth.clamp(progress, 0f, 1f));
		if (filled > 0) roundedRect(g, x, y, filled, height, height / 2, fill);
		if (filled > height) circle(g, x + filled - height / 2, y + height / 2, Math.max(1, height / 2), fill);
	}

	public static void art(GuiGraphicsExtractor g, Identifier texture, int size, int x, int y) {
		art(g, texture, size, x, y, 0xFFFFFFFF);
	}

	public static void art(GuiGraphicsExtractor g, Identifier texture, int size, int x, int y, int color) {
		g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, size, size, size, size, color);
	}

	public static void artPlaceholder(GuiGraphicsExtractor g, int x, int y, int size, int radius, Palette palette) {
		artPlaceholder(g, x, y, size, radius, palette, 1f);
	}

	public static void artPlaceholder(GuiGraphicsExtractor g, int x, int y, int size, int radius, Palette palette,
									  float opacity) {
		roundedRect(g, x, y, size, size, radius, mulAlpha(Palette.shade(palette.deep(), 1.2f), opacity));
		int bars = Math.max(3, size / 18);
		int barWidth = Math.max(2, size / (bars * 2));
		for (int i = 0; i < bars; i++) {
			int h = (int) (size * (0.16f + ((i * 37) % 11) / 28f));
			roundedRect(g, x + size / 2 - (bars * (barWidth + 3)) / 2 + i * (barWidth + 3),
					y + size / 2 - h / 2, barWidth, h, barWidth / 2,
					Palette.alpha(palette.accent(), (0.35f + i * 0.06f) * opacity));
		}
	}

	public static int mulAlpha(int color, float opacity) {
		return Palette.alpha(color, (ARGB.alpha(color) / 255f) * Mth.clamp(opacity, 0f, 1f));
	}

	public static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
		g.text(font, text, x, y, color, false);
	}

	public static void centered(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, int color) {
		// No drop shadow: vanilla centeredText shadows dark labels on light buttons into a blurry double.
		g.text(font, text, centerX - font.width(text) / 2, y, color, false);
	}

	public static void scaledText(GuiGraphicsExtractor g, Font font, String text, int x, int y, float scale, int color, boolean shadow) {
		var pose = g.pose();
		pose.pushMatrix();
		pose.translate(x, y);
		pose.scale(scale);
		g.text(font, text, 0, 0, color, shadow);
		pose.popMatrix();
	}

	public static void scaledCenteredText(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, float scale, int color, boolean shadow) {
		int width = (int) (font.width(text) * scale);
		scaledText(g, font, text, centerX - width / 2, y, scale, color, shadow);
	}

	public static String fit(Font font, String text, int width) {
		if (text == null) return "";
		if (font.width(text) <= width) return text;
		String cut = font.plainSubstrByWidth(text, Math.max(0, width - font.width("…")));
		return cut.stripTrailing() + "…";
	}

	public static String time(long millis) {
		long seconds = Math.max(0L, millis / 1000L);
		long minute = seconds / 60L;
		long second = seconds % 60L;
		return minute + ":" + (second < 10L ? "0" : "") + second;
	}

	public static void shadow(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius) {
		shadow(g, x, y, width, height, radius, 1f);
	}

	public static void shadow(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, float opacity) {
		roundedRect(g, x - 8, y + 5, width + 16, height + 16, radius + 8, mulAlpha(0x33000000, opacity));
		roundedRect(g, x - 3, y + 8, width + 6, height + 12, radius + 4, mulAlpha(0x26000000, opacity));
	}

	private static void icon(GuiGraphicsExtractor g, Identifier texture, int x, int y, int size, int color) {
		if (size <= 0) return;
		sprite(g, texture, x, y, size, size, color);
	}

	private static void sprite(GuiGraphicsExtractor g, Identifier texture, int x, int y, int width, int height, int color) {
		if (width <= 0 || height <= 0) return;
		g.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, width, height, width, height, color);
	}

	private static int inset(int row, int height, int radius) {
		if (row < radius) {
			int dy = radius - row;
			return radius - (int) Math.sqrt(Math.max(0, radius * radius - dy * dy));
		}
		if (row >= height - radius) {
			int dy = row - (height - radius - 1);
			return radius - (int) Math.sqrt(Math.max(0, radius * radius - dy * dy));
		}
		return 0;
	}

	private static int rowColor(int row, int height, int top, int bottom) {
		if (top == bottom || height <= 1) return top;
		return ARGB.srgbLerp(row / (float) (height - 1), top, bottom);
	}

	private static Identifier texture(String name) {
		return Identifier.fromNamespaceAndPath(MOD_ID, "textures/gui/" + name + ".png");
	}

	private static Identifier icon(String name) {
		return Identifier.fromNamespaceAndPath(MOD_ID, "textures/gui/icons/" + name + ".png");
	}
}
