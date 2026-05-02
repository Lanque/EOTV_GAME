package ee.eotv.echoes.server.room.state;

import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;
import ee.eotv.echoes.entities.PressurePlate;

import java.util.ArrayList;

/**
 * Builds {@link NetMessages.WorldState} payloads from live room entities.
 */
public final class RoomStateAssembler {
    /**
     * Builds a full world state suitable for UDP replication.
     */
    public NetMessages.WorldState assemble(
        long tick,
        int currentLevelIndex,
        Player hostPlayer,
        Player guestPlayer,
        LevelManager levelManager,
        RoomItemTracker itemTracker,
        boolean gameOver,
        boolean victory,
        NetMessages.PlayerStats[] playerStats
    ) {
        NetMessages.WorldState state = new NetMessages.WorldState();
        state.tick = tick;
        state.currentLevelIndex = currentLevelIndex;
        state.players = buildPlayers(hostPlayer, guestPlayer);
        state.playerStats = playerStats;
        state.enemies = buildEnemies(levelManager.getEnemies());
        state.items = itemTracker.snapshotActiveItems();
        state.itemDeltas = itemTracker.drainDeltas();
        state.doors = buildDoors(levelManager);
        state.generators = buildGenerators(levelManager);
        state.levers = buildLevers(levelManager);
        state.soundPlates = buildSoundPlates(levelManager);
        state.pressurePlates = buildPressurePlates(levelManager);
        state.antidoteStations = buildAntidoteStations(levelManager);
        state.exitUnlocked = levelManager.isExitUnlocked();
        state.gameOver = gameOver;
        state.victory = victory;
        return state;
    }

    private NetMessages.PlayerState[] buildPlayers(Player hostPlayer, Player guestPlayer) {
        NetMessages.PlayerState[] players = new NetMessages.PlayerState[2];
        players[0] = hostPlayer == null ? null : buildPlayerState(1, hostPlayer);
        players[1] = guestPlayer == null ? null : buildPlayerState(2, guestPlayer);
        return players;
    }

    private NetMessages.EnemyState[] buildEnemies(ArrayList<Enemy> enemies) {
        NetMessages.EnemyState[] out = new NetMessages.EnemyState[enemies.size()];
        for (int i = 0; i < enemies.size(); i++) {
            Enemy enemy = enemies.get(i);
            NetMessages.EnemyState state = new NetMessages.EnemyState();
            state.index = i;
            state.x = enemy.getPosition().x;
            state.y = enemy.getPosition().y;
            state.vx = enemy.getVelocity().x;
            state.vy = enemy.getVelocity().y;
            state.facingRight = enemy.isFacingRight();
            state.active = enemy.isActive();
            state.chasing = enemy.isChasing();
            state.stunned = enemy.isStunned();
            if (enemy instanceof ee.eotv.echoes.entities.LabEnemy) {
                ee.eotv.echoes.entities.LabEnemy lab = (ee.eotv.echoes.entities.LabEnemy) enemy;
                state.isLabEnemy = true;
            } else {
                state.isLabEnemy = false;
            }
            out[i] = state;
        }
        return out;
    }

    private NetMessages.DoorState[] buildDoors(LevelManager levelManager) {
        NetMessages.DoorState[] out = new NetMessages.DoorState[levelManager.getDoors().size()];
        for (int i = 0; i < levelManager.getDoors().size(); i++) {
            Door door = levelManager.getDoors().get(i);
            NetMessages.DoorState state = new NetMessages.DoorState();
            state.x = door.getPosition().x;
            state.y = door.getPosition().y;
            state.open = door.isOpen();
            out[i] = state;
        }
        return out;
    }

    private NetMessages.GeneratorState[] buildGenerators(LevelManager levelManager) {
        NetMessages.GeneratorState[] out = new NetMessages.GeneratorState[levelManager.getGenerators().size()];
        for (int i = 0; i < levelManager.getGenerators().size(); i++) {
            Generator generator = levelManager.getGenerators().get(i);
            NetMessages.GeneratorState state = new NetMessages.GeneratorState();
            state.index = i;
            state.x = generator.getPosition().x;
            state.y = generator.getPosition().y;
            state.repaired = generator.isRepaired();
            state.progress = generator.getRepairProgress();
            out[i] = state;
        }
        return out;
    }

