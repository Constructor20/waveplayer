package dev.waveplayer.media;

import com.mojang.blaze3d.platform.NativeImage;
import dev.waveplayer.WavePlayerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.resources.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class ArtCache {
	private static final int MAX_ENTRIES = 24;
	private static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(2, r -> {
		Thread thread = new Thread(r, "WavePlayer artwork");
		thread.setDaemon(true);
		return thread;
	});
	private static final Set<String> LOADING = ConcurrentHashMap.newKeySet();
	private static final Set<String> FAILED = ConcurrentHashMap.newKeySet();
	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private final Map<String, Art> cache = new LinkedHashMap<>(32, 0.75f, true);

	public Art get(String url) {
		if (url == null || url.isBlank()) return null;
		Art art = cache.get(url);
		if (art != null) return art;
		if (FAILED.contains(url) || !LOADING.add(url)) return null;
		EXECUTOR.execute(() -> load(url));
		return null;
	}

	private void load(String url) {
		try {
			HttpRequest request = HttpRequest.newBuilder(URI.create(url))
					.timeout(Duration.ofSeconds(15))
					.header("User-Agent", "WavePlayer/1.0.0")
					.header("Accept", "image/jpeg,image/png")
					.GET()
					.build();
			HttpResponse<byte[]> response = http.send(request, HttpResponse.BodyHandlers.ofByteArray());
			if (response.statusCode() != 200 || response.body() == null) {
				FAILED.add(url);
				LOADING.remove(url);
				return;
			}
			BufferedImage source = ImageIO.read(new ByteArrayInputStream(response.body()));
			if (source == null) {
				FAILED.add(url);
				LOADING.remove(url);
				return;
			}
			BufferedImage square = square(source, 256);
			BufferedImage small = square(source, 56);
			Palette palette = Palette.from(square(source, 64));
			BufferedImage blurred = blur(small, 3);
			NativeImage coverPixels = nativeImage(square);
			NativeImage backdropPixels = nativeImage(blurred);
			Minecraft.getInstance().execute(() -> register(url, coverPixels, backdropPixels, palette));
		} catch (Exception e) {
			FAILED.add(url);
			LOADING.remove(url);
		}
	}

	private void register(String url, NativeImage coverPixels, NativeImage backdropPixels, Palette palette) {
		try {
			TextureManager manager = Minecraft.getInstance().getTextureManager();
			String hash = hash(url);
			Identifier coverId = Identifier.fromNamespaceAndPath(WavePlayerClient.MOD_ID, "art/" + hash);
			Identifier backdropId = Identifier.fromNamespaceAndPath(WavePlayerClient.MOD_ID, "art/" + hash + "_blur");
			DynamicTexture cover = new DynamicTexture(() -> "Wave Player artwork", coverPixels);
			DynamicTexture backdrop = new DynamicTexture(() -> "Wave Player backdrop", backdropPixels);
			manager.register(coverId, cover);
			manager.register(backdropId, backdrop);
			Art art = new Art(coverId, backdropId, palette);

			cache.put(url, art);
			while (cache.size() > MAX_ENTRIES) {
				var iterator = cache.entrySet().iterator();
				if (!iterator.hasNext()) break;
				Art removed = iterator.next().getValue();
				iterator.remove();
				manager.release(removed.coverId());
				manager.release(removed.backdropId());
			}
		} catch (Exception e) {
			coverPixels.close();
			backdropPixels.close();
			FAILED.add(url);
		} finally {
			LOADING.remove(url);
		}
	}

	private static BufferedImage square(BufferedImage source, int size) {
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = out.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int sourceSize = Math.min(source.getWidth(), source.getHeight());
		int sx = (source.getWidth() - sourceSize) / 2;
		int sy = (source.getHeight() - sourceSize) / 2;
		graphics.drawImage(source, 0, 0, size, size, sx, sy, sx + sourceSize, sy + sourceSize, null);
		graphics.dispose();
		return out;
	}

	private static BufferedImage blur(BufferedImage source, int radius) {
		int width = source.getWidth();
		int height = source.getHeight();
		int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
		int[] temp = new int[pixels.length];
		for (int pass = 0; pass < 3; pass++) {
			horizontal(pixels, temp, width, height, radius);
			vertical(temp, pixels, width, height, radius);
		}
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		out.setRGB(0, 0, width, height, pixels, 0, width);
		return out;
	}

	private static void horizontal(int[] in, int[] out, int width, int height, int radius) {
		for (int y = 0; y < height; y++) {
			int row = y * width;
			for (int x = 0; x < width; x++) {
				int r = 0, g = 0, b = 0, a = 0, count = 0;
				for (int dx = -radius; dx <= radius; dx++) {
					int xx = Math.max(0, Math.min(width - 1, x + dx));
					int color = in[row + xx];
					r += (color >> 16) & 0xFF;
					g += (color >> 8) & 0xFF;
					b += color & 0xFF;
					a += (color >>> 24) & 0xFF;
					count++;
				}
				out[row + x] = ((a / count) << 24) | ((r / count) << 16) | ((g / count) << 8) | (b / count);
			}
		}
	}

	private static void vertical(int[] in, int[] out, int width, int height, int radius) {
		for (int x = 0; x < width; x++) {
			for (int y = 0; y < height; y++) {
				int r = 0, g = 0, b = 0, a = 0, count = 0;
				for (int dy = -radius; dy <= radius; dy++) {
					int yy = Math.max(0, Math.min(height - 1, y + dy));
					int color = in[yy * width + x];
					r += (color >> 16) & 0xFF;
					g += (color >> 8) & 0xFF;
					b += color & 0xFF;
					a += (color >>> 24) & 0xFF;
					count++;
				}
				out[y * width + x] = ((a / count) << 24) | ((r / count) << 16) | ((g / count) << 8) | (b / count);
			}
		}
	}

	private static NativeImage nativeImage(BufferedImage image) {
		NativeImage nativeImage = new NativeImage(image.getWidth(), image.getHeight(), false);
		for (int y = 0; y < image.getHeight(); y++) {
			for (int x = 0; x < image.getWidth(); x++) {
				nativeImage.setPixel(x, y, image.getRGB(x, y));
			}
		}
		return nativeImage;
	}

	private static String hash(String url) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(url.getBytes(StandardCharsets.UTF_8));
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < 8; i++) out.append(String.format("%02x", digest[i]));
			return out.toString();
		} catch (Exception e) {
			return Integer.toHexString(url.hashCode());
		}
	}

	public record Art(Identifier coverId, Identifier backdropId, Palette palette) {
	}
}
