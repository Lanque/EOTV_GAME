package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Json;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

public class SaveManager {
    private static final String LOG_SOURCE = "SaveManager";
    private static final String PREFS_NAME = "EchoesSave";
    private static final String SAVE_DATA_KEY = "saveData";
    private static final int SAVE_VERSION = 2;
    private static final Json JSON = new Json();

    public static void saveGame(Player player) {
        saveGame(player, 1, null);
    }

    public static void saveGame(Player player, int levelIndex) {
        saveGame(player, levelIndex, null);
    }

    public static void saveGame(Player player, int levelIndex, LevelManager levelManager) {
        saveGame(player, levelIndex, levelManager, false);
    }

    public static void autosaveGame(Player player, int levelIndex, LevelManager levelManager) {
        saveGame(player, levelIndex, levelManager, true);
    }

    private static void saveGame(Player player, int levelIndex, LevelManager levelManager, boolean autosave) {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        SaveData saveData = buildSaveData(player, levelIndex, levelManager, autosave);
        prefs.putString(SAVE_DATA_KEY, JSON.toJson(saveData));
        prefs.flush();

        GameLog.info(LOG_SOURCE, (autosave ? "Autosave" : "Game save") + " stored at level " + saveData.levelIndex + ".");
    }

    public static void loadGame(Player player) {
        loadGame(player, null);
    }

    public static boolean loadGame(Player player, LevelManager levelManager) {
        SaveData saveData = readSaveData();
        if (saveData == null || saveData.player == null) {
            GameLog.warn(LOG_SOURCE, "No compatible save found.");
            return false;
        }

        PlayerData playerData = saveData.player;
        float sanity = playerData.sanity != null ? playerData.sanity : player.getMaxSanity();
        float stamina = playerData.stamina != null ? playerData.stamina : player.getMaxStamina();
        float flashlightCharge = playerData.flashlightCharge != null
            ? playerData.flashlightCharge
            : player.getFlashlightCharge();
        boolean lightOn = playerData.lightOn != null ? playerData.lightOn : player.isLightOn();
        boolean infiniteFlashlight = playerData.infiniteFlashlight != null
            ? playerData.infiniteFlashlight
            : player.isInfiniteFlashlight();
        boolean hasSlingshot = playerData.hasSlingshot != null ? playerData.hasSlingshot : player.hasSlingshot;
        boolean hasAntidote = playerData.hasAntidote != null ? playerData.hasAntidote : player.hasAntidote;
        boolean godMode = playerData.godMode != null ? playerData.godMode : player.isGodMode();

        player.setPosition(playerData.posX, playerData.posY);
        player.setAmmo(playerData.ammo);
        player.setHasKeycard(playerData.hasKeycard);
        player.setStamina(stamina);
        player.setSanity(sanity);
        player.setFlashlightCharge(flashlightCharge);
        player.setLightOn(lightOn);
        player.setInfiniteFlashlight(infiniteFlashlight);
        player.setGodMode(godMode);
        player.hasSlingshot = hasSlingshot;
        player.hasAntidote = hasAntidote;

        if (levelManager != null && saveData.world != null) {
            levelManager.applyPersistenceState(
                saveData.world.itemActiveStates,
                saveData.world.doorOpenStates,
                saveData.world.generatorRepairedStates,
                saveData.world.generatorProgressStates,
                saveData.world.leverActivatedStates,
                saveData.world.leverProgressStates,
                saveData.world.soundPlateActivatedStates,
                saveData.world.enemyActiveStates,
                saveData.world.pressurePlatePressedStates,
                saveData.world.pressurePlateLockedStates,
                saveData.world.antidoteStationUsedStates,
                saveData.world.antidoteStationProgressStates,
                saveData.world.exitUnlocked
            );
        }

        GameLog.info(LOG_SOURCE, "Game loaded.");
        return true;
    }

    public static boolean hasSave() {
        return readSaveData() != null;
    }

    public static int getSavedLevelIndex() {
        SaveData saveData = readSaveData();
        int stored = saveData != null ? saveData.levelIndex : GameLevelRegistry.getFirstLevelIndex();
        return GameLevelRegistry.clampLevelIndex(stored);
    }

    public static void clearSave() {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.remove(SAVE_DATA_KEY);
        prefs.flush();
    }

    public static String getSaveSummary() {
        SaveData saveData = readSaveData();
        if (saveData == null) {
            return "No save";
        }
        String label = saveData.autosave ? "AUTOSAVE" : "SAVE";
        return label + " - LEVEL " + GameLevelRegistry.clampLevelIndex(saveData.levelIndex)
            + " - " + formatSavedAt(saveData.savedAtEpochMs);
    }

    private static SaveData buildSaveData(Player player, int levelIndex, LevelManager levelManager, boolean autosave) {
        SaveData saveData = new SaveData();
        saveData.version = SAVE_VERSION;
        saveData.levelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);
        saveData.savedAtEpochMs = System.currentTimeMillis();
        saveData.autosave = autosave;

