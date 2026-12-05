package dev.waveplayer.input;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import dev.waveplayer.WavePlayerClient;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.ui.SpotifyAppScreen;
import dev.waveplayer.ui.WaveHud;
import dev.waveplayer.ui.WaveScreen;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class WaveKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(
			Identifier.fromNamespaceAndPath(WavePlayerClient.MOD_ID, "player"));

	public static final KeyMapping OPEN = register("open", InputConstants.KEY_P);
	public static final KeyMapping HUD = register("hud", InputConstants.KEY_H);
	public static final KeyMapping PLAY_PAUSE = register("play_pause", InputConstants.KEY_K);
	public static final KeyMapping NEXT = register("next", InputConstants.KEY_N);
	public static final KeyMapping PREVIOUS = register("previous", InputConstants.KEY_B);
	public static final KeyMapping LIKE = register("like", InputConstants.UNKNOWN.getValue()); // L is vanilla Advancements; Alt+L still likes
	public static final KeyMapping SHUFFLE = register("shuffle", InputConstants.KEY_O);
	public static final KeyMapping REPEAT = register("repeat", InputConstants.KEY_R);
	public static final KeyMapping MUTE = register("mute", InputConstants.KEY_M);
	public static final KeyMapping VOLUME_UP = register("volume_up", InputConstants.KEY_EQUALS);
	public static final KeyMapping VOLUME_DOWN = register("volume_down", InputConstants.KEY_MINUS);
	public static final KeyMapping SEEK_FORWARD = register("seek_forward", InputConstants.KEY_RBRACKET);
	public static final KeyMapping SEEK_BACK = register("seek_back", InputConstants.KEY_LBRACKET);

	private static final Map<Integer, Runnable> MACROS = new LinkedHashMap<>();
	private static final Map<KeyMapping, Runnable> DIRECT = new LinkedHashMap<>();
	private static final Set<Integer> HELD = new HashSet<>();

	private WaveKeys() {
	}

	private static KeyMapping register(String name, int key) {
		return KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.waveplayer." + name,
				InputConstants.Type.KEYSYM,
				key,
				CATEGORY
		));
	}

	public static void init() {
		DIRECT.put(OPEN, WaveKeys::openApp);
		DIRECT.put(HUD, WaveKeys::toggleHud);
		DIRECT.put(PLAY_PAUSE, () -> WavePlayerClient.PLAYER.togglePlayPause());
		DIRECT.put(NEXT, () -> WavePlayerClient.PLAYER.next());
		DIRECT.put(PREVIOUS, () -> WavePlayerClient.PLAYER.previous());
		DIRECT.put(LIKE, () -> toggleLike(WavePlayerClient.PLAYER));
		DIRECT.put(SHUFFLE, () -> WavePlayerClient.PLAYER.toggleShuffle());
		DIRECT.put(REPEAT, () -> WavePlayerClient.PLAYER.cycleRepeat());
		DIRECT.put(MUTE, () -> WavePlayerClient.PLAYER.toggleMute());
		DIRECT.put(VOLUME_UP, () -> WavePlayerClient.PLAYER.changeVolume(5));
		DIRECT.put(VOLUME_DOWN, () -> WavePlayerClient.PLAYER.changeVolume(-5));
		DIRECT.put(SEEK_FORWARD, () -> WavePlayerClient.PLAYER.seekBy(10_000L));
		DIRECT.put(SEEK_BACK, () -> WavePlayerClient.PLAYER.seekBy(-10_000L));

		MACROS.put(InputConstants.KEY_SPACE, () -> WavePlayerClient.PLAYER.togglePlayPause());
		MACROS.put(InputConstants.KEY_N, () -> WavePlayerClient.PLAYER.next());
		MACROS.put(InputConstants.KEY_B, () -> WavePlayerClient.PLAYER.previous());
		MACROS.put(InputConstants.KEY_L, () -> toggleLike(WavePlayerClient.PLAYER));
		MACROS.put(InputConstants.KEY_M, () -> WavePlayerClient.PLAYER.toggleMute());
		MACROS.put(InputConstants.KEY_O, () -> WavePlayerClient.PLAYER.toggleShuffle());
		MACROS.put(InputConstants.KEY_R, () -> WavePlayerClient.PLAYER.cycleRepeat());
		MACROS.put(InputConstants.KEY_P, WaveKeys::openApp);
		MACROS.put(InputConstants.KEY_H, WaveKeys::toggleHud);
	}

	public static void tick(Minecraft client) {
		boolean inWorld = client.gui.screen() == null;
		boolean alt = inWorld && altDown(client);
		for (Map.Entry<KeyMapping, Runnable> entry : DIRECT.entrySet()) {
			while (entry.getKey().consumeClick()) {
				if (inWorld && !alt) entry.getValue().run();
			}
		}
		altMacros(client, inWorld);
	}

	private static void toggleLike(PlayerService player) {
		player.toggleLike();
		WaveHud.notify(player.playback().saved() ? "Added to your library" : "Removed from your library");
	}

	private static void altMacros(Minecraft client, boolean inWorld) {
		if (!inWorld || !client.getWindow().isFocused()) {
			HELD.clear();
			return;
		}
		if (!altDown(client)) {
			HELD.clear();
			return;
		}
		Window window = client.getWindow();
		if (InputConstants.isKeyDown(window, InputConstants.KEY_LEFT)) {
			press(InputConstants.KEY_LEFT, () -> WavePlayerClient.PLAYER.seekBy(-10_000L));
		} else {
			HELD.remove(InputConstants.KEY_LEFT);
		}
		if (InputConstants.isKeyDown(window, InputConstants.KEY_RIGHT)) {
			press(InputConstants.KEY_RIGHT, () -> WavePlayerClient.PLAYER.seekBy(10_000L));
		} else {
			HELD.remove(InputConstants.KEY_RIGHT);
		}
		if (InputConstants.isKeyDown(window, InputConstants.KEY_UP)) {
			press(InputConstants.KEY_UP, () -> WavePlayerClient.PLAYER.changeVolume(5));
		} else {
			HELD.remove(InputConstants.KEY_UP);
		}
		if (InputConstants.isKeyDown(window, InputConstants.KEY_DOWN)) {
			press(InputConstants.KEY_DOWN, () -> WavePlayerClient.PLAYER.changeVolume(-5));
		} else {
			HELD.remove(InputConstants.KEY_DOWN);
		}
		for (Map.Entry<Integer, Runnable> macro : MACROS.entrySet()) {
			if (InputConstants.isKeyDown(window, macro.getKey())) {
				press(macro.getKey(), macro.getValue());
			} else {
				HELD.remove(macro.getKey());
			}
		}
	}

	private static boolean altDown(Minecraft client) {
		Window window = client.getWindow();
		return InputConstants.isKeyDown(window, InputConstants.KEY_LALT)
				|| InputConstants.isKeyDown(window, InputConstants.KEY_RALT);
	}

	private static void press(int key, Runnable action) {
		if (HELD.add(key)) action.run();
	}

	private static void openApp() {
		Minecraft client = Minecraft.getInstance();
		if (client.gui.screen() == null) {
			client.gui.setScreen(new SpotifyAppScreen());
		} else if (client.gui.screen() instanceof SpotifyAppScreen) {
			client.gui.setScreen(null);
		} else if (client.gui.screen() instanceof WaveScreen) {
			client.gui.setScreen(new SpotifyAppScreen());
		}
	}

	public static void toggleHud() {
		WavePlayerClient.CONFIG.showHud = !WavePlayerClient.CONFIG.showHud;
		WavePlayerClient.CONFIG.save();
		WaveHud.notify(WavePlayerClient.CONFIG.showHud ? "Mini player on" : "Mini player off");
	}
}
