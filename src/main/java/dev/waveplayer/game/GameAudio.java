package dev.waveplayer.game;

import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.ui.WaveHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Util;

/**
 * Keeps Minecraft and Spotify from talking over each other.
 *
 * <ul>
 *   <li>Stops the vanilla soundtrack while Spotify is playing (it comes back on its own schedule after).</li>
 *   <li>Pauses Spotify after a configurable AFK delay, or when the game window loses focus, and resumes it
 *   when you come back, but only if Wave Player was the one that paused it.</li>
 * </ul>
 */
public final class GameAudio {
	private static double lastMouseX = Double.NaN;
	private static double lastMouseY = Double.NaN;
	private static double lastX, lastY, lastZ;
	private static float lastYaw, lastPitch;
	private static Object lastScreen;
	private static long lastActivity = Util.getMillis();
	private static PauseReason pausedBy = PauseReason.NONE;

	private GameAudio() {
	}

	public static void tick(Minecraft client) {
		WaveConfig config = WavePlayerClient.CONFIG;
		PlayerService player = WavePlayerClient.PLAYER;
		if (config == null || player == null || !config.hasToken()) return;
		boolean spotifyPlaying = player.playback().playing();

		if (config.muteGameMusic && spotifyPlaying && client.getMusicManager().getCurrentMusicTranslationKey() != null) {
			client.getMusicManager().stopPlaying();
		}

		boolean active = detectActivity(client);
		long now = Util.getMillis();
		if (active) lastActivity = now;

		boolean focused = client.isWindowActive();
		boolean afk = config.afkPauseMinutes > 0 && now - lastActivity >= config.afkPauseMinutes * 60_000L;

		if (pausedBy == PauseReason.NONE && spotifyPlaying) {
			if (config.pauseWhenUnfocused && !focused) {
				pause(player, PauseReason.UNFOCUSED);
			} else if (afk) {
				pause(player, PauseReason.AFK);
				WaveHud.notify("Paused while you're AFK");
			}
			return;
		}

		if (pausedBy != PauseReason.NONE) {
			boolean back = switch (pausedBy) {
				case UNFOCUSED -> focused;
				case AFK -> active;
				case NONE -> false;
			};
			if (!back) return;
			PauseReason reason = pausedBy;
			pausedBy = PauseReason.NONE;
			lastActivity = now;
			// Respect a manual resume / track change made elsewhere meanwhile: only resume what we paused.
			if (config.resumeOnReturn && !player.playback().playing()) {
				player.setPlaying(true);
				if (reason == PauseReason.AFK) WaveHud.notify("Welcome back");
			}
		}
	}

	private static void pause(PlayerService player, PauseReason reason) {
		pausedBy = reason;
		player.setPlaying(false);
	}

	private static boolean detectActivity(Minecraft client) {
		boolean active = false;
		double mx = client.mouseHandler.xpos();
		double my = client.mouseHandler.ypos();
		if (!Double.isNaN(lastMouseX) && (Math.abs(mx - lastMouseX) > 0.5 || Math.abs(my - lastMouseY) > 0.5)) {
			active = true;
		}
		lastMouseX = mx;
		lastMouseY = my;
		Object screen = client.gui.screen();
		if (screen != lastScreen) active = true;
		lastScreen = screen;
		LocalPlayer local = client.player;
		if (local != null) {
			if (Math.abs(local.getX() - lastX) > 0.01 || Math.abs(local.getY() - lastY) > 0.01
					|| Math.abs(local.getZ() - lastZ) > 0.01 || local.getYRot() != lastYaw
					|| local.getXRot() != lastPitch) {
				active = true;
			}
			lastX = local.getX();
			lastY = local.getY();
			lastZ = local.getZ();
			lastYaw = local.getYRot();
			lastPitch = local.getXRot();
		}
		return active;
	}

	/** Wave Player paused Spotify for the user (so it should also be the one to resume it). */
	public static boolean autoPaused() {
		return pausedBy != PauseReason.NONE;
	}

	/** A manual play/pause cancels any pending auto-resume. */
	public static void userTookControl() {
		pausedBy = PauseReason.NONE;
		lastActivity = Util.getMillis();
	}

	private enum PauseReason {
		NONE, AFK, UNFOCUSED
	}
}
