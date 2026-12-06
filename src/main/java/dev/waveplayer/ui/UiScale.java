package dev.waveplayer.ui;

import com.mojang.blaze3d.platform.Window;
import dev.waveplayer.WavePlayerClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Lets the Wave Player screens use their own size instead of Minecraft's GUI scale.
 *
 * <p>{@code CONFIG.uiScale} is a target number of real pixels per GUI unit (0 = follow the game). The screens
 * draw inside a pose scaled by {@link #factor()} and divide mouse input by the same factor, so every layout
 * still works in plain GUI units and stays responsive: a smaller scale simply gives them more room.
 */
public final class UiScale {
	public static final int[] CHOICES = {0, 1, 2, 3, 4, 5, 6};
	private static final int MIN_WIDTH = 560;
	private static final int MIN_HEIGHT = 330;

	private UiScale() {
	}

	/** Pixels-per-unit the app will actually use (target clamped so the layout still fits the window). */
	public static int effective() {
		Window window = Minecraft.getInstance().getWindow();
		int target = WavePlayerClient.CONFIG.uiScale;
		if (target <= 0) return window.getGuiScale();
		int fit = Math.max(1, Math.min(window.getWidth() / MIN_WIDTH, window.getHeight() / MIN_HEIGHT));
		return Math.max(1, Math.min(target, fit));
	}

	/** Multiplier from Minecraft GUI units to Wave Player units (1 when following the game). */
	public static float factor() {
		int gui = Math.max(1, Minecraft.getInstance().getWindow().getGuiScale());
		return effective() / (float) gui;
	}

	/** Largest scale the current window can take, for the settings control. */
	public static int maxFit() {
		Window window = Minecraft.getInstance().getWindow();
		return Math.max(1, Math.min(window.getWidth() / MIN_WIDTH, window.getHeight() / MIN_HEIGHT));
	}

	public static MouseButtonEvent event(MouseButtonEvent event, float factor) {
		if (factor == 1f) return event;
		return new MouseButtonEvent(event.x() / factor, event.y() / factor, event.buttonInfo());
	}

	public static String label(int value) {
		return value <= 0 ? "Auto" : value + "x";
	}
}
