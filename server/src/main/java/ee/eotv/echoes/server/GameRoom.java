package ee.eotv.echoes.server;

import com.badlogic.gdx.graphics.Color;
import com.esotericsoftware.kryonet.Connection;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import ee.eotv.echoes.world.LevelManager;

public class GameRoom {
    private static final int HOST_ID = 1;
    private static final int GUEST_ID = 2;
    private static final float REVIVE_TIME_REQUIRED = 2.5f;
    private static final float REVIVE_RANGE = 1.8f;
    private static final float GENERATOR_REPAIR_TIME = 10f;
    private static final float GENERATOR_REPAIR_RANGE = 1.2f;
    private static final float TEAM_SANITY_RANGE = 8f;
    private static final long ITEM_SNAPSHOT_INTERVAL_TICKS = 120L;

    // FIX: Small offset so the two players don't spawn on top of each other
    private static final float SPAWN_OFFSET_X = 1.5f;

    public final int id;
    private Connection hostConnection;
    private Connection guestConnection;

    private final Map<Integer, Integer> connectionToPlayerId = new ConcurrentHashMap<>();
    private Player.Role hostRole;
    private Player.Role guestRole;

    private final LevelManager levelManager;
    private final StoneManager stoneManager;

    private final Map<Integer, Player> players = new ConcurrentHashMap<>();
    private Player hostPlayerEntity;
    private Player guestPlayerEntity;

    private final Map<Integer, NetMessages.InputState> latestInputs = new ConcurrentHashMap<>();
    private final Map<Integer, Boolean> pendingToggleLight = new ConcurrentHashMap<>();
    private final Queue<NetMessages.ThrowStone> throwQueue = new ConcurrentLinkedQueue<>();
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Map<Item, Integer> itemIds = new IdentityHashMap<>();
    private final Map<Integer, TrackedItem> trackedItems = new HashMap<>();
    private final Queue<NetMessages.ItemDelta> pendingItemDeltas = new ConcurrentLinkedQueue<>();
    private int nextItemId = 1;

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

    public GameRoom(int id, Connection host, Player.Role role) {
        this.id = id;
        this.hostConnection = host;
        this.hostRole = role;
        this.connectionToPlayerId.put(host.getID(), HOST_ID);

        this.levelManager = new LevelManager(false);
        this.stoneManager = new StoneManager(levelManager.world, levelManager, null);
        this.stoneManager.maxPower = 2.0f;
        this.stoneManager.setImpactListener(this::sendStoneImpact);
        this.stoneManager.setThrowListener((x, y, dirX, dirY, power) -> sendSoundEvent(NetMessages.SoundType.THROW, x, y));
        this.stoneManager.setFlightListener(this::sendStoneFlight);

        // FIX: Use the spawn position read from the map instead of hardcoded (2, 25)
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        System.out.println("Host player spawning at map spawn: " + spawnX + ", " + spawnY);

        this.hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
        this.hostPlayerEntity.setActionListener(createActionListener());
        this.players.put(HOST_ID, hostPlayerEntity);
        initItemTracking();
    }

    public boolean join(Connection guest, Player.Role role) {
        // Host left, guest still playing: allow newcomer to take host slot.
        if (hostConnection == null && guestConnection != null && hostPlayerEntity == null && guestPlayerEntity != null) {
            hostConnection = guest;
            connectionToPlayerId.put(guest.getID(), HOST_ID);
            hostRole = role == null ? Player.Role.ALL : role;

            float spawnX = levelManager.getPlayerSpawnX();
            float spawnY = levelManager.getPlayerSpawnY();
            hostPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
            hostPlayerEntity.setActionListener(createActionListener());
            hostPlayerEntity.setRole(hostRole);
            players.put(HOST_ID, hostPlayerEntity);

            NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
            response.success = true;
            response.lobbyId = id;
            response.isHost = true;
            guest.sendTCP(response);

            NetMessages.StartGame start = new NetMessages.StartGame();
            start.playerId = HOST_ID;
            start.role = Player.toNetRole(hostRole);
            guest.sendTCP(start);

            gameStarted = true;
            return true;
        }

        if (guestConnection != null) {
            NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
            response.success = false;
            response.lobbyId = id;
            response.isHost = false;
            response.message = "Lobby full.";
            guest.sendTCP(response);
            return false;
        }

        if (role != null && role == hostRole) {
            NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
            response.success = false;
            response.lobbyId = id;
            response.isHost = false;
            response.message = "Role already taken.";
            guest.sendTCP(response);
            return false;
        }

        guestConnection = guest;
        connectionToPlayerId.put(guest.getID(), GUEST_ID);

        if (role == null || role == hostRole) {
            guestRole = (hostRole == Player.Role.FLASHLIGHT) ? Player.Role.STONES : Player.Role.FLASHLIGHT;
        } else {
            guestRole = role;
        }

        // FIX: Use the spawn position read from the map, offset slightly so players don't overlap
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        System.out.println("Guest player spawning at map spawn (+ offset): " + (spawnX + SPAWN_OFFSET_X) + ", " + spawnY);

        guestPlayerEntity = new Player(levelManager.world, levelManager.rayHandler, spawnX + SPAWN_OFFSET_X, spawnY);
        guestPlayerEntity.setActionListener(createActionListener());
        players.put(GUEST_ID, guestPlayerEntity);

        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.success = true;
        response.lobbyId = id;
        response.isHost = false;
        guest.sendTCP(response);

        startGame();
        return true;
    }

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

