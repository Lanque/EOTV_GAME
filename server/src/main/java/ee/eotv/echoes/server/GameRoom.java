package ee.eotv.echoes.server;

import com.badlogic.gdx.graphics.Color;
import com.esotericsoftware.kryonet.Connection;
import ee.eotv.echoes.entities.*;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;

import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import ee.eotv.echoes.world.GameLevelRegistry;
import ee.eotv.echoes.world.LevelManager;
import ee.eotv.echoes.entities.AntidoteStation;
import com.badlogic.gdx.math.Vector2;
import ee.eotv.echoes.entities.PressurePlate;

/**
 * Authoritative server-side game simulation for one multiplayer room.
 */
public class GameRoom {
    private static final int HOST_ID = 1;
    private static final int GUEST_ID = 2;
    private static final float REVIVE_TIME_REQUIRED = 2.5f;
    private static final float REVIVE_RANGE = 1.8f;
    private static final float GENERATOR_REPAIR_TIME = 10f;
    private static final float GENERATOR_REPAIR_RANGE = 1.2f;
    private static final float LEVER_PULL_TIME = 0.75f;
    private static final float ANTIDOTE_CRAFT_TIME = 10f;
    private static final float ANTIDOTE_APPLY_RANGE = 1.2f;
    private static final float ANTIDOTE_APPLY_TIME = 5f;
    private static final float LEVER_INTERACT_RANGE = 1.25f;
    private static final float TEAM_SANITY_RANGE = 8f;
    // Small offset so the two players do not spawn on top of each other.
    private static final float SPAWN_OFFSET_X = 1.5f;

    public final int id;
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

    private final Map<Integer, NetMessages.InputState> latestInputs = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> pendingToggleLight = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> debugGeneratorTeleportIndex = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> debugLeverTeleportIndex = new ConcurrentHashMap<>();
    private final Queue<NetMessages.ThrowStone> throwQueue = new ConcurrentLinkedQueue<>();
    private final java.util.Map<Integer, Float> antidoteTimers = new java.util.HashMap<>();
    private final SanitySystem sanitySystem = new SanitySystem();
    private RoomItemTracker itemTracker;
    private final RoomStateAssembler stateAssembler = new RoomStateAssembler();
    private int currentLevelIndex = GameLevelRegistry.getFirstLevelIndex();

    private boolean gameStarted = false;
    private boolean gameOver = false;
    private boolean victory = false;
    private long tick = 0;

    private float reviveTimerHost = 0f;
    private float reviveTimerGuest = 0f;
    private float sanityTelemetryTimer = 0f;
    private float sanityAccum = 0f;
    private int sanitySamples = 0;
    private int screamEvents = 0;

    /**
     * Creates a room with a host player.
     */
    public GameRoom(int id, Connection host, Player.Role role) {
        this.id = id;
        this.hostConnection = host;
        this.hostRole = role;
        this.connectionToPlayerId.put(host.getID(), HOST_ID);

        this.levelManager = createLevelManager(currentLevelIndex);
        this.stoneManager = createStoneManager(levelManager);

        // Use map spawn position instead of hardcoded coordinates.
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        System.out.println("Host player spawning at map spawn: " + spawnX + ", " + spawnY);

        this.hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
        this.hostPlayerEntity.setActionListener(createActionListener());
        this.players.put(HOST_ID, hostPlayerEntity);
        this.itemTracker = new RoomItemTracker(levelManager.getItems());
    }

    /**
     * Adds a second player to the room if possible.
     * Returns {@code true} when the player was accepted.
     */
    public boolean join(Connection guest, Player.Role role) {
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
        hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
        hostPlayerEntity.setActionListener(createActionListener());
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
        System.out.println("Guest player spawning at map spawn (+ offset): " + (spawnX + SPAWN_OFFSET_X) + ", " + spawnY);

        guestPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX + SPAWN_OFFSET_X, spawnY);
        guestPlayerEntity.setActionListener(createActionListener());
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
    public void handleDisconnect(int connectionId) {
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
        latestInputs.remove(playerId);
        pendingToggleLight.remove(playerId);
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
    public boolean isEmpty() {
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

        System.out.println("Room " + id + ": Game started.");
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
    public void handleInput(int connectionId, NetMessages.InputState input) {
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
    public void handleThrow(int connectionId, NetMessages.ThrowStone throwStone) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null) {
            return;
        }
        throwStone.playerId = playerId;
        throwQueue.add(throwStone);
    }

    public void handleDebugCommand(int connectionId, NetMessages.DebugCommand debugCommand) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null || debugCommand == null || debugCommand.action == null) {
            return;
        }
        Player player = players.get(playerId);
        if (player == null) {
            return;
        }

