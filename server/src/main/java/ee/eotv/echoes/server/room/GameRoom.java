package ee.eotv.echoes.server.room;

import com.badlogic.gdx.graphics.Color;
import com.esotericsoftware.kryonet.Connection;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.server.room.state.RoomItemTracker;
import ee.eotv.echoes.server.room.state.RoomStateAssembler;
import ee.eotv.echoes.server.room.support.GameRoomDebugController;
import ee.eotv.echoes.server.room.support.GameRoomEventHub;
import ee.eotv.echoes.server.room.support.GameRoomInteractionResolver;
import ee.eotv.echoes.server.room.support.GameRoomPlayerActionRelay;
import ee.eotv.echoes.server.room.system.GameRoomEnemySystem;
import ee.eotv.echoes.server.room.system.GameRoomObjectiveSystem;
import ee.eotv.echoes.server.room.system.GameRoomReviveSystem;
import ee.eotv.echoes.server.room.system.GameRoomSanitySystemSupport;
import ee.eotv.echoes.util.GameLog;

import java.io.IOException;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

/**
 * Authoritative server-side game simulation for one multiplayer room.
 */
public class GameRoom {
    private static final String LOG_SOURCE = "GameRoom";
    private static final int HOST_ID = 1;
    private static final int GUEST_ID = 2;
    private static final float REVIVE_TIME_REQUIRED = GameConfig.Revive.TIME_REQUIRED;
    private static final float REVIVE_RANGE = GameConfig.Revive.RANGE;
    private static final float GENERATOR_REPAIR_TIME = GameConfig.Generator.REPAIR_TIME;
    private static final float GENERATOR_REPAIR_RANGE = GameConfig.Generator.REPAIR_RANGE;
    private static final float LEVER_PULL_TIME = 0.75f;
    private static final float ANTIDOTE_CRAFT_TIME = 10f;
    private static final float ANTIDOTE_APPLY_RANGE = 1.2f;
    private static final float ANTIDOTE_APPLY_TIME = 5f;
    private static final float LEVER_INTERACT_RANGE = 1.25f;
    // Small offset so the two players do not spawn on top of each other.
    private static final float SPAWN_OFFSET_X = 1.5f;

    private final int id;
    private Connection hostConnection;
    private Connection guestConnection;

    private final Map<Integer, Integer> connectionToPlayerId = new ConcurrentHashMap<>();
    private Player.Role hostRole;
    private Player.Role guestRole;

    private LevelManager levelManager;
    private StoneManager stoneManager;

    private final Map<Integer, Player> players = new ConcurrentHashMap<>();
    private Player hostPlayerEntity;
    private Player guestPlayerEntity;
    private String restoreCode;
    private String restoreCodeHash;
    private RoomPersistenceManager.PlayerSnapshot pendingHostSnapshot;
    private RoomPersistenceManager.PlayerSnapshot pendingGuestSnapshot;

    private final Map<Integer, NetMessages.InputState> latestInputs = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> pendingToggleLight = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> debugGeneratorTeleportIndex = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> debugLeverTeleportIndex = new ConcurrentHashMap<>();
    private final Map<Integer, Float> antidoteTimers = new ConcurrentHashMap<>();
    private final Queue<NetMessages.ThrowStone> throwQueue = new ConcurrentLinkedQueue<>();
    private final SanitySystem sanitySystem = new SanitySystem();
    private final GameRoomInteractionResolver interactionResolver =
        new GameRoomInteractionResolver(REVIVE_RANGE, GENERATOR_REPAIR_RANGE, LEVER_INTERACT_RANGE);
    private final GameRoomReviveSystem reviveSystem = new GameRoomReviveSystem(REVIVE_TIME_REQUIRED, REVIVE_RANGE);
    private RoomItemTracker itemTracker;
    private final RoomStateAssembler stateAssembler = new RoomStateAssembler();
    private final GameRoomLevelCoordinator levelCoordinator;
    private final GameRoomDebugController debugController;
    private final GameRoomEnemySystem enemySystem = new GameRoomEnemySystem();
    private final RoomPersistenceManager persistenceManager = new RoomPersistenceManager();
    private GameRoomObjectiveSystem objectiveSystem;
    private GameRoomSanitySystemSupport sanitySupport;
    private GameRoomAntidoteSystem antidoteSystem;
    private int currentLevelIndex = GameLevelRegistry.getFirstLevelIndex();

    private boolean gameStarted = false;
    private boolean gameOver = false;
    private boolean victory = false;
    private boolean objectiveAutosaveTriggered = false;
    private long tick = 0;
    private float elapsedSeconds = 0f;
    private final NetMessages.PlayerStats hostStats = createStats(HOST_ID);
    private final NetMessages.PlayerStats guestStats = createStats(GUEST_ID);
    private boolean hostWasDowned = false;
    private boolean guestWasDowned = false;

    private float reviveTimerHost = 0f;
    private float reviveTimerGuest = 0f;
    private float reviveGraceHost = 0f;
    private float reviveGraceGuest = 0f;

    /**
     * Creates a room with a host player.
     */
    public GameRoom(int id, Connection host, Player.Role role) {
        this.id = id;
        this.hostConnection = host;
        this.hostRole = role;
        this.restoreCode = GameRoomRestoreCode.generate();
        this.restoreCodeHash = GameRoomRestoreCode.hashNormalized(GameRoomRestoreCode.normalize(restoreCode));
        this.connectionToPlayerId.put(host.getID(), HOST_ID);
        this.levelCoordinator = new GameRoomLevelCoordinator(this::buildPlayer, this::createStoneManager);
        this.debugController = new GameRoomDebugController(
            () -> levelManager,
            debugGeneratorTeleportIndex,
            debugLeverTeleportIndex,
            (player, targetX, targetY, offsetY) -> player.setPosition(targetX, targetY + offsetY)
        );

        this.levelManager = levelCoordinator.createLevelManager(currentLevelIndex);
        this.stoneManager = createStoneManager(levelManager);

        // Use map spawn position instead of hardcoded coordinates.
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        GameLog.debug(LOG_SOURCE, "Host player spawning at (" + spawnX + ", " + spawnY + ").");

        this.hostPlayerEntity = new Player(levelManager.getWorld(), levelManager.getRayHandler(), spawnX, spawnY);
        this.hostPlayerEntity.setActionListener(createActionListener(levelManager));
        this.players.put(HOST_ID, hostPlayerEntity);
        this.itemTracker = new RoomItemTracker(levelManager.getItems());
        rebuildRoomSystems();
    }

