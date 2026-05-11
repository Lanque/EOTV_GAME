package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Preferences;
import com.badlogic.gdx.utils.Json;
import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;

public class SaveManager {
    private static final String LOG_SOURCE = "SaveManager";
    private static final String PREFS_NAME = "EchoesSave";
    private static final String LEGACY_SAVE_DATA_KEY = "saveData";
    private static final String SAVE_COLLECTION_KEY = "saveCollection";
    private static final int SAVE_VERSION = 6;
    private static final int SAVE_COLLECTION_VERSION = 1;
    private static final int MAX_SAVES = 10;
    private static final Json JSON = new Json();

    public static void saveGame(Player player) {
        saveGame(player, 1, null, "Manual Save", null);
    }

    public static void saveGame(Player player, int levelIndex) {
        saveGame(player, levelIndex, null, "Manual Save", null);
    }

    public static void saveGame(Player player, int levelIndex, LevelManager levelManager) {
        saveGame(player, levelIndex, levelManager, "Manual Save", null);
    }

    public static void saveGame(Player player, int levelIndex, LevelManager levelManager, String description, NetMessages.PlayerStats stats) {
        saveGame(player, levelIndex, levelManager, false, description, stats);
    }

    public static void autosaveGame(Player player, int levelIndex, LevelManager levelManager, String description, NetMessages.PlayerStats stats) {
        saveGame(player, levelIndex, levelManager, true, description, stats);
    }

    private static void saveGame(Player player, int levelIndex, LevelManager levelManager, boolean autosave, String description, NetMessages.PlayerStats stats) {
        SaveCollection saveCollection = readSaveCollection();
        SaveData saveData = buildSaveData(player, levelIndex, levelManager, autosave, description, stats);
        saveCollection.saves.add(0, saveData);

        // Prune old saves
        while (saveCollection.saves.size() > MAX_SAVES) {
            saveCollection.saves.remove(saveCollection.saves.size() - 1);
        }

        writeSaveCollection(saveCollection);
        GameLog.info(LOG_SOURCE, (autosave ? "Autosave" : "Game save")
            + " stored at level " + saveData.levelIndex + " with id " + saveData.id + ".");
    }

    public static void loadGame(Player player) {
        loadGame(player, null, null, null);
    }

    public static boolean loadGame(Player player, LevelManager levelManager, NetMessages.PlayerStats stats) {
        return loadGame(player, levelManager, null, stats);
    }

    public static boolean loadGame(Player player, LevelManager levelManager, String saveId, NetMessages.PlayerStats stats) {
        SaveData saveData = saveId == null ? readLatestSaveData() : findSaveById(saveId);
        if (saveData == null || saveData.player == null) {
            GameLog.warn(LOG_SOURCE, "No compatible save found.");
            return false;
        }

        restoreSaveData(saveData, player, levelManager, stats);
        GameLog.info(LOG_SOURCE, "Game loaded from save " + saveData.id + ".");
        return true;
    }

    public static boolean hasSave() {
        return readLatestSaveData() != null;
    }

    public static boolean hasSaveForLevel(int levelIndex) {
        return findLatestSaveForLevel(levelIndex) != null;
    }

    public static int getSavedLevelIndex() {
        SaveData saveData = readLatestSaveData();
        int stored = saveData != null ? saveData.levelIndex : GameLevelRegistry.getFirstLevelIndex();
        return GameLevelRegistry.clampLevelIndex(stored);
    }

    public static int getSavedLevelIndex(String saveId) {
        SaveData saveData = findSaveById(saveId);
        int stored = saveData != null ? saveData.levelIndex : GameLevelRegistry.getFirstLevelIndex();
        return GameLevelRegistry.clampLevelIndex(stored);
    }

    public static String getLatestSaveIdForLevel(int levelIndex) {
        SaveData saveData = findLatestSaveForLevel(levelIndex);
        return saveData == null ? null : saveData.id;
    }

    public static void clearSave() {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.remove(LEGACY_SAVE_DATA_KEY);
        prefs.remove(SAVE_COLLECTION_KEY);
        prefs.flush();
    }

