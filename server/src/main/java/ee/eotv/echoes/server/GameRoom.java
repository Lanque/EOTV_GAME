package ee.eotv.echoes.server;

import com.badlogic.gdx.graphics.Color;
import com.esotericsoftware.kryonet.Connection;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;

import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import ee.eotv.echoes.world.LevelManager;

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
    private static final float TEAM_SANITY_RANGE = 8f;
    private static final float SPAWN_OFFSET_X = 1.5f;

    // -------------------------------------------------------------------------
    // Level transition
    // -------------------------------------------------------------------------
    private String currentLevel = "level1";
    private boolean levelTransitionPending = false;
    private float levelTransitionTimer = 0f;
    private static final float LEVEL_TRANSITION_DELAY = 2.0f;

    public final int id;
    private Connection hostConnection;
    private Connection guestConnection;

    private final Map<Integer, Integer> connectionToPlayerId = new ConcurrentHashMap<>();
    private Player.Role hostRole;
    private Player.Role guestRole;

    // levelManager is no longer final so we can swap it on level transition
    private LevelManager levelManager;
    private StoneManager stoneManager;

    private final Map<Integer, Player> players = new ConcurrentHashMap<>();
    private Player hostPlayerEntity;
    private Player guestPlayerEntity;

    private final Map<Integer, NetMessages.InputState> latestInputs = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> pendingToggleLight = new ConcurrentHashMap<>();
    private final Queue<NetMessages.ThrowStone> throwQueue = new ConcurrentLinkedQueue<>();
    private final SanitySystem sanitySystem = new SanitySystem();
    private RoomItemTracker itemTracker;
    private final RoomStateAssembler stateAssembler = new RoomStateAssembler();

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

        initLevel("level1");

        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        System.out.println("Host player spawning at map spawn: " + spawnX + ", " + spawnY);

        this.hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
        this.hostPlayerEntity.setActionListener(createActionListener());
        this.players.put(HOST_ID, hostPlayerEntity);
        this.itemTracker = new RoomItemTracker(levelManager.getItems());
    }

    // -------------------------------------------------------------------------
    // Level initialisation — shared between constructor and level transitions
    // -------------------------------------------------------------------------

    private void initLevel(String levelName) {
        currentLevel = levelName;
        levelManager = new LevelManager(levelName, false);
        stoneManager = new StoneManager(levelManager.world, levelManager, null);
        stoneManager.maxPower = 2.0f;
        stoneManager.setImpactListener(this::sendStoneImpact);
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> sendSoundEvent(NetMessages.SoundType.THROW, x, y));
        stoneManager.setFlightListener(this::sendStoneFlight);
        itemTracker = new RoomItemTracker(levelManager.getItems());
        System.out.println("Room " + id + ": Level '" + levelName + "' initialised.");
    }

    // -------------------------------------------------------------------------
    // Level transition
    // -------------------------------------------------------------------------

    private void doTransitionToLevel(String levelName) {
        System.out.println("Room " + id + ": Transitioning to " + levelName);
        System.out.println("=== doTransitionToLevel called: " + levelName + " ===");
        System.out.println("  hostConnection: " + (hostConnection != null ? "connected" : "null"));
        System.out.println("  guestConnection: " + (guestConnection != null ? "connected" : "null"));


        // Dispose old level
        levelManager.dispose();

        // Load new level
        initLevel(levelName);

        // Respawn players at new level's spawn point
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();

        if (hostPlayerEntity != null) {
            hostPlayerEntity.dispose();
            hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
            hostPlayerEntity.setRole(hostRole);
            hostPlayerEntity.setActionListener(createActionListener());
            players.put(HOST_ID, hostPlayerEntity);
        }
        if (guestPlayerEntity != null) {
            guestPlayerEntity.dispose();
            guestPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX + SPAWN_OFFSET_X, spawnY);
            guestPlayerEntity.setRole(guestRole);
            guestPlayerEntity.setActionListener(createActionListener());
            players.put(GUEST_ID, guestPlayerEntity);
        }

        // Reset game state
        gameOver = false;
        victory = false;
        levelTransitionPending = false;
        levelTransitionTimer = 0f;
        reviveTimerHost = 0f;
        reviveTimerGuest = 0f;
        throwQueue.clear();
        latestInputs.clear();

        // Tell both clients to load the new level
        NetMessages.LevelTransition msg = new NetMessages.LevelTransition();
        msg.levelName = levelName;
        broadcastTCP(msg);

        System.out.println("Room " + id + ": Transition to " + levelName + " complete.");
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

    /**
     * Advances simulation by one server tick.
     */
    public void update(float delta) {
        if (!gameStarted) {
            return;
        }

        // Handle level transition — count down then switch
        if (levelTransitionPending) {
            levelTransitionTimer += delta;
            if (levelTransitionTimer >= LEVEL_TRANSITION_DELAY) {
                doTransitionToLevel("level2");
            }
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

        hostPlayerEntity.setFrozen(hostTarget != null);
        if (hasGuest) guestPlayerEntity.setFrozen(guestTarget != null);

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
        updateGenerators(delta, hostTarget, guestTarget);
        updateCollectiblesAndDoors(hostPlayerEntity, guestPlayerEntity);
        updateVictoryAndGameOver();
        sampleSanityTelemetry(delta);

        sendWorldState();
    }

    private void updateSoloGuest(float delta, NetMessages.InputState guestInput) {
        if (guestPlayerEntity == null) return;

        boolean holdRepair = guestInput != null && guestInput.revive;
        Generator guestTarget = (!guestPlayerEntity.isDowned() && holdRepair) ? findRepairTarget(guestPlayerEntity) : null;

        guestPlayerEntity.setFrozen(guestTarget != null);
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
        updateGenerators(delta, null, guestTarget);
        updateCollectiblesAndDoors(guestPlayerEntity, null);

        gameOver = guestPlayerEntity.isDowned();
        victory = false;
        sampleSanityTelemetry(delta);

        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition())) {
            if (currentLevel.equals("level1")) {
                levelTransitionPending = true;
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
        java.util.ArrayList<Generator> targets = currentLevel.equals("level2")
            ? levelManager.getComputers()
            : levelManager.getGenerators();
        return GameplayRules.findRepairTarget(player, targets, GENERATOR_REPAIR_RANGE);
    }

    private void updateGenerators(float delta, Generator hostTarget, Generator guestTarget) {
        java.util.ArrayList<Generator> targets = currentLevel.equals("level2")
            ? levelManager.getComputers()
            : levelManager.getGenerators();

        for (Generator generator : targets) {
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

        levelManager.checkGeneratorCompletion();

        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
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
        // Skip computer doors — only opened by computers
        if (levelManager.getComputerDoors().contains(door)) return false;
        door.open();
        sendSoundEvent(NetMessages.SoundType.DOOR, player.getPosition().x, player.getPosition().y);
        return true;
    }

    private void updateVictoryAndGameOver() {
        boolean hasGuest = guestPlayerEntity != null;

        // Check game over
        if (hasGuest) {
            if (hostPlayerEntity.isDowned() && guestPlayerEntity.isDowned()) {
                gameOver = true;
            }
        } else if (hostPlayerEntity.isDowned()) {
            gameOver = true;
        }

        // Check exit
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
            boolean hostInExit = levelManager.getExitZone().getBounds().contains(hostPlayerEntity.getPosition());
            boolean guestInExit = hasGuest && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition());
            boolean anyInExit = hostInExit || guestInExit;

            if (anyInExit && !levelTransitionPending && !victory) {
                if (currentLevel.equals("level1")) {
                    levelTransitionPending = true;
                    System.out.println("Room " + id + ": Level 1 complete! Transitioning to level 2...");
                } else {
                    victory = true;
                    System.out.println("Room " + id + ": Level 2 complete! Victory!");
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
        NetMessages.EchoEvent event = new NetMessages.EchoEvent();
        event.x = x;
        event.y = y;
        event.radius = radius;
        event.r = color.r;
        event.g = color.g;
        event.b = color.b;
        event.a = color.a;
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
}
