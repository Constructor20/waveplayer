package dev.waveplayer.ui;

import dev.waveplayer.media.Palette;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

public final class Draw {
	private Draw() {
	}

	public static void roundedRect(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int color) {
		roundedGradient(g, x, y, width, height, radius, color, color);
	}

	public static void roundedGradient(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int top, int bottom) {
		if (width <= 0 || height <= 0) return;
		int r = Math.max(0, Math.min(radius, Math.min(width, height) / 2));
		for (int row = 0; row < height; row++) {
			int inset = 0;
			if (row < r) {
				int dy = r - row;
				inset = r - (int) Math.sqrt(Math.max(0, r * r - dy * dy));
			} else if (row >= height - r) {
				int dy = row - (height - r - 1);
				inset = r - (int) Math.sqrt(Math.max(0, r * r - dy * dy));
			}
			float t = height <= 1 ? 0f : row / (float) (height - 1);
			int color = ARGB.srgbLerp(t, top, bottom);
			g.fill(x + inset, y + row, x + width - inset, y + row + 1, color);
		}
	}

	public static void roundedOutline(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius, int color) {
		roundedRect(g, x, y, width, height, radius, color);
		roundedRect(g, x + 1, y + 1, width - 2, height - 2, Math.max(0, radius - 1), 0x00000000);
	}

	public static void circle(GuiGraphicsExtractor g, int cx, int cy, int radius, int color) {
		if (radius <= 0) return;
		for (int dy = -radius; dy <= radius; dy++) {
			int half = (int) Math.sqrt(radius * radius - dy * dy);
			g.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
		}
	}

	public static void ring(GuiGraphicsExtractor g, int cx, int cy, int radius, int thickness, int color) {
		circle(g, cx, cy, radius, color);
		circle(g, cx, cy, Math.max(0, radius - thickness), 0x00000000);
	}

