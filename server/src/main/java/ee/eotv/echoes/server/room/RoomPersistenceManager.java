package ee.eotv.echoes.server.room;

import com.badlogic.gdx.utils.Json;
import ee.eotv.echoes.entities.Player;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

final class RoomPersistenceManager {
    private static final Json JSON = new Json();
    private static final int SAVE_VERSION = 2;
    private static final Path SAVE_DIRECTORY = Paths.get("server-saves");

    RoomSnapshot load(int roomId) throws IOException {
        Path path = getSavePath(roomId);
        if (!Files.exists(path)) {
            return null;
        }
        String raw = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        RoomSnapshot snapshot = JSON.fromJson(RoomSnapshot.class, raw);
        if (snapshot == null) {
            throw new IOException("Room save is unreadable.");
        }
        if (snapshot.version != SAVE_VERSION) {
            throw new IOException("Room save is from an incompatible version.");
        }
        return snapshot;
    }

    boolean hasSave(int roomId) {
        return Files.exists(getSavePath(roomId));
    }

    void save(int roomId, RoomSnapshot snapshot) throws IOException {
        if (snapshot == null) {
            return;
        }
        snapshot.version = SAVE_VERSION;
        Files.createDirectories(SAVE_DIRECTORY);
        Files.write(getSavePath(roomId), JSON.toJson(snapshot).getBytes(StandardCharsets.UTF_8));
    }

    boolean delete(int roomId) throws IOException {
        Path path = getSavePath(roomId);
        return Files.deleteIfExists(path);
    }

    private Path getSavePath(int roomId) {
        return SAVE_DIRECTORY.resolve("room-" + roomId + ".json");
    }

    static final class RoomSnapshot {
        public int version;
        public int currentLevelIndex;
        public PlayerSnapshot hostPlayer;
        public PlayerSnapshot guestPlayer;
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
}
