package ee.eotv.echoes.server.room.system;

import com.badlogic.gdx.graphics.Color;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.server.room.state.RoomItemTracker;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.ArrayList;
import java.util.Iterator;

public final class GameRoomObjectiveSystem {
    public interface EventSink {
        void sendSound(NetMessages.SoundType type, float x, float y);
        void sendEcho(float x, float y, float radius, Color color);
        void loadNextLevel();
        void onGeneratorRepaired(int playerId);
    }

    public static final class Outcome {
        private final boolean gameOver;
        private final boolean victory;

        public Outcome(boolean gameOver, boolean victory) {
            this.gameOver = gameOver;
            this.victory = victory;
        }

        public boolean isGameOver() {
            return gameOver;
        }

        public boolean isVictory() {
            return victory;
        }
    }

    private final LevelManager levelManager;
    private final RoomItemTracker itemTracker;
    private final EventSink eventSink;
    private final float leverPullTime;
    private final float generatorRepairTime;

    public GameRoomObjectiveSystem(LevelManager levelManager, RoomItemTracker itemTracker, EventSink eventSink,
                                   float leverPullTime, float generatorRepairTime) {
        this.levelManager = levelManager;
        this.itemTracker = itemTracker;
        this.eventSink = eventSink;
        this.leverPullTime = leverPullTime;
        this.generatorRepairTime = generatorRepairTime;
    }

    public void updateLevers(float delta, Lever hostTarget, Lever guestTarget) {
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                lever.setProgress(0f);
                continue;
            }
            boolean active = lever == hostTarget || lever == guestTarget;
            if (active) {
                float next = lever.getProgress() + delta;
                if (next >= leverPullTime) {
                    lever.setActivated(true);
                    float x = lever.getPosition().x;
                    float y = lever.getPosition().y;
                    eventSink.sendSound(NetMessages.SoundType.DOOR, x, y);
                    eventSink.sendEcho(x, y, 12f, new Color(0.95f, 0.8f, 0.35f, 0.9f));
                    levelManager.alertEnemies(x, y, 12f);
                } else {
                    lever.setProgress(next);
                }
            } else {
                lever.setProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
    }