        switch (debugCommand.action) {
            case SANITY_MINUS_25:
                player.setSanity(player.getSanity() - 25f);
                break;
            case SANITY_PLUS_25:
                player.setSanity(player.getSanity() + 25f);
                break;
            case SANITY_ZERO:
                player.setSanity(0f);
                break;
            case SANITY_FULL:
                player.setSanity(player.maxSanity);
                break;
            case TELEPORT_GENERATOR:
                teleportPlayerNearGenerator(playerId, player);
                break;
            case TELEPORT_LEVER:
                teleportPlayerNearLever(playerId, player);
                break;
            case TELEPORT_EXIT:
                teleportPlayerNearExit(playerId, player);
                break;
            case ADD_STONES:
                player.ammo += 3;
                break;
            case TOGGLE_KEYCARD:
                player.hasKeycard = !player.hasKeycard;
                break;
            case REFILL_FLASHLIGHT:
                player.setFlashlightCharge(100f);
                player.setLightOn(true);
                break;
            case TOGGLE_INFINITE_DYNAMO:
                player.setInfiniteFlashlight(!player.isInfiniteFlashlight());
                break;
            case REVIVE_SELF:
                player.setDowned(false);
                break;
            case REPAIR_ALL_GENERATORS:
                levelManager.repairAllGenerators();
                break;
            case ACTIVATE_ALL_LEVERS:
                levelManager.activateAllLevers();
                break;
            case ACTIVATE_ALL_SOUND_PLATES:
                levelManager.activateAllSoundPlates();
                break;
            case UNLOCK_EXIT:
                levelManager.setExitUnlocked(true);
                break;
        }
    }

    /**
     * Advances simulation by one server tick.
     */
    public void update(float delta) {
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

        boolean hostHoldRepair = hostInput != null && hostInput.revive;
        boolean guestHoldRepair = guestInput != null && guestInput.revive;

        boolean hasGuest = guestPlayerEntity != null;
        boolean hostAttemptRevive = hasGuest && isAttemptingRevive(hostPlayerEntity, guestPlayerEntity, hostHoldRepair);
        boolean guestAttemptRevive = hasGuest && isAttemptingRevive(guestPlayerEntity, hostPlayerEntity, guestHoldRepair);

        Generator hostTarget = (!hostPlayerEntity.isDowned() && hostHoldRepair && !hostAttemptRevive)
            ? findRepairTarget(hostPlayerEntity) : null;
        Generator guestTarget = (hasGuest && !guestPlayerEntity.isDowned() && guestHoldRepair && !guestAttemptRevive)
            ? findRepairTarget(guestPlayerEntity) : null;
        Lever hostLeverTarget = (!hostPlayerEntity.isDowned() && hostHoldRepair && !hostAttemptRevive)
            ? findLeverTarget(hostPlayerEntity) : null;
        Lever guestLeverTarget = (hasGuest && !guestPlayerEntity.isDowned() && guestHoldRepair && !guestAttemptRevive)
            ? findLeverTarget(guestPlayerEntity) : null;
        if (hostLeverTarget != null) {
            hostTarget = null;
        }
        if (guestLeverTarget != null) {
            guestTarget = null;
        }

        hostPlayerEntity.setFrozen(hostTarget != null || hostLeverTarget != null);
        if (hasGuest) guestPlayerEntity.setFrozen(guestTarget != null || guestLeverTarget != null);

        applyInput(hostPlayerEntity, hostInput, delta);
        if (hasGuest) applyInput(guestPlayerEntity, guestInput, delta);

        handleThrows(hostTarget, guestTarget);

        levelManager.update(delta);
        stoneManager.update(delta);

        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            Player target = getBestTargetForEnemy(enemy);
            if (target != null) enemy.update(target, delta);
            else enemy.forceReturnToPatrol();
        }

        handleDownedState(delta, hostInput, guestInput);
        updateSanityForPlayers(delta, hostPlayerEntity, guestPlayerEntity);
        updateLevers(delta, hostLeverTarget, guestLeverTarget);
        updateGenerators(delta, hostTarget, guestTarget);
        updatePressurePlates();
        updateCollectiblesAndDoors(hostPlayerEntity, guestPlayerEntity);
        updateVictoryAndGameOver();
        sampleSanityTelemetry(delta);
        updateAntidoteStations(delta, hostInput, guestInput);
        updateAntidoteApplication(delta, hostInput, guestInput);

        sendWorldState();
    }

    private void updateSoloGuest(float delta, NetMessages.InputState guestInput) {
        if (guestPlayerEntity == null) return;

        boolean holdRepair = guestInput != null && guestInput.revive;
        Generator guestTarget = (!guestPlayerEntity.isDowned() && holdRepair) ? findRepairTarget(guestPlayerEntity) : null;
        Lever guestLeverTarget = (!guestPlayerEntity.isDowned() && holdRepair) ? findLeverTarget(guestPlayerEntity) : null;
        if (guestLeverTarget != null) {
            guestTarget = null;
        }

        guestPlayerEntity.setFrozen(guestTarget != null || guestLeverTarget != null);
        applyInput(guestPlayerEntity, guestInput, delta);
        handleThrows(null, guestTarget);

        levelManager.update(delta);
        stoneManager.update(delta);

        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            enemy.update(guestPlayerEntity, delta);
            if (!guestPlayerEntity.isDowned() && enemy.getPosition().dst(guestPlayerEntity.getPosition()) < 0.85f) {
                guestPlayerEntity.setDowned(true);
                enemy.forceReturnToPatrol();
            }
        }

        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        updateSanityForPlayers(delta, guestPlayerEntity, null);
        updateLevers(delta, null, guestLeverTarget);
        updateGenerators(delta, null, guestTarget);
        updateCollectiblesAndDoors(guestPlayerEntity, null);
        updateAntidoteStations(delta, null, guestInput);
        updateAntidoteApplication(delta, null, guestInput);

        gameOver = guestPlayerEntity.isDowned();
        victory = false;
        sampleSanityTelemetry(delta);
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
            converted.up = input.up;
            converted.down = input.down;
            converted.left = input.left;
            converted.right = input.right;
            converted.wantsToRun = input.run;
            converted.crankFlashlight = input.crank;
            converted.aimAngle = input.aimAngle;
        }
        converted.toggleLight = togglePending;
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

    private void handleDownedState(float delta, NetMessages.InputState hostInput, NetMessages.InputState guestInput) {
        boolean hasGuest = guestPlayerEntity != null;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!hostPlayerEntity.isDowned() && enemy.getPosition().dst(hostPlayerEntity.getPosition()) < 0.85f) {
                hostPlayerEntity.setDowned(true);
                enemy.forceReturnToPatrol();
            }
            if (hasGuest && !guestPlayerEntity.isDowned() && enemy.getPosition().dst(guestPlayerEntity.getPosition()) < 0.85f) {
                guestPlayerEntity.setDowned(true);
                enemy.forceReturnToPatrol();
            }
        }

        boolean hostRevive = hostInput != null && hostInput.revive;
        boolean guestRevive = hasGuest && guestInput != null && guestInput.revive;

        if (hasGuest) {
            reviveTimerHost = updateReviveTimer(hostPlayerEntity, guestPlayerEntity, guestRevive, reviveTimerHost, delta);
            reviveTimerGuest = updateReviveTimer(guestPlayerEntity, hostPlayerEntity, hostRevive, reviveTimerGuest, delta);
        } else {
            reviveTimerHost = 0f;
            reviveTimerGuest = 0f;
        }
    }

    private float updateReviveTimer(Player target, Player helper, boolean isReviving, float timer, float delta) {
        if (target.isDowned() && !helper.isDowned() && helper.getPosition().dst(target.getPosition()) <= REVIVE_RANGE && isReviving) {
            timer += delta;
            if (timer >= REVIVE_TIME_REQUIRED) {
                target.setDowned(false);
                timer = 0f;
            }
        } else {
            timer = 0f;
        }
        return timer;
    }

    private boolean isAttemptingRevive(Player helper, Player target, boolean isHolding) {
        return GameplayRules.isAttemptingRevive(helper, target, isHolding, REVIVE_RANGE);
    }

    private Generator findRepairTarget(Player player) {
        return GameplayRules.findRepairTarget(player, levelManager.getGenerators(), GENERATOR_REPAIR_RANGE);
    }

    private Lever findLeverTarget(Player player) {
        return GameplayRules.findLeverTarget(player, levelManager.getLevers(), LEVER_INTERACT_RANGE);
    }

    private void updateLevers(float delta, Lever hostTarget, Lever guestTarget) {
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                lever.setProgress(0f);
                continue;
            }
            boolean active = lever == hostTarget || lever == guestTarget;
            if (active) {
                float next = lever.getProgress() + delta;
                if (next >= LEVER_PULL_TIME) {
                    lever.setActivated(true);
                    float x = lever.getPosition().x;
                    float y = lever.getPosition().y;
                    sendSoundEvent(NetMessages.SoundType.DOOR, x, y);
                    sendEchoEvent(x, y, 12f, new Color(0.95f, 0.8f, 0.35f, 0.9f));
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(x, y);
                        }
                    }
                } else {
                    lever.setProgress(next);
                }
            } else {
                lever.setProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
    }
    private void updatePressurePlates() {
        java.util.ArrayList<Vector2> positions = new java.util.ArrayList<>();
        if (hostPlayerEntity != null && !hostPlayerEntity.isDowned())
            positions.add(new Vector2(hostPlayerEntity.getPosition()));
        if (guestPlayerEntity != null && !guestPlayerEntity.isDowned())
            positions.add(new Vector2(guestPlayerEntity.getPosition()));

        for (PressurePlate plate : levelManager.getPressurePlates()) {
            boolean changed = plate.update(positions);
            if (!changed && !plate.isLockedOpen()) continue;

            for (Door door : levelManager.getPlateDoors()) {
                if (door.getPairingId() != plate.getPairingId()) continue;
                if (plate.isLockedOpen() || plate.isPressed()) {
                    door.open();
                } else {
                    door.close();
                }
            }
        }

        for (Generator comp : levelManager.getGenerators()) {
            if (!comp.isRepaired() || comp.getPairingId() == 0) continue;
            for (PressurePlate plate : levelManager.getPressurePlates()) {
                if (plate.getPairingId() == comp.getPairingId() && !plate.isLockedOpen()) {
                    plate.lockOpen();
                    sendSoundEvent(NetMessages.SoundType.DOOR,
                        plate.getCenter().x, plate.getCenter().y);
                }
            }
        }
    }

    private void updateGenerators(float delta, Generator hostTarget, Generator guestTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) continue;
            boolean repairing = generator == hostTarget || generator == guestTarget;
            if (repairing) {
                float next = generator.getRepairProgress() + delta;
                if (next >= GENERATOR_REPAIR_TIME) {
                    generator.setRepaired(true);
                } else {
                    generator.setRepairProgress(next);
                }
            } else {
                generator.setRepairProgress(0f);
            }
        }

        levelManager.checkObjectiveCompletion();
        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
        }
    }
    private void updateAntidoteStations(float delta,
                                        NetMessages.InputState hostInput, NetMessages.InputState guestInput) {
        boolean hostHoldE  = hostInput  != null && hostInput.revive;
        boolean guestHoldE = guestInput != null && guestInput.revive;

        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (!station.isAvailable()) continue;

            Player crafter = null;
            if (hostHoldE  && hostPlayerEntity  != null && !hostPlayerEntity.isDowned()
                && hostPlayerEntity.getRole()  == Player.Role.FLASHLIGHT
                && !hostPlayerEntity.hasAntidote
                && hostPlayerEntity.getPosition().dst(station.getPosition()) <= ANTIDOTE_APPLY_RANGE) {
                crafter = hostPlayerEntity;
            } else if (guestHoldE && guestPlayerEntity != null && !guestPlayerEntity.isDowned()
                && guestPlayerEntity.getRole() == Player.Role.FLASHLIGHT
                && !guestPlayerEntity.hasAntidote
                && guestPlayerEntity.getPosition().dst(station.getPosition()) <= ANTIDOTE_APPLY_RANGE) {
                crafter = guestPlayerEntity;
            }

            if (crafter != null) {
                float next = station.getProgress() + delta;
                if (next >= ANTIDOTE_CRAFT_TIME) {
                    crafter.hasAntidote = true;
                    station.markUsed();
                    sendSoundEvent(NetMessages.SoundType.COLLECT,
                        crafter.getPosition().x, crafter.getPosition().y);
                    System.out.println("Antidote crafted!");
                } else {
                    station.setProgress(next);
                }
            } else {
                // Reset if player walks away
                station.setProgress(0f);
            }
        }
    }
    private void updateAntidoteApplication(float delta,
                                           NetMessages.InputState hostInput,
                                           NetMessages.InputState guestInput) {
        boolean hostHoldE  = hostInput  != null && hostInput.revive;
        boolean guestHoldE = guestInput != null && guestInput.revive;

        updateAntidoteForPlayer(HOST_ID,  hostPlayerEntity,  hostHoldE,  delta);
        updateAntidoteForPlayer(GUEST_ID, guestPlayerEntity, guestHoldE, delta);
    }

    private void updateAntidoteForPlayer(int playerId, Player player,
                                         boolean holdingE, float delta) {
        if (player == null || player.isDowned()) return;
        if (player.getRole() != Player.Role.FLASHLIGHT
            && player.getRole() != Player.Role.ALL) return;
        if (!player.hasAntidote) return;

        LabEnemy target = null;
        float bestDist = ANTIDOTE_APPLY_RANGE;
        for (Enemy e : levelManager.getEnemies()) {
            if (!(e instanceof LabEnemy)) continue;
            LabEnemy lab = (LabEnemy) e;
            if (!lab.isStunned()) continue;
            float dist = player.getPosition().dst(lab.getPosition());
            if (dist < bestDist) { bestDist = dist; target = lab; }
        }

        if (target == null || !holdingE) {
            antidoteTimers.remove(playerId);
            return;
        }

        float timer = antidoteTimers.getOrDefault(playerId, 0f) + delta;
        if (timer >= ANTIDOTE_APPLY_TIME) {
            player.hasAntidote = false;
            target.applyAntidote();
            antidoteTimers.remove(playerId);
            levelManager.checkObjectiveCompletion();
            sendSoundEvent(NetMessages.SoundType.COLLECT,
                player.getPosition().x, player.getPosition().y);
            System.out.println("Antidote applied! LabEnemy killed.");
        } else {
            antidoteTimers.put(playerId, timer);
        }
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) return;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && levelManager.getExitZone().getBounds().contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
    }

    private void updateCollectiblesAndDoors(Player primaryPlayer, Player secondaryPlayer) {
        collectNearbyItems(primaryPlayer, secondaryPlayer);
        openNearbyDoors(primaryPlayer, secondaryPlayer);
    }

    private void collectNearbyItems(Player primaryPlayer, Player secondaryPlayer) {
        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (!item.isActive()) {
                continue;
            }
            if (tryCollectItem(primaryPlayer, item, itemIter)) {
                continue;
            }
            tryCollectItem(secondaryPlayer, item, itemIter);
        }
    }

    private boolean tryCollectItem(Player collector, Item item, Iterator<Item> itemIter) {
        if (collector == null) {
            return false;
        }
        if (collector.getPosition().dst(item.getPosition()) >= 0.8f) {
            return false;
        }
        if (item.getType() == Item.Type.STONE && !collector.canThrowStones()) {
            return false;
        }

        collector.collectItem(item);
        sendSoundEvent(NetMessages.SoundType.COLLECT, collector.getPosition().x, collector.getPosition().y);
        itemTracker.queueRemoval(item);
        item.collect();
        itemIter.remove();
        return true;
    }

    private void openNearbyDoors(Player primaryPlayer, Player secondaryPlayer) {
        for (Door door : levelManager.getDoors()) {
            if (door.isOpen()) {
                continue;
            }
            if (tryOpenDoor(door, primaryPlayer)) {
                continue;
            }
            tryOpenDoor(door, secondaryPlayer);
        }
    }

    private boolean tryOpenDoor(Door door, Player player) {
        if (player == null || !player.hasKeycard || player.getPosition().dst(door.getCenter()) >= 1.5f) {
            return false;
        }
        door.open();
        sendSoundEvent(NetMessages.SoundType.DOOR, player.getPosition().x, player.getPosition().y);
        return true;
    }

    private void updateVictoryAndGameOver() {
        boolean hasGuest = guestPlayerEntity != null;
        if (hasGuest) {
            if (hostPlayerEntity.isDowned() && guestPlayerEntity.isDowned()) {
                gameOver = true;
            }
        } else if (hostPlayerEntity.isDowned()) {
            gameOver = true;
        }

        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
            boolean hostInExit = levelManager.getExitZone().getBounds().contains(hostPlayerEntity.getPosition());
            boolean guestInExit = hasGuest && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition());
            if ((hasGuest && hostInExit && guestInExit) || (!hasGuest && hostInExit)) {
                if (GameLevelRegistry.hasNextLevel(currentLevelIndex)) {
                    loadNextLevel();
                } else {
                    victory = true;
                }
            }
        }
    }

    private void updateSanityForPlayers(float delta, Player primaryPlayer, Player secondaryPlayer) {
        if (primaryPlayer == null) {
            return;
        }
        boolean hasTeammate = secondaryPlayer != null;
        boolean teamLightOn = hasTeammate && (primaryPlayer.isLightOn || secondaryPlayer.isLightOn);
        updatePlayerSanity(delta, primaryPlayer, secondaryPlayer, hasTeammate, teamLightOn);
        if (hasTeammate) {
            updatePlayerSanity(delta, secondaryPlayer, primaryPlayer, true, teamLightOn);
        }
    }

    private void updatePlayerSanity(float delta, Player player, Player teammate, boolean hasTeammate, boolean teamLightOn) {
        boolean nearTeammate = teammate == null || player.getPosition().dst(teammate.getPosition()) <= TEAM_SANITY_RANGE;
        SanitySystem.Context context = new SanitySystem.Context();
        context.hasTeammate = hasTeammate;
        context.inDarkness = !player.isLightOn;
        context.nearTeammate = nearTeammate;
        context.teammateLightOn = teamLightOn;
        context.inSafeZone = levelManager.isInSafeZone(player.getPosition().x, player.getPosition().y);
        SanitySystem.Outcome out = sanitySystem.update(player, delta, context);
        if (out.triggerScream) {
            triggerSanityScream(player, out.screamRadius);
        }
    }

    private void triggerSanityScream(Player source, float radius) {
        screamEvents++;
        float x = source.getPosition().x;
        float y = source.getPosition().y;
        levelManager.registerSoundPlatePulse(x, y, radius);
        sendSoundEvent(NetMessages.SoundType.SANITY_SCREAM, x, y);
        sendEchoEvent(x, y, radius, new Color(1f, 0.2f, 0.2f, 0.95f));
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && enemy.getPosition().dst(x, y) <= radius * 1.1f) {
                enemy.investigate(x, y);
                enemy.triggerAggro(4.5f);
            }
        }
    }

    private void sampleSanityTelemetry(float delta) {
        sanityTelemetryTimer += delta;
        if (hostPlayerEntity != null) {
            sanityAccum += hostPlayerEntity.getSanity();
            sanitySamples++;
        }
        if (guestPlayerEntity != null) {
            sanityAccum += guestPlayerEntity.getSanity();
            sanitySamples++;
        }
        if (sanityTelemetryTimer < 10f) return;
        float avgSanity = sanitySamples > 0 ? (sanityAccum / sanitySamples) : 0f;
        System.out.println("Room " + id + " sanity telemetry: avg=" + String.format("%.1f", avgSanity)
            + " screams=" + screamEvents + " players=" + (guestPlayerEntity != null ? 2 : 1));
        sanityTelemetryTimer = 0f;
        sanityAccum = 0f;
        sanitySamples = 0;
        screamEvents = 0;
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
        broadcastUDP(state);
    }

    private Player getBestTargetForEnemy(Enemy enemy) {
        if (enemy == null || hostPlayerEntity == null) return null;

        boolean hasGuest = guestPlayerEntity != null;
        boolean hostAvailable = !hostPlayerEntity.isDowned();
        boolean guestAvailable = hasGuest && !guestPlayerEntity.isDowned();

        if (hostAvailable && guestAvailable) {
            float distHost2 = enemy.getPosition().dst2(hostPlayerEntity.getPosition());
            float distGuest2 = enemy.getPosition().dst2(guestPlayerEntity.getPosition());
            return distHost2 <= distGuest2 ? hostPlayerEntity : guestPlayerEntity;
        }
        if (hostAvailable) return hostPlayerEntity;
        if (guestAvailable) return guestPlayerEntity;

        // Nobody can currently be chased (both downed / solo downed).
        return null;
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

    private Player.ActionListener createActionListener() {
        return new Player.ActionListener() {
            @Override
            public void onStep(Player player) {
                sendSoundEvent(NetMessages.SoundType.STEP, player.getPosition().x, player.getPosition().y);
                sendEchoForStep(player);
                if (player.isRunning) {
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(player.getPosition().x, player.getPosition().y);
                            enemy.triggerAggro(0.6f);
                        }
                    }
                }
            }

            @Override
            public void onLightToggle(Player player, boolean lightOn) {
                NetMessages.SoundType type = lightOn ? NetMessages.SoundType.LIGHT_ON : NetMessages.SoundType.LIGHT_OFF;
                sendSoundEvent(type, player.getPosition().x, player.getPosition().y);
            }

            @Override
            public void onFlashlightCrank(Player player) {
                float x = player.getPosition().x;
                float y = player.getPosition().y;
                levelManager.registerSoundPlatePulse(x, y, 15f);
                sendSoundEvent(NetMessages.SoundType.DYNAMO, x, y);
                sendEchoEvent(x, y, 15f, new Color(0.95f, 0.9f, 0.35f, 0.9f));
                for (Enemy enemy : levelManager.getEnemies()) {
                    if (enemy.isActive()) {
                        enemy.investigate(x, y);
                        enemy.triggerAggro(1.6f);
                    }
                }
            }
        };
    }

    private void sendEchoForStep(Player player) {
        float radius = player.isRunning ? 16f : 11f;
        Color color = player.isRunning
            ? new Color(0.55f, 0.75f, 1f, 0.95f)
            : new Color(0.45f, 0.58f, 0.9f, 0.85f);
        if (player.isLightOn && player.canUseFlashlight()) {
            radius *= 0.6f;
            color.a *= 0.55f;
        }
        sendEchoEvent(player.getPosition().x, player.getPosition().y, radius, color);
    }

    private void sendStoneImpact(float x, float y, float radius, Color color, boolean enemyHit) {
        levelManager.registerSoundPlatePulse(x, y, radius);
        NetMessages.EchoEvent event = new NetMessages.EchoEvent();
        event.x = x;
        event.y = y;
        event.radius = radius;
        event.r = color.r;
        event.g = color.g;
        event.b = color.b;
        event.a = color.a;
        // Mark event so clients can render stone-impact visuals.
        event.isStoneImpact = true;
        broadcastTCP(event);
        sendSoundEvent(NetMessages.SoundType.HIT, x, y);
    }

    private void sendEchoEvent(float x, float y, float radius, Color color) {
        NetMessages.EchoEvent event = new NetMessages.EchoEvent();
        event.x = x;
        event.y = y;
        event.radius = radius;
        event.r = color.r;
        event.g = color.g;
        event.b = color.b;
        event.a = color.a;
        broadcastTCP(event);
    }

    private void sendSoundEvent(NetMessages.SoundType type, float x, float y) {
        NetMessages.SoundEvent event = new NetMessages.SoundEvent();
        event.type = type;
        event.x = x;
        event.y = y;
        broadcastTCP(event);
    }

    private void sendStoneFlight(float x, float y, float vx, float vy) {
        NetMessages.StoneFlightEvent event = new NetMessages.StoneFlightEvent();
        event.x = x;
        event.y = y;
        event.vx = vx;
        event.vy = vy;
        broadcastUDP(event);
    }

    private void broadcastTCP(Object obj) {
        if (hostConnection != null) hostConnection.sendTCP(obj);
        if (guestConnection != null) guestConnection.sendTCP(obj);
    }

    private void broadcastUDP(Object obj) {
        if (hostConnection != null) hostConnection.sendUDP(obj);
        if (guestConnection != null) guestConnection.sendUDP(obj);
    }

    private void teleportPlayerNearGenerator(int playerId, Player player) {
        if (levelManager.getGenerators().isEmpty()) {
            return;
        }
        int index = debugGeneratorTeleportIndex.getOrDefault(playerId, 0);
        Generator generator = levelManager.getGenerators().get(index % levelManager.getGenerators().size());
        debugGeneratorTeleportIndex.put(playerId, index + 1);
        teleportNear(playerId, player, generator.getPosition().x, generator.getPosition().y);
    }

    private void teleportPlayerNearLever(int playerId, Player player) {
        if (levelManager.getLevers().isEmpty()) {
            return;
        }
        int index = debugLeverTeleportIndex.getOrDefault(playerId, 0);
        Lever lever = levelManager.getLevers().get(index % levelManager.getLevers().size());
        debugLeverTeleportIndex.put(playerId, index + 1);
        teleportNear(playerId, player, lever.getPosition().x, lever.getPosition().y);
    }

    private void teleportPlayerNearExit(int playerId, Player player) {
        if (levelManager.getExitZone() == null) {
            return;
        }
        float x = levelManager.getExitZone().getBounds().x;
        float y = levelManager.getExitZone().getBounds().y + levelManager.getExitZone().getBounds().height * 0.5f;
        teleportNear(playerId, player, x, y);
    }

    private void teleportNear(int playerId, Player player, float targetX, float targetY) {
        float offsetX = -1.8f;
        float offsetY = guestPlayerEntity != null
            ? (playerId == HOST_ID ? 0.65f : -0.65f)
            : 0f;
        player.setPosition(targetX + offsetX, targetY + offsetY);
    }

    private LevelManager createLevelManager(int levelIndex) {
        return new LevelManager(
            GameLevelRegistry.getAssetPath(levelIndex),
            GameLevelRegistry.getFilePath(levelIndex),
            false
        );
    }

    private StoneManager createStoneManager(LevelManager manager) {
        StoneManager managerInstance = new StoneManager(manager.world, manager, null);
        managerInstance.maxPower = 2.0f;
        managerInstance.setImpactListener(this::sendStoneImpact);
        managerInstance.setThrowListener((x, y, dirX, dirY, power) -> sendSoundEvent(NetMessages.SoundType.THROW, x, y));
        managerInstance.setFlightListener(this::sendStoneFlight);
        return managerInstance;
    }

    private void loadNextLevel() {
        int nextLevelIndex = currentLevelIndex + 1;
        if (!GameLevelRegistry.hasLevel(nextLevelIndex)) {
            victory = true;
            return;
        }

        PlayerStateSnapshot hostSnapshot = hostPlayerEntity == null ? null : PlayerStateSnapshot.capture(hostPlayerEntity);
        PlayerStateSnapshot guestSnapshot = guestPlayerEntity == null ? null : PlayerStateSnapshot.capture(guestPlayerEntity);

        if (hostPlayerEntity != null) {
            hostPlayerEntity.dispose();
        }
        if (guestPlayerEntity != null) {
            guestPlayerEntity.dispose();
        }
        if (levelManager != null) {
            levelManager.dispose();
        }

        currentLevelIndex = nextLevelIndex;
        levelManager = createLevelManager(currentLevelIndex);
        stoneManager = createStoneManager(levelManager);
        itemTracker = new RoomItemTracker(levelManager.getItems());
        players.clear();

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        hostPlayerEntity = rebuildPlayer(hostSnapshot, spawnX, spawnY, hostRole);
        players.put(HOST_ID, hostPlayerEntity);
        if (guestRole != null) {
            guestPlayerEntity = rebuildPlayer(guestSnapshot, spawnX + SPAWN_OFFSET_X, spawnY, guestRole);
            players.put(GUEST_ID, guestPlayerEntity);
        } else {
            guestPlayerEntity = null;
        }

        gameOver = false;
        victory = false;
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        pendingToggleLight.clear();
        latestInputs.clear();
        throwQueue.clear();
    }

    private Player rebuildPlayer(PlayerStateSnapshot snapshot, float x, float y, Player.Role role) {
        Player player = new Player(levelManager.world, levelManager.rayHandler, x, y);
        player.setActionListener(createActionListener());
        if (role != null) {
            player.setRole(role);
        }
        if (snapshot != null) {
            snapshot.apply(player);
        }
        return player;
    }

    private static final class PlayerStateSnapshot {
        int ammo;
        boolean hasKeycard;
        float stamina;
        float sanity;
        float flashlightCharge;
        boolean lightOn;
        boolean infiniteFlashlight;

        static PlayerStateSnapshot capture(Player player) {
            PlayerStateSnapshot snapshot = new PlayerStateSnapshot();
            snapshot.ammo = player.ammo;
            snapshot.hasKeycard = player.hasKeycard;
            snapshot.stamina = player.stamina;
            snapshot.sanity = player.getSanity();
            snapshot.flashlightCharge = player.getFlashlightCharge();
            snapshot.lightOn = player.isLightOn;
            snapshot.infiniteFlashlight = player.isInfiniteFlashlight();
            return snapshot;
        }

        void apply(Player player) {
            player.ammo = ammo;
            player.hasKeycard = hasKeycard;
            player.stamina = stamina;
            player.setSanity(sanity);
            player.setFlashlightCharge(flashlightCharge);
            player.setLightOn(lightOn);
            player.setInfiniteFlashlight(infiniteFlashlight);
        }
    }

}
