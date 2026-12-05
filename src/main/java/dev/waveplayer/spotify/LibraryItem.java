package dev.waveplayer.spotify;

public record LibraryItem(
		Kind kind,
		String id,
		String uri,
		String name,
		String subtitle,
		String artUrl
) {
	public boolean collection() {
		return kind == Kind.PLAYLIST || kind == Kind.ALBUM || kind == Kind.LIKED
				|| kind == Kind.SHOW || kind == Kind.EPISODES;
	}

	public enum Kind {
		PLAYLIST("PLAYLIST"),
		ALBUM("ALBUM"),
		ARTIST("ARTIST"),
		LIKED("PLAYLIST"),
		SHOW("PODCAST"),
		EPISODES("EPISODES");

		private final String label;

		Kind(String label) {
			this.label = label;
		}

		public String label() {
			return label;
		}
	}
}
