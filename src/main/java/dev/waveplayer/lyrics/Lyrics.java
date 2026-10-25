package dev.waveplayer.lyrics;

import java.util.List;

public record Lyrics(State state, List<Line> lines, String textNote) {
	public static final Lyrics LOADING = new Lyrics(State.LOADING, List.of(), "");
	public static final Lyrics NONE = new Lyrics(State.NONE, List.of(), "");
	public static final Lyrics EMPTY = new Lyrics(State.EMPTY, List.of(), "");

	public boolean synced() {
		return state == State.SYNCED;
	}

	public int activeIndex(long progressMs) {
		if (lines.isEmpty()) return -1;
		if (state != State.SYNCED) return -1;
		int lo = 0;
		int hi = lines.size() - 1;
		int result = -1;
		while (lo <= hi) {
			int mid = (lo + hi) >>> 1;
			if (lines.get(mid).timeMs() <= progressMs) {
				result = mid;
				lo = mid + 1;
			} else {
				hi = mid - 1;
			}
		}
		return result;
	}

	public enum State {
		LOADING, SYNCED, PLAIN, EMPTY, NONE
	}

	public record Line(long timeMs, String text) {
	}
}