	public static void line(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, float thickness, int color) {
		float dx = x2 - x1;
		float dy = y2 - y1;
		int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy))));
		float radius = thickness / 2f;
		for (int i = 0; i <= steps; i++) {
			float t = i / (float) steps;
			float x = x1 + dx * t;
			float y = y1 + dy * t;
			if (radius <= 0.5f) {
				g.fill((int) x, (int) y, (int) x + 1, (int) y + 1, color);
			} else {
				int ix = Math.round(x);
				int iy = Math.round(y);
				roundedRect(g, ix - Math.round(radius), iy - Math.round(radius),
						Math.max(1, Math.round(radius * 2f)), Math.max(1, Math.round(radius * 2f)),
						Math.max(1, Math.round(radius)), color);
			}
		}
	}

	public static void triangleRight(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
		int half = height / 2;
		for (int i = 0; i < width; i++) {
			float progress = i / (float) Math.max(1, width - 1);
			int reach = (int) (half * (1f - progress));
			g.fill(x + i, y + half - reach, x + i + 1, y + half + reach + 1, color);
		}
	}

	public static void triangleLeft(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
		int half = height / 2;
		for (int i = 0; i < width; i++) {
			float progress = i / (float) Math.max(1, width - 1);
			int reach = (int) (half * progress);
			g.fill(x + i, y + half - reach, x + i + 1, y + half + reach + 1, color);
		}
	}

	public static void triangleDown(GuiGraphicsExtractor g, int x, int y, int width, int height, int color) {
		int half = width / 2;
		for (int i = 0; i < height; i++) {
			float progress = i / (float) Math.max(1, height - 1);
			int reach = (int) (half * (1f - progress));
			g.fill(x + half - reach, y + i, x + half + reach + 1, y + i + 1, color);
		}
	}

	public static void play(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		roundedRect(g, x, y + 1, Math.max(2, size / 5), size - 2, Math.max(1, size / 10), color);
		triangleRight(g, x + size / 5 + 1, y + 1, size - size / 5 - 3, size - 2, color);
	}

	public static void pause(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		int bar = Math.max(2, size / 4);
		roundedRect(g, x + size / 5, y, bar, size, Math.max(1, bar / 2), color);
		roundedRect(g, x + size - size / 5 - bar, y, bar, size, Math.max(1, bar / 2), color);
	}

	public static void next(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		triangleRight(g, x, y + 1, size - 4, size - 2, color);
		roundedRect(g, x + size - 4, y, Math.max(2, size / 7), size, 1, color);
	}

	public static void previous(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		roundedRect(g, x, y, Math.max(2, size / 7), size, 1, color);
		triangleLeft(g, x + 3, y + 1, size - 4, size - 2, color);
	}

	public static void shuffle(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		float t = Math.max(1.4f, size / 10f);
		float top = y + size * 0.23f;
		float middle = y + size * 0.5f;
		float bottom = y + size * 0.77f;
		line(g, x + 1, top, x + size - 5, top, t, color);
		line(g, x + 1, bottom, x + size - 5, bottom, t, color);
		line(g, x + 1, middle, x + size * 0.55f, middle, t, color);
		line(g, x + size * 0.55f, middle, x + size - 5, top, t, color);
		triangleRight(g, x + size - 4, (int) top - size / 8, size / 4, size / 4, color);
		triangleRight(g, x + size - 4, (int) bottom - size / 8, size / 4, size / 4, color);
	}

	public static void repeat(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		float t = Math.max(1.4f, size / 10f);
		int top = y + size / 4;
		int bottom = y + size - size / 4;
		line(g, x + size / 5, top, x + size - size / 5, top, t, color);
		line(g, x + size / 5, bottom, x + size - size / 5, bottom, t, color);
		line(g, x + size / 5, top, x + size / 5, top + size / 5, t, color);
		line(g, x + size - size / 5, bottom, x + size - size / 5, bottom - size / 5, t, color);
		triangleRight(g, x + size - size / 4, top - size / 8, size / 4, size / 4, color);
		triangleLeft(g, x + size / 4 - size / 4, bottom - size / 8, size / 4, size / 4, color);
	}

	public static void heart(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		int lobe = Math.max(2, size / 4);
		int left = x + size / 2 - lobe;
		int right = x + size / 2 + lobe;
		int top = y + size / 3;
		circle(g, left, top, lobe, color);
		circle(g, right, top, lobe, color);
		int half = size / 2;
		for (int i = 0; i < size / 2 + 1; i++) {
			float progress = i / (float) Math.max(1, size / 2);
			int reach = (int) (half * (1f - progress));
			g.fill(x + half - reach, top + i, x + half + reach + 1, top + i + 1, color);
		}
	}

	public static void speaker(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		roundedRect(g, x + size / 8, y + size / 3, size / 4, size / 3, 1, color);
		for (int i = 0; i < size / 3; i++) {
			int h = size / 4 + i;
			g.fill(x + size / 3 + i, y + size / 2 - h / 2, x + size / 3 + i + 1, y + size / 2 + h / 2, color);
		}
		if (size > 12) {
			line(g, x + size * 0.7f, y + size * 0.36f, x + size * 0.8f, y + size * 0.5f, 1.4f, color);
			line(g, x + size * 0.8f, y + size * 0.5f, x + size * 0.7f, y + size * 0.64f, 1.4f, color);
		}
	}

	public static void close(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		line(g, x + size * 0.28f, y + size * 0.28f, x + size * 0.72f, y + size * 0.72f, 1.8f, color);
		line(g, x + size * 0.72f, y + size * 0.28f, x + size * 0.28f, y + size * 0.72f, 1.8f, color);
	}

	public static void chevron(GuiGraphicsExtractor g, int x, int y, int size, int color, boolean down) {
		line(g, x + size * 0.25f, y + (down ? size * 0.4f : size * 0.6f),
				x + size * 0.5f, y + (down ? size * 0.62f : size * 0.38f), 1.8f, color);
		line(g, x + size * 0.5f, y + (down ? size * 0.62f : size * 0.38f),
				x + size * 0.75f, y + (down ? size * 0.4f : size * 0.6f), 1.8f, color);
	}

	public static void queue(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		line(g, x + size * 0.28f, y + size * 0.3f, x + size * 0.74f, y + size * 0.3f, 1.5f, color);
		line(g, x + size * 0.28f, y + size * 0.5f, x + size * 0.64f, y + size * 0.5f, 1.5f, color);
		line(g, x + size * 0.28f, y + size * 0.7f, x + size * 0.54f, y + size * 0.7f, 1.5f, color);
		int dotX = Math.round(x + size * 0.18f);
		circle(g, dotX, Math.round(y + size * 0.3f), 1, color);
		circle(g, dotX, Math.round(y + size * 0.5f), 1, color);
		circle(g, dotX, Math.round(y + size * 0.7f), 1, color);
	}

	public static void gear(GuiGraphicsExtractor g, int x, int y, int size, int color) {
		int cx = x + size / 2;
		int cy = y + size / 2;
		int outer = Math.max(3, size / 3);
		for (int i = 0; i < 8; i++) {
			double angle = Math.PI * 2 * i / 8.0;
			int tx = (int) Math.round(cx + Math.cos(angle) * outer * 0.78);
			int ty = (int) Math.round(cy + Math.sin(angle) * outer * 0.78);
			circle(g, tx, ty, Math.max(1, size / 10), color);
		}
		ring(g, cx, cy, outer, Math.max(2, size / 7), color);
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
		for (int i = 0; i < bars; i++) {
			float t = i / (float) Math.max(1, bars - 1);
			int hash = seed.hashCode() * 31 + i * 1837;
			hash ^= hash >>> 13;
			float noise = ((hash & 1023) / 1023f);
			float baseline = 0.28f + noise * 0.72f;
			if (animate) {
				float bob = Mth.sin((millis / 900f) + i * 0.55f) * 0.08f;
				baseline = Mth.clamp(baseline + bob, 0.18f, 1f);
			}
			int h = Math.max(2, Math.round(height * baseline));
			int color = t <= progress ? accent : dim;
			roundedRect(g, x + i * (barWidth + gap), y + (height - h) / 2, barWidth, h, Math.max(1, barWidth / 2), color);
		}
	}

	public static void progressBar(GuiGraphicsExtractor g, int x, int y, int width, int height, float progress, int track, int fill) {
		roundedRect(g, x, y, width, height, height / 2, track);
		int filled = Math.round(width * Mth.clamp(progress, 0f, 1f));
		if (filled > 0) roundedRect(g, x, y, filled, height, height / 2, fill);
		if (filled > height) circle(g, x + filled - height / 2, y + height / 2, Math.max(1, height / 2), fill);
	}

	public static void art(GuiGraphicsExtractor g, Identifier texture, int size, int x, int y, int radius, int background) {
		g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, texture, x, y, 0f, 0f, size, size, size, size);
		if (radius <= 0) return;
		for (int row = 0; row < radius; row++) {
			int dy = radius - row;
			int inset = radius - (int) Math.sqrt(Math.max(0, radius * radius - dy * dy));
			if (inset <= 0) continue;
			g.fill(x, y + row, x + inset, y + row + 1, background);
			g.fill(x + size - inset, y + row, x + size, y + row + 1, background);
			g.fill(x, y + size - row - 1, x + inset, y + size - row, background);
			g.fill(x + size - inset, y + size - row - 1, x + size, y + size - row, background);
		}
	}

	public static void artPlaceholder(GuiGraphicsExtractor g, int x, int y, int size, int radius, Palette palette) {
		roundedRect(g, x, y, size, size, radius, Palette.shade(palette.deep(), 1.2f));
		int bars = Math.max(3, size / 18);
		int barWidth = Math.max(2, size / (bars * 2));
		for (int i = 0; i < bars; i++) {
			int h = (int) (size * (0.16f + ((i * 37) % 11) / 28f));
			roundedRect(g, x + size / 2 - (bars * (barWidth + 3)) / 2 + i * (barWidth + 3),
					y + size / 2 - h / 2, barWidth, h, barWidth / 2,
					Palette.alpha(palette.accent(), 0.35f + i * 0.06f));
		}
	}

	public static void text(GuiGraphicsExtractor g, Font font, String text, int x, int y, int color) {
		g.text(font, text, x, y, color, false);
	}

	public static void centered(GuiGraphicsExtractor g, Font font, String text, int centerX, int y, int color) {
		g.centeredText(font, text, centerX, y, color);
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
		return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
	}

	public static void shadow(GuiGraphicsExtractor g, int x, int y, int width, int height, int radius) {
		roundedRect(g, x - 8, y + 5, width + 16, height + 16, radius + 8, 0x33000000);
		roundedRect(g, x - 3, y + 8, width + 6, height + 12, radius + 4, 0x26000000);
	}
}
