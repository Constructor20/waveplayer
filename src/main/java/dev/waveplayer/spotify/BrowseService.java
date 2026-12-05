package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.waveplayer.config.WaveConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class BrowseService {
	private static final Logger LOGGER = LoggerFactory.getLogger("waveplayer");
	private static final int PAGE_SIZE = 50;
	private static final int MAX_PAGES = 20;
	private final SpotifyApi api;
	private final ExecutorService actions = Executors.newFixedThreadPool(2, r -> {
		Thread thread = new Thread(r, "WavePlayer browse");
		thread.setDaemon(true);
		return thread;
	});
	private final AtomicInteger collectionVersion = new AtomicInteger();

	private volatile List<LibraryItem> playlists = List.of();
	private volatile List<LibraryItem> albums = List.of();
	private volatile List<LibraryItem> artists = List.of();
	private volatile List<LibraryItem> shows = List.of();
	private volatile List<Track> liked = List.of();
	private volatile int likedTotal;
	private volatile List<Track> episodes = List.of();
	private volatile int episodesTotal;
	private volatile List<Track> recent = List.of();
	private volatile boolean loading;
	private volatile boolean loaded;
	private volatile long loadedAt;
	private volatile String message = "";
	private volatile LibraryCollection collection = LibraryCollection.EMPTY;
	private volatile boolean collectionLoading;
	private volatile boolean collectionLoadingMore;
	private volatile int collectionOffset;
	private volatile int collectionTotal;
	private volatile String collectionMessage = "";

	public BrowseService(WaveConfig config) {
		this.api = new SpotifyApi(config);
	}

	public void shutdown() {
		actions.shutdownNow();
	}

	public void ensureLoaded() {
		if (loading) return;
		if (!loaded) {
			load(false);
		} else if (System.currentTimeMillis() - loadedAt > 60_000L) {
			load(true);
		}
	}

	public void load(boolean force) {
		if (loading) return;
		if (loaded && !force) return;
		if (!api.isAuthenticated()) {
			loading = false;
			loaded = true;
			loadedAt = System.currentTimeMillis();
			message = "Connect Spotify to open your library.";
			return;
		}
		loading = true;
		message = "";
		actions.execute(() -> {
			List<LibraryItem> foundPlaylists = List.of();
			List<LibraryItem> foundAlbums = List.of();
			List<LibraryItem> foundArtists = List.of();
			List<LibraryItem> foundShows = List.of();
			List<Track> foundLiked = List.of();
			List<Track> foundEpisodes = List.of();
			List<Track> foundRecent = List.of();
			boolean playlistsOk = false;
			boolean albumsOk = false;
			boolean artistsOk = false;
			boolean showsOk = false;
			boolean likedOk = false;
			boolean episodesOk = false;
			boolean recentOk = false;
			int foundLikedTotal = 0;
			int foundEpisodesTotal = 0;
			String firstError = "";

			try {
				foundPlaylists = loadAllPlaylists();
				playlistsOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				foundAlbums = loadAllAlbums();
				albumsOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				foundArtists = loadAllArtists();
				artistsOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				foundShows = loadAllShows();
				showsOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				Page page = loadLikedPage(0);
				foundLiked = page.tracks();
				foundLikedTotal = page.total();
				likedOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				Page page = loadSavedEpisodesPage(0);
				foundEpisodes = page.tracks();
				foundEpisodesTotal = page.total();
				episodesOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}
			try {
				foundRecent = parseRecent(api.get("/me/player/recently-played?limit=20"));
				recentOk = true;
			} catch (Exception e) {
				firstError = friendly(e, firstError);
			}

			if (playlistsOk) playlists = foundPlaylists;
			if (albumsOk) albums = foundAlbums;
			if (artistsOk) artists = foundArtists;
			if (showsOk) shows = foundShows;
			if (likedOk) {
				liked = foundLiked;
				likedTotal = foundLikedTotal;
			}
			if (episodesOk) {
				episodes = foundEpisodes;
				episodesTotal = foundEpisodesTotal;
			}
			if (recentOk) recent = foundRecent;
			loading = false;
			loaded = true;
			loadedAt = System.currentTimeMillis();
			message = firstError;
			LOGGER.info("Library loaded: playlists={}, albums={}, artists={}, shows={}, liked={}/{} ({}), "
							+ "episodes={}/{} ({}), recent={}, error={}",
					playlists.size(), albums.size(), artists.size(), shows.size(), liked.size(), likedTotal,
					likedOk ? "ok" : "failed", episodes.size(), episodesTotal, episodesOk ? "ok" : "failed",
					recent.size(), firstError);
		});
	}

	public List<LibraryItem> playlists() {
		return playlists;
	}

	public List<LibraryItem> albums() {
		return albums;
	}

	public List<LibraryItem> artists() {
		return artists;
	}

	public List<LibraryItem> shows() {
		return shows;
	}

	public List<Track> liked() {
		return liked;
	}

	public List<Track> episodes() {
		return episodes;
	}

	public int episodesTotal() {
		return episodesTotal;
	}

	public boolean hasPodcasts() {
		return !shows.isEmpty() || !episodes.isEmpty() || episodesTotal > 0;
	}

	public List<Track> recent() {
		return recent;
	}

	public boolean loading() {
		return loading;
	}

	public String message() {
		return message;
	}

	public LibraryItem likedItem() {
		String art = liked.isEmpty() ? "" : liked.get(0).artUrl();
		int count = likedTotal > 0 ? likedTotal : liked.size();
		String subtitle = count == 0 ? "Playlist" : "Playlist · " + count + " songs";
		return new LibraryItem(LibraryItem.Kind.LIKED, "liked", "", "Liked Songs", subtitle, art);
	}

	public LibraryItem episodesItem() {
		if (episodesTotal <= 0 && episodes.isEmpty()) return null;
		String art = episodes.isEmpty() ? "" : episodes.get(0).artUrl();
		int count = episodesTotal > 0 ? episodesTotal : episodes.size();
		String subtitle = "Saved episodes · " + count;
		return new LibraryItem(LibraryItem.Kind.EPISODES, "saved-episodes", "", "Your Episodes", subtitle, art);
	}

	public LibraryCollection collection() {
		return collection;
	}

	public boolean collectionLoading() {
		return collectionLoading;
	}

	public boolean collectionLoadingMore() {
		return collectionLoadingMore;
	}

	public boolean collectionHasMore() {
		return collection.source() != null && collectionOffset > 0 && collectionOffset < collectionTotal;
	}

	public String collectionMessage() {
		return collectionMessage;
	}

	public void open(LibraryItem item) {
		if (item == null || !item.collection()) return;
		int version = collectionVersion.incrementAndGet();
		collectionLoading = true;
		collectionLoadingMore = false;
		collectionOffset = 0;
		collectionTotal = 0;
		collectionMessage = "";
		collection = new LibraryCollection(item, item.name(), item.subtitle(), item.artUrl(),
				item.uri(), List.of(), "");
		actions.execute(() -> {
			LibraryCollection loadedCollection = null;
			Page page = null;
			String error = "";
			try {
				page = loadPage(item, 0);
				String emptyMessage = page.tracks().isEmpty() && item.kind() == LibraryItem.Kind.LIKED
						? "Your liked songs will appear here."
						: page.tracks().isEmpty() && item.kind() == LibraryItem.Kind.EPISODES
						? "Episodes you save will appear here." : "";
				loadedCollection = new LibraryCollection(item, item.name(), item.subtitle(), item.artUrl(),
						item.kind() == LibraryItem.Kind.LIKED || item.kind() == LibraryItem.Kind.EPISODES
								? "" : item.uri(), page.tracks(), emptyMessage);
			} catch (Exception e) {
				if (e instanceof SpotifyApi.ApiException apiException && apiException.status() == 403
						&& item.kind() == LibraryItem.Kind.PLAYLIST) {
					error = "Spotify doesn't expose tracks for playlists you follow. Press Play to start it.";
				} else {
					error = friendly(e, "Couldn't load this collection.");
				}
			}
			if (version != collectionVersion.get()) return;
			collection = loadedCollection == null
					? new LibraryCollection(item, item.name(), item.subtitle(), item.artUrl(), item.uri(), List.of(), error)
					: loadedCollection;
			if (page != null) {
				collectionOffset = page.nextOffset();
				collectionTotal = page.total();
			}
			collectionMessage = error;
			collectionLoading = false;
			if (!error.isBlank()) {
				LOGGER.warn("Collection load failed for {} ({}): {}", item.name(), item.kind(), error);
			}
		});
	}

	public void loadMoreCollection() {
		LibraryCollection current = collection;
		if (current.source() == null || collectionLoading || collectionLoadingMore) return;
		int offset = collectionOffset;
		if (offset <= 0 || offset >= collectionTotal) return;
		int version = collectionVersion.get();
		collectionLoadingMore = true;
		collectionMessage = "";
		actions.execute(() -> {
			try {
				Page page = loadPage(current.source(), offset);
				if (version != collectionVersion.get()) return;
				List<Track> merged = new ArrayList<>(current.tracks());
				merged.addAll(page.tracks());
				collectionOffset = page.nextOffset();
				collectionTotal = page.total();
				collection = new LibraryCollection(current.source(), current.name(), current.subtitle(),
						current.artUrl(), current.uri(), List.copyOf(merged), current.message());
			} catch (Exception e) {
				if (version == collectionVersion.get()) {
					collectionMessage = friendly(e, "Couldn't load more tracks.");
					LOGGER.warn("Collection page failed for {} ({}): {}", current.name(), current.source().kind(),
							collectionMessage);
				}
			} finally {
				if (version == collectionVersion.get()) collectionLoadingMore = false;
			}
		});
	}

	public void closeCollection() {
		collectionVersion.incrementAndGet();
		collection = LibraryCollection.EMPTY;
		collectionMessage = "";
		collectionLoading = false;
		collectionLoadingMore = false;
		collectionOffset = 0;
		collectionTotal = 0;
	}

	private List<LibraryItem> loadAllPlaylists() throws Exception {
		List<LibraryItem> found = new ArrayList<>();
		int offset = 0;
		int total = 0;
		for (int page = 0; page < MAX_PAGES; page++) {
			JsonObject json = api.get("/me/playlists?limit=" + PAGE_SIZE + "&offset=" + offset);
			found.addAll(parsePlaylists(json));
			int size = pageSize(json, "items");
			offset += size;
			total = integer(json, "total");
			if (size == 0 || offset >= total) break;
		}
		LOGGER.info("Playlists from Spotify: {} / {}", found.size(), total);
		return List.copyOf(found);
	}

	private List<LibraryItem> loadAllAlbums() throws Exception {
		List<LibraryItem> found = new ArrayList<>();
		int offset = 0;
		for (int page = 0; page < MAX_PAGES; page++) {
			JsonObject json = api.get("/me/albums?limit=" + PAGE_SIZE + "&offset=" + offset);
			found.addAll(parseAlbums(json));
			int size = pageSize(json, "items");
			offset += size;
			if (size == 0 || offset >= integer(json, "total")) break;
		}
		return List.copyOf(found);
	}

	private List<LibraryItem> loadAllArtists() throws Exception {
		List<LibraryItem> found = new ArrayList<>();
		String after = "";
		for (int page = 0; page < MAX_PAGES; page++) {
			String path = "/me/following?type=artist&limit=" + PAGE_SIZE;
			if (!after.isBlank()) path += "&after=" + SpotifyApi.enc(after);
			JsonObject json = api.get(path);
			found.addAll(parseArtists(json));
			JsonObject artists = object(json, "artists");
			int size = artists == null ? 0 : pageSize(artists, "items");
			String next = artists == null ? "" : string(object(artists, "cursors"), "after");
			if (size == 0 || next.isBlank() || next.equals(after) || found.size() >= integer(artists, "total")) break;
			after = next;
		}
		return List.copyOf(found);
	}

	private List<LibraryItem> loadAllShows() throws Exception {
		List<LibraryItem> found = new ArrayList<>();
		int offset = 0;
		int total = 0;
		for (int page = 0; page < MAX_PAGES; page++) {
			JsonObject json = api.get("/me/shows?limit=" + PAGE_SIZE + "&offset=" + offset);
			found.addAll(parseShows(json));
			int size = pageSize(json, "items");
			offset += size;
			total = integer(json, "total");
			if (size == 0 || offset >= total) break;
		}
		LOGGER.info("Podcast shows from Spotify: {} / {}", found.size(), total);
		return List.copyOf(found);
	}

	private Page loadPage(LibraryItem item, int offset) throws Exception {
		return switch (item.kind()) {
			case PLAYLIST -> loadPlaylistPage(item, offset);
			case ALBUM -> loadAlbumPage(item, offset);
			case LIKED -> loadLikedPage(offset);
			case SHOW -> loadShowPage(item, offset);
			case EPISODES -> loadSavedEpisodesPage(offset);
			default -> new Page(List.of(), 0, 0);
		};
	}

	private Page loadPlaylistPage(LibraryItem item, int offset) throws Exception {
		JsonObject json = api.get("/playlists/" + item.id() + "/items?limit=50&offset=" + Math.max(0, offset));
		List<Track> tracks = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items != null) {
			for (JsonElement element : items) {
				if (!element.isJsonObject()) continue;
				JsonObject row = element.getAsJsonObject();
				JsonObject track = object(row, "item");
				if (track == null) track = object(row, "track");
				if (track == null) continue;
				Track parsed = Track.fromJson(track);
				if (!parsed.uri().isBlank()) tracks.add(parsed);
			}
		}
		int next = offset + (items == null ? 0 : items.size());
		return new Page(List.copyOf(tracks), next, Math.max(integer(json, "total"), next));
	}

	private Page loadAlbumPage(LibraryItem item, int offset) throws Exception {
		JsonObject json = api.get("/albums/" + item.id() + "/tracks?limit=50&offset=" + Math.max(0, offset));
		List<Track> tracks = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items != null) {
			for (JsonElement element : items) {
				if (!element.isJsonObject()) continue;
				Track parsed = Track.fromJson(element.getAsJsonObject());
				if (parsed.uri().isBlank()) continue;
				tracks.add(new Track(parsed.id(), parsed.uri(), parsed.name(), parsed.artists(), item.name(),
						item.artUrl(), parsed.durationMs(), parsed.episode(), parsed.explicit()));
			}
		}
		int next = offset + (items == null ? 0 : items.size());
		return new Page(List.copyOf(tracks), next, Math.max(integer(json, "total"), next));
	}

	private Page loadShowPage(LibraryItem item, int offset) throws Exception {
		JsonObject json = api.get("/shows/" + item.id() + "/episodes?limit=50&offset=" + Math.max(0, offset));
		List<Track> tracks = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items != null) {
			for (JsonElement element : items) {
				if (!element.isJsonObject()) continue;
				Track parsed = Track.fromJson(element.getAsJsonObject());
				if (parsed.uri().isBlank()) continue;
				String showName = parsed.artists().isBlank() ? item.name() : parsed.artists();
				String album = parsed.album().isBlank() ? item.name() : parsed.album();
				String art = parsed.artUrl().isBlank() ? item.artUrl() : parsed.artUrl();
				tracks.add(new Track(parsed.id(), parsed.uri(), parsed.name(), showName, album, art,
						parsed.durationMs(), true, parsed.explicit()));
			}
		}
		int next = offset + (items == null ? 0 : items.size());
		return new Page(List.copyOf(tracks), next, Math.max(integer(json, "total"), next));
	}

	private Page loadLikedPage(int offset) throws Exception {
		JsonObject json = api.get("/me/tracks?limit=50&offset=" + Math.max(0, offset));
		JsonArray items = array(json, "items");
		int next = offset + (items == null ? 0 : items.size());
		return new Page(parseSavedTracks(json), next, Math.max(integer(json, "total"), next));
	}

	private Page loadSavedEpisodesPage(int offset) throws Exception {
		JsonObject json = api.get("/me/episodes?limit=50&offset=" + Math.max(0, offset));
		JsonArray items = array(json, "items");
		int next = offset + (items == null ? 0 : items.size());
		return new Page(parseSavedEpisodes(json), next, Math.max(integer(json, "total"), next));
	}

	private record Page(List<Track> tracks, int nextOffset, int total) {
	}

	private static List<LibraryItem> parsePlaylists(JsonObject json) {
		List<LibraryItem> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject playlist = element.getAsJsonObject();
			String id = string(playlist, "id");
			String name = string(playlist, "name");
			String uri = string(playlist, "uri");
			if (id.isBlank() || name.isBlank() || uri.isBlank()) continue;
			String owner = "";
			JsonObject ownerObject = object(playlist, "owner");
			if (ownerObject != null) owner = string(ownerObject, "display_name");
			int total = 0;
			JsonObject count = object(playlist, "items");
			if (count == null) count = object(playlist, "tracks");
			if (count != null) total = integer(count, "total");
			String subtitle = owner.isBlank() ? "Playlist" : "Playlist · " + owner;
			if (total > 0) subtitle += " · " + total + " songs";
			found.add(new LibraryItem(LibraryItem.Kind.PLAYLIST, id, uri, name, subtitle,
					Track.imageUrl(playlist.get("images"))));
		}
		return List.copyOf(found);
	}

	private static List<LibraryItem> parseAlbums(JsonObject json) {
		List<LibraryItem> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject album = object(element.getAsJsonObject(), "album");
			if (album == null) continue;
			String id = string(album, "id");
			String name = string(album, "name");
			String uri = string(album, "uri");
			if (id.isBlank() || name.isBlank() || uri.isBlank()) continue;
			String artists = artists(album);
			String subtitle = artists.isBlank() ? "Album" : "Album · " + artists;
			found.add(new LibraryItem(LibraryItem.Kind.ALBUM, id, uri, name, subtitle,
					Track.imageUrl(album.get("images"))));
		}
		return List.copyOf(found);
	}

	private static List<LibraryItem> parseArtists(JsonObject json) {
		List<LibraryItem> found = new ArrayList<>();
		JsonObject artistsObject = object(json, "artists");
		JsonArray items = artistsObject == null ? null : array(artistsObject, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject artist = element.getAsJsonObject();
			String id = string(artist, "id");
			String name = string(artist, "name");
			String uri = string(artist, "uri");
			if (id.isBlank() || name.isBlank() || uri.isBlank()) continue;
			found.add(new LibraryItem(LibraryItem.Kind.ARTIST, id, uri, name, "Artist",
					Track.imageUrl(artist.get("images"))));
		}
		return List.copyOf(found);
	}

	private static List<LibraryItem> parseShows(JsonObject json) {
		List<LibraryItem> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject show = object(element.getAsJsonObject(), "show");
			if (show == null) show = element.getAsJsonObject();
			String id = string(show, "id");
			String name = string(show, "name");
			String uri = string(show, "uri");
			if (id.isBlank() || name.isBlank() || uri.isBlank()) continue;
			String publisher = string(show, "publisher");
			int total = integer(show, "total_episodes");
			String subtitle = publisher.isBlank() ? "Podcast" : "Podcast · " + publisher;
			if (total > 0) subtitle += " · " + total + " episodes";
			found.add(new LibraryItem(LibraryItem.Kind.SHOW, id, uri, name, subtitle,
					Track.imageUrl(show.get("images"))));
		}
		return List.copyOf(found);
	}

	private static List<Track> parseSavedTracks(JsonObject json) {
		List<Track> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject track = object(element.getAsJsonObject(), "track");
			if (track == null) track = object(element.getAsJsonObject(), "item");
			if (track == null) continue;
			Track parsed = Track.fromJson(track);
			if (!parsed.uri().isBlank()) found.add(parsed);
		}
		return List.copyOf(found);
	}

	private static List<Track> parseSavedEpisodes(JsonObject json) {
		List<Track> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject episode = object(element.getAsJsonObject(), "episode");
			if (episode == null) episode = object(element.getAsJsonObject(), "item");
			if (episode == null) continue;
			Track parsed = Track.fromJson(episode);
			if (!parsed.uri().isBlank()) found.add(parsed);
		}
		return List.copyOf(found);
	}

	private static List<Track> parseRecent(JsonObject json) {
		List<Track> found = new ArrayList<>();
		JsonArray items = array(json, "items");
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject track = object(element.getAsJsonObject(), "track");
			if (track == null) track = object(element.getAsJsonObject(), "item");
			if (track == null) continue;
			Track parsed = Track.fromJson(track);
			if (!parsed.uri().isBlank()) found.add(parsed);
		}
		return List.copyOf(found);
	}

	private static String artists(JsonObject json) {
		JsonArray array = array(json, "artists");
		if (array == null) return "";
		List<String> names = new ArrayList<>();
		for (JsonElement element : array) {
			if (!element.isJsonObject()) continue;
			String name = string(element.getAsJsonObject(), "name");
			if (!name.isBlank()) names.add(name);
		}
		return String.join(", ", names);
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

	private static int pageSize(JsonObject parent, String key) {
		JsonArray array = array(parent, key);
		return array == null ? 0 : array.size();
	}

	private static String string(JsonObject json, String key) {
		if (json == null) return "";
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	private static int integer(JsonObject json, String key) {
		if (json == null) return 0;
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsInt() : 0;
	}

	private static String friendly(Exception e, String fallback) {
		if (e instanceof SpotifyApi.ApiException apiException) return apiException.getMessage();
		return fallback;
	}
}
