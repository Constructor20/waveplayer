package dev.waveplayer.lyrics;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.waveplayer.spotify.Track;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LyricsService {
	private static final Pattern TIMESTAMP = Pattern.compile("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]");
	private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "WavePlayer lyrics");
		thread.setDaemon(true);
		return thread;
	});

	private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
	private final Map<String, Lyrics> cache = new LinkedHashMap<>(32, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Lyrics> eldest) {
			return size() > 64;
		}
	};
	private final Set<String> loading = ConcurrentHashMap.newKeySet();
	private volatile Lyrics lyrics = Lyrics.NONE;
	private volatile String currentKey = "";

	public Lyrics current() {
		return lyrics;
	}

	public String currentKey() {
		return currentKey;
	}

	public void load(Track track) {
		if (track == null || track.uri().isBlank() || track.episode()) {
			currentKey = "";
			lyrics = Lyrics.NONE;
			return;
		}
		String key = track.key() + "|" + track.name() + "|" + track.artists() + "|" + track.durationMs();
		if (key.equals(currentKey)) return;
		currentKey = key;
		Lyrics cached;
		synchronized (cache) {
			cached = cache.get(key);
		}
		if (cached != null) {
			lyrics = cached;
			return;
		}
		lyrics = Lyrics.LOADING;
		if (!loading.add(key)) return;
		EXECUTOR.execute(() -> {
			Lyrics result;
			try {
				result = fetch(track);
			} catch (Exception e) {
				result = Lyrics.EMPTY;
			}
			synchronized (cache) {
				cache.put(key, result);
			}
			loading.remove(key);
			if (key.equals(currentKey)) {
				lyrics = result;
			}
		});
	}

	private Lyrics fetch(Track track) throws Exception {
		String query = "artist_name=" + enc(track.artists())
				+ "&track_name=" + enc(track.name())
				+ "&album_name=" + enc(track.album())
				+ "&duration=" + (track.durationMs() / 1000L);
		JsonObject result = getJson("https://lrclib.net/api/get?" + query);
		Lyrics lyrics = fromResult(result);
		if (lyrics != null) return lyrics;

		JsonObject search = getJson("https://lrclib.net/api/search?track_name=" + enc(track.name())
				+ "&artist_name=" + enc(track.artists()));
		if (search != null) {
			JsonArray array = search.has("results") && search.get("results").isJsonArray()
					? search.getAsJsonArray("results") : null;
			if (array == null) array = search.isJsonArray() ? search.getAsJsonArray() : null;
			if (array != null) {
				for (JsonElement element : array) {
					if (!element.isJsonObject()) continue;
					Lyrics candidate = fromResult(element.getAsJsonObject());
					if (candidate != null && candidate.synced()) return candidate;
					if (candidate != null && lyrics == null) lyrics = candidate;
				}
			}
		}
		return lyrics == null ? Lyrics.EMPTY : lyrics;
	}

	private JsonObject getJson(String url) throws Exception {
		HttpRequest request = HttpRequest.newBuilder(URI.create(url))
				.timeout(Duration.ofSeconds(15))
				.header("User-Agent", "WavePlayer/1.0.0 (Minecraft Fabric mod)")
				.header("Accept", "application/json")
				.GET()
				.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		if (response.statusCode() != 200 || response.body() == null || response.body().isBlank()) return null;
		JsonElement parsed = JsonParser.parseString(response.body());
		if (parsed.isJsonObject()) return parsed.getAsJsonObject();
		if (parsed.isJsonArray()) {
			JsonObject wrapper = new JsonObject();
			wrapper.add("results", parsed);
			return wrapper;
		}
		return null;
	}

	private Lyrics fromResult(JsonObject json) {
		if (json == null) return null;
		String synced = string(json, "syncedLyrics");
		if (!synced.isBlank()) {
			List<Lyrics.Line> lines = parse(synced);
			if (!lines.isEmpty()) return new Lyrics(Lyrics.State.SYNCED, lines, "");
		}
		String plain = string(json, "plainLyrics");
		if (!plain.isBlank()) {
			List<Lyrics.Line> lines = new ArrayList<>();
			for (String line : plain.split("\\R")) {
				String trimmed = line.trim();
				if (!trimmed.isEmpty()) lines.add(new Lyrics.Line(0L, trimmed));
			}
			return lines.isEmpty() ? Lyrics.EMPTY : new Lyrics(Lyrics.State.PLAIN, lines, "Not time-synced");
		}
		return null;
	}

	private List<Lyrics.Line> parse(String synced) {
		List<Lyrics.Line> lines = new ArrayList<>();
		for (String raw : synced.split("\\R")) {
			Matcher matcher = TIMESTAMP.matcher(raw);
			long lastTime = -1L;
			int end = 0;
			while (matcher.find()) {
				long minutes = Long.parseLong(matcher.group(1));
				long seconds = Long.parseLong(matcher.group(2));
				String fraction = matcher.group(3);
				long millis = 0L;
				if (fraction != null) {
					long value = Long.parseLong(fraction);
					millis = fraction.length() == 1 ? value * 100L : fraction.length() == 2 ? value * 10L : value;
				}
				lastTime = minutes * 60_000L + seconds * 1000L + millis;
				end = matcher.end();
			}
			if (lastTime >= 0L) {
				String text = raw.substring(end).trim();
				if (!text.isEmpty()) lines.add(new Lyrics.Line(lastTime, text));
			}
		}
		lines.sort(java.util.Comparator.comparingLong(Lyrics.Line::timeMs));
		return lines;
	}

	private static String string(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	private static String enc(String value) {
		return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
	}
}
