package dev.waveplayer.media;

import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.awt.Color;
import java.awt.image.BufferedImage;

public record Palette(int dominant, int accent, int deep, int soft) {
	public static final Palette FALLBACK = new Palette(0xFF2A2438, 0xFFE8B4B8, 0xFF100F14, 0xFF55445F);

	public static Palette from(BufferedImage image) {
		int width = image.getWidth();
		int height = image.getHeight();
		int step = Math.max(1, Math.min(width, height) / 48);
		int[] bins = new int[4096];
		float[] satSum = new float[4096];
		int[] rSum = new int[4096];
		int[] gSum = new int[4096];
		int[] bSum = new int[4096];

		for (int y = 0; y < height; y += step) {
			for (int x = 0; x < width; x += step) {
				int rgb = image.getRGB(x, y);
				int r = (rgb >> 16) & 0xFF;
				int g = (rgb >> 8) & 0xFF;
				int b = rgb & 0xFF;
				float[] hsb = Color.RGBtoHSB(r, g, b, null);
				float brightness = hsb[2];
				float saturation = hsb[1];
				if (brightness < 0.035f) continue;
				int bin = ((r >> 4) << 8) | ((g >> 4) << 4) | (b >> 4);
				float weight = 0.35f + saturation * 1.3f + brightness * 0.35f;
				bins[bin]++;
				satSum[bin] += saturation;
				rSum[bin] += r;
				gSum[bin] += g;
				bSum[bin] += b;
			}
		}

		int best = -1;
		float bestScore = -1f;
		for (int i = 0; i < bins.length; i++) {
			if (bins[i] == 0) continue;
			int r = rSum[i] / bins[i];
			int g = gSum[i] / bins[i];
			int b = bSum[i] / bins[i];
			float[] hsb = Color.RGBtoHSB(r, g, b, null);
			float score = bins[i] * (0.4f + hsb[1] * 1.2f) * (0.5f + hsb[2]);
			if (score > bestScore) {
				bestScore = score;
				best = i;
			}
		}
		if (best < 0) return FALLBACK;

		int dominant = ARGB.color(255, rSum[best] / bins[best], gSum[best] / bins[best], bSum[best] / bins[best]);

		int accent = dominant;
		float accentScore = -1f;
		float[] domHsb = Color.RGBtoHSB(ARGB.red(dominant), ARGB.green(dominant), ARGB.blue(dominant), null);
		for (int i = 0; i < bins.length; i++) {
			if (bins[i] < 2) continue;
			int r = rSum[i] / bins[i];
			int g = gSum[i] / bins[i];
			int b = bSum[i] / bins[i];
			int color = ARGB.color(255, r, g, b);
			float[] hsb = Color.RGBtoHSB(r, g, b, null);
			float hueDistance = Math.min(Math.abs(hsb[0] - domHsb[0]), 1f - Math.abs(hsb[0] - domHsb[0]));
			float distance = Math.abs(hsb[2] - domHsb[2]) + hueDistance * 0.8f;
			float score = hsb[1] * 1.6f + distance * 1.1f + (float) Math.log1p(bins[i]) * 0.03f;
			if (score > accentScore && distance > 0.035f) {
				accentScore = score;
				accent = color;
			}
		}

		float accentLuma = luma(accent);
		if (accentLuma < 0.46f) {
			accent = lighten(accent, (0.46f - accentLuma) / (1f - accentLuma));
		}
		if (saturation(accent) < 0.18f) {
			accent = ARGB.srgbLerp(0.5f, accent, ARGB.color(255, 120, 118, 255));
		}

		int deep = shade(dominant, 0.22f);
		int soft = ARGB.srgbLerp(0.48f, dominant, ARGB.color(255, 15, 15, 20));
		return new Palette(dominant, accent, deep, soft);
	}

	public static int shade(int color, float factor) {
		return ARGB.color(255, Math.round(ARGB.red(color) * factor), Math.round(ARGB.green(color) * factor), Math.round(ARGB.blue(color) * factor));
	}

	public static int lighten(int color, float amount) {
		amount = Mth.clamp(amount, 0f, 1f);
		return ARGB.color(255,
				Math.round(ARGB.red(color) + (255 - ARGB.red(color)) * amount),
				Math.round(ARGB.green(color) + (255 - ARGB.green(color)) * amount),
				Math.round(ARGB.blue(color) + (255 - ARGB.blue(color)) * amount));
	}

	public static int darken(int color, float amount) {
		return shade(color, 1f - Mth.clamp(amount, 0f, 1f));
	}

	public static float luma(int color) {
		return (0.2126f * ARGB.red(color) + 0.7152f * ARGB.green(color) + 0.0722f * ARGB.blue(color)) / 255f;
	}

	public static float saturation(int color) {
		int max = Math.max(ARGB.red(color), Math.max(ARGB.green(color), ARGB.blue(color)));
		int min = Math.min(ARGB.red(color), Math.min(ARGB.green(color), ARGB.blue(color)));
		return max == 0 ? 0f : (max - min) / (float) max;
	}

	public static int alpha(int color, float alpha) {
		return ARGB.color(Math.round(Mth.clamp(alpha, 0f, 1f) * 255f), ARGB.red(color), ARGB.green(color), ARGB.blue(color));
	}

	public static int mix(int a, int b, float t) {
		return ARGB.srgbLerp(Mth.clamp(t, 0f, 1f), a, b);
	}
}
