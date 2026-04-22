package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;

public final class SettingsManager {
    private SettingsManager() {}

    private static final String PREFS_NAME = "EchoesSettings";

    private static final String KEY_MASTER_VOLUME = "masterVolume";
    private static final String KEY_MUSIC_VOLUME = "musicVolume";
    private static final String KEY_SFX_VOLUME = "sfxVolume";
    private static final String KEY_FULLSCREEN = "fullscreen";
    private static final String KEY_AUTO_RECORD_REPLAYS = "autoRecordReplays";

    private static Preferences prefs() {
        return Gdx.app.getPreferences(PREFS_NAME);
    }

    private static float clamp01(float value) {
        return Math.max(0f, Math.min(1f, value));
    }

    public static float getMasterVolume() {
        return prefs().getFloat(KEY_MASTER_VOLUME, 1f);
    }

    public static void setMasterVolume(float value) {
        Preferences p = prefs();
        p.putFloat(KEY_MASTER_VOLUME, clamp01(value));
        p.flush();
    }

    public static float getMusicVolume() {
        return prefs().getFloat(KEY_MUSIC_VOLUME, 1f);
    }

    public static void setMusicVolume(float value) {
        Preferences p = prefs();
        p.putFloat(KEY_MUSIC_VOLUME, clamp01(value));
        p.flush();
    }

    public static float getSfxVolume() {
        return prefs().getFloat(KEY_SFX_VOLUME, 1f);
    }

    public static void setSfxVolume(float value) {
        Preferences p = prefs();
        p.putFloat(KEY_SFX_VOLUME, clamp01(value));
        p.flush();
    }

    public static boolean isFullscreen() {
        return prefs().getBoolean(KEY_FULLSCREEN, false);
    }

    public static void setFullscreen(boolean fullscreen) {
        Preferences p = prefs();
        p.putBoolean(KEY_FULLSCREEN, fullscreen);
        p.flush();
    }

    public static boolean isAutoRecordReplays() {
        return prefs().getBoolean(KEY_AUTO_RECORD_REPLAYS, false);
    }

    public static void setAutoRecordReplays(boolean enabled) {
        Preferences p = prefs();
        p.putBoolean(KEY_AUTO_RECORD_REPLAYS, enabled);
        p.flush();
    }
}
