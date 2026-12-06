package dev.waveplayer.spotify;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpServer;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class SpotifyAuth {
	public static final String REDIRECT_URI = "http://127.0.0.1:25566/callback";
	private static final String SCOPES = String.join(" ",
			"user-read-playback-state",
			"user-modify-playback-state",
			"user-read-currently-playing",
			"user-library-read",
			"user-library-modify",
			"playlist-read-private",
			"playlist-read-collaborative",
			"user-follow-read",
			"user-read-recently-played",
			"user-read-private",
			"user-top-read",
			"playlist-modify-private",
			"playlist-modify-public"
	);

	private final HttpClient http = HttpClient.newBuilder()
			.connectTimeout(Duration.ofSeconds(15))
			.followRedirects(HttpClient.Redirect.NORMAL)
			.build();
	private final SecureRandom random = new SecureRandom();
	private HttpServer server;
	private String verifier;
	private String state;

	public boolean isRunning() {
		return server != null;
	}

	public synchronized void start(String clientId, Consumer<Result> callback) {
		stop();
		if (clientId == null || clientId.isBlank()) {
			callback.accept(new Result(false, "Add your Spotify Client ID first.", null, null, 0, ""));
			return;
		}

		verifier = randomString(64);
		state = randomString(24);
		String challenge = s256(verifier);
		String url = "https://accounts.spotify.com/authorize"
				+ "?client_id=" + enc(clientId)
				+ "&response_type=code"
				+ "&redirect_uri=" + enc(REDIRECT_URI)
				+ "&scope=" + enc(SCOPES)
				+ "&code_challenge_method=S256"
				+ "&code_challenge=" + enc(challenge)
				+ "&state=" + enc(state)
				+ "&show_dialog=true";

		try {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 25566), 0);
			server.createContext("/callback", exchange -> {
				Map<String, String> query = query(exchange.getRequestURI().getRawQuery());
				String error = query.get("error");
				String code = query.get("code");
				String returnedState = query.get("state");
				boolean valid = state != null && state.equals(returnedState);

				String html;
				int status;
				if (error != null || !valid || code == null) {
					status = 400;
					html = page("Connection cancelled", error != null ? "Spotify returned: " + error
							: !valid ? "The security check did not match. Try again."
							: "No authorization code was returned.");
				} else {
					status = 200;
					html = page("Wave Player is connected", "You can close this tab and return to Minecraft.");
				}
				byte[] body = html.getBytes(StandardCharsets.UTF_8);
				exchange.getResponseHeaders().add("Content-Type", "text/html; charset=utf-8");
				exchange.sendResponseHeaders(status, body.length);
				try (OutputStream out = exchange.getResponseBody()) {
					out.write(body);
				}
				if (status != 200) {
					stop();
					callback.accept(new Result(false, error != null ? "Spotify returned: " + error
							: "Spotify authorization failed.", null, null, 0, ""));
					return;
				}

				CompletableFuture.runAsync(() -> {
					try {
						Result result = exchangeCode(clientId, code);
						stop();
						callback.accept(result);
					} catch (Exception e) {
						stop();
						callback.accept(new Result(false, "Could not trade the Spotify code: " + shortMessage(e), null, null, 0, ""));
					}
				}, Executors.newSingleThreadExecutor(r -> {
					Thread t = new Thread(r, "WavePlayer Spotify auth");
					t.setDaemon(true);
					return t;
				}));
			});
			server.setExecutor(Executors.newSingleThreadExecutor(r -> {
				Thread t = new Thread(r, "WavePlayer OAuth server");
				t.setDaemon(true);
				return t;
			}));
			server.start();
			Minecraft.getInstance().execute(() -> {
				try {
					Util.getPlatform().openUri(URI.create(url));
				} catch (Exception ignored) {
				}
			});
		} catch (IOException e) {
			stop();
			callback.accept(new Result(false, "Port 25566 is busy. Close the other app and try again.", null, null, 0, ""));
		}
	}

	private Result exchangeCode(String clientId, String code) throws Exception {
		Map<String, String> form = new HashMap<>();
		form.put("client_id", clientId);
		form.put("grant_type", "authorization_code");
		form.put("code", code);
		form.put("redirect_uri", REDIRECT_URI);
		form.put("code_verifier", verifier);
		HttpRequest request = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form(form)))
				.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
		if (response.statusCode() != 200) {
			String message = json.has("error_description") ? json.get("error_description").getAsString()
					: "Spotify rejected the connection.";
			return new Result(false, message, null, null, 0, "");
		}
		String access = json.get("access_token").getAsString();
		String refresh = json.has("refresh_token") ? json.get("refresh_token").getAsString() : null;
		long expires = System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000L;
		return new Result(true, "Connected.", access, refresh, expires, scope(json));
	}

	public static Completion refresh(HttpClient http, String clientId, String refreshToken) throws Exception {
		Map<String, String> form = new HashMap<>();
		form.put("client_id", clientId);
		form.put("grant_type", "refresh_token");
		form.put("refresh_token", refreshToken);
		HttpRequest request = HttpRequest.newBuilder(URI.create("https://accounts.spotify.com/api/token"))
				.timeout(Duration.ofSeconds(20))
				.header("Content-Type", "application/x-www-form-urlencoded")
				.POST(HttpRequest.BodyPublishers.ofString(form(form)))
				.build();
		HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
		JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
		if (response.statusCode() != 200) {
			return new Completion(false, null, null, 0, "Spotify session expired. Reconnect.", "");
		}
		String access = json.get("access_token").getAsString();
		String nextRefresh = json.has("refresh_token") ? json.get("refresh_token").getAsString() : refreshToken;
		long expires = System.currentTimeMillis() + json.get("expires_in").getAsLong() * 1000L;
		return new Completion(true, access, nextRefresh, expires, "", scope(json));
	}

	public synchronized void stop() {
		if (server != null) {
			try {
				server.stop(0);
			} catch (Exception ignored) {
			}
			server = null;
		}
	}

	private static String randomString(int length) {
		String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
		SecureRandom random = new SecureRandom();
		StringBuilder out = new StringBuilder(length);
		for (int i = 0; i < length; i++) {
			out.append(alphabet.charAt(random.nextInt(alphabet.length())));
		}
		return out.toString();
	}

	private static String s256(String value) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII));
			return Base64.getUrlEncoder().withoutPadding().encodeToString(digest);
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}

	private static String form(Map<String, String> values) {
		StringBuilder out = new StringBuilder();
		for (Map.Entry<String, String> e : values.entrySet()) {
			if (out.length() > 0) out.append('&');
			out.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
		}
		return out.toString();
	}

	private static String enc(String value) {
		return URLEncoder.encode(value, StandardCharsets.UTF_8);
	}

	private static Map<String, String> query(String raw) {
		Map<String, String> out = new HashMap<>();
		if (raw == null || raw.isBlank()) return out;
		for (String part : raw.split("&")) {
			int eq = part.indexOf('=');
			if (eq < 0) continue;
			out.put(URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8),
					URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8));
		}
		return out;
	}

	private static String shortMessage(Exception e) {
		String message = e.getMessage();
		if (message == null || message.isBlank()) return e.getClass().getSimpleName();
		return message.length() > 90 ? message.substring(0, 90) + "…" : message;
	}

	private static String page(String title, String text) {
		return """
				<!doctype html><html><head><meta charset="utf-8"><title>%s</title>
				<style>
				body{margin:0;min-height:100vh;display:grid;place-items:center;background:#0a0a0c;color:#f7f7fa;
				font:16px/1.5 system-ui,-apple-system,Segoe UI,sans-serif}
				.card{padding:42px 48px;border-radius:24px;background:linear-gradient(145deg,#19191f,#101013);
				border:1px solid #ffffff16;text-align:center;box-shadow:0 24px 80px #0008}
				.dot{width:12px;height:12px;border-radius:50%%;background:#7ee787;margin:0 auto 18px;
				box-shadow:0 0 18px #7ee787}
				h1{margin:0 0 8px;font-size:24px}p{margin:0;color:#a6a6b0}
				</style></head><body><div class="card"><div class="dot"></div><h1>%s</h1><p>%s</p></div></body></html>
				""".formatted(title, title, text);
	}

	/** Scopes the user actually granted ("" when Spotify did not say). */
	private static String scope(JsonObject json) {
		return json.has("scope") && json.get("scope").isJsonPrimitive() ? json.get("scope").getAsString() : "";
	}

	/** True when a token granted with {@code granted} already carries every scope the mod now asks for. */
	public static boolean hasAllScopes(String granted) {
		if (granted == null || granted.isBlank()) return false;
		java.util.Set<String> have = java.util.Set.of(granted.trim().split("\s+"));
		for (String wanted : SCOPES.split(" ")) {
			if (!have.contains(wanted)) return false;
		}
		return true;
	}

	public record Result(boolean ok, String message, String accessToken, String refreshToken, long expiresAt,
						 String scope) {
	}

	public record Completion(boolean ok, String accessToken, String refreshToken, long expiresAt, String message,
							 String scope) {
	}
}
