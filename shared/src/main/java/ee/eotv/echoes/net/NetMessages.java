package ee.eotv.echoes.net;

public class NetMessages {
    public enum SoundType {
        STEP,
        THROW,
        HIT,
        COLLECT,
        DOOR,
        LIGHT_ON,
        LIGHT_OFF,
        DYNAMO,
        SANITY_SCREAM,
        ENEMY_GROWL,
        ENEMY_SCREAM
    }

    public enum Role {
        FLASHLIGHT,
        STONES
    }

    public enum ItemType {
        STONE,
        KEYCARD,
        SLINGSHOT,  // [NEW] Level 3 — picked up by STONES player
        ANTIDOTE    // [NEW] Level 3 — used on stunned LabEnemy
    }

    public enum DebugAction {
        SANITY_MINUS_25,
        SANITY_PLUS_25,
        SANITY_ZERO,
        SANITY_FULL,
        TELEPORT_GENERATOR,
        TELEPORT_LEVER,
        TELEPORT_EXIT,
        ADD_STONES,
        TOGGLE_KEYCARD,
        TOGGLE_GOD_MODE,
        REFILL_FLASHLIGHT,
        TOGGLE_INFINITE_DYNAMO,
        REVIVE_SELF,
        REPAIR_ALL_GENERATORS,
        ACTIVATE_ALL_LEVERS,
        ACTIVATE_ALL_SOUND_PLATES,
        UNLOCK_EXIT,
        TOGGLE_ANTIDOTE
    }

    public enum PersistenceAction {
        SAVE,
        LOAD,
        DELETE
    }

    public static class JoinRequest {
        public Role role;
    }

    public static class JoinResponse {
        public boolean accepted;
        public String message;
        public int playerId;
        public Role role;
    }

    public static class CreateLobbyRequest {
        public Role preferredRole;
        public int requestedLobbyId;
        public boolean restoreSavedRoom;
        public String restoreCode;
    }

    public static class JoinLobbyRequest {
        public int lobbyId;
        public String restoreCode;
        public Role preferredRole;
    }

    public static class LeaveLobbyRequest {
    }

    public static class SwitchRoleRequest {
        public Role desiredRole;
    }

    public static class RestartLevelRequest {
    }

    public static class StartGameRequest {
    }

    public static class LobbyJoinedResponse {
        public boolean success;
        public int lobbyId;
        public boolean isHost;
        public String message;
        public String restoreCode;
        public int playersConnected;
        public boolean canStartGame;
    }

    public static class StartGame {
        public int playerId;
        public Role role;
    }

    public static class InputState {
        public int playerId;
        public boolean up;
        public boolean down;
        public boolean left;
        public boolean right;
        public boolean run;
        public boolean toggleLight;
        public boolean crank;
        public boolean revive;
        public float aimAngle;
    }

    public static class ThrowStone {
        public int playerId;
        public float targetX;
        public float targetY;
        public float power;
    }

    public static class DebugCommand {
        public DebugAction action;
    }

    public static class SaveRoomRequest {
    }

    public static class LoadRoomRequest {
    }

    public static class DeleteRoomSaveRequest {
    }

    public static class RoomPersistenceResponse {
        public PersistenceAction action;
        public boolean success;
        public String message;
    }

    public static class WorldState {
        public long tick;
        public int currentLevelIndex;
        public PlayerState[] players;
        public PlayerStats[] playerStats;
        public EnemyState[] enemies;
        public ItemState[] items;
        public ItemDelta[] itemDeltas;
        public DoorState[] doors;
        public GeneratorState[] generators;
        public LeverState[] levers;
        public SoundPlateState[] soundPlates;
        public PressurePlateState[] pressurePlates; // [NEW] Level 3
        public AntidoteStationState[] antidoteStations;
        public boolean exitUnlocked;
        public boolean gameOver;
        public boolean victory;
    }

    public static class PlayerStats {
        public int playerId;
        public float elapsedSeconds;
        public int generatorsRepaired;
        public int antidotesUsed;
        public int stonesThrown;
        public int timesDowned;
    }

    public static class PlayerState {
        public int id;
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean lightOn;
        public boolean running;
        public boolean moving;
        public float stamina;
        public float sanity;
        public int ammo;
        public boolean hasKeycard;
        public float aimAngle;
        public Role role;
        public boolean downed;
        public float flashlightCharge;
        public boolean infiniteFlashlight;
        public boolean hasSlingshot;  // [NEW] Level 3
        public boolean hasAntidote;   // [NEW] Level 3
    }

    public static class EnemyState {
        public int index;
        public float x;
        public float y;
        public float vx;
        public float vy;
        public boolean facingRight;
        public boolean active;
        public boolean chasing;
        public boolean stunned;    // [NEW] Level 3
        public boolean isLabEnemy; // [NEW] Level 3
    }

    public static class ItemState {
        public int id;
        public float x;
        public float y;
        public ItemType type;
        public boolean glowsInDarkness;
    }

    public static class ItemDelta {
        public int id;
        public boolean removed;
        public float x;
        public float y;
        public ItemType type;
        public boolean glowsInDarkness;
    }

    public static class DoorState {
        public float x;
        public float y;
        public boolean open;
    }

    public static class GeneratorState {
        public int index;
        public float x;
        public float y;
        public boolean repaired;
        public float progress;
    }

    public static class SoundPlateState {
        public int index;
        public float x;
        public float y;
        public float width;
        public float height;
        public boolean activated;
    }

    public static class LeverState {
        public int index;
        public float x;
        public float y;
        public boolean activated;
        public float progress;
    }

    // [NEW] Level 3 — pressure plate state synced to clients each tick
    public static class PressurePlateState {
        public int index;
        public float x;
        public float y;
        public int pairingId;
        public boolean pressed;     // true while a player stands on it
        public boolean lockedOpen;  // true after paired computer is repaired
    }

    public static class AntidoteStationState {
        public int index;
        public float x;
        public float y;
        public boolean used;
        public float progress;
    }

    public static class EchoEvent {
        public float x;
        public float y;
        public float radius;
        public float r;
        public float g;
        public float b;
        public float a;
        public boolean isStoneImpact = false;
        public boolean isEnemyScreamPulse = false;
    }

    public static class StoneFlightEvent {
        public float x;
        public float y;
        public float vx;
        public float vy;
    }

    public static class SoundEvent {
        public SoundType type;
        public float x;
        public float y;
    }

    public static class LevelTransition {
        public String levelName;
    }

    public static class ComputerDoorOpen {
        public float x;
        public float y;
    }
}
