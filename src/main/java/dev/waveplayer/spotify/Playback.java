package dev.waveplayer.spotify;

import net.minecraft.util.Util;

public record Playback(
		Track track,
		boolean playing,
		long progressMs,
		long fetchedAt,
		int volume,
		boolean shuffle,
		RepeatMode repeat,
		boolean saved,
		String deviceName,
		String message
) {
	public static final Playback EMPTY = new Playback(Track.EMPTY, false, 0L, Util.getMillis(), 50, false, RepeatMode.OFF, false, "", "");

	public long progressNow() {
		long progress = progressMs;
		if (playing) progress += Math.max(0L, Util.getMillis() - fetchedAt);
		long duration = track == null ? 0L : track.durationMs();
		if (duration > 0L) progress = Math.min(progress, duration);
		return Math.max(0L, progress);
	}

	public boolean hasTrack() {
		return track != null && !track.uri().isBlank();
	}

	public int progressPercent() {
		long duration = track == null ? 0L : track.durationMs();
		return duration <= 0L ? 0 : (int) Math.min(100L, progressNow() * 100L / duration);
	}

	public enum RepeatMode {
		OFF("off"), CONTEXT("context"), TRACK("track");

		private final String api;

		RepeatMode(String api) {
			this.api = api;
		}

		public String api() {
			return api;
		}

		public static RepeatMode from(String value) {
			return switch (value) {
				case "context" -> CONTEXT;
				case "track" -> TRACK;
				default -> OFF;
			};
		}

		public RepeatMode next() {
			return switch (this) {
				case OFF -> CONTEXT;
				case CONTEXT -> TRACK;
				case TRACK -> OFF;
			};
		}
	}
}
