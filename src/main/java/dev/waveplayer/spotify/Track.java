package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public record Track(
		String id,
		String uri,
		String name,
		String artists,
		String album,
		String artUrl,
		long durationMs,
		boolean episode,
		boolean explicit
) {
	public static final Track EMPTY = new Track("", "", "Nothing playing", "Spotify", "", "", 0L, false, false);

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
						String artistName = string(artist.getAsJsonObject(), "name");
						if (!artistName.isBlank()) names.add(artistName);
					}
				}
			}
			artists = names.isEmpty() ? "Unknown artist" : String.join(", ", names);
			JsonObject albumObject = object(json, "album");
			album = albumObject == null ? "" : string(albumObject, "name");
			if (albumObject != null) art = imageUrl(albumObject.get("images"));
		}
		if (art.isBlank()) art = imageUrl(json.get("images"));
		boolean explicit = json.has("explicit") && json.get("explicit").isJsonPrimitive() && json.get("explicit").getAsBoolean();
		return new Track(id, uri, name, artists, album, art, duration, episode, explicit);
	}

	public String shortArtists() {
		if (artists == null || artists.isBlank()) return "";
		List<String> parts = List.of(artists.split(", "));
		if (parts.size() <= 1) return artists;
		return parts.stream().limit(2).collect(Collectors.joining(", "));
	}

	public String key() {
		return uri == null || uri.isBlank() ? name + "|" + artists : uri;
	}

	public String typeLabel() {
		return episode ? "EPISODE" : "TRACK";
	}

	private static String imageUrl(JsonElement imagesElement) {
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
