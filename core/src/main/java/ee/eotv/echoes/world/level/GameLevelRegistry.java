package ee.eotv.echoes.world.level;

/**
 * Central registry for the singleplayer floor order and map paths.
 */
public final class GameLevelRegistry {
    private static final int FIRST_LEVEL_INDEX = 1;
    private static final String[] ASSET_PATHS = {
        "maps/level1.tmx",
        "maps/level2.tmx",
        "maps/level3.tmx"   // [NEW] Level 3 — lab / LabEnemy / antidote mechanic
    };

    private static final String[] FILE_PATHS = {
        "assets/maps/level1.tmx",
        "assets/maps/level2.tmx",
        "assets/maps/level3.tmx" // [NEW]
    };

    private GameLevelRegistry() {
    }

    public static int getFirstLevelIndex() {
        return FIRST_LEVEL_INDEX;
    }

    public static boolean hasLevel(int levelIndex) {
        return levelIndex >= FIRST_LEVEL_INDEX && levelIndex <= ASSET_PATHS.length;
    }

    public static int getLevelCount() {
        return ASSET_PATHS.length;
    }

    public static boolean hasNextLevel(int levelIndex) {
        return hasLevel(levelIndex + 1);
    }

    public static int clampLevelIndex(int levelIndex) {
        if (levelIndex < FIRST_LEVEL_INDEX) {
            return FIRST_LEVEL_INDEX;
        }
        return Math.min(levelIndex, ASSET_PATHS.length);
    }

    public static String getAssetPath(int levelIndex) {
        return ASSET_PATHS[clampLevelIndex(levelIndex) - 1];
    }

    public static String getFilePath(int levelIndex) {
        return FILE_PATHS[clampLevelIndex(levelIndex) - 1];
    }

    public static int findLevelIndexByAssetPath(String assetPath) {
        if (assetPath == null) {
            return FIRST_LEVEL_INDEX;
        }
        for (int i = 0; i < ASSET_PATHS.length; i++) {
            if (assetPath.equals(ASSET_PATHS[i])) {
                return i + FIRST_LEVEL_INDEX;
            }
        }
        return FIRST_LEVEL_INDEX;
    }

    public static boolean shouldRenderGenerators(int levelIndex) {
        return true;
    }

    /** Returns true when the given level uses LabEnemy / antidote / slingshot mechanics. */
    public static boolean isLabLevel(int levelIndex) {
        return levelIndex == 3;
    }

    public static boolean isComputerObjectiveLevel(int levelIndex) {
        return levelIndex == 2;
    }
}
