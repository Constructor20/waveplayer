package dev.waveplayer.spotify;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.lyrics.LyricsService;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;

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

	private volatile State state = State.DISCONNECTED;
	private volatile String message = "";
	private volatile Playback playback = Playback.EMPTY;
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
	private volatile int lastVolume = 50;
	private volatile int pollCount;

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
				savedUri = track.uri();
				savedValue = false;
				parsed = withSaved(parsed, false);
				checkSaved(track);
			}
			Playback previous = playback;
			playback = parsed;
			if (!previous.track().key().equals(track.key())) {
				lyrics.load(track);
			}
			if (parsed.volume() > 0) lastVolume = parsed.volume();
			state = State.CONNECTED;
			message = "";
			pollCount++;
			nextPollAt = Util.getMillis() + 2_000L;
			if ((queueDirty || pollCount % 3 == 0) && Util.getMillis() - lastQueuePoll > 4_000L) {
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
		actions.execute(() -> {
			try {
				JsonElement element = api.getElement("/me/library/contains?uris=" + SpotifyApi.enc(track.uri()));
				if (element != null && element.isJsonArray()) {
					JsonArray array = element.getAsJsonArray();
					boolean saved = array.size() > 0 && array.get(0).getAsBoolean();
					if (track.uri().equals(playback.track().uri())) {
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
				if (me != null && me.has("display_name")) {
					config.accountName = me.get("display_name").getAsString();
					config.save();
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
			config.setTokens(result.accessToken(), result.refreshToken(), result.expiresAt());
			Minecraft.getInstance().execute(() -> {
				state = State.CONNECTED;
				message = "Connected.";
				nextPollAt = 0L;
				pollCount = 0;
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
						+ "&type=track,album,artist,playlist&limit=8");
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
		if (uri == null || uri.isBlank()) return;
		action(() -> {
			try {
				JsonObject body = new JsonObject();
				if (context) {
					body.addProperty("context_uri", uri);
				} else {
					JsonArray uris = new JsonArray();
					uris.add(uri);
					body.add("uris", uris);
				}
				api.put("/me/player/play", body.toString());
				message = "";
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(400);
		});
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

	public void togglePlayPause() {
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
		action(() -> {
			try {
				api.post("/me/player/next", null);
			} catch (Exception e) {
				message = friendly(e);
			}
			refreshSoon(450);
		});
	}

	public void previous() {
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
		boolean target = !now.saved();
		playback = withSaved(now, target);
		savedValue = target;
		savedUri = now.track().uri();
		action(() -> {
			try {
				String uri = SpotifyApi.enc(now.track().uri());
				if (target) api.put("/me/library?uris=" + uri, null);
				else api.delete("/me/library?uris=" + uri);
			} catch (Exception e) {
				message = friendly(e);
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