    public int getId() {
        return id;
    }

    private GameRoomEventHub eventHub() {
        return new GameRoomEventHub(hostConnection, guestConnection);
    }

    private void rebuildRoomSystems() {
        objectiveSystem = new GameRoomObjectiveSystem(
            levelManager,
            itemTracker,
            new GameRoomObjectiveSystem.EventSink() {
                @Override
                public void sendSound(NetMessages.SoundType type, float x, float y) {
                    eventHub().sendSound(type, x, y);
                }

                @Override
                public void sendEcho(float x, float y, float radius, Color color) {
                    eventHub().sendEcho(x, y, radius, color);
                }

                @Override
                public void loadNextLevel() {
                    GameRoom.this.loadNextLevel();
                }

                @Override
                public void onGeneratorRepaired(int playerId) {
                    statsFor(playerId).generatorsRepaired++;
                    autosaveRoom("generator repaired", "Autosaved: generator repaired");
                }
            },
            LEVER_PULL_TIME,
            GENERATOR_REPAIR_TIME
        );
        sanitySupport = new GameRoomSanitySystemSupport(id, sanitySystem, levelManager);
        antidoteSystem = new GameRoomAntidoteSystem(
            levelManager,
            antidoteTimers,
            ANTIDOTE_CRAFT_TIME,
            ANTIDOTE_APPLY_RANGE,
            ANTIDOTE_APPLY_TIME,
            this::sendSoundEvent,
            playerId -> {
                statsFor(playerId).antidotesUsed++;
                autosaveRoom("antidote applied", "Autosaved: antidote applied");
            }
        );
    }

    /**
     * Adds a second player to the room if possible.
     * Returns {@code true} when the player was accepted.
     */
    public synchronized boolean join(Connection guest, Player.Role role) {
        if (canPromoteJoinerToHost()) {
            if (role != null && guestRole != null && role == guestRole) {
                sendJoinFailure(guest, "Role already taken.");
                return false;
            }
            promoteJoinerToHost(guest, role);
            return true;
        }
        if (guestConnection != null) {
            sendJoinFailure(guest, "Lobby full.");
            return false;
        }
        if (role != null && role == hostRole) {
            sendJoinFailure(guest, "Role already taken.");
            return false;
        }
        attachGuest(guest, role);
        if (gameStarted) {
            sendLobbyJoined(guest, false, resolveLobbyMessage(false));
            sendStartGame(guest, GUEST_ID, guestRole);
        } else {
            sendLobbyStateToParticipants();
        }
        return true;
    }

    private boolean canPromoteJoinerToHost() {
        return hostConnection == null && guestConnection != null && hostPlayerEntity == null && guestPlayerEntity != null;
    }

    private void promoteJoinerToHost(Connection guest, Player.Role role) {
        hostConnection = guest;
        connectionToPlayerId.put(guest.getID(), HOST_ID);
        hostRole = resolvePromotedHostRole(role);

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        hostPlayerEntity = buildPlayer(levelManager, spawnX, spawnY, hostRole, null);
        if (pendingHostSnapshot != null) {
            GameRoomSnapshotSupport.applyPlayerSnapshot(hostPlayerEntity, pendingHostSnapshot);
            pendingHostSnapshot = null;
        }
        hostRole = hostPlayerEntity.getRole();
        players.put(HOST_ID, hostPlayerEntity);

        if (gameStarted) {
            sendLobbyJoined(guest, true);
            sendStartGame(guest, HOST_ID, hostRole);
        } else {
            sendLobbyStateToParticipants();
        }
    }

    private void attachGuest(Connection guest, Player.Role role) {
        guestConnection = guest;
        connectionToPlayerId.put(guest.getID(), GUEST_ID);
        guestRole = resolveGuestRole(role);

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        GameLog.debug(LOG_SOURCE, "Guest player spawning at (" + (spawnX + SPAWN_OFFSET_X) + ", " + spawnY + ").");

        guestPlayerEntity = buildPlayer(levelManager, spawnX + SPAWN_OFFSET_X, spawnY, guestRole, null);
        if (pendingGuestSnapshot != null) {
            GameRoomSnapshotSupport.applyPlayerSnapshot(guestPlayerEntity, pendingGuestSnapshot);
            pendingGuestSnapshot = null;
        }
        guestRole = guestPlayerEntity.getRole();
        players.put(GUEST_ID, guestPlayerEntity);
    }

    private Player.Role resolveGuestRole(Player.Role role) {
        if (role != null && role != hostRole) {
            return role;
        }
        return defaultOppositeRole(hostRole);
    }

    private Player.Role resolvePromotedHostRole(Player.Role requestedRole) {
        if (requestedRole != null && requestedRole != guestRole) {
            return requestedRole;
        }
        if (pendingHostSnapshot != null && pendingHostSnapshot.role != null && pendingHostSnapshot.role != guestRole) {
            return pendingHostSnapshot.role;
        }
        return defaultOppositeRole(guestRole);
    }

    private void sendJoinFailure(Connection guest, String message) {
        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.success = false;
        response.lobbyId = id;
        response.isHost = false;
        response.message = message;
        guest.sendTCP(response);
    }

    private void sendLobbyJoined(Connection target, boolean isHost) {
        sendLobbyJoined(target, isHost, isHost
            ? "Lobby created. Waiting for second player..."
            : "Joined lobby. Waiting for host to start...");
    }