    public static boolean deleteSave(String saveId) {
        if (saveId == null || saveId.trim().isEmpty()) {
            return false;
        }
        SaveCollection saveCollection = readSaveCollection();
        boolean removed = false;
        for (int i = saveCollection.saves.size() - 1; i >= 0; i--) {
            SaveData saveData = saveCollection.saves.get(i);
            if (saveData != null && saveId.equals(saveData.id)) {
                saveCollection.saves.remove(i);
                removed = true;
            }
        }
        if (removed) {
            writeSaveCollection(saveCollection);
        }
        return removed;
    }

    public static String getSaveSummary() {
        SaveData saveData = readLatestSaveData();
        return saveData == null ? "No save" : formatSummary(saveData);
    }

    public static ArrayList<SaveSlotSummary> listSaveSlots() {
        SaveCollection saveCollection = readSaveCollection();
        ArrayList<SaveSlotSummary> summaries = new ArrayList<>();
        for (SaveData saveData : saveCollection.saves) {
            if (saveData == null || saveData.player == null || saveData.id == null) {
                continue;
            }
            SaveSlotSummary summary = new SaveSlotSummary();
            summary.id = saveData.id;
            summary.levelIndex = GameLevelRegistry.clampLevelIndex(saveData.levelIndex);
            summary.autosave = saveData.autosave;
            summary.savedAtEpochMs = saveData.savedAtEpochMs;
            summary.description = saveData.description;
            summary.summary = formatSummary(saveData);
            summaries.add(summary);
        }
        return summaries;
    }

    private static SaveData buildSaveData(Player player, int levelIndex, LevelManager levelManager, boolean autosave, String description, NetMessages.PlayerStats stats) {
        SaveData saveData = new SaveData();
        saveData.id = UUID.randomUUID().toString();
        saveData.version = SAVE_VERSION;
        saveData.levelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);
        saveData.savedAtEpochMs = System.currentTimeMillis();
        saveData.autosave = autosave;
        saveData.description = description;
        saveData.stats = stats;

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
            worldData.enemyStates = new EnemyData[levelManager.getEnemies().size()];
            for (int i = 0; i < levelManager.getEnemies().size(); i++) {
                Enemy enemy = levelManager.getEnemies().get(i);
                worldData.enemyActiveStates[i] = enemy.isActive();
                EnemyData enemyData = new EnemyData();
                enemyData.x = enemy.getPosition().x;
                enemyData.y = enemy.getPosition().y;
                enemyData.vx = enemy.getVelocity().x;
                enemyData.vy = enemy.getVelocity().y;
                enemyData.facingRight = enemy.isFacingRight();
                enemyData.active = enemy.isActive();
                enemyData.chasing = enemy.isChasing();
                enemyData.stunned = enemy instanceof LabEnemy && ((LabEnemy) enemy).isStunned();
                enemyData.dead = enemy instanceof LabEnemy && ((LabEnemy) enemy).isDead();
                worldData.enemyStates[i] = enemyData;
            }

            worldData.pressurePlatePressedStates = new boolean[levelManager.getPressurePlates().size()];
            worldData.pressurePlateLockedStates = new boolean[levelManager.getPressurePlates().size()];
            for (int i = 0; i < levelManager.getPressurePlates().size(); i++) {
                PressurePlate pressurePlate = levelManager.getPressurePlates().get(i);
                worldData.pressurePlatePressedStates[i] = pressurePlate.isPressed();
                worldData.pressurePlateLockedStates[i] = pressurePlate.isLockedOpen();
            }