        NetMessages.StartGame msg1 = new NetMessages.StartGame();
        msg1.playerId = HOST_ID;
        msg1.role = Player.toNetRole(hostRole);
        hostConnection.sendTCP(msg1);

        NetMessages.StartGame msg2 = new NetMessages.StartGame();
        msg2.playerId = GUEST_ID;
        msg2.role = Player.toNetRole(guestRole);
        guestConnection.sendTCP(msg2);

        System.out.println("Room " + id + ": Game started.");
    }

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

    public void handleThrow(int connectionId, NetMessages.ThrowStone throwStone) {
        Integer playerId = connectionToPlayerId.get(connectionId);
        if (playerId == null) {
            return;
        }
        throwStone.playerId = playerId;
        throwQueue.add(throwStone);
    }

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
        updateSanity(delta);
        updateGenerators(delta, hostTarget, guestTarget);
        updateItemsAndDoors();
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
        updateSoloSanity(delta, guestPlayerEntity);
        updateGenerators(delta, null, guestTarget);

        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (!item.isActive()) continue;
                if (guestPlayerEntity.getPosition().dst(item.getPosition()) < 0.8f) {
                    if (item.getType() != Item.Type.STONE || guestPlayerEntity.canThrowStones()) {
                        guestPlayerEntity.collectItem(item);
                        sendSoundEvent(NetMessages.SoundType.COLLECT, guestPlayerEntity.getPosition().x, guestPlayerEntity.getPosition().y);
                        queueItemRemoval(item);
                        item.collect();
                        itemIter.remove();
                    }
                }
            }

        for (Door door : levelManager.getDoors()) {
            if (!door.isOpen() && guestPlayerEntity.getPosition().dst(door.getCenter()) < 1.5f && guestPlayerEntity.hasKeycard) {
                door.open();
                sendSoundEvent(NetMessages.SoundType.DOOR, guestPlayerEntity.getPosition().x, guestPlayerEntity.getPosition().y);
            }
        }

        gameOver = guestPlayerEntity.isDowned();
        victory = false;
        sampleSanityTelemetry(delta);
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().getBounds().contains(guestPlayerEntity.getPosition())) {
            victory = true;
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
        return isHolding
            && !helper.isDowned()
            && target.isDowned()
            && helper.getPosition().dst(target.getPosition()) <= REVIVE_RANGE;
    }

    private Generator findRepairTarget(Player player) {
        Generator closest = null;
        float bestDist = GENERATOR_REPAIR_RANGE;
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) continue;
            float dist = player.getPosition().dst(generator.getPosition());
            if (dist <= bestDist) {
                bestDist = dist;
                closest = generator;
            }
        }
        return closest;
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

        if (!levelManager.isExitUnlocked() && levelManager.areAllGeneratorsRepaired()) {
            levelManager.setExitUnlocked(true);
        }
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

    private void updateItemsAndDoors() {
        boolean hasGuest = guestPlayerEntity != null;
        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (item.isActive()) {
                if (hostPlayerEntity.getPosition().dst(item.getPosition()) < 0.8f) {
                    if (item.getType() != Item.Type.STONE || hostPlayerEntity.canThrowStones()) {
                        hostPlayerEntity.collectItem(item);
                        sendSoundEvent(NetMessages.SoundType.COLLECT, hostPlayerEntity.getPosition().x, hostPlayerEntity.getPosition().y);
                        queueItemRemoval(item);
                        item.collect();
                        itemIter.remove();
                    }
                } else if (hasGuest && guestPlayerEntity.getPosition().dst(item.getPosition()) < 0.8f) {
                    if (item.getType() != Item.Type.STONE || guestPlayerEntity.canThrowStones()) {
                        guestPlayerEntity.collectItem(item);
                        sendSoundEvent(NetMessages.SoundType.COLLECT, guestPlayerEntity.getPosition().x, guestPlayerEntity.getPosition().y);
                        queueItemRemoval(item);
                        item.collect();
                        itemIter.remove();
                    }
                }
            }
        }

        for (Door door : levelManager.getDoors()) {
            if (!door.isOpen()) {
                boolean hostNear = hostPlayerEntity.getPosition().dst(door.getCenter()) < 1.5f;
                boolean guestNear = hasGuest && guestPlayerEntity.getPosition().dst(door.getCenter()) < 1.5f;
                if ((hostNear && hostPlayerEntity.hasKeycard) || (guestNear && guestPlayerEntity.hasKeycard)) {
                    door.open();
                    float soundX = hostNear ? hostPlayerEntity.getPosition().x : guestPlayerEntity.getPosition().x;
                    float soundY = hostNear ? hostPlayerEntity.getPosition().y : guestPlayerEntity.getPosition().y;
                    sendSoundEvent(NetMessages.SoundType.DOOR, soundX, soundY);
                }
            }
        }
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
                victory = true;
            }
        }
    }

    private void updateSanity(float delta) {
        boolean hasGuest = guestPlayerEntity != null;
        boolean teamLightOn = hasGuest && (hostPlayerEntity.isLightOn || guestPlayerEntity.isLightOn);
        if (hostPlayerEntity != null) {
            boolean nearTeammate = !hasGuest || hostPlayerEntity.getPosition().dst(guestPlayerEntity.getPosition()) <= TEAM_SANITY_RANGE;
            SanitySystem.Context context = new SanitySystem.Context();
            context.hasTeammate = hasGuest;
            context.inDarkness = !hostPlayerEntity.isLightOn;
            context.nearTeammate = nearTeammate;
            context.teammateLightOn = teamLightOn;
            context.inSafeZone = levelManager.isInSafeZone(hostPlayerEntity.getPosition().x, hostPlayerEntity.getPosition().y);
            SanitySystem.Outcome out = sanitySystem.update(hostPlayerEntity, delta, context);
            if (out.triggerScream) triggerSanityScream(hostPlayerEntity, out.screamRadius);
        }
        if (hasGuest) {
            boolean nearTeammate = hostPlayerEntity != null && guestPlayerEntity.getPosition().dst(hostPlayerEntity.getPosition()) <= TEAM_SANITY_RANGE;
            SanitySystem.Context context = new SanitySystem.Context();
            context.hasTeammate = true;
            context.inDarkness = !guestPlayerEntity.isLightOn;
            context.nearTeammate = nearTeammate;
            context.teammateLightOn = teamLightOn;
            context.inSafeZone = levelManager.isInSafeZone(guestPlayerEntity.getPosition().x, guestPlayerEntity.getPosition().y);
            SanitySystem.Outcome out = sanitySystem.update(guestPlayerEntity, delta, context);
            if (out.triggerScream) triggerSanityScream(guestPlayerEntity, out.screamRadius);
        }
    }

    private void updateSoloSanity(float delta, Player soloPlayer) {
        if (soloPlayer == null) return;
        SanitySystem.Context context = new SanitySystem.Context();
        context.hasTeammate = false;
        context.inDarkness = !soloPlayer.isLightOn;
        context.nearTeammate = true;
        context.teammateLightOn = false;
        context.inSafeZone = levelManager.isInSafeZone(soloPlayer.getPosition().x, soloPlayer.getPosition().y);
        SanitySystem.Outcome out = sanitySystem.update(soloPlayer, delta, context);
        if (out.triggerScream) triggerSanityScream(soloPlayer, out.screamRadius);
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
        NetMessages.WorldState state = new NetMessages.WorldState();
        long currentTick = tick++;
        state.tick = currentTick;

        state.players = new NetMessages.PlayerState[2];
        state.players[0] = hostPlayerEntity == null ? null : buildPlayerState(HOST_ID, hostPlayerEntity);
        state.players[1] = guestPlayerEntity == null ? null : buildPlayerState(GUEST_ID, guestPlayerEntity);

        ArrayList<Enemy> enemies = levelManager.getEnemies();
        state.enemies = new NetMessages.EnemyState[enemies.size()];
        for (int i = 0; i < enemies.size(); i++) {
            Enemy e = enemies.get(i);
            NetMessages.EnemyState es = new NetMessages.EnemyState();
            es.index = i;
            es.x = e.getPosition().x;
            es.y = e.getPosition().y;
            es.vx = e.body.getLinearVelocity().x;
            es.vy = e.body.getLinearVelocity().y;
            es.facingRight = e.body.getLinearVelocity().x >= 0;
            es.active = e.isActive();
            state.enemies[i] = es;
        }

        boolean sendItemSnapshot = (currentTick % ITEM_SNAPSHOT_INTERVAL_TICKS) == 0;
        if (sendItemSnapshot) {
            ArrayList<NetMessages.ItemState> snapshot = new ArrayList<>();
            for (TrackedItem tracked : trackedItems.values()) {
                if (!tracked.active) continue;
                NetMessages.ItemState is = new NetMessages.ItemState();
                is.id = tracked.id;
                is.x = tracked.x;
                is.y = tracked.y;
                is.type = Item.toNetType(tracked.type);
                snapshot.add(is);
            }
            state.items = snapshot.toArray(new NetMessages.ItemState[0]);
        } else {
            state.items = null;
        }
        ArrayList<NetMessages.ItemDelta> deltas = new ArrayList<>();
        NetMessages.ItemDelta d;
        while ((d = pendingItemDeltas.poll()) != null) {
            deltas.add(d);
        }
        state.itemDeltas = deltas.isEmpty() ? null : deltas.toArray(new NetMessages.ItemDelta[0]);

        state.doors = new NetMessages.DoorState[levelManager.getDoors().size()];
        for (int i = 0; i < levelManager.getDoors().size(); i++) {
            Door door = levelManager.getDoors().get(i);
            NetMessages.DoorState ds = new NetMessages.DoorState();
            ds.x = door.getPosition().x;
            ds.y = door.getPosition().y;
            ds.open = door.isOpen();
            state.doors[i] = ds;
        }

        state.generators = new NetMessages.GeneratorState[levelManager.getGenerators().size()];
        for (int i = 0; i < levelManager.getGenerators().size(); i++) {
            Generator generator = levelManager.getGenerators().get(i);
            NetMessages.GeneratorState gs = new NetMessages.GeneratorState();
            gs.index = i;
            gs.x = generator.getPosition().x;
            gs.y = generator.getPosition().y;
            gs.repaired = generator.isRepaired();
            gs.progress = generator.getRepairProgress();
            state.generators[i] = gs;
        }

        state.exitUnlocked = levelManager.isExitUnlocked();
        state.gameOver = gameOver;
        state.victory = victory;

        broadcastUDP(state);
    }

    private NetMessages.PlayerState buildPlayerState(int id, Player player) {
        NetMessages.PlayerState ps = new NetMessages.PlayerState();
        ps.id = id;
        ps.x = player.getPosition().x;
        ps.y = player.getPosition().y;
        ps.vx = player.getVelocity().x;
        ps.vy = player.getVelocity().y;
        ps.lightOn = player.isLightOn;
        ps.running = player.isRunning;
        ps.moving = player.isMoving;
        ps.stamina = player.stamina;
        ps.sanity = player.getSanity();
        ps.ammo = player.ammo;
        ps.hasKeycard = player.hasKeycard;
        ps.aimAngle = player.getAimAngle();
        ps.role = Player.toNetRole(player.getRole());
        ps.downed = player.isDowned();
        ps.flashlightCharge = player.getFlashlightCharge();
        return ps;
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
        event.isStoneImpact = true;  // ← ADD THIS LINE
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

    private void initItemTracking() {
        for (Item item : levelManager.getItems()) {
            registerTrackedItem(item);
        }
    }

    private void registerTrackedItem(Item item) {
        if (item == null || itemIds.containsKey(item)) return;
        int id = nextItemId++;
        itemIds.put(item, id);
        TrackedItem tracked = new TrackedItem();
        tracked.id = id;
        tracked.type = item.getType();
        tracked.x = item.getPosition().x;
        tracked.y = item.getPosition().y;
        tracked.active = true;
        trackedItems.put(id, tracked);
    }

    private void queueItemRemoval(Item item) {
        if (item == null) return;
        Integer id = itemIds.get(item);
        if (id == null) {
            // Defensive fallback if item instance mapping is missing.
            for (TrackedItem tracked : trackedItems.values()) {
                if (tracked.active
                    && tracked.type == item.getType()
                    && Math.abs(tracked.x - item.getPosition().x) < 0.01f
                    && Math.abs(tracked.y - item.getPosition().y) < 0.01f) {
                    id = tracked.id;
                    break;
                }
            }
        }
        if (id == null) return;
        TrackedItem tracked = trackedItems.get(id);
        if (tracked == null || !tracked.active) return;
        tracked.active = false;

        NetMessages.ItemDelta delta = new NetMessages.ItemDelta();
        delta.id = tracked.id;
        delta.removed = true;
        delta.x = tracked.x;
        delta.y = tracked.y;
        delta.type = Item.toNetType(tracked.type);
        pendingItemDeltas.add(delta);
    }

    private static class TrackedItem {
        int id;
        Item.Type type;
        float x;
        float y;
        boolean active;
    }
}