        PlayerData playerData = new PlayerData();
        playerData.posX = player.getPosition().x;
        playerData.posY = player.getPosition().y;
        playerData.ammo = player.getAmmo();
        playerData.hasKeycard = player.hasKeycard();
        playerData.sanity = player.getSanity();
        playerData.stamina = player.getStamina();
        playerData.flashlightCharge = player.getFlashlightCharge();
        playerData.lightOn = player.isLightOn();
        playerData.infiniteFlashlight = player.isInfiniteFlashlight();
        playerData.godMode = player.isGodMode();
        playerData.hasSlingshot = player.hasSlingshot;
        playerData.hasAntidote = player.hasAntidote;
        saveData.player = playerData;

        if (levelManager != null) {
            WorldData worldData = new WorldData();
            worldData.itemActiveStates = new boolean[levelManager.getItems().size()];
            for (int i = 0; i < levelManager.getItems().size(); i++) {
                Item item = levelManager.getItems().get(i);
                worldData.itemActiveStates[i] = item.isActive();
            }

            worldData.doorOpenStates = new boolean[levelManager.getDoors().size()];
            for (int i = 0; i < levelManager.getDoors().size(); i++) {
                Door door = levelManager.getDoors().get(i);
                worldData.doorOpenStates[i] = door.isOpen();
            }

            worldData.generatorRepairedStates = new boolean[levelManager.getGenerators().size()];
            worldData.generatorProgressStates = new float[levelManager.getGenerators().size()];
            for (int i = 0; i < levelManager.getGenerators().size(); i++) {
                Generator generator = levelManager.getGenerators().get(i);
                worldData.generatorRepairedStates[i] = generator.isRepaired();
                worldData.generatorProgressStates[i] = generator.getRepairProgress();
            }

            worldData.leverActivatedStates = new boolean[levelManager.getLevers().size()];
            worldData.leverProgressStates = new float[levelManager.getLevers().size()];
            for (int i = 0; i < levelManager.getLevers().size(); i++) {
                Lever lever = levelManager.getLevers().get(i);
                worldData.leverActivatedStates[i] = lever.isActivated();
                worldData.leverProgressStates[i] = lever.getProgress();
            }

            worldData.soundPlateActivatedStates = new boolean[levelManager.getSoundPlates().size()];
            for (int i = 0; i < levelManager.getSoundPlates().size(); i++) {
                SoundPlate soundPlate = levelManager.getSoundPlates().get(i);
                worldData.soundPlateActivatedStates[i] = soundPlate.isActivated();
            }

            worldData.enemyActiveStates = new boolean[levelManager.getEnemies().size()];
            for (int i = 0; i < levelManager.getEnemies().size(); i++) {
                worldData.enemyActiveStates[i] = levelManager.getEnemies().get(i).isActive();
            }

            worldData.pressurePlatePressedStates = new boolean[levelManager.getPressurePlates().size()];
            worldData.pressurePlateLockedStates = new boolean[levelManager.getPressurePlates().size()];
            for (int i = 0; i < levelManager.getPressurePlates().size(); i++) {
                worldData.pressurePlatePressedStates[i] = levelManager.getPressurePlates().get(i).isPressed();
                worldData.pressurePlateLockedStates[i] = levelManager.getPressurePlates().get(i).isLockedOpen();
            }

            worldData.antidoteStationUsedStates = new boolean[levelManager.getAntidoteStations().size()];
            worldData.antidoteStationProgressStates = new float[levelManager.getAntidoteStations().size()];
            for (int i = 0; i < levelManager.getAntidoteStations().size(); i++) {
                worldData.antidoteStationUsedStates[i] = levelManager.getAntidoteStations().get(i).isUsed();
                worldData.antidoteStationProgressStates[i] = levelManager.getAntidoteStations().get(i).getProgress();
            }
            worldData.exitUnlocked = levelManager.isExitUnlocked();
            saveData.world = worldData;
        }

        return saveData;
    }

    private static SaveData readSaveData() {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        String raw = prefs.getString(SAVE_DATA_KEY, null);
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }

        try {
            SaveData saveData = JSON.fromJson(SaveData.class, raw);
            if (saveData == null || saveData.version != SAVE_VERSION || saveData.player == null) {
                return null;
            }
            return saveData;
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to parse save data", e);
            return null;
        }
    }

    private static String formatSavedAt(long epochMillis) {
        if (epochMillis <= 0L) {
            return "unknown time";
        }
        return new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date(epochMillis));
    }

    public static class SaveData {
        public int version;
        public int levelIndex;
        public long savedAtEpochMs;
        public boolean autosave;
        public PlayerData player;
        public WorldData world;
    }

    public static class PlayerData {
        public float posX;
        public float posY;
        public int ammo;
        public boolean hasKeycard;
        public Float sanity;
        public Float stamina;
        public Float flashlightCharge;
        public Boolean lightOn;
        public Boolean infiniteFlashlight;
        public Boolean godMode;
        public Boolean hasSlingshot;
        public Boolean hasAntidote;
    }

    public static class WorldData {
        public boolean[] itemActiveStates;
        public boolean[] doorOpenStates;
        public boolean[] generatorRepairedStates;
        public float[] generatorProgressStates;
        public boolean[] leverActivatedStates;
        public float[] leverProgressStates;
        public boolean[] soundPlateActivatedStates;
        public boolean[] enemyActiveStates;
        public boolean[] pressurePlatePressedStates;
        public boolean[] pressurePlateLockedStates;
        public boolean[] antidoteStationUsedStates;
        public float[] antidoteStationProgressStates;
        public boolean exitUnlocked;
    }
}