            worldData.antidoteStationUsedStates = new boolean[levelManager.getAntidoteStations().size()];
            worldData.antidoteStationProgressStates = new float[levelManager.getAntidoteStations().size()];
            for (int i = 0; i < levelManager.getAntidoteStations().size(); i++) {
                AntidoteStation antidoteStation = levelManager.getAntidoteStations().get(i);
                worldData.antidoteStationUsedStates[i] = antidoteStation.isUsed();
                worldData.antidoteStationProgressStates[i] = antidoteStation.getProgress();
            }
            worldData.exitUnlocked = levelManager.isExitUnlocked();
            saveData.world = worldData;
        }

        return saveData;
    }

    private static void restoreSaveData(SaveData saveData, Player player, LevelManager levelManager, NetMessages.PlayerStats runStats) {
        if (saveData.stats != null && runStats != null) {
            runStats.elapsedSeconds = Math.max(runStats.elapsedSeconds, saveData.stats.elapsedSeconds);
            runStats.generatorsRepaired = Math.max(runStats.generatorsRepaired, saveData.stats.generatorsRepaired);
            runStats.antidotesUsed = Math.max(runStats.antidotesUsed, saveData.stats.antidotesUsed);
            runStats.stonesThrown = Math.max(runStats.stonesThrown, saveData.stats.stonesThrown);
            runStats.timesDowned = Math.max(runStats.timesDowned, saveData.stats.timesDowned);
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
            restoreEnemies(levelManager, saveData.world);
        }
    }

    private static void restoreEnemies(LevelManager levelManager, WorldData worldData) {
        if (levelManager == null || worldData == null || worldData.enemyStates == null) {
            return;
        }
        int count = Math.min(levelManager.getEnemies().size(), worldData.enemyStates.length);
        for (int i = 0; i < count; i++) {
            Enemy enemy = levelManager.getEnemies().get(i);
            EnemyData enemyData = worldData.enemyStates[i];
            if (enemy == null || enemyData == null) {
                continue;
            }
            enemy.restoreState(
                enemyData.x,
                enemyData.y,
                enemyData.vx,
                enemyData.vy,
                enemyData.facingRight,
                enemyData.active,
                enemyData.chasing
            );
            if (enemy instanceof LabEnemy) {
                ((LabEnemy) enemy).setNetworkStunned(enemyData.active && enemyData.stunned);
                ((LabEnemy) enemy).setDead(enemyData.dead);
            }
        }
    }

    private static SaveData readLatestSaveData() {
        SaveCollection saveCollection = readSaveCollection();
        return saveCollection.saves.isEmpty() ? null : saveCollection.saves.get(0);
    }

    private static SaveData findLatestSaveForLevel(int levelIndex) {
        SaveCollection saveCollection = readSaveCollection();
        int clampedLevelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);
        for (SaveData saveData : saveCollection.saves) {
            if (saveData != null && GameLevelRegistry.clampLevelIndex(saveData.levelIndex) == clampedLevelIndex) {
                return saveData;
            }
        }
        return null;
    }

    private static SaveData findSaveById(String saveId) {
        if (saveId == null || saveId.trim().isEmpty()) {
            return null;
        }
        SaveCollection saveCollection = readSaveCollection();
        for (SaveData saveData : saveCollection.saves) {
            if (saveData != null && saveId.equals(saveData.id)) {
                return saveData;
            }
        }
        return null;
    }

    private static SaveCollection readSaveCollection() {
        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        String raw = prefs.getString(SAVE_COLLECTION_KEY, null);
        if (raw != null && !raw.trim().isEmpty()) {
            try {
                SaveCollection saveCollection = JSON.fromJson(SaveCollection.class, raw);
                if (saveCollection != null && saveCollection.version == SAVE_COLLECTION_VERSION && saveCollection.saves != null) {
                    sanitizeSaveCollection(saveCollection);
                    return saveCollection;
                }
            } catch (Exception e) {
                GameLog.error(LOG_SOURCE, "Failed to parse save collection", e);
            }
        }

        SaveCollection migratedCollection = migrateLegacySave(prefs);
        sanitizeSaveCollection(migratedCollection);
        return migratedCollection;
    }

    private static SaveCollection migrateLegacySave(Preferences prefs) {
        SaveCollection saveCollection = new SaveCollection();
        saveCollection.version = SAVE_COLLECTION_VERSION;
        saveCollection.saves = new ArrayList<>();

        String legacyRaw = prefs.getString(LEGACY_SAVE_DATA_KEY, null);
        if (legacyRaw == null || legacyRaw.trim().isEmpty()) {
            return saveCollection;
        }

        try {
            SaveData legacySave = JSON.fromJson(SaveData.class, legacyRaw);
            if (legacySave != null && isCompatibleSave(legacySave) && legacySave.player != null) {
                if (legacySave.id == null || legacySave.id.trim().isEmpty()) {
                    legacySave.id = UUID.randomUUID().toString();
                }
                saveCollection.saves.add(legacySave);
                writeSaveCollection(saveCollection);
            }
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to migrate legacy save data", e);
        }
        return saveCollection;
    }

    private static void sanitizeSaveCollection(SaveCollection saveCollection) {
        if (saveCollection.saves == null) {
            saveCollection.saves = new ArrayList<>();
            return;
        }
        for (int i = saveCollection.saves.size() - 1; i >= 0; i--) {
            SaveData saveData = saveCollection.saves.get(i);
            if (!isCompatibleSave(saveData) || saveData.player == null) {
                saveCollection.saves.remove(i);
                continue;
            }
            if (saveData.id == null || saveData.id.trim().isEmpty()) {
                saveData.id = UUID.randomUUID().toString();
            }
        }
    }

    private static boolean isCompatibleSave(SaveData saveData) {
        return saveData != null
            && saveData.version >= 2
            && saveData.version <= SAVE_VERSION;
    }

    private static void writeSaveCollection(SaveCollection saveCollection) {
        SaveCollection normalizedCollection = saveCollection == null ? new SaveCollection() : saveCollection;
        if (normalizedCollection.saves == null) {
            normalizedCollection.saves = new ArrayList<>();
        }
        normalizedCollection.version = SAVE_COLLECTION_VERSION;

        Preferences prefs = Gdx.app.getPreferences(PREFS_NAME);
        prefs.putString(SAVE_COLLECTION_KEY, JSON.toJson(normalizedCollection));
        prefs.remove(LEGACY_SAVE_DATA_KEY);
        prefs.flush();
    }

    private static String formatSummary(SaveData saveData) {
        String levelPrefix = "LVL " + GameLevelRegistry.clampLevelIndex(saveData.levelIndex);
        String desc = saveData.description;
        if (desc == null || desc.trim().isEmpty()) {
            desc = saveData.autosave ? "Autosave" : "Manual Save";
        }

        // Remove redundant prefixes
        if (desc.startsWith("Autosaved: ")) {
            desc = desc.substring("Autosaved: ".length());
        } else if (desc.startsWith("Autosave: ")) {
            desc = desc.substring("Autosave: ".length());
        }

        // Capitalize first letter
        if (!desc.isEmpty()) {
            desc = desc.substring(0, 1).toUpperCase() + desc.substring(1);
        }

        return levelPrefix + " - " + desc + " - " + formatSavedAt(saveData.savedAtEpochMs);
    }

    private static String formatSavedAt(long epochMillis) {
        if (epochMillis <= 0L) {
            return "unknown time";
        }
        return new SimpleDateFormat("MM-dd HH:mm", Locale.US).format(new Date(epochMillis));
    }

    private static final class SaveCollection {
        public int version = SAVE_COLLECTION_VERSION;
        public ArrayList<SaveData> saves = new ArrayList<>();
    }

    public static class SaveSlotSummary {
        public String id;
        public int levelIndex;
        public long savedAtEpochMs;
        public boolean autosave;
        public String description;
        public String summary;
    }

    public static class SaveData {
        public String id;
        public int version;
        public int levelIndex;
        public long savedAtEpochMs;
        public boolean autosave;
        public String description;
        public NetMessages.PlayerStats stats;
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

    public static class EnemyData {
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean facingRight;
        public boolean active;
        public boolean chasing;
        public boolean stunned;
        public boolean dead;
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
        public EnemyData[] enemyStates;
        public boolean[] pressurePlatePressedStates;
        public boolean[] pressurePlateLockedStates;
        public boolean[] antidoteStationUsedStates;
        public float[] antidoteStationProgressStates;
        public boolean exitUnlocked;
    }
}
