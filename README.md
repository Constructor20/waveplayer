# Wave Player

A Spotify controller and now-playing overlay for Minecraft, built with Fabric.

Wave Player uses the official Spotify Web API and Spotify Connect. It does not use `librespot`, does not ask for your Spotify password, and does not bundle Spotify audio.

> Not affiliated with Spotify.

## Features

- Spotify OAuth login with PKCE in the browser.
- Playback controls through Spotify Connect: play/pause, previous/next, seek, volume, shuffle and repeat.
- Now-playing card with album artwork, progress, queue and device picker.
- Synced lyrics.
- Library browsing: playlists, albums, artists, liked songs, recently played and podcasts.
- In-app search with a top result, songs, artists, albums, playlists, podcasts and episodes.
- Artist pages: popular tracks, albums, singles/EPs, compilations and follow/unfollow.
- Spotify-style sidebar with your playlists, followed artists and saved albums.
- Settings page in the app, including an interface size independent from Minecraft's GUI scale.
- Your Tops: top songs, artists, albums and genres over 4 weeks / 6 months / 1 year, recently played and fun facts.
- Queue page: what's playing, what's next (click to jump ahead) and recently played.
- Right-click any song: add to queue, add to a playlist or a new one, save, go to artist / album, copy link.
- Optional in-game karaoke: synced lyrics under the mini player or centred, with size, colour, lines and fill effect.
- Game audio: mutes Minecraft's soundtrack while Spotify plays, optional pause when AFK or alt-tabbed.
- Podcast support through `/me/shows` and `/me/episodes`.
- Fully customizable in-game mini player:
  - 9 anchors, drag-to-move, corner resize and keyboard nudging.
  - Width, height, offsets, opacity and corner radius.
  - Detailed and compact layouts with independent positions.
  - Show/hide artwork, progress, times, controls, like button, Up Next and logo.
  - Wave, line or combined progress styles.
  - Album-based or custom accent colour.
  - Dark and light themes.
  - Contextual hiding: pause, menus, inventory, chat or F1.
  - Auto-hide after pause and fade animation.
  - Built-in presets plus custom preset save/load and clipboard export/import.

## Requirements

- Minecraft `26.2`
- Fabric Loader `0.20.1` or newer
- Fabric API `0.161.0+26.2` or newer
- Java `25`
- A Spotify account with **Premium** for playback control
- An active Spotify device (desktop app, phone, web player, etc.) signed into the same account

## Spotify app setup

1. Open the [Spotify Developer Dashboard](https://developer.spotify.com/dashboard).
2. Create an app.
3. Add this redirect URI exactly:

   ```text
   http://127.0.0.1:25566/callback
   ```

4. Copy the app's **Client ID**.
5. In Minecraft, open Wave Player and paste the Client ID into the setup screen.
6. Press **Connect** and finish the login in your browser.

The Client ID identifies the Spotify application, not your account. Settings live in `.minecraft/config/waveplayer.json`; OAuth tokens are kept separately in `.minecraft/config/waveplayer-auth.json`, so you can share your settings or ship them in a modpack without leaking your Spotify login. **Never share `waveplayer-auth.json`.** No password or Client Secret is used.

## Build

```bash
./gradlew build
```

You do not need Java 25 installed: the Gradle wrapper downloads a matching JDK automatically (see `gradle/gradle-daemon-jvm.properties`). Any Java 17+ is enough to start the wrapper.

The mod jar is written to `build/libs/waveplayer-1.0.1.jar`.

## Project layout

```text
src/main/java/dev/waveplayer/
  config/      persisted settings
  input/       key mappings
  lyrics/      lyrics fetching and timing
  media/       artwork cache and colour palette
  spotify/     Web API client, auth, playback and library services
  ui/          screens, HUD and drawing helpers
```

## License

MIT. See [LICENSE](LICENSE).
