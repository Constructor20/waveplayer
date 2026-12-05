package dev.waveplayer.spotify;

import java.util.List;

public record LibraryCollection(
		LibraryItem source,
		String name,
		String subtitle,
		String artUrl,
		String uri,
		List<Track> tracks,
		String message
) {
	public static final LibraryCollection EMPTY = new LibraryCollection(null, "", "", "", "", List.of(), "");

	public boolean hasTracks() {
		return !tracks.isEmpty();
	}

	public boolean playableContext() {
		return source != null && source.kind() != LibraryItem.Kind.LIKED && uri != null && !uri.isBlank();
	}
}