    private NetMessages.SoundPlateState[] buildSoundPlates(LevelManager levelManager) {
        NetMessages.SoundPlateState[] out = new NetMessages.SoundPlateState[levelManager.getSoundPlates().size()];
        for (int i = 0; i < levelManager.getSoundPlates().size(); i++) {
            SoundPlate plate = levelManager.getSoundPlates().get(i);
            NetMessages.SoundPlateState state = new NetMessages.SoundPlateState();
            state.index = i;
            state.x = plate.getBounds().x;
            state.y = plate.getBounds().y;
            state.width = plate.getBounds().width;
            state.height = plate.getBounds().height;
            state.activated = plate.isActivated();
            out[i] = state;
        }
        return out;
    }

    private NetMessages.LeverState[] buildLevers(LevelManager levelManager) {
        NetMessages.LeverState[] out = new NetMessages.LeverState[levelManager.getLevers().size()];
        for (int i = 0; i < levelManager.getLevers().size(); i++) {
            Lever lever = levelManager.getLevers().get(i);
            NetMessages.LeverState state = new NetMessages.LeverState();
            state.index = i;
            state.x = lever.getPosition().x;
            state.y = lever.getPosition().y;
            state.activated = lever.isActivated();
            state.progress = lever.getProgress();
            out[i] = state;
        }
        return out;
    }
    private NetMessages.PressurePlateState[] buildPressurePlates(LevelManager levelManager) {
        ArrayList<PressurePlate> plates = levelManager.getPressurePlates();
        NetMessages.PressurePlateState[] out = new NetMessages.PressurePlateState[plates.size()];
        for (int i = 0; i < plates.size(); i++) {
            PressurePlate plate = plates.get(i);
            NetMessages.PressurePlateState state = new NetMessages.PressurePlateState();
            state.index      = i;
            state.x          = plate.getX();
            state.y          = plate.getY();
            state.pairingId  = plate.getPairingId();
            state.pressed    = plate.isPressed();
            state.lockedOpen = plate.isLockedOpen();
            out[i] = state;
        }
        return out;
    }

    private NetMessages.AntidoteStationState[] buildAntidoteStations(LevelManager levelManager) {
        ArrayList<AntidoteStation> stations = levelManager.getAntidoteStations();
        NetMessages.AntidoteStationState[] out = new NetMessages.AntidoteStationState[stations.size()];
        for (int i = 0; i < stations.size(); i++) {
            AntidoteStation station = stations.get(i);
            NetMessages.AntidoteStationState state = new NetMessages.AntidoteStationState();
            state.index = i;
            state.x = station.getPosition().x;
            state.y = station.getPosition().y;
            state.used = station.isUsed();
            state.progress = station.getProgress();
            out[i] = state;
        }
        return out;
    }

    private NetMessages.PlayerState buildPlayerState(int id, Player player) {
        NetMessages.PlayerState out = new NetMessages.PlayerState();
        out.id = id;
        out.x = player.getPosition().x;
        out.y = player.getPosition().y;
        out.vx = player.getVelocity().x;
        out.vy = player.getVelocity().y;
        out.lightOn = player.isLightOn();
        out.running = player.isRunning();
        out.moving = player.isMoving();
        out.stamina = player.getStamina();
        out.sanity = player.getSanity();
        out.ammo = player.getAmmo();
        out.hasKeycard = player.hasKeycard();
        out.aimAngle = player.getAimAngle();
        out.role = Player.toNetRole(player.getRole());
        out.downed = player.isDowned();
        out.flashlightCharge = player.getFlashlightCharge();
        out.infiniteFlashlight = player.isInfiniteFlashlight();
        out.hasSlingshot = player.hasSlingshot;
        out.hasAntidote  = player.hasAntidote;
        return out;
    }
}