    private void sendLobbyJoined(Connection target, boolean isHost, String message) {
        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.success = true;
        response.lobbyId = id;
        response.isHost = isHost;
        response.message = message;
        response.restoreCode = isHost ? restoreCode : null;
        response.playersConnected = connectedPlayerCount();
        response.canStartGame = canStartGame();
        target.sendTCP(response);
    }

    private void sendLobbyStateToParticipants() {
        if (hostConnection != null) {
            sendLobbyJoined(hostConnection, true, resolveLobbyMessage(true));
        }
        if (guestConnection != null) {
            sendLobbyJoined(guestConnection, false, resolveLobbyMessage(false));
        }
    }

    private String resolveLobbyMessage(boolean forHost) {
        if (connectedPlayerCount() < 2) {
            return forHost
                ? "Waiting for second player..."
                : "Waiting for host...";
        }
        return forHost
            ? "Both players connected. Press START GAME when ready."
            : "Connected to host. Waiting for host to start...";
    }

    private int connectedPlayerCount() {
        int count = 0;
        if (hostConnection != null) count++;
        if (guestConnection != null) count++;
        return count;
    }

    private boolean canStartGame() {
        return !gameStarted && hostConnection != null && guestConnection != null
            && hostPlayerEntity != null && guestPlayerEntity != null;
    }

    /**
     * Handles a player disconnect and updates room occupancy state.
     */
    public synchronized void handleDisconnect(int connectionId) {
        Integer playerId = connectionToPlayerId.remove(connectionId);
        if (playerId == null) {
            return;
        }
        if (playerId == GUEST_ID) {
            pendingGuestSnapshot = GameRoomSnapshotSupport.capturePlayerSnapshot(guestPlayerEntity);
            guestConnection = null;
            guestPlayerEntity = null;
            guestRole = null;
        }
        if (playerId == HOST_ID) {
            pendingHostSnapshot = GameRoomSnapshotSupport.capturePlayerSnapshot(hostPlayerEntity);
            hostConnection = null;
            hostPlayerEntity = null;
            hostRole = null;
            gameStarted = gameStarted && guestPlayerEntity != null;
        }
        players.remove(playerId);
        antidoteTimers.remove(playerId);
        latestInputs.remove(playerId);
        pendingToggleLight.remove(playerId);
        if (playerId == HOST_ID) {
            hostWasDowned = false;
        } else if (playerId == GUEST_ID) {
            guestWasDowned = false;
        }
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        if (playerId == GUEST_ID) {
            latestInputs.remove(GUEST_ID);
            pendingToggleLight.remove(GUEST_ID);
        }
        if (hostPlayerEntity == null) {
            throwQueue.clear();
        }
        if (!gameStarted) {
            sendLobbyStateToParticipants();
        }
    }

