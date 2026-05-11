package ee.eotv.echoes.server.room;

import com.badlogic.gdx.utils.Json;
import ee.eotv.echoes.entities.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

final class RoomPersistenceManager {
    private static final Json JSON = new Json();
    private static final int SAVE_VERSION = 4;
    private static final Path SAVE_DIRECTORY = Paths.get("server-saves");

    RoomSnapshot loadByRestoreCodeHash(String restoreCodeHash) throws IOException {
        Path path = findSavePath(restoreCodeHash);
        if (!Files.exists(path)) {
            return null;
        }
        String raw = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        RoomSnapshot snapshot = JSON.fromJson(RoomSnapshot.class, raw);
        if (snapshot == null) {
            throw new IOException("Room save is unreadable.");
        }
        if (snapshot.version < 2 || snapshot.version > SAVE_VERSION) {
            throw new IOException("Room save is from an incompatible version.");
        }
        return snapshot;
    }

    RoomSnapshot loadByRestoreCode(String restoreCode) throws IOException {
        return loadByRestoreCodeHash(hashForRestoreCode(restoreCode));
    }

    void save(String restoreCodeHash, RoomSnapshot snapshot) throws IOException {
        if (snapshot == null) {
            return;
        }
        snapshot.version = SAVE_VERSION;
        Files.createDirectories(SAVE_DIRECTORY);
        Files.write(getHashSavePath(restoreCodeHash), JSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8));
        deleteLegacySaveForHash(restoreCodeHash);
    }

    boolean deleteByRestoreCodeHash(String restoreCodeHash) throws IOException {
        boolean deleted = Files.deleteIfExists(getHashSavePath(restoreCodeHash));
        Path legacyPath = findLegacySavePath(restoreCodeHash);
        if (legacyPath != null) {
            deleted = Files.deleteIfExists(legacyPath) || deleted;
        }
        return deleted;
    }

    private Path findSavePath(String restoreCodeHash) throws IOException {
        Path hashPath = getHashSavePath(restoreCodeHash);
        if (Files.exists(hashPath)) {
            return hashPath;
        }
        Path legacyPath = findLegacySavePath(restoreCodeHash);
        return legacyPath != null ? legacyPath : hashPath;
    }

    private Path getHashSavePath(String restoreCodeHash) {
        return SAVE_DIRECTORY.resolve("save-" + restoreCodeHash + ".json");
    }

    private Path findLegacySavePath(String restoreCodeHash) throws IOException {
        if (restoreCodeHash == null || restoreCodeHash.trim().isEmpty() || !Files.isDirectory(SAVE_DIRECTORY)) {
            return null;
        }
        try (Stream<Path> paths = Files.list(SAVE_DIRECTORY)) {
            return paths
                .filter(path -> path.getFileName().toString().startsWith("room-"))
                .filter(path -> path.getFileName().toString().endsWith(".json"))
                .filter(path -> matchesRestoreCodeHash(path, restoreCodeHash))
                .findFirst()
                .orElse(null);
        }
    }

    private void deleteLegacySaveForHash(String restoreCodeHash) throws IOException {
        Path legacyPath = findLegacySavePath(restoreCodeHash);
        if (legacyPath != null) {
            Files.deleteIfExists(legacyPath);
        }
    }

    private boolean matchesRestoreCodeHash(Path path, String restoreCodeHash) {
        try {
            String raw = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
            RoomSnapshot snapshot = JSON.fromJson(RoomSnapshot.class, raw);
            return snapshot != null
                && snapshot.restoreCodeHash != null
                && snapshot.restoreCodeHash.equals(restoreCodeHash);
        } catch (IOException e) {
            return false;
        }
    }

    private String hashForRestoreCode(String restoreCode) {
        String normalized = GameRoomRestoreCode.normalize(restoreCode);
        if (normalized.length() != GameRoomRestoreCode.NORMALIZED_LENGTH) {
            return "";
        }
        return GameRoomRestoreCode.hashNormalized(normalized);
    }

    static final class RoomSnapshot {
        public int version;
        public int currentLevelIndex;
        public String restoreCodeHash;
        public PlayerSnapshot hostPlayer;
        public PlayerSnapshot guestPlayer;
        public float elapsedSeconds;
        public StatsSnapshot hostStats;
        public StatsSnapshot guestStats;
        public WorldSnapshot world;
        public EnemySnapshot[] enemies;
        public boolean gameOver;
        public boolean victory;
    }

    static final class PlayerSnapshot {
        public float x;
        public float y;
        public float vx;
        public float vy;
        public Player.Role role;
        public boolean lightOn;
        public boolean running;
        public boolean moving;
        public float stamina;
        public float sanity;
        public int ammo;
        public boolean hasKeycard;
        public float aimAngle;
        public boolean downed;
        public float flashlightCharge;
        public boolean infiniteFlashlight;
        public boolean hasSlingshot;
        public boolean hasAntidote;
        public boolean godMode;
    }

    static final class WorldSnapshot {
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

    static final class EnemySnapshot {
        public int index;
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean facingRight;
        public boolean active;
        public boolean chasing;
        public boolean stunned;
    }

    static final class StatsSnapshot {
        public int playerId;
        public float elapsedSeconds;
        public int generatorsRepaired;
        public int antidotesUsed;
        public int stonesThrown;
        public int timesDowned;
    }
}
