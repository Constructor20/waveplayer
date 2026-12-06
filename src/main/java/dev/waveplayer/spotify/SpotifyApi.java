package dev.waveplayer.spotify;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.waveplayer.config.WaveConfig;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public final class SpotifyApi {
	private static final String API = "https://api.spotify.com/v1";
	private static final Object REFRESH_LOCK = new Object();
	private final WaveConfig config;
	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(15))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();

	public SpotifyApi(WaveConfig config) {
		this.config = config;
	}

	public JsonObject get(String path) throws Exception {
		JsonElement element = getElement(path);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	public JsonElement getElement(String path) throws Exception {
		String body = request("GET", path, null);
		if (body == null || body.isBlank()) return null;
		return JsonParser.parseString(body);
	}

	public void put(String path, String json) throws Exception {
		request("PUT", path, json);
	}

	public void post(String path, String json) throws Exception {
		request("POST", path, json);
	}

	/** POST that returns the JSON body (e.g. a created playlist). */
	public JsonObject postForJson(String path, String json) throws Exception {
		String body = request("POST", path, json);
		if (body == null || body.isBlank()) return null;
		JsonElement element = JsonParser.parseString(body);
		return element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	public void delete(String path) throws Exception {
		request("DELETE", path, null);
	}

	public boolean isAuthenticated() {
		return config.hasToken();
	}

	private String request(String method, String path, String json) throws Exception {
		String token = accessToken();
		HttpResponse<String> response = send(method, path, json, token);
		if (response.statusCode() == 401) {
			forceRefresh();
			response = send(method, path, json, config.accessToken);
		}
		if (response.statusCode() >= 200 && response.statusCode() < 300) {
			return response.body();
		}
		int retryAfter = 0;
		if (response.statusCode() == 429) {
			try {
				retryAfter = Integer.parseInt(response.headers().firstValue("Retry-After").orElse("3"));
			} catch (Exception ignored) {
				retryAfter = 3;
			}
		}
		throw new ApiException(response.statusCode(), message(response), retryAfter);
	}

	private HttpResponse<String> send(String method, String path, String json, String token) throws Exception {
		HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(API + path))
				.timeout(Duration.ofSeconds(20))
				.header("Authorization", "Bearer " + token)
				.header("Accept", "application/json")
				.header("User-Agent", "WavePlayer/1.0.0");
		if ("GET".equals(method)) {
			builder.GET();
		} else if ("DELETE".equals(method)) {
			builder.DELETE();
		} else {
			if (json == null) {
				builder.method(method, HttpRequest.BodyPublishers.noBody());
			} else {
				builder.header("Content-Type", "application/json");
				builder.method(method, HttpRequest.BodyPublishers.ofString(json, StandardCharsets.UTF_8));
			}
		}
		return http.send(builder.build(), HttpResponse.BodyHandlers.ofString());
	}

	private synchronized String accessToken() throws Exception {
		if (!config.hasToken()) throw new ApiException(401, "Connect Spotify to continue.", 0);
		if (config.expiresAt - System.currentTimeMillis() > 30_000L) {
			return config.accessToken;
		}
		refresh();
		return config.accessToken;
	}

	private synchronized void forceRefresh() throws Exception {
		if (config.refreshToken == null || config.refreshToken.isBlank()) {
			throw new ApiException(401, "Spotify session expired. Reconnect.", 0);
		}
		refresh(true);
	}

	private void refresh() throws Exception {
		refresh(false);
	}

	private void refresh(boolean force) throws Exception {
		synchronized (REFRESH_LOCK) {
			if (!force && config.expiresAt - System.currentTimeMillis() > 30_000L) return;
			if (config.refreshToken == null || config.refreshToken.isBlank()) {
				throw new ApiException(401, "Spotify session expired. Reconnect.", 0);
			}
			SpotifyAuth.Completion completion = SpotifyAuth.refresh(http, config.clientId, config.refreshToken);
			if (!completion.ok()) {
				config.clearTokens();
				throw new ApiException(401, completion.message(), 0);
			}
			config.setTokens(completion.accessToken(), completion.refreshToken(), completion.expiresAt(), completion.scope());
		}
	}

	private static String message(HttpResponse<String> response) {
		try {
			JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
			if (json.has("error") && json.get("error").isJsonObject()) {
				JsonObject error = json.getAsJsonObject("error");
				if (error.has("message")) {
					String message = error.get("message").getAsString();
					if (showPremiumHint(response.statusCode(), message)) return message;
					return message;
				}
			}
		} catch (Exception ignored) {
		}
		return switch (response.statusCode()) {
			case 401 -> "Spotify session expired. Reconnect.";
			case 403 -> "Spotify refused this action. Premium is required to control playback.";
			case 404 -> "No active Spotify device. Open Spotify and start a song.";
			case 429 -> "Spotify is rate limiting requests. Try again in a moment.";
			default -> "Spotify returned error " + response.statusCode() + ".";
		};
	}

	private static boolean showPremiumHint(int status, String message) {
		return status == 403;
	}

	public static String enc(String value) {
		return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8);
	}

	public static final class ApiException extends Exception {
		private final int status;
		private final int retryAfterSeconds;

		public ApiException(int status, String message, int retryAfterSeconds) {
			super(message);
			this.status = status;
			this.retryAfterSeconds = retryAfterSeconds;
		}

		public int status() {
			return status;
		}

		public int retryAfterSeconds() {
			return retryAfterSeconds;
		}
	}
}