    public synchronized void handleSwitchRole(int connectionId, NetMessages.SwitchRoleRequest request) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null || !isSoloRoom()) {
            return;
        }
        Player.Role desiredRole = request == null || request.desiredRole == null
            ? null
            : Player.fromNetRole(request.desiredRole);
        if (playerId == HOST_ID && hostPlayerEntity != null) {
            hostRole = resolveSoloRole(hostPlayerEntity.getRole(), desiredRole);
            hostPlayerEntity.setRole(hostRole);
        } else if (playerId == GUEST_ID && guestPlayerEntity != null) {
            guestRole = resolveSoloRole(guestPlayerEntity.getRole(), desiredRole);
            guestPlayerEntity.setRole(guestRole);
        } else {
            return;
        }
        sendWorldState();
    }

    public synchronized void handleRestartLevel(int connectionId) {
        if (!connectionToPlayerId.containsKey(connectionId) || !gameOver) {
            return;
        }
        restartCurrentLevel();
        sendWorldState();
    }

    public synchronized void handleStartGameRequest(int connectionId) {
        if (hostConnection == null || hostConnection.getID() != connectionId) {
            return;
        }
        if (!canStartGame()) {
            sendLobbyStateToParticipants();
            return;
        }
        startGame();
    }

    /**
     * Returns {@code true} if the room has no connected players.
     */
    public synchronized boolean isEmpty() {
        return connectionToPlayerId.isEmpty();
    }

    private void startGame() {
        if (hostPlayerEntity == null || guestPlayerEntity == null) {
            return;
        }
        hostPlayerEntity.setRole(hostRole);
        guestPlayerEntity.setRole(guestRole);
        gameStarted = true;

        sendStartGame(hostConnection, HOST_ID, hostRole);
        sendStartGame(guestConnection, GUEST_ID, guestRole);
        autosaveRoom("game start", "Autosaved: level start");

        GameLog.info(LOG_SOURCE, "Room " + id + " game started.");
    }

    private void sendStartGame(Connection target, int playerId, Player.Role role) {
        NetMessages.StartGame start = new NetMessages.StartGame();
        start.playerId = playerId;
        start.role = Player.toNetRole(role);
        target.sendTCP(start);
    }

    /**
     * Stores latest input for a connected player.
     */
    public synchronized void handleInput(int connectionId, NetMessages.InputState input) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null) {
            return;
        }
        if (input != null && input.toggleLight) {
            pendingToggleLight.put(playerId, true);
        }
        latestInputs.put(playerId, copyInput(input, playerId));
    }

    /**
     * Queues a throw request for processing on the simulation tick.
     */
    public synchronized void handleThrow(int connectionId, NetMessages.ThrowStone throwStone) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null || throwStone == null) {
            return;
        }
        if (Float.isNaN(throwStone.targetX) || Float.isNaN(throwStone.targetY) || Float.isNaN(throwStone.power)) {
            return;
        }
        if (throwStone.power < 0f) {
            throwStone.power = 0f;
        }
        throwStone.playerId = playerId;
        throwQueue.add(throwStone);
    }

    public synchronized void handleDebugCommand(int connectionId, NetMessages.DebugCommand debugCommand) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null || debugCommand == null || debugCommand.action == null) {
            return;
        }
        Player player = players.get(playerId);
        if (player == null) {
            return;
        }

        debugController.handle(playerId, player, guestPlayerEntity, debugCommand.action);
    }

    public synchronized void handleSaveRequest(int connectionId) {
        if (!connectionToPlayerId.containsKey(connectionId)) {
            return;
        }
        if (!canManagePersistence(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.SAVE, false,
                "Only the host can save the room.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.SAVE;
        try {
            persistenceManager.save(
                restoreCodeHash,
                GameRoomSnapshotSupport.capture(
                    currentLevelIndex,
                    restoreCodeHash,
                    hostPlayerEntity,
                    guestPlayerEntity,
                    elapsedSeconds,
                    hostStats,
                    guestStats,
                    levelManager,
                    gameOver,
                    victory
                )
            );
            response.success = true;
            response.message = "Room saved.";
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to save room " + id + ".", e);
            response.success = false;
            response.message = "Save failed.";
        }
        eventHub().broadcastTCP(response);
    }

    public synchronized void handleLoadRequest(int connectionId) {
        if (!connectionToPlayerId.containsKey(connectionId)) {
            return;
        }
        if (!canManagePersistence(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.LOAD, false,
                "Only the host can load the room.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.LOAD;
        try {
            RoomPersistenceManager.RoomSnapshot snapshot = persistenceManager.loadByRestoreCodeHash(restoreCodeHash);
            if (snapshot == null) {
                response.success = false;
                response.message = "No room save found.";
            } else {
                restoreSnapshot(snapshot);
                response.success = true;
                response.message = "Room loaded.";
                sendWorldState();
            }
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to load room " + id + ".", e);
            response.success = false;
            response.message = e.getMessage() == null || e.getMessage().trim().isEmpty()
                ? "Load failed."
                : e.getMessage();
        }
        eventHub().broadcastTCP(response);
    }

    private void maybeAutosaveObjectiveCompletion() {
        boolean objectivesCompleted = levelManager != null && levelManager.areAllObjectivesCompleted();
        if (!objectiveAutosaveTriggered && objectivesCompleted) {
            autosaveRoom("objectives complete");
            objectiveAutosaveTriggered = true;
        } else if (!objectivesCompleted) {
            objectiveAutosaveTriggered = false;
        }
    }

    private void maybeAutosaveEndState(boolean wasGameOver, boolean wasVictory) {
        if (!wasVictory && victory) {
            autosaveRoom("victory");
        }
    }

    private void autosaveRoom(String reason) {
        autosaveRoom(reason, null);
    }

    private void autosaveRoom(String reason, String clientMessage) {
        if (restoreCodeHash == null || restoreCodeHash.trim().isEmpty()) {
            return;
        }
        try {
            persistenceManager.save(
                restoreCodeHash,
                GameRoomSnapshotSupport.capture(
                    currentLevelIndex,
                    restoreCodeHash,
                    hostPlayerEntity,
                    guestPlayerEntity,
                    elapsedSeconds,
                    hostStats,
                    guestStats,
                    levelManager,
                    gameOver,
                    victory
                )
            );
            GameLog.info(LOG_SOURCE, "Room " + id + " autosaved: " + reason + ".");
            if (clientMessage != null && !clientMessage.trim().isEmpty()) {
                broadcastPersistenceResponse(NetMessages.PersistenceAction.SAVE, true, clientMessage);
            }
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Room " + id + " autosave failed: " + reason + ".", e);
        }
    }

    public synchronized void restoreSavedRoom() throws java.io.IOException {
        throw new java.io.IOException("Restore code required.");
    }

    public synchronized void restoreSavedRoom(String providedRestoreCode) throws IOException {
        String normalizedCode = GameRoomRestoreCode.normalize(providedRestoreCode);
        if (normalizedCode.length() != GameRoomRestoreCode.NORMALIZED_LENGTH) {
            throw new IOException("Restore code is invalid.");
        }
        String providedRestoreCodeHash = GameRoomRestoreCode.hashNormalized(normalizedCode);
        RoomPersistenceManager.RoomSnapshot snapshot = persistenceManager.loadByRestoreCodeHash(providedRestoreCodeHash);
        if (snapshot == null) {
            throw new IOException("No room save found.");
        }
        if (snapshot.restoreCodeHash == null || snapshot.restoreCodeHash.trim().isEmpty()) {
            throw new IOException(
                "Saved room is from an older version. Load it in-game once and save again to get a restore code."
            );
        }
        if (!snapshot.restoreCodeHash.equals(providedRestoreCodeHash)) {
            throw new IOException("Restore code is incorrect.");
        }
        restoreSnapshot(snapshot);
        restoreCode = GameRoomRestoreCode.format(normalizedCode);
        restoreCodeHash = snapshot.restoreCodeHash;
    }

    public synchronized String getRestoreCode() {
        return restoreCode;
    }

    public synchronized boolean matchesRestoreCode(String providedRestoreCode) {
        String normalizedCode = GameRoomRestoreCode.normalize(providedRestoreCode);
        if (normalizedCode.length() != GameRoomRestoreCode.NORMALIZED_LENGTH) {
            return false;
        }
        return GameRoomRestoreCode.hashNormalized(normalizedCode).equals(restoreCodeHash);
    }

    public synchronized void handleDeleteSaveRequest(int connectionId) {
        if (!connectionToPlayerId.containsKey(connectionId)) {
            return;
        }
        if (!canManagePersistence(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.DELETE, false,
                "Only the host can delete the room save.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.DELETE;
        try {
            boolean deleted = persistenceManager.deleteByRestoreCodeHash(restoreCodeHash);
            response.success = deleted;
            response.message = deleted ? "Room save deleted." : "No room save found.";
        } catch (Exception e) {
            GameLog.error(LOG_SOURCE, "Failed to delete room save " + id + ".", e);
            response.success = false;
            response.message = "Delete failed.";
        }
        eventHub().broadcastTCP(response);
    }

    /**
     * Advances simulation by one server tick.
     */
    public synchronized void update(float delta) {
        if (!gameStarted) {
            return;
        }
        if (gameOver || victory) {
            sendWorldState();
            return;
        }
        if (hostPlayerEntity == null && guestPlayerEntity != null) {
            elapsedSeconds += Math.max(0f, delta);
            updateSoloGuest(delta, latestInputs.get(GUEST_ID));
            sendWorldState();
            return;
        }
        if (hostPlayerEntity == null) {
            return;
        }
        elapsedSeconds += Math.max(0f, delta);

        NetMessages.InputState hostInput = latestInputs.get(HOST_ID);
        NetMessages.InputState guestInput = latestInputs.get(GUEST_ID);
        boolean hasGuest = guestPlayerEntity != null;
        GameRoomInteractionResolver.Targets interactionTargets =
            interactionResolver.resolve(hostPlayerEntity, guestPlayerEntity, hostInput, guestInput, levelManager);

        applyInput(hostPlayerEntity, hostInput, delta);
        if (hasGuest) applyInput(guestPlayerEntity, guestInput, delta);

        handleThrows(interactionTargets.getHostGenerator(), interactionTargets.getGuestGenerator());

        levelManager.update(delta);
        stoneManager.update(delta);

        enemySystem.updateEnemies(levelManager, hostPlayerEntity, guestPlayerEntity, delta, new GameRoomEnemySystem.EventSink() {
            @Override
            public void sendSound(NetMessages.SoundType type, float x, float y) {
                sendSoundEvent(type, x, y);
            }

            @Override
            public void sendEcho(float x, float y, float radius, Color color) {
                sendEchoEvent(x, y, radius, color);
            }

            @Override
            public void sendEnemyScreamPulse(float x, float y, float radius, Color color) {
                eventHub().sendEnemyScreamPulse(x, y, radius, color);
            }
        });

        GameRoomReviveSystem.Timers timers = reviveSystem.update(
            delta,
            levelManager,
            hostPlayerEntity,
            guestPlayerEntity,
            hostInput,
            guestInput,
            reviveTimerHost,
            reviveTimerGuest,
            reviveGraceHost,
            reviveGraceGuest
        );
        reviveTimerHost = timers.getHostProgress();
        reviveTimerGuest = timers.getGuestProgress();
        reviveGraceHost = timers.getHostGrace();
        reviveGraceGuest = timers.getGuestGrace();
        sampleDownedStats();
        sanitySupport.updateSanityForPlayers(delta, hostPlayerEntity, guestPlayerEntity, this::triggerSanityScream);
        objectiveSystem.updateLevers(delta, interactionTargets.getHostLever(), interactionTargets.getGuestLever());
        objectiveSystem.updateGenerators(delta, interactionTargets.getHostGenerator(), interactionTargets.getGuestGenerator());
        objectiveSystem.updatePressurePlates(hostPlayerEntity, guestPlayerEntity);
        objectiveSystem.updateCollectiblesAndDoors(hostPlayerEntity, guestPlayerEntity);
        antidoteSystem.updateStations(delta, hostInput, guestInput, hostPlayerEntity, guestPlayerEntity);
        antidoteSystem.updateApplications(delta, hostInput, guestInput, hostPlayerEntity, guestPlayerEntity);
        maybeAutosaveObjectiveCompletion();
        boolean wasGameOver = gameOver;
        boolean wasVictory = victory;
        GameRoomObjectiveSystem.Outcome roomOutcome =
            objectiveSystem.evaluateEndState(hostPlayerEntity, guestPlayerEntity, currentLevelIndex, gameOver, victory);
        gameOver = roomOutcome.isGameOver();
        victory = roomOutcome.isVictory();
        maybeAutosaveEndState(wasGameOver, wasVictory);
        sanitySupport.sampleTelemetry(delta, hostPlayerEntity, guestPlayerEntity);

        sendWorldState();
    }

    private void updateSoloGuest(float delta, NetMessages.InputState guestInput) {
        if (guestPlayerEntity == null) return;

        GameRoomInteractionResolver.Targets interactionTargets =
            interactionResolver.resolveSolo(guestPlayerEntity, guestInput, levelManager);
        applyInput(guestPlayerEntity, guestInput, delta);
        handleThrows(null, interactionTargets.getGuestGenerator());

        levelManager.update(delta);
        stoneManager.update(delta);

        enemySystem.updateSoloEnemies(levelManager, guestPlayerEntity, delta, new GameRoomEnemySystem.EventSink() {
            @Override
            public void sendSound(NetMessages.SoundType type, float x, float y) {
                sendSoundEvent(type, x, y);
            }

            @Override
            public void sendEcho(float x, float y, float radius, Color color) {
                sendEchoEvent(x, y, radius, color);
            }

            @Override
            public void sendEnemyScreamPulse(float x, float y, float radius, Color color) {
                eventHub().sendEnemyScreamPulse(x, y, radius, color);
            }
        });

        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        sanitySupport.updateSanityForPlayers(delta, guestPlayerEntity, null, this::triggerSanityScream);
        objectiveSystem.updateLevers(delta, null, interactionTargets.getGuestLever());
        objectiveSystem.updateGenerators(delta, null, interactionTargets.getGuestGenerator());
        objectiveSystem.updatePressurePlates(guestPlayerEntity, null);
        objectiveSystem.updateCollectiblesAndDoors(guestPlayerEntity, null);
        antidoteSystem.updateStations(delta, null, guestInput, null, guestPlayerEntity);
        antidoteSystem.updateApplications(delta, null, guestInput, null, guestPlayerEntity);
        maybeAutosaveObjectiveCompletion();

        boolean wasGameOver = gameOver;
        boolean wasVictory = victory;
        gameOver = guestPlayerEntity.isDowned();
        victory = false;
        sampleDownedStats();
        sanitySupport.sampleTelemetry(delta, hostPlayerEntity, guestPlayerEntity);
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition())) {
            if (GameLevelRegistry.hasNextLevel(currentLevelIndex)) {
                loadNextLevel();
            } else {
                victory = true;
            }
        }
        maybeAutosaveEndState(wasGameOver, wasVictory);
    }

    private void applyInput(Player player, NetMessages.InputState input, float delta) {
        if (player == null) {
            return;
        }
        Player.PlayerInput converted = new Player.PlayerInput();
        boolean togglePending = pendingToggleLight.remove(getPlayerId(player)) != null;
        if (input != null) {
            converted
                .setUp(input.up)
                .setDown(input.down)
                .setLeft(input.left)
                .setRight(input.right)
                .setWantsToRun(input.run)
                .setCrankFlashlight(input.crank)
                .setAimAngle(input.aimAngle);
        }
        converted.setToggleLight(togglePending);
        player.updateFromInput(delta, converted, null, levelManager);
    }

    private int getPlayerId(Player player) {
        return player == hostPlayerEntity ? HOST_ID : GUEST_ID;
    }

    private void handleThrows(Generator hostTarget, Generator guestTarget) {
        NetMessages.ThrowStone throwStone;
        while ((throwStone = throwQueue.poll()) != null) {
            if (throwStone.playerId == HOST_ID && hostTarget == null) {
                if (stoneManager.throwStoneFromNetwork(hostPlayerEntity, throwStone.targetX, throwStone.targetY, throwStone.power)) {
                    hostStats.stonesThrown++;
                }
            } else if (throwStone.playerId == GUEST_ID && guestPlayerEntity != null && guestTarget == null) {
                if (stoneManager.throwStoneFromNetwork(guestPlayerEntity, throwStone.targetX, throwStone.targetY, throwStone.power)) {
                    guestStats.stonesThrown++;
                }
            }
        }
    }

    private void triggerSanityScream(Player source, float radius) {
        enemySystem.triggerSanityScream(levelManager, source, radius, new GameRoomEnemySystem.EventSink() {
            @Override
            public void sendSound(NetMessages.SoundType type, float x, float y) {
                sendSoundEvent(type, x, y);
            }

            @Override
            public void sendEcho(float x, float y, float radius, Color color) {
                sendEchoEvent(x, y, radius, color);
            }

            @Override
            public void sendEnemyScreamPulse(float x, float y, float radius, Color color) {
                eventHub().sendEnemyScreamPulse(x, y, radius, color);
            }
        });
    }

    private void sendWorldState() {
        long currentTick = tick++;
        NetMessages.WorldState state = stateAssembler.assemble(
            currentTick,
            currentLevelIndex,
            hostPlayerEntity,
            guestPlayerEntity,
            levelManager,
            itemTracker,
            gameOver,
            victory,
            buildStatsSnapshot()
        );
        eventHub().broadcastUDP(state);
    }

    private static NetMessages.PlayerStats createStats(int playerId) {
        NetMessages.PlayerStats stats = new NetMessages.PlayerStats();
        stats.playerId = playerId;
        return stats;
    }

    private NetMessages.PlayerStats[] buildStatsSnapshot() {
        hostStats.elapsedSeconds = elapsedSeconds;
        guestStats.elapsedSeconds = elapsedSeconds;
        return new NetMessages.PlayerStats[] {
            hostPlayerEntity == null ? null : copyStats(hostStats),
            guestPlayerEntity == null ? null : copyStats(guestStats)
        };
    }

    private NetMessages.PlayerStats copyStats(NetMessages.PlayerStats source) {
        NetMessages.PlayerStats copy = new NetMessages.PlayerStats();
        copy.playerId = source.playerId;
        copy.elapsedSeconds = source.elapsedSeconds;
        copy.generatorsRepaired = source.generatorsRepaired;
        copy.antidotesUsed = source.antidotesUsed;
        copy.stonesThrown = source.stonesThrown;
        copy.timesDowned = source.timesDowned;
        return copy;
    }

    private NetMessages.PlayerStats statsFor(int playerId) {
        return playerId == HOST_ID ? hostStats : guestStats;
    }

    private void resetRunStats() {
        elapsedSeconds = 0f;
        resetStats(hostStats);
        resetStats(guestStats);
        hostWasDowned = false;
        guestWasDowned = false;
    }

    private void resetStats(NetMessages.PlayerStats stats) {
        stats.elapsedSeconds = 0f;
        stats.generatorsRepaired = 0;
        stats.antidotesUsed = 0;
        stats.stonesThrown = 0;
        stats.timesDowned = 0;
    }

    private void sampleDownedStats() {
        boolean hostDowned = hostPlayerEntity != null && hostPlayerEntity.isDowned();
        boolean guestDowned = guestPlayerEntity != null && guestPlayerEntity.isDowned();
        if (hostDowned && !hostWasDowned) {
            hostStats.timesDowned++;
        }
        if (guestDowned && !guestWasDowned) {
            guestStats.timesDowned++;
        }
        hostWasDowned = hostDowned;
        guestWasDowned = guestDowned;
    }

    private NetMessages.InputState copyInput(NetMessages.InputState input, int playerId) {
        NetMessages.InputState copy = new NetMessages.InputState();
        copy.playerId = playerId;
        if (input == null) {
            return copy;
        }
        copy.up = input.up;
        copy.down = input.down;
        copy.left = input.left;
        copy.right = input.right;
        copy.run = input.run;
        copy.toggleLight = input.toggleLight;
        copy.crank = input.crank;
        copy.revive = input.revive;
        copy.aimAngle = input.aimAngle;
        return copy;
    }

    private Player.ActionListener createActionListener(LevelManager manager) {
        return new GameRoomPlayerActionRelay(manager, new GameRoomPlayerActionRelay.EventSink() {
            @Override
            public void sendSound(NetMessages.SoundType type, float x, float y) {
                sendSoundEvent(type, x, y);
            }

            @Override
            public void sendEcho(float x, float y, float radius, Color color) {
                sendEchoEvent(x, y, radius, color);
            }
        }).create();
    }

    private void sendStoneImpact(float x, float y, float radius, Color color, boolean enemyHit) {
        levelManager.registerSoundPlatePulse(x, y, radius);
        eventHub().sendStoneImpact(x, y, radius, color);
    }

    private void sendEchoEvent(float x, float y, float radius, Color color) {
        eventHub().sendEcho(x, y, radius, color);
    }

    private void sendSoundEvent(NetMessages.SoundType type, float x, float y) {
        eventHub().sendSound(type, x, y);
    }

    private void sendStoneFlight(float x, float y, float vx, float vy) {
        eventHub().sendStoneFlight(x, y, vx, vy);
    }

    private StoneManager createStoneManager(LevelManager manager) {
        StoneManager managerInstance = new StoneManager(manager.getWorld(), manager, null);
        managerInstance.setMaxPower(GameConfig.Stone.MAX_POWER);
        managerInstance.setImpactListener(this::sendStoneImpact);
        managerInstance.setThrowListener((x, y, dirX, dirY, power) -> sendSoundEvent(NetMessages.SoundType.THROW, x, y));
        managerInstance.setFlightListener(this::sendStoneFlight);
        managerInstance.setSpawnedItemListener(item -> {
            if (itemTracker != null) {
                itemTracker.register(item);
            }
        });
        return managerInstance;
    }

    private void loadNextLevel() {
        GameRoomLevelCoordinator.LevelTransition transition = levelCoordinator.loadNextLevel(
            currentLevelIndex,
            levelManager,
            hostPlayerEntity,
            guestPlayerEntity,
            hostRole,
            guestRole
        );
        if (transition.isVictory()) {
            victory = true;
            autosaveRoom("victory");
            return;
        }

        currentLevelIndex = transition.getCurrentLevelIndex();
        levelManager = transition.getLevelManager();
        stoneManager = transition.getStoneManager();
        itemTracker = transition.getItemTracker();
        rebuildRoomSystems();
        players.clear();
        pendingHostSnapshot = null;
        pendingGuestSnapshot = null;

        hostPlayerEntity = transition.getHostPlayer();
        if (hostPlayerEntity != null) {
            players.put(HOST_ID, hostPlayerEntity);
        }
        guestPlayerEntity = transition.getGuestPlayer();
        if (guestPlayerEntity != null) {
            players.put(GUEST_ID, guestPlayerEntity);
        }

        gameOver = false;
        victory = false;
        objectiveAutosaveTriggered = levelManager.areAllObjectivesCompleted();
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        antidoteTimers.clear();
        pendingToggleLight.clear();
        latestInputs.clear();
        throwQueue.clear();
        autosaveRoom("level transition", "Autosaved: level start");
    }

    private void restartCurrentLevel() {
        RoomPersistenceManager.RoomSnapshot restartSnapshot = loadRestartSnapshot();
        if (restartSnapshot != null) {
            restoreSnapshot(restartSnapshot);
            gameStarted = hostPlayerEntity != null || guestPlayerEntity != null;
            gameOver = false;
            victory = false;
            return;
        }

        if (hostPlayerEntity != null) {
            hostPlayerEntity.dispose();
        }
        if (guestPlayerEntity != null) {
            guestPlayerEntity.dispose();
        }
        if (levelManager != null) {
            levelManager.dispose();
        }

        levelManager = levelCoordinator.createLevelManager(currentLevelIndex);
        stoneManager = createStoneManager(levelManager);
        itemTracker = new RoomItemTracker(levelManager.getItems());
        rebuildRoomSystems();
        players.clear();
        pendingHostSnapshot = null;
        pendingGuestSnapshot = null;

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        hostPlayerEntity = hostConnection == null ? null : buildPlayer(levelManager, spawnX, spawnY, hostRole, null);
        if (hostPlayerEntity != null) {
            players.put(HOST_ID, hostPlayerEntity);
        }
        guestPlayerEntity = guestConnection == null
            ? null
            : buildPlayer(levelManager, spawnX + SPAWN_OFFSET_X, spawnY, guestRole, null);
        if (guestPlayerEntity != null) {
            players.put(GUEST_ID, guestPlayerEntity);
        }

        gameStarted = hostPlayerEntity != null || guestPlayerEntity != null;
        gameOver = false;
        victory = false;
        objectiveAutosaveTriggered = levelManager.areAllObjectivesCompleted();
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        antidoteTimers.clear();
        pendingToggleLight.clear();
        latestInputs.clear();
        throwQueue.clear();
        tick = 0L;
        resetRunStats();
    }

    private RoomPersistenceManager.RoomSnapshot loadRestartSnapshot() {
        if (restoreCodeHash == null || restoreCodeHash.trim().isEmpty()) {
            return null;
        }
        try {
            RoomPersistenceManager.RoomSnapshot snapshot = persistenceManager.loadByRestoreCodeHash(restoreCodeHash);
            if (snapshot == null || snapshot.gameOver || snapshot.victory) {
                return null;
            }
            return snapshot;
        } catch (IOException e) {
            GameLog.error(LOG_SOURCE, "Failed to load restart snapshot for room " + id + ".", e);
            return null;
        }
    }

    private void restoreSnapshot(RoomPersistenceManager.RoomSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        if (hostPlayerEntity != null) {
            hostPlayerEntity.dispose();
        }
        if (guestPlayerEntity != null) {
            guestPlayerEntity.dispose();
        }
        if (levelManager != null) {
            levelManager.dispose();
        }

        currentLevelIndex = GameLevelRegistry.clampLevelIndex(snapshot.currentLevelIndex);
        hostRole = snapshot.hostPlayer != null && snapshot.hostPlayer.role != null ? snapshot.hostPlayer.role : hostRole;
        guestRole = snapshot.guestPlayer != null && snapshot.guestPlayer.role != null ? snapshot.guestPlayer.role : guestRole;
        pendingHostSnapshot = snapshot.hostPlayer;
        pendingGuestSnapshot = snapshot.guestPlayer;
        levelManager = levelCoordinator.createLevelManager(currentLevelIndex);
        stoneManager = createStoneManager(levelManager);
        if (snapshot.world != null) {
            levelManager.applyPersistenceState(
                snapshot.world.itemActiveStates,
                snapshot.world.doorOpenStates,
                snapshot.world.generatorRepairedStates,
                snapshot.world.generatorProgressStates,
                snapshot.world.leverActivatedStates,
                snapshot.world.leverProgressStates,
                snapshot.world.soundPlateActivatedStates,
                snapshot.world.enemyActiveStates,
                snapshot.world.pressurePlatePressedStates,
                snapshot.world.pressurePlateLockedStates,
                snapshot.world.antidoteStationUsedStates,
                snapshot.world.antidoteStationProgressStates,
                snapshot.world.exitUnlocked
            );
        }
        GameRoomSnapshotSupport.restoreEnemies(levelManager, snapshot.enemies);
        itemTracker = new RoomItemTracker(
            levelManager.getItems(),
            snapshot.world == null ? null : snapshot.world.itemActiveStates
        );
        rebuildRoomSystems();

        players.clear();
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        hostPlayerEntity = hostConnection == null ? null : buildPlayer(
            levelManager,
            spawnX,
            spawnY,
            hostRole,
            null
        );
        if (hostPlayerEntity != null) {
            GameRoomSnapshotSupport.applyPlayerSnapshot(hostPlayerEntity, snapshot.hostPlayer);
            players.put(HOST_ID, hostPlayerEntity);
            pendingHostSnapshot = null;
        }

        guestPlayerEntity = guestConnection == null ? null : buildPlayer(
            levelManager,
            spawnX + SPAWN_OFFSET_X,
            spawnY,
            guestRole,
            null
        );
        if (guestPlayerEntity != null) {
            GameRoomSnapshotSupport.applyPlayerSnapshot(guestPlayerEntity, snapshot.guestPlayer);
            players.put(GUEST_ID, guestPlayerEntity);
            pendingGuestSnapshot = null;
        }

        gameOver = snapshot.gameOver;
        victory = snapshot.victory;
        elapsedSeconds = Math.max(0f, snapshot.elapsedSeconds);
        GameRoomSnapshotSupport.applyStats(hostStats, snapshot.hostStats, elapsedSeconds);
        GameRoomSnapshotSupport.applyStats(guestStats, snapshot.guestStats, elapsedSeconds);
        hostWasDowned = hostPlayerEntity != null && hostPlayerEntity.isDowned();
        guestWasDowned = guestPlayerEntity != null && guestPlayerEntity.isDowned();
        objectiveAutosaveTriggered = levelManager.areAllObjectivesCompleted();
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        antidoteTimers.clear();
        pendingToggleLight.clear();
        latestInputs.clear();
        throwQueue.clear();
        tick = 0L;
    }

    public synchronized void dispose() {
        if (hostPlayerEntity != null) {
            hostPlayerEntity.dispose();
            hostPlayerEntity = null;
        }
        if (guestPlayerEntity != null) {
            guestPlayerEntity.dispose();
            guestPlayerEntity = null;
        }
        if (levelManager != null) {
            levelManager.dispose();
            levelManager = null;
        }
        players.clear();
        latestInputs.clear();
        pendingToggleLight.clear();
        throwQueue.clear();
        antidoteTimers.clear();
        pendingHostSnapshot = null;
        pendingGuestSnapshot = null;
        antidoteSystem = null;
    }

    private boolean isHostRequester(int connectionId) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        return playerId != null && playerId == HOST_ID;
    }

    private boolean canManagePersistence(int connectionId) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null) {
            return false;
        }
        if (playerId == HOST_ID) {
            return true;
        }
        return playerId == GUEST_ID && hostConnection == null && guestConnection != null;
    }

    private void sendPersistenceResponse(int connectionId, NetMessages.PersistenceAction action,
                                         boolean success, String message) {
        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = action;
        response.success = success;
        response.message = message;
        Connection target = getConnectionForId(connectionId);
        if (target != null) {
            target.sendTCP(response);
        }
    }

    private void broadcastPersistenceResponse(NetMessages.PersistenceAction action, boolean success, String message) {
        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = action;
        response.success = success;
        response.message = message;
        if (hostConnection != null) {
            hostConnection.sendTCP(response);
        }
        if (guestConnection != null) {
            guestConnection.sendTCP(response);
        }
    }

    private Connection getConnectionForId(int connectionId) {
        if (hostConnection != null && hostConnection.getID() == connectionId) {
            return hostConnection;
        }
        if (guestConnection != null && guestConnection.getID() == connectionId) {
            return guestConnection;
        }
        return null;
    }


    private Player buildPlayer(LevelManager manager, float x, float y, Player.Role role,
                               GameRoomLevelCoordinator.PlayerStateSnapshot snapshot) {
        Player player = new Player(manager.getWorld(), manager.getRayHandler(), x, y);
        player.setActionListener(createActionListener(manager));
        if (role != null) {
            player.setRole(role);
        }
        if (snapshot != null) {
            snapshot.apply(player);
        }
        return player;
    }

    private boolean isSoloRoom() {
        return (hostConnection != null) ^ (guestConnection != null);
    }

    private Player.Role resolveSoloRole(Player.Role currentRole, Player.Role desiredRole) {
        if (desiredRole != null && desiredRole != Player.Role.ALL) {
            return desiredRole;
        }
        return defaultOppositeRole(currentRole);
    }

    private Player.Role defaultOppositeRole(Player.Role currentRole) {
        if (currentRole == Player.Role.STONES) {
            return Player.Role.FLASHLIGHT;
        }
        return Player.Role.STONES;
    }

}
