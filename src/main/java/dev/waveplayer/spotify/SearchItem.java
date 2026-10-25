package dev.waveplayer.spotify;

public record SearchItem(
		Kind kind,
		String uri,
		String title,
		String subtitle,
		String artUrl,
		long durationMs,
		boolean explicit
) {
	public boolean track() {
		return kind == Kind.TRACK;
	}

	public boolean context() {
		return kind == Kind.ALBUM || kind == Kind.ARTIST || kind == Kind.PLAYLIST;
	}

	public enum Kind {
		TRACK("SONGS", "TRACK"),
		ALBUM("ALBUMS", "ALBUM"),
		ARTIST("ARTISTS", "ARTIST"),
		PLAYLIST("PLAYLISTS", "PLAYLIST");

		private final String section;
		private final String label;

		Kind(String section, String label) {
			this.section = section;
			this.label = label;
		}

		public String section() {
			return section;
		}

		public String label() {
			return label;
		}
	}
}
