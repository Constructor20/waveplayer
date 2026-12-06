package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.lyrics.LyricsService;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class PlayerService {
	private static final Logger LOGGER = LoggerFactory.getLogger("waveplayer");
	private final WaveConfig config;
	private final SpotifyApi api;
	private final SpotifyAuth auth = new SpotifyAuth();
	private final LyricsService lyrics = new LyricsService();
	private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
		Thread thread = new Thread(r, "WavePlayer polls");
		thread.setDaemon(true);
		return thread;
	});
	private final ExecutorService actions = Executors.newFixedThreadPool(2, r -> {
		Thread thread = new Thread(r, "WavePlayer actions");
		thread.setDaemon(true);
		return thread;
	});
	private final Set<String> savedChecks = ConcurrentHashMap.newKeySet();
	private final AtomicInteger savedRevision = new AtomicInteger();

	private volatile State state = State.DISCONNECTED;
	private volatile String message = "";
	private volatile long messageUntil;
	private volatile Playback playback = Playback.EMPTY;
	private volatile String contextUri = "";
	private volatile List<Track> queue = List.of();
	private volatile boolean queueDirty;
	private volatile boolean pollInFlight;
	private volatile long nextPollAt;
	private volatile long lastQueuePoll;
	private volatile SearchResults searchResults = SearchResults.EMPTY;
	private volatile String searchQuery = "";
	private volatile String searchMessage = "";
	private volatile boolean searchLoading;
	private final AtomicInteger searchVersion = new AtomicInteger();
	private volatile List<Device> devices = List.of();
	private volatile boolean devicesLoading;
	private volatile String devicesMessage = "";
	private volatile String savedUri = "";
	private volatile boolean savedValue;
	private volatile String accountId = "";
	private volatile int lastVolume = 50;

	public PlayerService(WaveConfig config) {
		this.config = config;
		this.api = new SpotifyApi(config);
		this.state = config.hasToken() ? State.CONNECTING : State.DISCONNECTED;
	}

	public void start() {
		scheduler.scheduleWithFixedDelay(this::tick, 0L, 500L, TimeUnit.MILLISECONDS);
	}

	public void shutdown() {
		scheduler.shutdownNow();
		actions.shutdownNow();
		auth.stop();
	}

	private void tick() {
		if (!api.isAuthenticated()) {
			state = State.DISCONNECTED;
			return;
		}
		if (pollInFlight || Util.getMillis() < nextPollAt) return;
		pollInFlight = true;
		try {
			poll();
		} finally {
			pollInFlight = false;
		}
	}

	private void poll() {
		try {
			JsonObject json = api.get("/me/player?additional_types=track,episode");
			if (json == null) {
				contextUri = "";
				playback = new Playback(Track.EMPTY, false, 0L, Util.getMillis(), lastVolume, false,
						Playback.RepeatMode.OFF, false, "", "Open Spotify on a device, then play something.");
				queue = List.of();
				state = State.CONNECTED;
				nextPollAt = Util.getMillis() + 2_000L;
				return;
			}
			Playback parsed = parsePlayback(json);
			Track track = parsed.track();
			if (track.uri().equals(savedUri)) {
				parsed = withSaved(parsed, savedValue);
			} else {
				parsed = withSaved(parsed, false);
				checkSaved(track);
			}
			Playback previous = playback;
			playback = parsed;
			boolean trackChanged = !previous.track().key().equals(track.key());
			if (trackChanged) {
				lyrics.load(track);
			}
			if (parsed.volume() > 0) lastVolume = parsed.volume();
			state = State.CONNECTED;
			if (Util.getMillis() >= messageUntil) message = "";
			nextPollAt = Util.getMillis() + 2_000L;
			if (queueDirty || trackChanged || Util.getMillis() - lastQueuePoll > 6_000L) {
				queueDirty = false;
				loadQueue();
			}
			if (config.accountName.isBlank()) loadAccount();
		} catch (SpotifyApi.ApiException e) {
			handleApiError(e);
		} catch (Exception e) {
			state = State.CONNECTED;
			message = "Can't reach Spotify right now.";
			nextPollAt = Util.getMillis() + 4_000L;
		}
	}

	private void handleApiError(SpotifyApi.ApiException e) {
		if (e.status() == 401) {
			state = State.ERROR;
			message = e.getMessage();
			playback = Playback.EMPTY;
			nextPollAt = Long.MAX_VALUE;
			return;
		}
		state = State.CONNECTED;
		message = e.getMessage();
		if (e.status() == 404) {
			contextUri = "";
			playback = new Playback(Track.EMPTY, false, 0L, Util.getMillis(), lastVolume, false,
					Playback.RepeatMode.OFF, false, "", e.getMessage());
		}
		nextPollAt = Util.getMillis() + Math.max(2_000L, e.retryAfterSeconds() * 1_000L);
	}

	private Playback parsePlayback(JsonObject json) {
		JsonElement item = json.get("item");
		Track track = item != null && item.isJsonObject() ? Track.fromJson(item.getAsJsonObject()) : Track.EMPTY;
		boolean playing = json.has("is_playing") && json.get("is_playing").getAsBoolean();
		long progress = json.has("progress_ms") && !json.get("progress_ms").isJsonNull() ? json.get("progress_ms").getAsLong() : 0L;
		int volume = lastVolume;
		String deviceName = "";
		if (json.has("device") && json.get("device").isJsonObject()) {
			JsonObject device = json.getAsJsonObject("device");
			if (device.has("volume_percent") && !device.get("volume_percent").isJsonNull()) {
				volume = device.get("volume_percent").getAsInt();
			}
			if (device.has("name")) deviceName = device.get("name").getAsString();
		}
		String context = "";
		if (json.has("context") && json.get("context").isJsonObject()) {
			JsonObject contextObject = json.getAsJsonObject("context");
			if (contextObject.has("uri") && !contextObject.get("uri").isJsonNull()) {
				context = contextObject.get("uri").getAsString();
			}
		}
		contextUri = context;
		boolean shuffle = json.has("shuffle_state") && json.get("shuffle_state").getAsBoolean();
		String repeat = json.has("repeat_state") ? json.get("repeat_state").getAsString() : "off";
		return new Playback(track, playing, progress, Util.getMillis(), volume, shuffle,
				Playback.RepeatMode.from(repeat), false, deviceName, "");
	}

	private Playback withSaved(Playback playback, boolean saved) {
		return new Playback(playback.track(), playback.playing(), playback.progressMs(), playback.fetchedAt(),
				playback.volume(), playback.shuffle(), playback.repeat(), saved, playback.deviceName(), playback.message());
	}

	private void checkSaved(Track track) {
		if (track.uri().isBlank() || !savedChecks.add(track.uri())) return;
		int revision = savedRevision.get();
		actions.execute(() -> {
			try {
				String path = track.episode()
						? "/me/episodes/contains?ids=" + SpotifyApi.enc(track.id())
						: "/me/library/contains?uris=" + SpotifyApi.enc(track.uri());
				JsonElement element = api.getElement(path);
				if (element != null && element.isJsonArray()) {
					JsonArray array = element.getAsJsonArray();
					boolean saved = array.size() > 0 && array.get(0).getAsBoolean();
					if (revision == savedRevision.get() && track.uri().equals(playback.track().uri())) {
						savedUri = track.uri();
						savedValue = saved;
						playback = withSaved(playback, saved);
					}
				}
			} catch (Exception ignored) {
			} finally {
				savedChecks.remove(track.uri());
			}
		});
	}

	private void loadQueue() {
		lastQueuePoll = Util.getMillis();
		actions.execute(() -> {
			try {
				JsonObject json = api.get("/me/player/queue");
				if (json == null) return;
				List<Track> parsed = new ArrayList<>();
				JsonElement queueElement = json.get("queue");
				if (queueElement != null && queueElement.isJsonArray()) {
					for (JsonElement element : queueElement.getAsJsonArray()) {
						if (element.isJsonObject()) {
							Track track = Track.fromJson(element.getAsJsonObject());
							if (!track.uri().isBlank()) parsed.add(track);
						}
					}
				}
				queue = List.copyOf(parsed);
			} catch (Exception ignored) {
			}
		});
	}

	private void loadAccount() {
		actions.execute(() -> {
			try {
				JsonObject me = api.get("/me");
				if (me == null) return;
				String id = string(me, "id");
				if (!id.isBlank()) accountId = id;
				if (me.has("display_name")) {
					String name = me.get("display_name").getAsString();
					if (!name.equals(config.accountName)) {
						config.accountName = name;
						config.save();
					}
				}
			} catch (Exception ignored) {
			}
		});
	}

	public void connect(String clientId) {
		config.clientId = clientId == null ? "" : clientId.trim();
		config.save();
		state = State.CONNECTING;
		message = "Finish the sign-in in your browser.";
		auth.start(config.clientId, result -> {
			if (!result.ok()) {
				state = State.ERROR;
				message = result.message();
				return;
			}
			config.setTokens(result.accessToken(), result.refreshToken(), result.expiresAt(), result.scope());
			Minecraft.getInstance().execute(() -> {
				state = State.CONNECTED;
				message = "Connected.";
				nextPollAt = 0L;
				refreshSoon(300);
			});
		});
	}

	public void disconnect() {
		auth.stop();
		config.clearTokens();
		playback = Playback.EMPTY;
		queue = List.of();
		state = State.DISCONNECTED;
		message = "";
		searchVersion.incrementAndGet();
		searchResults = SearchResults.EMPTY;
		searchQuery = "";
		searchMessage = "";
		searchLoading = false;
		devices = List.of();
		devicesMessage = "";
		devicesLoading = false;
	}

	public void cancelLogin() {
		auth.stop();
		state = config.hasToken() ? State.CONNECTED : State.DISCONNECTED;
		message = "";
	}

	public void refreshSoon(long delayMs) {
		nextPollAt = Math.min(nextPollAt, Util.getMillis() + delayMs);
	}

	private void action(Runnable action) {
		actions.execute(action);
	}

	public void search(String query) {
		String q = query == null ? "" : query.trim().replaceAll("\\s+", " ");
		int version = searchVersion.incrementAndGet();
		searchQuery = q;
		searchMessage = "";
		if (q.isBlank()) {
			searchResults = SearchResults.EMPTY;
			searchLoading = false;
			return;
		}
		if (!api.isAuthenticated()) {
			searchResults = new SearchResults(q, List.of());
			searchMessage = "Connect Spotify to search.";
			searchLoading = false;
			return;
		}
		searchLoading = true;
		searchResults = new SearchResults(q, List.of());
		action(() -> {
			try {
				JsonObject json = api.get("/search?q=" + SpotifyApi.enc(q)
						+ "&type=track,episode,album,artist,playlist,show&limit=10");
				SearchResults results = SearchResults.fromJson(q, json);
				if (version != searchVersion.get()) return;
				searchResults = results;
				searchMessage = results.isEmpty() ? "No results for \"" + q + "\"." : "";
				searchLoading = false;
			} catch (Exception e) {
				if (version != searchVersion.get()) return;
				searchResults = new SearchResults(q, List.of());
				searchMessage = friendly(e);
				searchLoading = false;
			}
		});
	}

	public void clearSearch() {
		searchVersion.incrementAndGet();
		searchResults = SearchResults.EMPTY;
		searchQuery = "";
		searchMessage = "";
		searchLoading = false;
	}

	public void playUri(String uri, boolean context) {
		play(context ? uri : "", context ? "" : null, context ? null : uri);
	}

	public void playContextAt(String contextUri, String trackUri) {
		play(contextUri, trackUri, null);
	}

	public void playUris(List<String> uris, int startIndex) {
		if (uris == null || uris.isEmpty()) return;
		int requested = Math.max(0, Math.min(startIndex, uris.size() - 1));
		List<String> playable = new ArrayList<>();
		int start = 0;
		boolean foundStart = false;
		for (int i = 0; i < uris.size(); i++) {
			String uri = uris.get(i);
			if (!playableUri(uri)) continue;
			if (i == requested) {
				start = playable.size();
				foundStart = true;
			}
			playable.add(uri);
		}
		if (playable.isEmpty()) {
			message = "No playable Spotify tracks in this selection.";
			messageUntil = Util.getMillis() + 6_000L;
			LOGGER.warn("Playback skipped: {} requested URIs, none are Spotify tracks/episodes", uris.size());
			return;
		}
		if (!foundStart) {
			int before = 0;
			for (int i = 0; i < requested; i++) {
				if (playableUri(uris.get(i))) before++;
			}
			start = Math.min(before, playable.size() - 1);
		}
		if (playable.size() < uris.size()) {
			LOGGER.info("Playback skipped {} unplayable URIs (local or unsupported)", uris.size() - playable.size());
		}
		int from = Math.max(0, Math.min(start - 50, playable.size() - 100));
		int to = Math.min(playable.size(), from + 100);
		play("", "", null, playable.subList(from, to), start - from);
	}

	public void playLiked(List<String> uris, int startIndex) {
		if (uris == null || uris.isEmpty()) return;
		int requested = Math.max(0, Math.min(startIndex, uris.size() - 1));
		List<String> playable = new ArrayList<>();
		int start = 0;
		boolean foundStart = false;
		for (int i = 0; i < uris.size(); i++) {
			String uri = uris.get(i);
			if (!playableUri(uri)) continue;
			if (i == requested) {
				start = playable.size();
				foundStart = true;
			}
			playable.add(uri);
		}
		if (playable.isEmpty()) {
			message = "No playable Spotify tracks in your liked songs.";
			messageUntil = Util.getMillis() + 6_000L;
			return;
		}
		if (!foundStart) {
			int before = 0;
			for (int i = 0; i < requested; i++) {
				if (playableUri(uris.get(i))) before++;
			}
			start = Math.min(before, playable.size() - 1);
		}
		int from = Math.max(0, Math.min(start - 50, playable.size() - 100));
		int to = Math.min(playable.size(), from + 100);
		List<String> selection = List.copyOf(playable.subList(from, to));
		int position = start - from;
		String selectedUri = selection.get(position);
		action(() -> {
			String id = userId();
			if (!id.isBlank()) {
				for (String context : List.of("spotify:user:" + id + ":collection", "spotify:collection:tracks")) {
					try {
						JsonObject body = new JsonObject();
						body.addProperty("context_uri", context);
						JsonObject offset = new JsonObject();
						offset.addProperty("uri", selectedUri);
						body.add("offset", offset);
						sendPlay(body);
						LOGGER.info("Liked Songs playing from collection context {}", context);
						message = "";
						messageUntil = 0L;
						queueDirty = true;
						lastQueuePoll = 0L;
						refreshSoon(400);
						return;
					} catch (SpotifyApi.ApiException e) {
						LOGGER.info("Liked Songs context {} rejected (status={})", context, e.status());
						if (e.status() != 400) break;
					} catch (Exception e) {
						LOGGER.info("Liked Songs context {} failed: {}", context, e.getMessage());
						break;
					}
				}
			}
			try {
				JsonObject body = new JsonObject();
				JsonArray array = new JsonArray();
				for (String uri : selection) array.add(uri);
				body.add("uris", array);
				JsonObject offset = new JsonObject();
				offset.addProperty("position", position);
				body.add("offset", offset);
				sendPlay(body);
				LOGGER.info("Liked Songs playing from {} loaded URIs", selection.size());
				message = "";
				messageUntil = 0L;
				queueDirty = true;
				lastQueuePoll = 0L;
			} catch (Exception e) {
				message = friendly(e);
				messageUntil = Util.getMillis() + 6_000L;
				int status = e instanceof SpotifyApi.ApiException apiException ? apiException.status() : -1;
				LOGGER.warn("Liked Songs playback failed (status={}, {} uris): {}", status, selection.size(), message);
			}
			refreshSoon(400);
		});
	}

	public void playShow(String showUri) {
		if (showUri == null || !showUri.startsWith("spotify:show:")) {
			playUri(showUri, true);
			return;
		}
		action(() -> {
			try {
				JsonObject body = new JsonObject();
				body.addProperty("context_uri", showUri);
				sendPlay(body);
				playbackStarted();
			} catch (SpotifyApi.ApiException e) {
				if (e.status() != 400) {
					message = friendly(e);
					messageUntil = Util.getMillis() + 6_000L;
					LOGGER.warn("Podcast show playback failed (status={}): {}", e.status(), message);
					refreshSoon(400);
					return;
				}
				try {
					String id = showUri.substring("spotify:show:".length());
					JsonObject json = api.get("/shows/" + SpotifyApi.enc(id)
							+ "/episodes?limit=50&offset=0");
					JsonArray array = new JsonArray();
					JsonElement items = json == null ? null : json.get("items");
					if (items != null && items.isJsonArray()) {
						for (JsonElement element : items.getAsJsonArray()) {
							if (!element.isJsonObject()) continue;
							Track episode = Track.fromJson(element.getAsJsonObject());
							if (playableUri(episode.uri())) array.add(episode.uri());
						}
					}
					if (array.isEmpty()) throw e;
					JsonObject fallback = new JsonObject();
					fallback.add("uris", array);
					JsonObject offset = new JsonObject();
					offset.addProperty("position", 0);
					fallback.add("offset", offset);
					sendPlay(fallback);
					LOGGER.info("Podcast show context rejected; playing {} loaded episodes", array.size());
					playbackStarted();
				} catch (Exception fallbackError) {
					message = friendly(fallbackError);
					messageUntil = Util.getMillis() + 6_000L;
					LOGGER.warn("Podcast show fallback failed: {}", message);
					refreshSoon(400);
				}
			} catch (Exception e) {
				message = friendly(e);
				messageUntil = Util.getMillis() + 6_000L;
				LOGGER.warn("Podcast show playback failed: {}", message);
				refreshSoon(400);
			}
		});
	}

	private void playbackStarted() {
		message = "";
		messageUntil = 0L;
		queueDirty = true;
		lastQueuePoll = 0L;
		refreshSoon(400);
	}

	private String userId() {
		String cached = accountId;
		if (!cached.isBlank()) return cached;
		try {
			JsonObject me = api.get("/me");
			String id = string(me, "id");
			if (!id.isBlank()) accountId = id;
			return id;
		} catch (Exception e) {
			LOGGER.info("Could not resolve Spotify user id for Liked Songs context: {}", e.getMessage());
			return "";
		}
	}

	private static boolean playableUri(String uri) {
		return uri != null && (uri.startsWith("spotify:track:") || uri.startsWith("spotify:episode:"));
	}

	private void play(String contextUri, String offsetUri, String singleUri) {
		play(contextUri, offsetUri, singleUri, null, -1);
	}

	private void play(String contextUri, String offsetUri, String singleUri, List<String> uris, int position) {
		if ((contextUri == null || contextUri.isBlank()) && (uris == null || uris.isEmpty())
				&& (singleUri == null || singleUri.isBlank())) return;
		action(() -> {
			try {
				JsonObject body = new JsonObject();
				if (contextUri != null && !contextUri.isBlank()) {
					body.addProperty("context_uri", contextUri);
				} else if (uris != null && !uris.isEmpty()) {
					JsonArray array = new JsonArray();
					for (String value : uris) {
						if (playableUri(value)) array.add(value);
					}
					if (array.isEmpty()) {
						message = "No playable Spotify tracks in this selection.";
						messageUntil = Util.getMillis() + 6_000L;
						return;
					}
					body.add("uris", array);
				} else {
					if (!playableUri(singleUri)) {
						message = "This item can't be played through the Spotify API.";
						messageUntil = Util.getMillis() + 6_000L;
						return;
					}
					JsonArray array = new JsonArray();
					array.add(singleUri);
					body.add("uris", array);
				}
				if (offsetUri != null && !offsetUri.isBlank()) {
					JsonObject offset = new JsonObject();
					offset.addProperty("uri", offsetUri);
					body.add("offset", offset);
				} else if (position >= 0) {
					JsonObject offset = new JsonObject();
					offset.addProperty("position", position);
					body.add("offset", offset);
				}
				try {
					sendPlay(body);
				} catch (SpotifyApi.ApiException e) {
					if (e.status() != 400 || uris == null || uris.size() < 2 || position < 0
							|| position >= uris.size() || !playableUri(uris.get(position))) throw e;
					LOGGER.warn("Bulk playback rejected ({}); retrying selected track only", e.getMessage());
					JsonObject fallback = new JsonObject();
					JsonArray one = new JsonArray();
					one.add(uris.get(position));
					fallback.add("uris", one);
					sendPlay(fallback);
				}
				message = "";
				messageUntil = 0L;
				queueDirty = true;
				lastQueuePoll = 0L;
			} catch (Exception e) {
				message = friendly(e);
				messageUntil = Util.getMillis() + 6_000L;
				int status = e instanceof SpotifyApi.ApiException apiException ? apiException.status() : -1;
				LOGGER.warn("Playback failed (status={}, {} uris, context={}): {}", status,
						uris == null ? 0 : uris.size(), contextUri, message);
			}
			refreshSoon(400);
		});
	}

	private void sendPlay(JsonObject body) throws Exception {
		try {
			api.put("/me/player/play", body.toString());
		} catch (SpotifyApi.ApiException e) {
			if (e.status() != 404) throw e;
			String deviceId = firstDeviceId();
			if (deviceId.isBlank()) throw e;
			LOGGER.info("Playback retry on device {}", deviceId);
			api.put("/me/player/play?device_id=" + SpotifyApi.enc(deviceId), body.toString());
		}
	}

	private String firstDeviceId() throws Exception {
		JsonObject json = api.get("/me/player/devices");
		JsonElement devicesElement = json == null ? null : json.get("devices");
		if (devicesElement == null || !devicesElement.isJsonArray()) return "";
		String fallback = "";
		for (JsonElement element : devicesElement.getAsJsonArray()) {
			if (!element.isJsonObject()) continue;
			JsonObject device = element.getAsJsonObject();
			String id = string(device, "id");
			if (id.isBlank()) continue;
			if (device.has("is_restricted") && device.get("is_restricted").isJsonPrimitive()
					&& device.get("is_restricted").getAsBoolean()) continue;
			boolean active = device.has("is_active") && device.get("is_active").isJsonPrimitive()
					&& device.get("is_active").getAsBoolean();
			if (active) return id;
			if (fallback.isBlank()) fallback = id;
		}
		return fallback;
	}

	public void addToQueue(String uri) {
		if (uri == null || uri.isBlank()) return;
		action(() -> {
			try {
				api.post("/me/player/queue?uri=" + SpotifyApi.enc(uri), null);
				message = "Added to queue.";
				queueDirty = true;
				lastQueuePoll = 0L;
				refreshSoon(300);
			} catch (Exception e) {
				message = friendly(e);
			}
		});
	}

	public void loadDevices() {
		if (devicesLoading) return;
		if (!api.isAuthenticated()) {
			devices = List.of();
			devicesMessage = "Connect Spotify to choose a device.";
			return;
		}
		devicesLoading = true;
		devicesMessage = "";
		action(() -> {
			try {
				JsonObject json = api.get("/me/player/devices");
				List<Device> found = new ArrayList<>();
				JsonElement devicesElement = json == null ? null : json.get("devices");
				if (devicesElement != null && devicesElement.isJsonArray()) {
					for (JsonElement element : devicesElement.getAsJsonArray()) {
						if (!element.isJsonObject()) continue;
						JsonObject device = element.getAsJsonObject();
						String id = string(device, "id");
						if (id.isBlank()) continue;
						String name = string(device, "name");
						String type = string(device, "type");
						boolean active = device.has("is_active") && device.get("is_active").isJsonPrimitive()
								&& device.get("is_active").getAsBoolean();
						int volume = device.has("volume_percent") && device.get("volume_percent").isJsonPrimitive()
								? device.get("volume_percent").getAsInt() : 0;
						found.add(new Device(id, name.isBlank() ? "Spotify device" : name, type, active, volume));
					}
				}
				devices = List.copyOf(found);
				devicesMessage = found.isEmpty()
						? "No Spotify device found. Open Spotify on your phone or computer." : "";
			} catch (Exception e) {
				devicesMessage = friendly(e);
			} finally {
				devicesLoading = false;
			}
		});
	}

	public void selectDevice(Device device) {
		if (device == null || device.id() == null || device.id().isBlank()) return;
		action(() -> {
			try {
				JsonObject body = new JsonObject();
				JsonArray ids = new JsonArray();
				ids.add(device.id());
				body.add("device_ids", ids);
				body.addProperty("play", playback.playing());
				api.put("/me/player", body.toString());
				message = playback.playing() ? "Playback moved to " + device.name() : "Connected to " + device.name();
				refreshSoon(350);
			} catch (Exception e) {
				message = friendly(e);
			}
		});
	}

	private static String string(JsonObject json, String key) {
		JsonElement element = json.get(key);
		return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
	}

	/** Explicit play / pause (used by auto-pause); no-op when already in that state. */
	public void setPlaying(boolean target) {
		Playback now = playback;
		if (!now.hasTrack() || now.playing() == target) return;
		playback = new Playback(now.track(), target, now.progressNow(), Util.getMillis(), now.volume(),
				now.shuffle(), now.repeat(), now.saved(), now.deviceName(), "");
		action(() -> {
			try {
				api.put(target ? "/me/player/play" : "/me/player/pause", null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(350);
		});
	}

	public void togglePlayPause() {
		dev.waveplayer.game.GameAudio.userTookControl();
		Playback now = playback;
		if (!now.hasTrack()) {
			refreshSoon(100);
			return;
		}
		boolean target = !now.playing();
		playback = new Playback(now.track(), target, now.progressNow(), Util.getMillis(), now.volume(),
				now.shuffle(), now.repeat(), now.saved(), now.deviceName(), "");
		action(() -> {
			try {
				if (target) api.put("/me/player/play", null);
				else api.put("/me/player/pause", null);
				message = "";
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(350);
		});
	}

	public void next() {
		queueDirty = true;
		action(() -> {
			try {
				api.post("/me/player/next", null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(450);
		});
	}

	/**
	 * Jumps to the {@code index}-th song of the queue. The Web API has no "play queue item" call, so this skips
	 * forward one track at a time (each skip is a normal next, history stays correct).
	 */
	public void skipTo(int index) {
		if (index < 0) return;
		int skips = index + 1;
		queueDirty = true;
		action(() -> {
			try {
				for (int i = 0; i < skips; i++) {
					api.post("/me/player/next", null);
					if (i + 1 < skips) Thread.sleep(220L);
				}
				message = "";
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				message = friendly(e);
			}
			lastQueuePoll = 0L;
			refreshSoon(500);
		});
	}

	public void previous() {
		queueDirty = true;
		action(() -> {
			try {
				api.post("/me/player/previous", null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(450);
		});
	}

	public void seekBy(long deltaMs) {
		Playback now = playback;
		if (!now.hasTrack()) return;
		long target = Math.max(0L, Math.min(now.track().durationMs(), now.progressNow() + deltaMs));
		playback = new Playback(now.track(), now.playing(), target, Util.getMillis(), now.volume(),
				now.shuffle(), now.repeat(), now.saved(), now.deviceName(), now.message());
		action(() -> {
			try {
				api.put("/me/player/seek?position_ms=" + target, null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(500);
		});
	}

	public void changeVolume(int delta) {
		Playback now = playback;
		int target = Math.max(0, Math.min(100, now.volume() + delta));
		setVolume(target);
	}

	public void setVolume(int target) {
		Playback now = playback;
		int volume = Math.max(0, Math.min(100, target));
		if (volume > 0) lastVolume = volume;
		playback = new Playback(now.track(), now.playing(), now.progressNow(), Util.getMillis(), volume,
				now.shuffle(), now.repeat(), now.saved(), now.deviceName(), now.message());
		action(() -> {
			try {
				api.put("/me/player/volume?volume_percent=" + volume, null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(600);
		});
	}

	public void toggleMute() {
		Playback now = playback;
		if (now.volume() > 0) {
			lastVolume = now.volume();
			setVolume(0);
		} else {
			setVolume(lastVolume <= 0 ? 50 : lastVolume);
		}
	}

	public void toggleShuffle() {
		Playback now = playback;
		boolean target = !now.shuffle();
		playback = new Playback(now.track(), now.playing(), now.progressNow(), Util.getMillis(), now.volume(),
				target, now.repeat(), now.saved(), now.deviceName(), now.message());
		action(() -> {
			try {
				api.put("/me/player/shuffle?state=" + target, null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(500);
		});
	}

	public void cycleRepeat() {
		Playback now = playback;
		Playback.RepeatMode target = now.repeat().next();
		playback = new Playback(now.track(), now.playing(), now.progressNow(), Util.getMillis(), now.volume(),
				now.shuffle(), target, now.saved(), now.deviceName(), now.message());
		action(() -> {
			try {
				api.put("/me/player/repeat?state=" + target.api(), null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(500);
		});
	}

	public void toggleLike() {
		Playback now = playback;
		if (!now.hasTrack()) return;
		String uri = now.track().uri();
		boolean previous = now.saved();
		boolean target = !previous;
		savedRevision.incrementAndGet();
		playback = withSaved(now, target);
		savedValue = target;
		savedUri = uri;
		action(() -> {
			try {
				if (now.track().episode()) {
					String encoded = SpotifyApi.enc(now.track().id());
					if (target) api.put("/me/episodes?ids=" + encoded, null);
					else api.delete("/me/episodes?ids=" + encoded);
				} else {
					String encoded = SpotifyApi.enc(uri);
					if (target) api.put("/me/library?uris=" + encoded, null);
					else api.delete("/me/library?uris=" + encoded);
				}
			} catch (Exception e) {
				if (uri.equals(playback.track().uri())) {
					savedValue = previous;
					savedUri = uri;
					playback = withSaved(playback, previous);
				}
				message = friendly(e);
				messageUntil = Util.getMillis() + 6_000L;
			}
		});
	}

	private String friendly(Exception e) {
		if (e instanceof SpotifyApi.ApiException apiException) return apiException.getMessage();
		return "Couldn't reach Spotify.";
	}

	public State state() {
		return state;
	}

	public String message() {
		return message;
	}

	/** URI of the playlist / album / artist / collection Spotify is playing from, or "" when unknown. */
	public String contextUri() {
		return contextUri;
	}

	/** True when Spotify reports it is playing from {@code item} (Liked Songs maps to the user's collection). */
	public boolean isPlayingFrom(LibraryItem item) {
		if (item == null) return false;
		String context = contextUri;
		if (context.isBlank()) return false;
		if (item.kind() == LibraryItem.Kind.LIKED) {
			return context.endsWith(":collection") || context.startsWith("spotify:collection");
		}
		return !item.uri().isBlank() && context.equals(item.uri());
	}

	public Playback playback() {
		return playback;
	}

	public List<Track> queue() {
		return queue;
	}

	public SearchResults searchResults() {
		return searchResults;
	}

	public String searchQuery() {
		return searchQuery;
	}

	public String searchMessage() {
		return searchMessage;
	}

	public boolean searchLoading() {
		return searchLoading;
	}

	public List<Device> devices() {
		return devices;
	}

	public boolean devicesLoading() {
		return devicesLoading;
	}

	public String devicesMessage() {
		return devicesMessage;
	}

	public LyricsService lyrics() {
		return lyrics;
	}

	public WaveConfig config() {
		return config;
	}

	public SpotifyAuth auth() {
		return auth;
	}

	public enum State {
		DISCONNECTED, CONNECTING, CONNECTED, ERROR
	}
}
