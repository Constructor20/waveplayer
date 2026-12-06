package dev.waveplayer.spotify;

import java.util.List;

/**
 * An artist's profile and discography.
 *
 * <p>Spotify removed {@code GET /artists/{id}/top-tracks} for Development Mode apps in February 2026,
 * so "popular" comes from an {@code artist:"name"} track search filtered on the artist id, and the Play
 * button uses the artist context URI, which Spotify resolves server side.
 */
public record ArtistPage(
		LibraryItem source,
		String name,
		String genres,
		String artUrl,
		List<Track> popular,
		List<LibraryItem> albums,
		List<LibraryItem> singles,
		List<LibraryItem> compilations,
		boolean following,
		boolean followKnown,
		String message
) {
	public static final ArtistPage EMPTY = new ArtistPage(null, "", "", "", List.of(), List.of(), List.of(),
			List.of(), false, false, "");

	public static ArtistPage placeholder(LibraryItem source) {
		return new ArtistPage(source, source.name(), "", source.artUrl(), List.of(), List.of(), List.of(),
				List.of(), false, false, "");
	}

	public String uri() {
		return source == null ? "" : source.uri();
	}

	public boolean hasReleases() {
		return !albums.isEmpty() || !singles.isEmpty() || !compilations.isEmpty();
	}

	public ArtistPage withFollowing(boolean value) {
		return new ArtistPage(source, name, genres, artUrl, popular, albums, singles, compilations, value, true,
				message);
	}

	public ArtistPage withMessage(String value) {
		return new ArtistPage(source, name, genres, artUrl, popular, albums, singles, compilations, following,
				followKnown, value);
	}
}
