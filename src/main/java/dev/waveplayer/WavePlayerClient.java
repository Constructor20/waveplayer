package dev.waveplayer;

import dev.waveplayer.config.WaveConfig;
import dev.waveplayer.game.GameAudio;
import dev.waveplayer.input.WaveKeys;
import dev.waveplayer.media.ArtCache;
import dev.waveplayer.spotify.BrowseService;
import dev.waveplayer.spotify.PlayerService;
import dev.waveplayer.spotify.StatsService;
import dev.waveplayer.ui.WaveHud;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;

public final class WavePlayerClient implements ClientModInitializer {
	public static final String MOD_ID = "waveplayer";
	public static WaveConfig CONFIG;
	public static PlayerService PLAYER;
	public static BrowseService BROWSE;
	public static ArtCache ART;
	public static StatsService STATS;

	@Override
	public void onInitializeClient() {
		CONFIG = WaveConfig.load();
		ART = new ArtCache();
		PLAYER = new PlayerService(CONFIG);
		BROWSE = new BrowseService(CONFIG);
		STATS = new StatsService(CONFIG);
		WaveKeys.init();
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "hud"), new WaveHud());
		ClientTickEvents.END_CLIENT_TICK.register(WaveKeys::tick);
		// Start of tick: stop vanilla music before the sound engine gets far with it.
		ClientTickEvents.START_CLIENT_TICK.register(GameAudio::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
			PLAYER.shutdown();
			BROWSE.shutdown();
			STATS.shutdown();
		});
		PLAYER.start();
	}
}
