package ee.eotv.echoes.server.room;

import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

final class GameRoomSnapshotSupport {
    private GameRoomSnapshotSupport() {
    }

    static RoomPersistenceManager.RoomSnapshot capture(int currentLevelIndex,
                                                       String restoreCodeHash,
                                                       Player hostPlayer,
                                                       Player guestPlayer,
                                                       float elapsedSeconds,
                                                       NetMessages.PlayerStats hostStats,
                                                       NetMessages.PlayerStats guestStats,
                                                       LevelManager levelManager,
                                                       boolean gameOver,
                                                       boolean victory) {
        RoomPersistenceManager.RoomSnapshot snapshot = new RoomPersistenceManager.RoomSnapshot();
        snapshot.currentLevelIndex = currentLevelIndex;
        snapshot.restoreCodeHash = restoreCodeHash;
        snapshot.hostPlayer = capturePlayer(hostPlayer);
        snapshot.guestPlayer = capturePlayer(guestPlayer);
        snapshot.elapsedSeconds = Math.max(0f, elapsedSeconds);
        snapshot.hostStats = captureStats(hostStats);
        snapshot.guestStats = captureStats(guestStats);
        snapshot.world = captureWorld(levelManager);
        snapshot.enemies = captureEnemies(levelManager);
        snapshot.gameOver = gameOver;
        snapshot.victory = victory;
        return snapshot;
    }

    static void applyPlayerSnapshot(Player player, RoomPersistenceManager.PlayerSnapshot snapshot) {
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
        player.setGodMode(snapshot.godMode);
    }

    static RoomPersistenceManager.PlayerSnapshot capturePlayerSnapshot(Player player) {
        return capturePlayer(player);
    }

    static void applyStats(NetMessages.PlayerStats target, RoomPersistenceManager.StatsSnapshot snapshot, float fallbackElapsedSeconds) {
        if (target == null) {
            return;
        }
        if (snapshot == null) {
            target.elapsedSeconds = Math.max(0f, fallbackElapsedSeconds);
            target.generatorsRepaired = 0;
            target.antidotesUsed = 0;
            target.stonesThrown = 0;
            target.timesDowned = 0;
            return;
        }
        target.playerId = snapshot.playerId;
        target.elapsedSeconds = snapshot.elapsedSeconds;
        target.generatorsRepaired = snapshot.generatorsRepaired;
        target.antidotesUsed = snapshot.antidotesUsed;
        target.stonesThrown = snapshot.stonesThrown;
        target.timesDowned = snapshot.timesDowned;
    }

    static void restoreEnemies(LevelManager levelManager, RoomPersistenceManager.EnemySnapshot[] snapshots) {
        if (levelManager == null || snapshots == null) {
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

    private static RoomPersistenceManager.PlayerSnapshot capturePlayer(Player player) {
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
        snapshot.godMode = player.isGodMode();
        return snapshot;
    }

    private static RoomPersistenceManager.WorldSnapshot captureWorld(LevelManager levelManager) {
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

    private static RoomPersistenceManager.StatsSnapshot captureStats(NetMessages.PlayerStats stats) {
        if (stats == null) {
            return null;
        }
        RoomPersistenceManager.StatsSnapshot snapshot = new RoomPersistenceManager.StatsSnapshot();
        snapshot.playerId = stats.playerId;
        snapshot.elapsedSeconds = stats.elapsedSeconds;
        snapshot.generatorsRepaired = stats.generatorsRepaired;
        snapshot.antidotesUsed = stats.antidotesUsed;
        snapshot.stonesThrown = stats.stonesThrown;
        snapshot.timesDowned = stats.timesDowned;
        return snapshot;
    }

    private static RoomPersistenceManager.EnemySnapshot[] captureEnemies(LevelManager levelManager) {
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
}
