package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public record SearchResults(String query, List<SearchItem> items, List<Track> tracks) {
	public static final SearchResults EMPTY = new SearchResults("", List.of());

	public SearchResults(String query, List<SearchItem> items) {
		this(query, items, List.of());
	}

	public List<SearchItem> of(SearchItem.Kind kind) {
		List<SearchItem> found = new ArrayList<>();
		for (SearchItem item : items) {
			if (item.kind() == kind) found.add(item);
		}
		return found;
	}

	public boolean isEmpty() {
		return items.isEmpty();
	}

	public static SearchResults fromJson(String query, JsonObject json) {
		List<SearchItem> items = new ArrayList<>();
		List<Track> trackList = new ArrayList<>();
		if (json == null) return new SearchResults(query, List.of());

		JsonArray tracks = items(json, "tracks");
		if (tracks != null) {
			int count = 0;
			for (JsonElement element : tracks) {
				if (count >= 10) break;
				if (!element.isJsonObject()) continue;
				Track track = Track.fromJson(element.getAsJsonObject());
				if (track.uri().isBlank()) continue;
				trackList.add(track);
				String subtitle = track.artists();
				if (!track.album().isBlank() && !track.episode()) subtitle += " · " + track.album();
				items.add(new SearchItem(SearchItem.Kind.TRACK, track.uri(), track.name(), subtitle,
						track.artUrl(), track.durationMs(), track.explicit()));
				count++;
			}
		}

		JsonArray episodes = items(json, "episodes");
		if (episodes != null) {
			int count = 0;
			for (JsonElement element : episodes) {
				if (count >= 6) break;
				if (!element.isJsonObject()) continue;
				Track episode = Track.fromJson(element.getAsJsonObject());
				if (episode.uri().isBlank()) continue;
				String subtitle = episode.artists().isBlank() ? "Episode" : episode.artists();
				items.add(new SearchItem(SearchItem.Kind.EPISODE, episode.uri(), episode.name(), subtitle,
						episode.artUrl(), episode.durationMs(), episode.explicit()));
				count++;
			}
		}

		JsonArray albums = items(json, "albums");
		if (albums != null) {
			int count = 0;
			for (JsonElement element : albums) {
				if (count >= 10) break;
				if (!element.isJsonObject()) continue;
				JsonObject album = element.getAsJsonObject();
				String uri = string(album, "uri");
				String name = string(album, "name");
				if (uri.isBlank() || name.isBlank()) continue;
				String artists = artists(album);
				String type = string(album, "album_type");
				String subtitle = type.isBlank() ? "Album" : capitalize(type);
				if (!artists.isBlank()) subtitle += " · " + artists;
				items.add(new SearchItem(SearchItem.Kind.ALBUM, uri, name, subtitle,
						Track.imageUrl(album.get("images")), 0L, false));
				count++;
			}
		}

		JsonArray artists = items(json, "artists");
		if (artists != null) {
			int count = 0;
			for (JsonElement element : artists) {
				if (count >= 10) break;
				if (!element.isJsonObject()) continue;
				JsonObject artist = element.getAsJsonObject();
				String uri = string(artist, "uri");
				String name = string(artist, "name");
				if (uri.isBlank() || name.isBlank()) continue;
				String subtitle = "Artist";
				JsonObject followers = object(artist, "followers");
				if (followers != null && followers.has("total") && followers.get("total").isJsonPrimitive()) {
					subtitle += " · " + compact(followers.get("total").getAsLong()) + " followers";
				}
				items.add(new SearchItem(SearchItem.Kind.ARTIST, uri, name, subtitle,
						Track.imageUrl(artist.get("images")), 0L, false));
				count++;
			}
		}

		JsonArray playlists = items(json, "playlists");
		if (playlists != null) {
			int count = 0;
			for (JsonElement element : playlists) {
				if (count >= 10) break;
				if (!element.isJsonObject()) continue;
				JsonObject playlist = element.getAsJsonObject();
				String uri = string(playlist, "uri");
				String name = string(playlist, "name");
				if (uri.isBlank() || name.isBlank()) continue;
				String owner = "";
				JsonObject ownerObject = object(playlist, "owner");
				if (ownerObject != null) owner = string(ownerObject, "display_name");
				String subtitle = owner.isBlank() ? "Playlist" : "Playlist · " + owner;
				items.add(new SearchItem(SearchItem.Kind.PLAYLIST, uri, name, subtitle,
						Track.imageUrl(playlist.get("images")), 0L, false));
				count++;
			}
		}

		JsonArray shows = items(json, "shows");
		if (shows != null) {
			int count = 0;
			for (JsonElement element : shows) {
				if (count >= 10) break;
				if (!element.isJsonObject()) continue;
				JsonObject show = element.getAsJsonObject();
				String uri = string(show, "uri");
				String name = string(show, "name");
				if (uri.isBlank() || name.isBlank()) continue;
				String publisher = string(show, "publisher");
				int total = show.has("total_episodes") && show.get("total_episodes").isJsonPrimitive()
						? show.get("total_episodes").getAsInt() : 0;
				String subtitle = publisher.isBlank() ? "Podcast" : "Podcast · " + publisher;
				if (total > 0) subtitle += " · " + total + " episodes";
				items.add(new SearchItem(SearchItem.Kind.SHOW, uri, name, subtitle,
						Track.imageUrl(show.get("images")), 0L, false));
				count++;
			}
		}

		return new SearchResults(query, List.copyOf(items), List.copyOf(trackList));
	}

	private static JsonArray items(JsonObject parent, String key) {
		JsonObject object = object(parent, key);
		if (object == null) return null;
		JsonElement items = object.get("items");
		return items != null && items.isJsonArray() ? items.getAsJsonArray() : null;
	}

	private static String artists(JsonObject json) {
		JsonElement element = json.get("artists");
		if (element == null || !element.isJsonArray()) return "";
		List<String> names = new ArrayList<>();
		for (JsonElement artist : element.getAsJsonArray()) {
			if (!artist.isJsonObject()) continue;
			String name = string(artist.getAsJsonObject(), "name");
			if (!name.isBlank()) names.add(name);
		}
		return String.join(", ", names);
	}

	private static JsonObject object(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	private static String string(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	private static String capitalize(String value) {
		if (value == null || value.isBlank()) return "";
		return Character.toUpperCase(value.charAt(0)) + value.substring(1);
	}

	private static String compact(long value) {
		if (value >= 1_000_000L) return String.format(Locale.ROOT, "%.1fM", value / 1_000_000f);
		if (value >= 1_000L) return String.format(Locale.ROOT, "%.1fK", value / 1_000f);
		return Long.toString(value);
	}
}
