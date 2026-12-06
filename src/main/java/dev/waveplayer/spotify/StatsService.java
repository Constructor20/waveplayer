package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.waveplayer.config.WaveConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Your tops": rankings built from {@code GET /me/top/{tracks,artists}} (needs the user-top-read scope) and
 * {@code GET /me/player/recently-played}. Spotify has no top-albums or top-genres endpoint, so those are scored
 * from the top tracks / top artists (rank 1 weighs 50, rank 50 weighs 1).
 */
public final class StatsService {
	private static final Logger LOGGER = LoggerFactory.getLogger("WavePlayer stats");
	private static final long CACHE_MS = 10 * 60_000L;

	private final SpotifyApi api;
	private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
		Thread thread = new Thread(r, "WavePlayer stats");
		thread.setDaemon(true);
		return thread;
	});
	private final Map<Range, Stats> cache = new EnumMap<>(Range.class);
	private static final long ERROR_RETRY_MS = 15_000L;
	private final WaveConfig config;
	private volatile Range loadingRange;
	private String scopesSeen = "";

	public StatsService(WaveConfig config) {
		this.config = config;
		this.api = new SpotifyApi(config);
	}

	public void shutdown() {
		executor.shutdownNow();
	}

	public synchronized Stats get(Range range) {
		// A reconnect that grants new scopes makes every cached error (403 "insufficient scope") obsolete.
		String scopes = config.grantedScopes == null ? "" : config.grantedScopes;
		if (!scopes.equals(scopesSeen)) {
			scopesSeen = scopes;
			cache.clear();
		}
		Stats stats = cache.get(range);
		long age = stats == null ? Long.MAX_VALUE : System.currentTimeMillis() - stats.loadedAt();
		boolean failed = stats != null && !stats.message().isBlank();
		boolean stale = stats == null || age > CACHE_MS || (failed && age > ERROR_RETRY_MS);
		if (stale && loadingRange != range) load(range);
		return stats;
	}

	public boolean loading(Range range) {
		return loadingRange == range;
	}

	public synchronized void invalidate() {
		cache.clear();
	}

	private void load(Range range) {
		loadingRange = range;
		executor.execute(() -> {
			Stats result;
			try {
				result = fetch(range);
			} catch (Exception e) {
				LOGGER.warn("Stats load failed for {}: {}", range, e.getMessage());
				result = Stats.error(range, BrowseService.scopeMessage(e, "Couldn't load your tops."));
			}
			synchronized (this) {
				cache.put(range, result);
			}
			if (loadingRange == range) loadingRange = null;
		});
	}

	private Stats fetch(Range range) throws Exception {
		JsonObject tracksJson = api.get("/me/top/tracks?limit=50&time_range=" + range.api());
		JsonObject artistsJson = api.get("/me/top/artists?limit=50&time_range=" + range.api());

		List<Track> tracks = new ArrayList<>();
		List<Integer> years = new ArrayList<>();
		JsonArray trackItems = array(tracksJson, "items");
		if (trackItems != null) {
			for (JsonElement element : trackItems) {
				if (!element.isJsonObject()) continue;
				Track track = Track.fromJson(element.getAsJsonObject());
				if (track.uri().isBlank()) continue;
				tracks.add(track);
				JsonObject album = object(element.getAsJsonObject(), "album");
				String date = album == null ? "" : string(album, "release_date");
				years.add(date.length() >= 4 ? parseYear(date) : 0);
			}
		}

		List<LibraryItem> artists = new ArrayList<>();
		Map<String, Integer> genreScore = new LinkedHashMap<>();
		JsonArray artistItems = array(artistsJson, "items");
		if (artistItems != null) {
			int rank = 0;
			for (JsonElement element : artistItems) {
				if (!element.isJsonObject()) continue;
				JsonObject artist = element.getAsJsonObject();
				String id = string(artist, "id");
				if (id.isBlank()) continue;
				rank++;
				List<String> genres = new ArrayList<>();
				JsonArray genreArray = array(artist, "genres");
				if (genreArray != null) {
					for (JsonElement genre : genreArray) {
						if (!genre.isJsonPrimitive()) continue;
						String name = genre.getAsString();
						genres.add(name);
						genreScore.merge(name, 51 - Math.min(50, rank), Integer::sum);
					}
				}
				String subtitle = genres.isEmpty() ? "Artist" : String.join(", ", genres.subList(0, Math.min(2, genres.size())));
				artists.add(new LibraryItem(LibraryItem.Kind.ARTIST, id, string(artist, "uri"), string(artist, "name"),
						subtitle, Track.imageUrl(artist.get("images"))));
			}
		}

		// Albums: weight each top track by its rank and add them up per album.
		Map<String, Ranked> albums = new LinkedHashMap<>();
		for (int i = 0; i < tracks.size(); i++) {
			Track track = tracks.get(i);
			LibraryItem album = track.albumItem();
			if (album == null) continue;
			int weight = 51 - Math.min(50, i + 1);
			Ranked current = albums.get(album.id());
			albums.put(album.id(), current == null ? new Ranked(album, weight, 1)
					: new Ranked(current.item(), current.score() + weight, current.count() + 1));
		}
		List<Ranked> topAlbums = new ArrayList<>(albums.values());
		topAlbums.sort((a, b) -> b.score() != a.score() ? Integer.compare(b.score(), a.score())
				: Integer.compare(b.count(), a.count()));

		// Artists ranked by how many of your top songs they're on (a different view than Spotify's affinity).
		Map<String, Ranked> byTracks = new LinkedHashMap<>();
		for (int i = 0; i < tracks.size(); i++) {
			LibraryItem artist = tracks.get(i).artistItem();
			if (artist == null) continue;
			int weight = 51 - Math.min(50, i + 1);
			Ranked current = byTracks.get(artist.id());
			byTracks.put(artist.id(), current == null ? new Ranked(artist, weight, 1)
					: new Ranked(current.item(), current.score() + weight, current.count() + 1));
		}
		List<Ranked> artistsBySongs = new ArrayList<>(byTracks.values());
		artistsBySongs.sort((a, b) -> b.count() != a.count() ? Integer.compare(b.count(), a.count())
				: Integer.compare(b.score(), a.score()));

		List<Genre> genres = new ArrayList<>();
		genreScore.entrySet().stream()
				.sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
				.limit(15)
				.forEach(entry -> genres.add(new Genre(entry.getKey(), entry.getValue())));

		List<Played> recent = new ArrayList<>();
		try {
			JsonObject recentJson = api.get("/me/player/recently-played?limit=50");
			JsonArray items = array(recentJson, "items");
			if (items != null) {
				for (JsonElement element : items) {
					if (!element.isJsonObject()) continue;
					JsonObject row = element.getAsJsonObject();
					Track track = Track.fromJson(object(row, "track"));
					if (track.uri().isBlank()) continue;
					recent.add(new Played(track, string(row, "played_at")));
				}
			}
		} catch (Exception e) {
			LOGGER.info("Recently played unavailable: {}", e.getMessage());
		}

		return new Stats(range, List.copyOf(tracks), List.copyOf(artists), List.copyOf(topAlbums),
				List.copyOf(artistsBySongs), List.copyOf(genres), List.copyOf(recent), summary(tracks, years), "",
				System.currentTimeMillis());
	}

	private static Summary summary(List<Track> tracks, List<Integer> years) {
		if (tracks.isEmpty()) return Summary.EMPTY;
		long total = 0;
		int explicit = 0;
		java.util.Set<String> artists = new java.util.HashSet<>();
		Map<Integer, Integer> yearCount = new LinkedHashMap<>();
		Map<Integer, Integer> decadeCount = new LinkedHashMap<>();
		int oldest = Integer.MAX_VALUE;
		int newest = 0;
		Track oldestTrack = null;
		Track newestTrack = null;
		for (int i = 0; i < tracks.size(); i++) {
			Track track = tracks.get(i);
			total += track.durationMs();
			if (track.explicit()) explicit++;
			for (String name : track.artists().split(", ")) artists.add(name);
			int year = i < years.size() ? years.get(i) : 0;
			if (year > 0) {
				yearCount.merge(year, 1, Integer::sum);
				decadeCount.merge(year / 10 * 10, 1, Integer::sum);
				if (year < oldest) {
					oldest = year;
					oldestTrack = track;
				}
				if (year > newest) {
					newest = year;
					newestTrack = track;
				}
			}
		}
		int topDecade = decadeCount.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0);
		int topYear = yearCount.entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse(0);
		return new Summary(tracks.size(), artists.size(), total, total / tracks.size(),
				Math.round(explicit * 100f / tracks.size()), topDecade, topYear,
				oldestTrack, oldest == Integer.MAX_VALUE ? 0 : oldest, newestTrack, newest);
	}

	private static int parseYear(String date) {
		try {
			return Integer.parseInt(date.substring(0, 4));
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	/** "5 min ago", "3 h ago", "2 d ago" from an ISO timestamp. */
	public static String ago(String isoTime) {
		try {
			Duration since = Duration.between(Instant.parse(isoTime), Instant.now());
			long minutes = Math.max(0, since.toMinutes());
			if (minutes < 1) return "just now";
			if (minutes < 60) return minutes + " min ago";
			long hours = minutes / 60;
			if (hours < 24) return hours + " h ago";
			return hours / 24 + " d ago";
		} catch (Exception e) {
			return "";
		}
	}

	private static JsonObject object(JsonObject parent, String key) {
		if (parent == null) return null;
		JsonElement element = parent.get(key);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	private static JsonArray array(JsonObject parent, String key) {
		if (parent == null) return null;
		JsonElement element = parent.get(key);
		return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
	}

	private static String string(JsonObject json, String key) {
		if (json == null) return "";
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	public enum Range {
		SHORT("short_term", "4 weeks"),
		MEDIUM("medium_term", "6 months"),
		LONG("long_term", "1 year");

		private final String api;
		private final String label;

		Range(String api, String label) {
			this.api = api;
			this.label = label;
		}

		public String api() {
			return api;
		}

		public String label() {
			return label;
		}
	}

	/** An album or artist with its aggregated score and how many top songs it accounts for. */
	public record Ranked(LibraryItem item, int score, int count) {
	}

	public record Genre(String name, int score) {
	}

	public record Played(Track track, String playedAt) {
	}

	public record Summary(int songs, int artists, long totalMs, long averageMs, int explicitPercent, int topDecade,
						  int topYear, Track oldestTrack, int oldestYear, Track newestTrack, int newestYear) {
		public static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0, 0, null, 0, null, 0);
	}

	public record Stats(Range range, List<Track> topTracks, List<LibraryItem> topArtists, List<Ranked> topAlbums,
						List<Ranked> artistsBySongs, List<Genre> genres, List<Played> recent, Summary summary,
						String message, long loadedAt) {
		static Stats error(Range range, String message) {
			return new Stats(range, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), Summary.EMPTY,
					message, System.currentTimeMillis());
		}
	}
}
