package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;

import java.lang.reflect.Method;

public final class DisplayModeManager {
    private static final int WINDOWED_WIDTH = 1280;
    private static final int WINDOWED_HEIGHT = 720;

    private DisplayModeManager() {}

    public static void applySavedMode() {
        applyFullscreen(SettingsManager.isFullscreen());
    }

    public static void applyFullscreen(boolean fullscreen) {
        if (fullscreen) {
            applyBorderlessFullscreen();
        } else {
            applyWindowedDefault();
        }
    }

    private static void applyBorderlessFullscreen() {
        Graphics.DisplayMode displayMode = Gdx.graphics.getDisplayMode();
        setUndecoratedIfAvailable(true);
        Gdx.graphics.setWindowedMode(displayMode.width, displayMode.height);
    }

    private static void applyWindowedDefault() {
        setUndecoratedIfAvailable(false);
        Gdx.graphics.setWindowedMode(WINDOWED_WIDTH, WINDOWED_HEIGHT);
    }

    private static void setUndecoratedIfAvailable(boolean undecorated) {
        try {
            Method m = Gdx.graphics.getClass().getMethod("setUndecorated", boolean.class);
            m.invoke(Gdx.graphics, undecorated);
        } catch (Exception ignored) {
            // Not supported on this backend.
        }
    }
}
