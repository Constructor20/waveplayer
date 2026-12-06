package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.waveplayer.config.WaveConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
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
	private final AtomicInteger artistVersion = new AtomicInteger();
	private volatile ArtistPage artist = ArtistPage.EMPTY;
	private volatile boolean artistLoading;
	private volatile boolean followBusy;
	private volatile String userId = "";
	private volatile Set<String> editablePlaylists = Set.of();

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

			if (userId.isBlank()) {
				try {
					JsonObject me = api.get("/me");
					userId = string(me, "id");
				} catch (Exception e) {
					LOGGER.info("Could not read the Spotify user id: {}", e.getMessage());
				}
			}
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

	public int collectionTotal() {
		return collectionTotal;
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

	public ArtistPage artist() {
		return artist;
	}

	public boolean artistLoading() {
		return artistLoading;
	}

	public boolean followBusy() {
		return followBusy;
	}

	/** Loads an artist profile and discography. Only uses endpoints still open to Development Mode apps. */
	public void openArtist(LibraryItem item) {
		if (item == null || item.kind() != LibraryItem.Kind.ARTIST || item.id().isBlank()) return;
		int version = artistVersion.incrementAndGet();
		artist = ArtistPage.placeholder(item);
		artistLoading = true;
		actions.execute(() -> {
			String name = item.name();
			String art = item.artUrl();
			String genres = "";
			String error = "";
			List<Track> popular = List.of();
			List<LibraryItem> albums = new ArrayList<>();
			List<LibraryItem> singles = new ArrayList<>();
			List<LibraryItem> compilations = new ArrayList<>();
			try {
				JsonObject profile = api.get("/artists/" + item.id());
				if (!string(profile, "name").isBlank()) name = string(profile, "name");
				String profileArt = Track.imageUrl(profile.get("images"));
				if (!profileArt.isBlank()) art = profileArt;
				genres = joinStrings(array(profile, "genres"), 3);
			} catch (Exception e) {
				LOGGER.warn("Artist profile failed for {}: {}", item.name(), e.getMessage());
			}
			try {
				for (Release release : loadArtistReleases(item.id())) {
					switch (release.type()) {
						case "single" -> singles.add(release.item());
						case "compilation" -> compilations.add(release.item());
						default -> albums.add(release.item());
					}
				}
			} catch (Exception e) {
				error = friendly(e, "Couldn't load this artist's releases.");
				LOGGER.warn("Artist releases failed for {}: {}", item.name(), error);
			}
			try {
				popular = loadPopular(item.id(), name);
			} catch (Exception e) {
				LOGGER.debug("Popular tracks unavailable for {}: {}", name, e.getMessage());
			}
			if (version != artistVersion.get()) return;
			artist = new ArtistPage(item, name, genres, art, popular, List.copyOf(albums), List.copyOf(singles),
					List.copyOf(compilations), false, false, error);
			artistLoading = false;
			refreshFollowing(item, version);
		});
	}

	public void closeArtist() {
		artistVersion.incrementAndGet();
		artist = ArtistPage.EMPTY;
		artistLoading = false;
	}

	/** Follows or unfollows through the unified /me/library endpoint (PUT/DELETE /me/following were removed). */
	public void toggleFollow() {
		ArtistPage current = artist;
		if (current.source() == null || !current.followKnown() || followBusy) return;
		boolean target = !current.following();
		int version = artistVersion.get();
		followBusy = true;
		artist = current.withFollowing(target);
		actions.execute(() -> {
			try {
				String encoded = SpotifyApi.enc(current.uri());
				if (target) api.put("/me/library?uris=" + encoded, null);
				else api.delete("/me/library?uris=" + encoded);
				loaded = false;
			} catch (Exception e) {
				if (version == artistVersion.get()) {
					artist = artist.withFollowing(!target).withMessage(friendly(e, "Couldn't update this artist."));
				}
			} finally {
				followBusy = false;
			}
		});
	}

	private void refreshFollowing(LibraryItem item, int version) {
		try {
			JsonElement element = api.getElement("/me/library/contains?uris=" + SpotifyApi.enc(item.uri()));
			if (element != null && element.isJsonArray() && !element.getAsJsonArray().isEmpty()
					&& version == artistVersion.get()) {
				artist = artist.withFollowing(element.getAsJsonArray().get(0).getAsBoolean());
			}
		} catch (Exception e) {
			LOGGER.debug("Follow state unavailable for {}: {}", item.name(), e.getMessage());
		}
	}

	/** Top tracks replacement: search the artist's catalogue and keep tracks this artist is credited on. */
	private List<Track> loadPopular(String artistId, String artistName) throws Exception {
		String query = "artist:\"" + artistName.replace("\"", "") + "\"";
		JsonObject json = api.get("/search?q=" + SpotifyApi.enc(query) + "&type=track&limit=10");
		JsonArray items = array(object(json, "tracks"), "items");
		List<Track> found = new ArrayList<>();
		if (items == null) return List.of();
		for (JsonElement element : items) {
			if (found.size() >= 5) break;
			if (!element.isJsonObject()) continue;
			JsonObject track = element.getAsJsonObject();
			if (!credits(track, artistId)) continue;
			Track parsed = Track.fromJson(track);
			if (!parsed.uri().isBlank()) found.add(parsed);
		}
		return List.copyOf(found);
	}

	private static boolean credits(JsonObject track, String artistId) {
		JsonArray artists = array(track, "artists");
		if (artists == null) return false;
		for (JsonElement artist : artists) {
			if (artist.isJsonObject() && artistId.equals(string(artist.getAsJsonObject(), "id"))) return true;
		}
		return false;
	}

	private List<Release> loadArtistReleases(String artistId) throws Exception {
		List<Release> found = new ArrayList<>();
		int limit = 50;
		int offset = 0;
		for (int page = 0; page < 6; page++) {
			JsonObject json;
			try {
				json = api.get("/artists/" + artistId + "/albums?include_groups=album,single,compilation&limit="
						+ limit + "&offset=" + offset);
			} catch (SpotifyApi.ApiException e) {
				// Some Development Mode quotas cap page size; retry once with a small page.
				if (e.status() != 400 || limit == 10) throw e;
				limit = 10;
				page--;
				continue;
			}
			JsonArray items = array(json, "items");
			if (items == null || items.isEmpty()) break;
			for (JsonElement element : items) {
				if (!element.isJsonObject()) continue;
				Release release = parseRelease(element.getAsJsonObject());
				if (release != null) found.add(release);
			}
			offset += items.size();
			if (offset >= integer(json, "total") || string(json, "next").isBlank()) break;
		}
		return found;
	}

	private record Release(String type, LibraryItem item) {
	}

	private static Release parseRelease(JsonObject album) {
		String id = string(album, "id");
		String name = string(album, "name");
		String uri = string(album, "uri");
		if (id.isBlank() || name.isBlank() || uri.isBlank()) return null;
		String type = string(album, "album_type");
		String label = switch (type) {
			case "single" -> integer(album, "total_tracks") > 3 ? "EP" : "Single";
			case "compilation" -> "Compilation";
			default -> "Album";
		};
		String date = string(album, "release_date");
		String subtitle = date.length() >= 4 ? label + " · " + date.substring(0, 4) : label;
		return new Release(type, new LibraryItem(LibraryItem.Kind.ALBUM, id, uri, name, subtitle,
				Track.imageUrl(album.get("images"))));
	}

	private static String joinStrings(JsonArray array, int max) {
		if (array == null) return "";
		List<String> values = new ArrayList<>();
		for (JsonElement element : array) {
			if (values.size() >= max) break;
			if (element.isJsonPrimitive() && !element.getAsString().isBlank()) values.add(element.getAsString());
		}
		return String.join(" · ", values);
	}

	private List<LibraryItem> loadAllPlaylists() throws Exception {
		List<LibraryItem> found = new ArrayList<>();
		Set<String> editable = new HashSet<>();
		int offset = 0;
		int total = 0;
		for (int page = 0; page < MAX_PAGES; page++) {
			JsonObject json = api.get("/me/playlists?limit=" + PAGE_SIZE + "&offset=" + offset);
			found.addAll(parsePlaylists(json));
			collectEditable(json, userId, editable);
			int size = pageSize(json, "items");
			offset += size;
			total = integer(json, "total");
			if (size == 0 || offset >= total) break;
		}
		editablePlaylists = Set.copyOf(editable);
		LOGGER.info("Playlists from Spotify: {} / {} ({} editable)", found.size(), total, editable.size());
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
						item.artUrl(), parsed.durationMs(), parsed.episode(), parsed.explicit(), parsed.artistId(),
						item.id()));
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

	/** Playlists the user can add tracks to: their own, plus collaborative ones. */
	private static void collectEditable(JsonObject json, String userId, Set<String> editable) {
		JsonArray items = array(json, "items");
		if (items == null) return;
		for (JsonElement element : items) {
			if (!element.isJsonObject()) continue;
			JsonObject playlist = element.getAsJsonObject();
			JsonObject owner = object(playlist, "owner");
			boolean own = owner != null && !userId.isBlank() && userId.equals(string(owner, "id"));
			boolean collaborative = playlist.has("collaborative") && playlist.get("collaborative").isJsonPrimitive()
					&& playlist.get("collaborative").getAsBoolean();
			if (own || collaborative) editable.add(string(playlist, "id"));
		}
	}

	/** Playlists a track can be added to, in library order. */
	public List<LibraryItem> editablePlaylists() {
		Set<String> ids = editablePlaylists;
		List<LibraryItem> found = new ArrayList<>();
		for (LibraryItem item : playlists) {
			if (ids.contains(item.id())) found.add(item);
		}
		return found;
	}

	public void addToPlaylist(LibraryItem playlist, String trackUri, java.util.function.Consumer<String> done) {
		if (playlist == null || trackUri == null || trackUri.isBlank()) return;
		actions.execute(() -> {
			try {
				JsonObject body = new JsonObject();
				JsonArray uris = new JsonArray();
				uris.add(trackUri);
				body.add("uris", uris);
				api.post("/playlists/" + playlist.id() + "/items", body.toString());
				done.accept("Added to " + playlist.name());
				refreshOpenCollection(playlist);
			} catch (Exception e) {
				done.accept(scopeMessage(e, "Couldn't add to " + playlist.name() + "."));
			}
		});
	}

	/** Creates a private playlist (named like Spotify does, after the song) and adds the track to it. */
	public void createPlaylistWith(String name, String trackUri, java.util.function.Consumer<String> done) {
		actions.execute(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("name", name == null || name.isBlank() ? "New playlist" : name);
				body.addProperty("public", false);
				body.addProperty("description", "Made in Minecraft with Wave Player");
				JsonObject created = api.postForJson("/me/playlists", body.toString());
				String id = string(created, "id");
				if (!id.isBlank() && trackUri != null && !trackUri.isBlank()) {
					JsonObject add = new JsonObject();
					JsonArray uris = new JsonArray();
					uris.add(trackUri);
					add.add("uris", uris);
					api.post("/playlists/" + id + "/items", add.toString());
				}
				done.accept("Created playlist " + body.get("name").getAsString());
				load(true);
			} catch (Exception e) {
				done.accept(scopeMessage(e, "Couldn't create the playlist."));
			}
		});
	}

	public void saveTrack(String trackUri, java.util.function.Consumer<String> done) {
		if (trackUri == null || trackUri.isBlank()) return;
		actions.execute(() -> {
			try {
				api.put("/me/library?uris=" + SpotifyApi.enc(trackUri), null);
				done.accept("Saved to Liked Songs");
				loaded = false;
			} catch (Exception e) {
				done.accept(scopeMessage(e, "Couldn't save the song."));
			}
		});
	}

	private void refreshOpenCollection(LibraryItem playlist) {
		LibraryCollection current = collection;
		if (current.source() != null && current.source().kind() == LibraryItem.Kind.PLAYLIST
				&& current.source().id().equals(playlist.id())) {
			open(current.source());
		}
	}

	/** 403s on write / stats endpoints usually mean the token predates the scope: say how to fix it. */
	static String scopeMessage(Exception e, String fallback) {
		if (e instanceof SpotifyApi.ApiException api && (api.status() == 403 || api.status() == 401)) {
			return "Reconnect Spotify in Settings to allow this.";
		}
		return friendly(e, fallback);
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
