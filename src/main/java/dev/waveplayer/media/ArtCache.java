package dev.waveplayer.media;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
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
import java.util.function.Supplier;

public final class ArtCache {
	private static final int MAX_ENTRIES = 48;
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
			BufferedImage square = square(source, 512);
			Palette palette = Palette.from(square(source, 64));
			NativeImage coverPixels = nativeImage(rounded(square, 96));
			Minecraft.getInstance().execute(() -> register(url, coverPixels, palette));
		} catch (Exception e) {
			FAILED.add(url);
			LOADING.remove(url);
		}
	}

	private void register(String url, NativeImage coverPixels, Palette palette) {
		try {
			TextureManager manager = Minecraft.getInstance().getTextureManager();
			String hash = hash(url);
			Identifier coverId = Identifier.fromNamespaceAndPath(WavePlayerClient.MOD_ID, "art/" + hash);
			DynamicTexture cover = new LinearArtTexture(() -> "Wave Player artwork", coverPixels);
			manager.register(coverId, cover);
			Art art = new Art(coverId, palette);

			cache.put(url, art);
			while (cache.size() > MAX_ENTRIES) {
				var iterator = cache.entrySet().iterator();
				if (!iterator.hasNext()) break;
				Art removed = iterator.next().getValue();
				iterator.remove();
				manager.release(removed.coverId());
			}
		} catch (Exception e) {
			coverPixels.close();
			FAILED.add(url);
		} finally {
			LOADING.remove(url);
		}
	}

	private static BufferedImage square(BufferedImage source, int size) {
		BufferedImage out = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
		Graphics2D graphics = out.createGraphics();
		graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
		graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		graphics.setRenderingHint(RenderingHints.KEY_ALPHA_INTERPOLATION, RenderingHints.VALUE_ALPHA_INTERPOLATION_QUALITY);
		graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		int sourceSize = Math.min(source.getWidth(), source.getHeight());
		int sx = (source.getWidth() - sourceSize) / 2;
		int sy = (source.getHeight() - sourceSize) / 2;
		graphics.drawImage(source, 0, 0, size, size, sx, sy, sx + sourceSize, sy + sourceSize, null);
		graphics.dispose();
		return out;
	}

	private static BufferedImage rounded(BufferedImage source, int radius) {
		int width = source.getWidth();
		int height = source.getHeight();
		BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
		float r = Math.min(radius, Math.min(width, height) / 2f);
		float halfWidth = width / 2f;
		float halfHeight = height / 2f;
		for (int y = 0; y < height; y++) {
			for (int x = 0; x < width; x++) {
				float qx = Math.abs(x + 0.5f - halfWidth) - halfWidth + r;
				float qy = Math.abs(y + 0.5f - halfHeight) - halfHeight + r;
				float outside = (float) Math.sqrt(Math.max(qx, 0f) * Math.max(qx, 0f)
						+ Math.max(qy, 0f) * Math.max(qy, 0f))
						+ Math.min(Math.max(qx, qy), 0f) - r;
				float coverage = Math.max(0f, Math.min(1f, 0.5f - outside));
				int color = source.getRGB(x, y);
				int alpha = Math.round(((color >>> 24) & 0xFF) * coverage);
				out.setRGB(x, y, (alpha << 24) | (color & 0xFFFFFF));
			}
		}
		return out;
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

	public record Art(Identifier coverId, Palette palette) {
	}

	private static final class LinearArtTexture extends DynamicTexture {
		private LinearArtTexture(Supplier<String> label, NativeImage pixels) {
			super(label, pixels);
			sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		}
	}
}
