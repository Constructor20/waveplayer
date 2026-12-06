package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

public record Track(
		String id,
		String uri,
		String name,
		String artists,
		String album,
		String artUrl,
		long durationMs,
		boolean episode,
		boolean explicit,
		String artistId,
		String albumId
) {
	public static final Track EMPTY = new Track("", "", "Nothing playing", "Spotify", "", "", 0L, false, false);

	public Track(String id, String uri, String name, String artists, String album, String artUrl, long durationMs,
				 boolean episode, boolean explicit) {
		this(id, uri, name, artists, album, artUrl, durationMs, episode, explicit, "", "");
	}

	public Track(String id, String uri, String name, String artists, String album, String artUrl, long durationMs,
				 boolean episode, boolean explicit, String artistId) {
		this(id, uri, name, artists, album, artUrl, durationMs, episode, explicit, artistId, "");
	}

	/** The track's album as a library item, or null when unknown (episodes, album-less payloads). */
	public LibraryItem albumItem() {
		if (episode || albumId == null || albumId.isBlank()) return null;
		return new LibraryItem(LibraryItem.Kind.ALBUM, albumId, "spotify:album:" + albumId,
				album == null || album.isBlank() ? "Album" : album, "Album · " + shortArtists(), artUrl);
	}

	/** Public open.spotify.com link for sharing / copying. */
	public String webUrl() {
		if (uri == null || uri.isBlank()) return "";
		String[] parts = uri.split(":");
		return parts.length == 3 ? "https://open.spotify.com/" + parts[1] + "/" + parts[2] : "";
	}

	/** The main artist as a library item, or null when the track has no Spotify artist (episodes, local files). */
	public LibraryItem artistItem() {
		if (episode || artistId == null || artistId.isBlank()) return null;
		String main = artists == null ? "" : artists;
		int comma = main.indexOf(", ");
		if (comma > 0) main = main.substring(0, comma);
		return new LibraryItem(LibraryItem.Kind.ARTIST, artistId, "spotify:artist:" + artistId, main, "Artist", "");
	}

	public static Track fromJson(JsonObject json) {
		if (json == null || json.isJsonNull()) return EMPTY;
		String type = string(json, "type");
		boolean episode = "episode".equals(type);
		String id = string(json, "id");
		String uri = string(json, "uri");
		String name = string(json, "name");
		if (name.isBlank()) name = "Unknown track";
		long duration = longValue(json, "duration_ms");

		String artists;
		String album;
		String artistId = "";
		String albumId = "";
		String art = "";
		if (episode) {
			artists = string(json, "show");
			JsonObject show = object(json, "show");
			if (show != null) {
				artists = string(show, "name");
				art = imageUrl(show.get("images"));
			}
			album = artists;
		} else {
			JsonArray artistArray = array(json, "artists");
			List<String> names = new ArrayList<>();
			if (artistArray != null) {
				for (JsonElement artist : artistArray) {
					if (artist.isJsonObject()) {
						if (artistId.isBlank()) artistId = string(artist.getAsJsonObject(), "id");
						String artistName = string(artist.getAsJsonObject(), "name");
						if (!artistName.isBlank()) names.add(artistName);
					}
				}
			}
			artists = names.isEmpty() ? "Unknown artist" : String.join(", ", names);
			JsonObject albumObject = object(json, "album");
			album = albumObject == null ? "" : string(albumObject, "name");
			if (albumObject != null) albumId = string(albumObject, "id");
			if (albumObject != null) art = imageUrl(albumObject.get("images"));
		}
		if (art.isBlank()) art = imageUrl(json.get("images"));
		boolean explicit = json.has("explicit") && json.get("explicit").isJsonPrimitive() && json.get("explicit").getAsBoolean();
		return new Track(id, uri, name, artists, album, art, duration, episode, explicit, artistId, albumId);
	}

	public String shortArtists() {
		if (artists == null || artists.isBlank()) return "";
		int first = artists.indexOf(',');
		if (first < 0) return artists;
		int second = artists.indexOf(',', first + 2);
		return second < 0 ? artists : artists.substring(0, second);
	}

	public String key() {
		return uri == null || uri.isBlank() ? name + "|" + artists : uri;
	}

	public String typeLabel() {
		return episode ? "EPISODE" : "TRACK";
	}

	static String imageUrl(JsonElement imagesElement) {
		if (imagesElement == null || !imagesElement.isJsonArray()) return "";
		JsonArray images = imagesElement.getAsJsonArray();
		String best = "";
		int bestWidth = -1;
		for (JsonElement element : images) {
			if (!element.isJsonObject()) continue;
			JsonObject image = element.getAsJsonObject();
			String url = string(image, "url");
			int width = image.has("width") && image.get("width").isJsonPrimitive() ? image.get("width").getAsInt() : 0;
			if (!url.isBlank() && width > bestWidth && width <= 640) {
				best = url;
				bestWidth = width;
			}
		}
		if (best.isBlank() && images.size() > 0 && images.get(0).isJsonObject()) {
			best = string(images.get(0).getAsJsonObject(), "url");
		}
		return best;
	}

	private static JsonObject object(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	private static JsonArray array(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		return element != null && element.isJsonArray() ? element.getAsJsonArray() : null;
	}

	private static String string(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	private static long longValue(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsLong() : 0L;
	}
}
