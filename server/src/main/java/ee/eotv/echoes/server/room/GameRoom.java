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

import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import ee.eotv.echoes.world.GameLevelRegistry;
import ee.eotv.echoes.world.LevelManager;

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
    private int currentLevelIndex = GameLevelRegistry.getFirstLevelIndex();

    private boolean gameStarted = false;
    private boolean gameOver = false;
    private boolean victory = false;
    private long tick = 0;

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
            },
            LEVER_PULL_TIME,
            GENERATOR_REPAIR_TIME
        );
        sanitySupport = new GameRoomSanitySystemSupport(id, sanitySystem, levelManager);
    }

    /**
     * Adds a second player to the room if possible.
     * Returns {@code true} when the player was accepted.
     */
    public synchronized boolean join(Connection guest, Player.Role role) {
        if (canPromoteJoinerToHost()) {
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
        sendLobbyJoined(guest, false);
        startGame();
        return true;
    }

    private boolean canPromoteJoinerToHost() {
        return hostConnection == null && guestConnection != null && hostPlayerEntity == null && guestPlayerEntity != null;
    }

    private void promoteJoinerToHost(Connection guest, Player.Role role) {
        hostConnection = guest;
        connectionToPlayerId.put(guest.getID(), HOST_ID);
        hostRole = role == null ? Player.Role.ALL : role;

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        hostPlayerEntity = new Player(levelManager.getWorld(), levelManager.getRayHandler(), spawnX, spawnY);
        hostPlayerEntity.setActionListener(createActionListener(levelManager));
        hostPlayerEntity.setRole(hostRole);
        players.put(HOST_ID, hostPlayerEntity);

        sendLobbyJoined(guest, true);
        sendStartGame(guest, HOST_ID, hostRole);
        gameStarted = true;
    }

    private void attachGuest(Connection guest, Player.Role role) {
        guestConnection = guest;
        connectionToPlayerId.put(guest.getID(), GUEST_ID);
        guestRole = resolveGuestRole(role);

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        GameLog.debug(LOG_SOURCE, "Guest player spawning at (" + (spawnX + SPAWN_OFFSET_X) + ", " + spawnY + ").");

        guestPlayerEntity = new Player(levelManager.getWorld(), levelManager.getRayHandler(), spawnX + SPAWN_OFFSET_X, spawnY);
        guestPlayerEntity.setActionListener(createActionListener(levelManager));
        if (pendingGuestSnapshot != null) {
            applyPlayerSnapshot(guestPlayerEntity, pendingGuestSnapshot);
            pendingGuestSnapshot = null;
        }
        players.put(GUEST_ID, guestPlayerEntity);
    }

    private Player.Role resolveGuestRole(Player.Role role) {
        if (role != null && role != hostRole) {
            return role;
        }
        return hostRole == Player.Role.FLASHLIGHT ? Player.Role.STONES : Player.Role.FLASHLIGHT;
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
        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.success = true;
        response.lobbyId = id;
        response.isHost = isHost;
        target.sendTCP(response);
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
            guestConnection = null;
            guestPlayerEntity = null;
            guestRole = null;
            if (hostPlayerEntity != null) {
                hostPlayerEntity.setRole(Player.Role.ALL);
            }
        }
        if (playerId == HOST_ID) {
            hostConnection = null;
            hostPlayerEntity = null;
            hostRole = null;
            gameStarted = guestPlayerEntity != null;
            gameOver = false;
            victory = false;
            if (guestPlayerEntity != null) {
                guestPlayerEntity.setRole(Player.Role.ALL);
            }
        }
        players.remove(playerId);
        antidoteTimers.remove(playerId);
        latestInputs.remove(playerId);
        pendingToggleLight.remove(playerId);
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
        if (!isHostRequester(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.SAVE, false,
                "Only the host can save the room.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.SAVE;
        try {
            persistenceManager.save(id, captureSnapshot());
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
        if (!isHostRequester(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.LOAD, false,
                "Only the host can load the room.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.LOAD;
        try {
            RoomPersistenceManager.RoomSnapshot snapshot = persistenceManager.load(id);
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

    public synchronized void restoreSavedRoom() throws java.io.IOException {
        RoomPersistenceManager.RoomSnapshot snapshot = persistenceManager.load(id);
        if (snapshot == null) {
            throw new java.io.IOException("No room save found.");
        }
        restoreSnapshot(snapshot);
    }

    public synchronized boolean hasSavedRoom() {
        return persistenceManager.hasSave(id);
    }

    public synchronized void handleDeleteSaveRequest(int connectionId) {
        if (!connectionToPlayerId.containsKey(connectionId)) {
            return;
        }
        if (!isHostRequester(connectionId)) {
            sendPersistenceResponse(connectionId, NetMessages.PersistenceAction.DELETE, false,
                "Only the host can delete the room save.");
            return;
        }

        NetMessages.RoomPersistenceResponse response = new NetMessages.RoomPersistenceResponse();
        response.action = NetMessages.PersistenceAction.DELETE;
        try {
            boolean deleted = persistenceManager.delete(id);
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
        if (hostPlayerEntity == null && guestPlayerEntity != null) {
            updateSoloGuest(delta, latestInputs.get(GUEST_ID));
            sendWorldState();
            return;
        }
        if (hostPlayerEntity == null) {
            return;
        }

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

        enemySystem.updateEnemies(levelManager, hostPlayerEntity, guestPlayerEntity, delta);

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
        sanitySupport.updateSanityForPlayers(delta, hostPlayerEntity, guestPlayerEntity, this::triggerSanityScream);
        objectiveSystem.updateLevers(delta, interactionTargets.getHostLever(), interactionTargets.getGuestLever());
        objectiveSystem.updateGenerators(delta, interactionTargets.getHostGenerator(), interactionTargets.getGuestGenerator());
        objectiveSystem.updatePressurePlates(hostPlayerEntity, guestPlayerEntity);
        objectiveSystem.updateCollectiblesAndDoors(hostPlayerEntity, guestPlayerEntity);
        updateAntidoteStations(delta, hostInput, guestInput);
        updateAntidoteApplication(delta, hostInput, guestInput);
        GameRoomObjectiveSystem.Outcome roomOutcome =
            objectiveSystem.evaluateEndState(hostPlayerEntity, guestPlayerEntity, currentLevelIndex, gameOver, victory);
        gameOver = roomOutcome.isGameOver();
        victory = roomOutcome.isVictory();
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

        enemySystem.updateSoloEnemies(levelManager, guestPlayerEntity, delta);

        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        sanitySupport.updateSanityForPlayers(delta, guestPlayerEntity, null, this::triggerSanityScream);
        objectiveSystem.updateLevers(delta, null, interactionTargets.getGuestLever());
        objectiveSystem.updateGenerators(delta, null, interactionTargets.getGuestGenerator());
        objectiveSystem.updatePressurePlates(guestPlayerEntity, null);
        objectiveSystem.updateCollectiblesAndDoors(guestPlayerEntity, null);
        updateAntidoteStations(delta, null, guestInput);
        updateAntidoteApplication(delta, null, guestInput);

        gameOver = guestPlayerEntity.isDowned();
        victory = false;
        sanitySupport.sampleTelemetry(delta, hostPlayerEntity, guestPlayerEntity);
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition())) {
            if (GameLevelRegistry.hasNextLevel(currentLevelIndex)) {
                loadNextLevel();
            } else {
                victory = true;
            }
        }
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
                stoneManager.throwStoneFromNetwork(hostPlayerEntity, throwStone.targetX, throwStone.targetY, throwStone.power);
            } else if (throwStone.playerId == GUEST_ID && guestPlayerEntity != null && guestTarget == null) {
                stoneManager.throwStoneFromNetwork(guestPlayerEntity, throwStone.targetX, throwStone.targetY, throwStone.power);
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
            victory
        );
        eventHub().broadcastUDP(state);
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
            return;
        }

        currentLevelIndex = transition.getCurrentLevelIndex();
        levelManager = transition.getLevelManager();
        stoneManager = transition.getStoneManager();
        itemTracker = transition.getItemTracker();
        rebuildRoomSystems();
        players.clear();

        hostPlayerEntity = transition.getHostPlayer();
        players.put(HOST_ID, hostPlayerEntity);
        guestPlayerEntity = transition.getGuestPlayer();
        if (guestPlayerEntity != null) {
            players.put(GUEST_ID, guestPlayerEntity);
        }

        gameOver = false;
        victory = false;
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        reviveGraceHost = 0f;
        reviveGraceGuest = 0f;
        antidoteTimers.clear();
        pendingToggleLight.clear();
        latestInputs.clear();
        throwQueue.clear();
    }

    private RoomPersistenceManager.RoomSnapshot captureSnapshot() {
        RoomPersistenceManager.RoomSnapshot snapshot = new RoomPersistenceManager.RoomSnapshot();
        snapshot.currentLevelIndex = currentLevelIndex;
        snapshot.hostPlayer = capturePlayer(hostPlayerEntity);
        snapshot.guestPlayer = capturePlayer(guestPlayerEntity);
        snapshot.world = captureWorld();
        snapshot.enemies = captureEnemies();
        snapshot.gameOver = gameOver;
        snapshot.victory = victory;
        return snapshot;
    }

    private RoomPersistenceManager.PlayerSnapshot capturePlayer(Player player) {
        if (player == null) {
            return null;
        }
        RoomPersistenceManager.PlayerSnapshot snapshot = new RoomPersistenceManager.PlayerSnapshot();
        snapshot.x = player.getPosition().x;
        snapshot.y = player.getPosition().y;
        snapshot.vx = player.getVelocity().x;
        snapshot.vy = player.getVelocity().y;
        snapshot.role = player.getRole();
        snapshot.lightOn = player.isLightOn();
        snapshot.running = player.isRunning();
        snapshot.moving = player.isMoving();
        snapshot.stamina = player.getStamina();
        snapshot.sanity = player.getSanity();
        snapshot.ammo = player.getAmmo();
        snapshot.hasKeycard = player.hasKeycard();
        snapshot.aimAngle = player.getAimAngle();
        snapshot.downed = player.isDowned();
        snapshot.flashlightCharge = player.getFlashlightCharge();
        snapshot.infiniteFlashlight = player.isInfiniteFlashlight();
        snapshot.hasSlingshot = player.hasSlingshot;
        snapshot.hasAntidote = player.hasAntidote;
        return snapshot;
    }

    private RoomPersistenceManager.WorldSnapshot captureWorld() {
        RoomPersistenceManager.WorldSnapshot snapshot = new RoomPersistenceManager.WorldSnapshot();
        snapshot.itemActiveStates = new boolean[levelManager.getItems().size()];
        for (int i = 0; i < levelManager.getItems().size(); i++) {
            snapshot.itemActiveStates[i] = levelManager.getItems().get(i).isActive();
        }
        snapshot.doorOpenStates = new boolean[levelManager.getDoors().size()];
        for (int i = 0; i < levelManager.getDoors().size(); i++) {
            snapshot.doorOpenStates[i] = levelManager.getDoors().get(i).isOpen();
        }
        snapshot.generatorRepairedStates = new boolean[levelManager.getGenerators().size()];
        snapshot.generatorProgressStates = new float[levelManager.getGenerators().size()];
        for (int i = 0; i < levelManager.getGenerators().size(); i++) {
            Generator generator = levelManager.getGenerators().get(i);
            snapshot.generatorRepairedStates[i] = generator.isRepaired();
            snapshot.generatorProgressStates[i] = generator.getRepairProgress();
        }
        snapshot.leverActivatedStates = new boolean[levelManager.getLevers().size()];
        snapshot.leverProgressStates = new float[levelManager.getLevers().size()];
        for (int i = 0; i < levelManager.getLevers().size(); i++) {
            Lever lever = levelManager.getLevers().get(i);
            snapshot.leverActivatedStates[i] = lever.isActivated();
            snapshot.leverProgressStates[i] = lever.getProgress();
        }
        snapshot.soundPlateActivatedStates = new boolean[levelManager.getSoundPlates().size()];
        for (int i = 0; i < levelManager.getSoundPlates().size(); i++) {
            snapshot.soundPlateActivatedStates[i] = levelManager.getSoundPlates().get(i).isActivated();
        }
        snapshot.enemyActiveStates = new boolean[levelManager.getEnemies().size()];
        for (int i = 0; i < levelManager.getEnemies().size(); i++) {
            snapshot.enemyActiveStates[i] = levelManager.getEnemies().get(i).isActive();
        }
        snapshot.pressurePlatePressedStates = new boolean[levelManager.getPressurePlates().size()];
        snapshot.pressurePlateLockedStates = new boolean[levelManager.getPressurePlates().size()];
        for (int i = 0; i < levelManager.getPressurePlates().size(); i++) {
            PressurePlate pressurePlate = levelManager.getPressurePlates().get(i);
            snapshot.pressurePlatePressedStates[i] = pressurePlate.isPressed();
            snapshot.pressurePlateLockedStates[i] = pressurePlate.isLockedOpen();
        }
        snapshot.antidoteStationUsedStates = new boolean[levelManager.getAntidoteStations().size()];
        snapshot.antidoteStationProgressStates = new float[levelManager.getAntidoteStations().size()];
        for (int i = 0; i < levelManager.getAntidoteStations().size(); i++) {
            AntidoteStation antidoteStation = levelManager.getAntidoteStations().get(i);
            snapshot.antidoteStationUsedStates[i] = antidoteStation.isUsed();
            snapshot.antidoteStationProgressStates[i] = antidoteStation.getProgress();
        }
        snapshot.exitUnlocked = levelManager.isExitUnlocked();
        return snapshot;
    }

    private RoomPersistenceManager.EnemySnapshot[] captureEnemies() {
        RoomPersistenceManager.EnemySnapshot[] snapshots =
            new RoomPersistenceManager.EnemySnapshot[levelManager.getEnemies().size()];
        for (int i = 0; i < levelManager.getEnemies().size(); i++) {
            Enemy enemy = levelManager.getEnemies().get(i);
            RoomPersistenceManager.EnemySnapshot snapshot = new RoomPersistenceManager.EnemySnapshot();
            snapshot.index = i;
            snapshot.x = enemy.getPosition().x;
            snapshot.y = enemy.getPosition().y;
            snapshot.vx = enemy.getVelocity().x;
            snapshot.vy = enemy.getVelocity().y;
            snapshot.facingRight = enemy.isFacingRight();
            snapshot.active = enemy.isActive();
            snapshot.chasing = enemy.isChasing();
            snapshot.stunned = enemy instanceof LabEnemy && ((LabEnemy) enemy).isStunned();
            snapshots[i] = snapshot;
        }
        return snapshots;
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
        restoreEnemies(snapshot.enemies);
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
            applyPlayerSnapshot(hostPlayerEntity, snapshot.hostPlayer);
            players.put(HOST_ID, hostPlayerEntity);
        }

        guestPlayerEntity = guestConnection == null ? null : buildPlayer(
            levelManager,
            spawnX + SPAWN_OFFSET_X,
            spawnY,
            guestRole,
            null
        );
        if (guestPlayerEntity != null) {
            applyPlayerSnapshot(guestPlayerEntity, snapshot.guestPlayer);
            players.put(GUEST_ID, guestPlayerEntity);
            pendingGuestSnapshot = null;
        }

        gameOver = snapshot.gameOver;
        victory = snapshot.victory;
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

    private void applyPlayerSnapshot(Player player, RoomPersistenceManager.PlayerSnapshot snapshot) {
        if (player == null || snapshot == null) {
            return;
        }
        if (snapshot.role != null) {
            player.setRole(snapshot.role);
        }
        player.setNetworkState(
            snapshot.x,
            snapshot.y,
            snapshot.vx,
            snapshot.vy,
            snapshot.lightOn,
            snapshot.running,
            snapshot.moving,
            snapshot.stamina,
            snapshot.sanity,
            snapshot.ammo,
            snapshot.hasKeycard,
            snapshot.aimAngle,
            player.getRole(),
            snapshot.downed,
            snapshot.flashlightCharge,
            snapshot.infiniteFlashlight,
            snapshot.hasSlingshot,
            snapshot.hasAntidote
        );
    }

    private boolean isHostRequester(int connectionId) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        return playerId != null && playerId == HOST_ID;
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

    private Connection getConnectionForId(int connectionId) {
        if (hostConnection != null && hostConnection.getID() == connectionId) {
            return hostConnection;
        }
        if (guestConnection != null && guestConnection.getID() == connectionId) {
            return guestConnection;
        }
        return null;
    }

    private void restoreEnemies(RoomPersistenceManager.EnemySnapshot[] snapshots) {
        if (snapshots == null) {
            return;
        }
        for (RoomPersistenceManager.EnemySnapshot snapshot : snapshots) {
            if (snapshot == null || snapshot.index < 0 || snapshot.index >= levelManager.getEnemies().size()) {
                continue;
            }
            levelManager.getEnemies().get(snapshot.index).restoreState(
                snapshot.x,
                snapshot.y,
                snapshot.vx,
                snapshot.vy,
                snapshot.facingRight,
                snapshot.active,
                snapshot.chasing
            );
            Enemy restoredEnemy = levelManager.getEnemies().get(snapshot.index);
            if (restoredEnemy instanceof LabEnemy) {
                ((LabEnemy) restoredEnemy).setNetworkStunned(snapshot.active && snapshot.stunned);
            }
        }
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

    private void updateAntidoteStations(float delta, NetMessages.InputState hostInput, NetMessages.InputState guestInput) {
        boolean hostHoldInteract = hostInput != null && hostInput.revive;
        boolean guestHoldInteract = guestInput != null && guestInput.revive;

        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (!station.isAvailable()) {
                continue;
            }

            Player crafter = null;
            if (hostHoldInteract && canCraftAntidote(hostPlayerEntity, station)) {
                crafter = hostPlayerEntity;
            } else if (guestHoldInteract && canCraftAntidote(guestPlayerEntity, station)) {
                crafter = guestPlayerEntity;
            }

            if (crafter == null) {
                station.setProgress(0f);
                continue;
            }

            float next = station.getProgress() + delta;
            if (next >= ANTIDOTE_CRAFT_TIME) {
                crafter.hasAntidote = true;
                station.markUsed();
                sendSoundEvent(NetMessages.SoundType.COLLECT, crafter.getPosition().x, crafter.getPosition().y);
            } else {
                station.setProgress(next);
            }
        }
    }

    private boolean canCraftAntidote(Player player, AntidoteStation station) {
        return player != null
            && !player.isDowned()
            && !player.hasAntidote
            && (player.getRole() == Player.Role.FLASHLIGHT || player.getRole() == Player.Role.ALL)
            && player.getPosition().dst(station.getPosition()) <= ANTIDOTE_APPLY_RANGE;
    }

    private void updateAntidoteApplication(float delta, NetMessages.InputState hostInput, NetMessages.InputState guestInput) {
        boolean hostHoldInteract = hostInput != null && hostInput.revive;
        boolean guestHoldInteract = guestInput != null && guestInput.revive;
        updateAntidoteForPlayer(HOST_ID, hostPlayerEntity, hostHoldInteract, delta);
        updateAntidoteForPlayer(GUEST_ID, guestPlayerEntity, guestHoldInteract, delta);
    }

    private void updateAntidoteForPlayer(int playerId, Player player, boolean holdingInteract, float delta) {
        if (player == null || player.isDowned() || !player.hasAntidote) {
            antidoteTimers.remove(playerId);
            return;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            antidoteTimers.remove(playerId);
            return;
        }

        LabEnemy target = null;
        float bestDistance = ANTIDOTE_APPLY_RANGE;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!(enemy instanceof LabEnemy) || !enemy.isActive()) {
                continue;
            }
            LabEnemy labEnemy = (LabEnemy) enemy;
            if (!labEnemy.isStunned()) {
                continue;
            }
            float distance = player.getPosition().dst(labEnemy.getPosition());
            if (distance <= bestDistance) {
                bestDistance = distance;
                target = labEnemy;
            }
        }

        if (target == null || !holdingInteract) {
            antidoteTimers.remove(playerId);
            return;
        }

        float timer = antidoteTimers.getOrDefault(playerId, 0f) + delta;
        if (timer >= ANTIDOTE_APPLY_TIME) {
            player.hasAntidote = false;
            target.applyAntidote();
            antidoteTimers.remove(playerId);
            levelManager.checkObjectiveCompletion();
            sendSoundEvent(NetMessages.SoundType.COLLECT, player.getPosition().x, player.getPosition().y);
        } else {
            antidoteTimers.put(playerId, timer);
        }
    }
}
