package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.world.GameLevelRegistry;

public class SaveManager {
    private static final String PREFS_NAME = "EchoesSave";

    public static void saveGame(Player player) {
        saveGame(player, 1);
    }

    public static void saveGame(Player player, int levelIndex) {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.putFloat("posX", player.getPosition().x);
        prefs.putFloat("posY", player.getPosition().y);
        prefs.putInteger("ammo", player.ammo);
        prefs.putBoolean("hasKeycard", player.hasKeycard);
        prefs.putFloat("sanity", player.getSanity());
        prefs.putFloat("stamina", player.stamina);
        prefs.putFloat("flashlightCharge", player.getFlashlightCharge());
        prefs.putBoolean("lightOn", player.isLightOn);
        prefs.putBoolean("infiniteFlashlight", player.isInfiniteFlashlight());
        int safeLevelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);
        prefs.putInteger("levelIndex", safeLevelIndex);
        prefs.flush();

        System.out.println(
            "GAME SAVED: X=" + player.getPosition().x
                + ", Y=" + player.getPosition().y
                + ", LEVEL=" + safeLevelIndex
        );
    }

    public static void loadGame(Player player) {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        if (!prefs.contains("posX")) {
            System.out.println("No save found!");
            return;
        }

        float x = prefs.getFloat("posX");
        float y = prefs.getFloat("posY");
        int ammo = prefs.getInteger("ammo");
        boolean hasKeycard = prefs.getBoolean("hasKeycard");
        float sanity = prefs.getFloat("sanity", player.maxSanity);
        float stamina = prefs.getFloat("stamina", player.maxStamina);
        float flashlightCharge = prefs.getFloat("flashlightCharge", player.getFlashlightCharge());
        boolean lightOn = prefs.getBoolean("lightOn", player.isLightOn);
        boolean infiniteFlashlight = prefs.getBoolean("infiniteFlashlight", player.isInfiniteFlashlight());

        player.setPosition(x, y);
        player.ammo = ammo;
        player.hasKeycard = hasKeycard;
        player.stamina = stamina;
        player.setSanity(sanity);
        player.setFlashlightCharge(flashlightCharge);
        player.setLightOn(lightOn);
        player.setInfiniteFlashlight(infiniteFlashlight);

        System.out.println("GAME LOADED!");
    }

    public static boolean hasSave() {
        return Gdx.app.getPreferences(PREFS_NAME).contains("posX");
    }

    public static int getSavedLevelIndex() {
        int stored = Gdx.app.getPreferences(PREFS_NAME).getInteger("levelIndex", GameLevelRegistry.getFirstLevelIndex());
        return GameLevelRegistry.clampLevelIndex(stored);
    }
}