    public void updateGenerators(float delta, Generator hostTarget, Generator guestTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) {
                lockLinkedPressurePlates(generator);
                continue;
            }
            boolean repairing = generator == hostTarget || generator == guestTarget;
            if (repairing) {
                float next = generator.getRepairProgress() + delta;
                if (next >= generatorRepairTime) {
                    generator.setRepaired(true);
                    generator.resetRepairNoise();
                    eventSink.onGeneratorRepaired(generator == hostTarget ? 1 : 2);
                    lockLinkedPressurePlates(generator);
                } else {
                    generator.setRepairProgress(next);
                    emitRepairDangerPulse(generator, delta);
                }
            } else {
                generator.resetRepairNoise();
            }
        }

        levelManager.checkObjectiveCompletion();
        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
        }
    }

    public void updatePressurePlates(Player hostPlayer, Player guestPlayer) {
        if (levelManager.getPressurePlates().isEmpty()) {
            return;
        }
        ArrayList<com.badlogic.gdx.math.Vector2> playerPositions = new ArrayList<>();
        if (hostPlayer != null) {
            playerPositions.add(hostPlayer.getPosition());
        }
        if (guestPlayer != null) {
            playerPositions.add(guestPlayer.getPosition());
        }

        for (PressurePlate plate : levelManager.getPressurePlates()) {
            boolean changed = plate.update(playerPositions);
            // Match singleplayer behavior: stepping on a plate once permanently opens it
            // so remote plate-door setups do not behave differently in co-op.
            if (plate.isPressed() && !plate.isLockedOpen()) {
                plate.lockOpen();
                setPlateDoorOpen(plate, true);
                continue;
            }
            if (plate.isLockedOpen()) {
                setPlateDoorOpen(plate, true);
                continue;
            }
            if (changed) {
                setPlateDoorOpen(plate, plate.isPressed());
            }
        }
    }

    public void updateCollectiblesAndDoors(Player primaryPlayer, Player secondaryPlayer) {
        collectNearbyItems(primaryPlayer, secondaryPlayer);
        openNearbyDoors(primaryPlayer, secondaryPlayer);
    }

    public Outcome evaluateEndState(Player hostPlayer, Player guestPlayer, int currentLevelIndex,
                                    boolean currentGameOver, boolean currentVictory) {
        boolean nextGameOver = currentGameOver;
        boolean nextVictory = currentVictory;
        boolean hasGuest = guestPlayer != null;

        if (hostPlayer != null) {
            if (hasGuest) {
                if (hostPlayer.isDowned() && guestPlayer.isDowned()) {
                    nextGameOver = true;
                }
            } else if (hostPlayer.isDowned()) {
                nextGameOver = true;
            }
        }

        if (hostPlayer != null && levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
            boolean hostInExit = levelManager.getExitZone().overlapsPlayer(hostPlayer);
            boolean guestInExit = hasGuest && levelManager.getExitZone().overlapsPlayer(guestPlayer);
            if (hostInExit && !guestInExit) {
                levelManager.getExitZone().blockAdvance(hostPlayer);
            }
            if (guestInExit && !hostInExit) {
                levelManager.getExitZone().blockAdvance(guestPlayer);
            }
            if ((hasGuest && hostInExit && guestInExit) || (!hasGuest && hostInExit)) {
                if (GameLevelRegistry.hasNextLevel(currentLevelIndex)) {
                    eventSink.loadNextLevel();
                } else {
                    nextVictory = true;
                }
            }
        }

        return new Outcome(nextGameOver, nextVictory);
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) {
            return;
        }
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && levelManager.getExitZone().getBounds().contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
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

        if (!collector.collectItem(item)) {
            return false;
        }
        eventSink.sendSound(NetMessages.SoundType.COLLECT, collector.getPosition().x, collector.getPosition().y);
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
        if (door == null || !door.isKeycardControlled()) {
            return false;
        }
        if (player == null || !player.hasKeycard() || player.getPosition().dst(door.getCenter()) >= 1.5f) {
            return false;
        }
        door.open();
        eventSink.sendSound(NetMessages.SoundType.DOOR, player.getPosition().x, player.getPosition().y);
        return true;
    }

    private void lockLinkedPressurePlates(Generator generator) {
        if (generator.getPairingId() <= 0) {
            return;
        }
        openLinkedSoftwareDoors(generator);
        for (PressurePlate plate : levelManager.getPressurePlates()) {
            if (plate.getPairingId() == generator.getPairingId() && !plate.isLockedOpen()) {
                plate.lockOpen();
                setPlateDoorOpen(plate, true);
            }
        }
    }

    private void openLinkedSoftwareDoors(Generator generator) {
        Door nearestClosedSoftwareDoor = null;
        float nearestDistanceSquared = Float.MAX_VALUE;
        boolean openedMatchedDoor = false;
        for (Door door : levelManager.getDoors()) {
            if (!door.isSoftwareControlled() || door.isOpen()) {
                continue;
            }
            float distanceSquared = door.getCenter().dst2(generator.getPosition());
            if (distanceSquared < nearestDistanceSquared) {
                nearestDistanceSquared = distanceSquared;
                nearestClosedSoftwareDoor = door;
            }
            if (door.getPairingId() != generator.getPairingId()) {
                continue;
            }
            openSoftwareDoor(door);
            openedMatchedDoor = true;
        }
        if (!openedMatchedDoor && nearestClosedSoftwareDoor != null) {
            openSoftwareDoor(nearestClosedSoftwareDoor);
        }
    }

    private void openSoftwareDoor(Door door) {
        if (door == null || door.isOpen()) {
            return;
        }
        door.open();
        eventSink.sendSound(NetMessages.SoundType.DOOR, door.getCenter().x, door.getCenter().y);
    }

    private void emitRepairDangerPulse(Generator generator, float delta) {
        if (!generator.advanceRepairNoise(delta)) {
            return;
        }

        float x = generator.getPosition().x;
        float y = generator.getPosition().y;
        float radius = GameConfig.Generator.REPAIR_NOISE_RADIUS;
        eventSink.sendSound(NetMessages.SoundType.DYNAMO, x, y);
        eventSink.sendEcho(x, y, radius, new Color(1f, 0.55f, 0.18f, 0.92f));
        levelManager.alertEnemies(x, y, radius, GameConfig.Generator.REPAIR_NOISE_AGGRO_TIME);
    }

    private void setPlateDoorOpen(PressurePlate plate, boolean open) {
        for (Door door : levelManager.getPlateDoors()) {
            if (door.getPairingId() != plate.getPairingId()) {
                continue;
            }
            if (open && !door.isOpen()) {
                door.open();
                eventSink.sendSound(NetMessages.SoundType.DOOR, door.getCenter().x, door.getCenter().y);
            } else if (!open && door.isOpen()) {
                door.close();
                eventSink.sendSound(NetMessages.SoundType.DOOR, door.getCenter().x, door.getCenter().y);
            }
        }
    }
}
