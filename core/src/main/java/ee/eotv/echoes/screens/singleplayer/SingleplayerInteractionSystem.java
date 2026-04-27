package ee.eotv.echoes.screens.singleplayer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.EnemyAudioTracker;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.ui.overlay.InteractionPromptOverlay;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public final class SingleplayerInteractionSystem {
    private static final float ANTIDOTE_APPLY_TIME = 5f;
    private static final float ANTIDOTE_CRAFT_TIME = 10f;
    private static final float ANTIDOTE_RANGE = 1.2f;
    private static final float ENEMY_SCREAM_PULSE_RADIUS = 5.5f;
    private static final float ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE = 10f;
    private static final float ENEMY_SCREAM_ALERT_RADIUS = 6.5f;
    private static final float ENEMY_SCREAM_ALERT_DURATION = 2.75f;
    private static final float ENEMY_SCREAM_PULSE_DURATION = 5.95f;
    private static final float ENEMY_SCREAM_PULSE_INTERVAL = 0.7f;
    private static final float KEYCARD_DOOR_HINT_RANGE = 1.5f;
    private static final String KEYCARD_DOOR_HINT_TEXT = "This door needs a keycard";
    private static final float SOFTWARE_DOOR_HINT_RANGE = 1.5f;
    private static final String SOFTWARE_DOOR_HINT_TEXT =
        "Door interface offline. Awaiting software activation.";
    private static final float PLATE_DOOR_HINT_RANGE = 1.5f;
    private static final String PLATE_DOOR_HINT_TEXT =
        "The door mechanism seems linked to something on the floor...";

    public interface ExitHandler {
        void onExitReached();
    }

    public interface StatsSink {
        void onGeneratorRepaired();
        void onAntidoteUsed();
    }

    public static final class InteractionTargets {
        private final Lever leverTarget;
        private final Generator repairTarget;
        private final AntidoteStation stationTarget;
        private final LabEnemy antidoteTarget;

        public InteractionTargets(Lever leverTarget, Generator repairTarget, AntidoteStation stationTarget, LabEnemy antidoteTarget) {
            this.leverTarget = leverTarget;
            this.repairTarget = repairTarget;
            this.stationTarget = stationTarget;
            this.antidoteTarget = antidoteTarget;
        }

        public Lever getLeverTarget() {
            return leverTarget;
        }

        public Generator getRepairTarget() {
            return repairTarget;
        }

        public AntidoteStation getStationTarget() {
            return stationTarget;
        }

        public LabEnemy getAntidoteTarget() {
            return antidoteTarget;
        }

        public boolean hasBlockingInteraction() {
            return leverTarget != null || repairTarget != null || stationTarget != null || antidoteTarget != null;
        }
    }

    private final LevelManager levelManager;
    private final Player player;
    private final SoundManager soundManager;
    private final ExitHandler exitHandler;
    private final float generatorRepairTime;
    private final float generatorRepairRange;
    private final float leverPullTime;
    private final float leverInteractRange;
    private final EnemyAudioTracker enemyAudioTracker = new EnemyAudioTracker();
    private final Map<Enemy, Float> activeScreamPulseTimers = new IdentityHashMap<>();
    private final Map<Enemy, Float> activeScreamPulseIntervals = new IdentityHashMap<>();
    private final StatsSink statsSink;
    private float antidoteHoldTimer = 0f;

    public SingleplayerInteractionSystem(LevelManager levelManager, Player player, SoundManager soundManager,
                                         ExitHandler exitHandler, float generatorRepairTime, float generatorRepairRange,
                                         float leverPullTime, float leverInteractRange) {
        this(levelManager, player, soundManager, exitHandler, generatorRepairTime, generatorRepairRange,
            leverPullTime, leverInteractRange, null);
    }

    public SingleplayerInteractionSystem(LevelManager levelManager, Player player, SoundManager soundManager,
                                         ExitHandler exitHandler, float generatorRepairTime, float generatorRepairRange,
                                         float leverPullTime, float leverInteractRange, StatsSink statsSink) {
        this.levelManager = levelManager;
        this.player = player;
        this.soundManager = soundManager;
        this.exitHandler = exitHandler;
        this.generatorRepairTime = generatorRepairTime;
        this.generatorRepairRange = generatorRepairRange;
        this.leverPullTime = leverPullTime;
        this.leverInteractRange = leverInteractRange;
        this.statsSink = statsSink;
    }

    public InteractionTargets resolveTargets(boolean holdRepair) {
        LabEnemy antidoteTarget = (!player.isDowned() && holdRepair) ? findStunnedLabEnemy() : null;
        AntidoteStation stationTarget =
            (!player.isDowned() && holdRepair && antidoteTarget == null) ? findAntidoteStationTarget() : null;
        Lever leverTarget = (!player.isDowned() && holdRepair && antidoteTarget == null && stationTarget == null) ? findLeverTarget() : null;
        Generator repairTarget =
            (!player.isDowned() && holdRepair && antidoteTarget == null && stationTarget == null && leverTarget == null)
                ? findRepairTarget() : null;
        return new InteractionTargets(leverTarget, repairTarget, stationTarget, antidoteTarget);
    }

    public void updateWorld(float delta, InteractionTargets targets) {
        updateEnemies(delta);
        updateCollectibles();
        updateDoors();
        updateLevers(delta, targets.getLeverTarget());
        updateGenerators(delta, targets.getRepairTarget());
        updatePressurePlates();
        updateAntidoteStations(delta, targets.getStationTarget());
        updateAntidote(delta, targets.getAntidoteTarget());
        handleExitOverlap();
    }

    public void renderInteractionPrompt(InteractionPromptOverlay overlay, boolean paused, boolean victory,
                                        boolean gameOver, boolean developerMenuVisible, boolean holdingRepair,
                                        OrthographicCamera worldCamera) {
        if (paused || victory || gameOver || developerMenuVisible || player.isDowned()) {
            return;
        }

        LabEnemy antidoteTarget = findStunnedLabEnemy();
        if (antidoteTarget != null) {
            float progress = Math.min(antidoteHoldTimer / ANTIDOTE_APPLY_TIME, 1f);
            overlay.renderPrompt(
                holdingRepair ? "Hold E to apply antidote" : "Press E to apply antidote",
                progress,
                true,
                new Color(0.35f, 0.95f, 0.45f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        AntidoteStation stationTarget = findAntidoteStationTarget();
        if (stationTarget != null) {
            float progress = Math.min(stationTarget.getProgress() / ANTIDOTE_CRAFT_TIME, 1f);
            overlay.renderPrompt(
                holdingRepair ? "Hold E to craft antidote" : "Press E to craft antidote",
                progress,
                true,
                new Color(0.55f, 0.85f, 1f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Lever leverTarget = findLeverTarget();
        if (leverTarget != null && !leverTarget.isActivated()) {
            String text = holdingRepair ? "Hold E to pull lever" : "Press E to pull lever";
            float progress = Math.min(leverTarget.getProgress() / leverPullTime, 1f);
            overlay.renderPrompt(text, progress, true, new Color(0.9f, 0.72f, 0.24f, 0.95f), 0.17f, 0.135f);
            return;
        }

        Door blockedKeycardDoor = findBlockedKeycardDoorHintTarget();
        if (blockedKeycardDoor != null) {
            overlay.renderPrompt(
                KEYCARD_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.95f, 0.85f, 0.35f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Door blockedSoftwareDoor = findBlockedSoftwareDoorHintTarget();
        if (blockedSoftwareDoor != null) {
            overlay.renderPrompt(
                SOFTWARE_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.55f, 0.8f, 0.95f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Door blockedPlateDoor = findBlockedPlateDoorHintTarget();
        if (blockedPlateDoor != null) {
            overlay.renderPrompt(
                PLATE_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.72f, 0.82f, 0.95f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Generator target = findRepairTarget();
        if (target == null || target.isRepaired()) {
            return;
        }

        String text = holdingRepair ? "Hold E to repair" : "Press E to repair";
        float progress = Math.min(target.getRepairProgress() / generatorRepairTime, 1f);
        overlay.renderPrompt(text, progress, true, new Color(0.2f, 0.8f, 0.3f, 0.9f), 0.17f, 0.135f);
    }

    private Generator findRepairTarget() {
        return GameplayRules.findRepairTarget(player, levelManager.getInteractiveRepairTargets(), generatorRepairRange);
    }

    private Lever findLeverTarget() {
        return GameplayRules.findLeverTarget(player, levelManager.getLevers(), leverInteractRange);
    }

    private LabEnemy findStunnedLabEnemy() {
        if (!player.hasAntidote) {
            return null;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            return null;
        }
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!(enemy instanceof LabEnemy) || !enemy.isActive()) {
                continue;
            }
            LabEnemy labEnemy = (LabEnemy) enemy;
            if (labEnemy.isStunned() && player.getPosition().dst(labEnemy.getPosition()) <= ANTIDOTE_RANGE) {
                return labEnemy;
            }
        }
        return null;
    }

    private AntidoteStation findAntidoteStationTarget() {
        if (player.hasAntidote) {
            return null;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            return null;
        }
        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (station.isAvailable() && player.getPosition().dst(station.getPosition()) <= ANTIDOTE_RANGE) {
                return station;
            }
        }
        return null;
    }

    private Door findBlockedKeycardDoorHintTarget() {
        if (player.hasKeycard()) {
            return null;
        }
        for (Door door : levelManager.getDoors()) {
            if (door.isOpen() || !door.isKeycardControlled()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) <= KEYCARD_DOOR_HINT_RANGE) {
                return door;
            }
        }
        return null;
    }

    private Door findBlockedSoftwareDoorHintTarget() {
        for (Door door : levelManager.getDoors()) {
            if (door.isOpen() || !door.isSoftwareControlled()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) > SOFTWARE_DOOR_HINT_RANGE) {
                continue;
            }
            if (isSoftwareDoorActivated(door)) {
                continue;
            }
            return door;
        }
        return null;
    }

    private boolean isSoftwareDoorActivated(Door door) {
        if (door == null || !door.isSoftwareControlled() || door.getPairingId() <= 0) {
            return false;
        }
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.getPairingId() == door.getPairingId() && generator.isRepaired()) {
                return true;
            }
        }
        return false;
    }

    private Door findBlockedPlateDoorHintTarget() {
        for (Door door : levelManager.getPlateDoors()) {
            if (door.isOpen() || !door.isPaired()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) > PLATE_DOOR_HINT_RANGE) {
                continue;
            }
            if (isPlateDoorCurrentlyUnlocking(door.getPairingId())) {
                continue;
            }
            return door;
        }
        return null;
    }

    private boolean isPlateDoorCurrentlyUnlocking(int pairingId) {
        for (PressurePlate plate : levelManager.getPressurePlates()) {
            if (plate.getPairingId() == pairingId && (plate.isPressed() || plate.isLockedOpen())) {
                return true;
            }
        }
        return false;
    }

    private void updateEnemies(float delta) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            enemy.update(player, delta);
        }
        updateScreamPulses(delta);
        enemyAudioTracker.update(levelManager.getEnemies(), delta, new EnemyAudioTracker.Sink() {
            @Override
            public void onGrowl(Enemy enemy) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                boolean occluded = isOccludedFromPlayer(x, y);
                soundManager.playEnemyGrowlAt(
                    x,
                    y,
                    player.getPosition().x,
                    player.getPosition().y,
                    occluded ? 0.07f : 0.16f,
                    occluded ? 4f : 7f
                );
            }

            @Override
            public void onReact(Enemy enemy) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                boolean occluded = isOccludedFromPlayer(x, y);
                soundManager.playEnemyScreamAt(
                    x,
                    y,
                    player.getPosition().x,
                    player.getPosition().y,
                    occluded ? 0.24f : 0.62f,
                    occluded ? 6.5f : 10f
                );
                triggerScreamPulse(enemy, x, y);
                levelManager.alertEnemiesSilently(x, y, ENEMY_SCREAM_ALERT_RADIUS, ENEMY_SCREAM_ALERT_DURATION, enemy);
            }
        });
    }

    private void updateScreamPulses(float delta) {
        if (activeScreamPulseTimers.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<Enemy, Float>> iterator = activeScreamPulseTimers.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Enemy, Float> entry = iterator.next();
            Enemy enemy = entry.getKey();
            if (enemy == null || !enemy.isActive()) {
                iterator.remove();
                activeScreamPulseIntervals.remove(enemy);
                continue;
            }

            float remaining = entry.getValue() - Math.max(0f, delta);
            float interval = activeScreamPulseIntervals.getOrDefault(enemy, 0f) - Math.max(0f, delta);
            if (interval <= 0f) {
                float x = enemy.getPosition().x;
                float y = enemy.getPosition().y;
                if (shouldRenderEnemyScreamPulse(x, y)) {
                    levelManager.addEcho(x, y, ENEMY_SCREAM_PULSE_RADIUS, new Color(0.95f, 0.18f, 0.18f, 0.85f));
                }
                interval += ENEMY_SCREAM_PULSE_INTERVAL;
            }

            if (remaining <= 0f) {
                iterator.remove();
                activeScreamPulseIntervals.remove(enemy);
            } else {
                entry.setValue(remaining);
                activeScreamPulseIntervals.put(enemy, interval);
            }
        }
    }

    private void triggerScreamPulse(Enemy enemy, float x, float y) {
        if (enemy == null) {
            return;
        }
        activeScreamPulseTimers.put(enemy, ENEMY_SCREAM_PULSE_DURATION);
        activeScreamPulseIntervals.put(enemy, ENEMY_SCREAM_PULSE_INTERVAL);
        if (shouldRenderEnemyScreamPulse(x, y)) {
            levelManager.addEcho(x, y, ENEMY_SCREAM_PULSE_RADIUS, new Color(0.95f, 0.18f, 0.18f, 0.85f));
        }
    }

    private boolean isOccludedFromPlayer(float x, float y) {
        return !levelManager.isNavigationLineClear(new Vector2(x, y), player.getPosition(), 0.2f);
    }

    private boolean shouldRenderEnemyScreamPulse(float x, float y) {
        if (player == null || levelManager == null) {
            return false;
        }
        if (player.getPosition().dst2(x, y)
            > ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE * ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE) {
            return false;
        }
        return !isOccludedFromPlayer(x, y);
    }

    private void updateCollectibles() {
        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (!item.isActive()) {
                continue;
            }
            if (player.getPosition().dst(item.getPosition()) < 0.8f && player.collectItem(item)) {
                soundManager.playCollectAt(item.getPosition().x, item.getPosition().y,
                    player.getPosition().x, player.getPosition().y, 0.7f, 9f);
                item.collect();
                itemIter.remove();
            }
        }
    }

    private void updateDoors() {
        for (Door door : levelManager.getDoors()) {
            if (!door.isKeycardControlled()) {
                continue;
            }
            if (!door.isOpen() && player.getPosition().dst(door.getCenter()) < 1.5f && player.hasKeycard()) {
                door.open();
                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                    player.getPosition().x, player.getPosition().y, 1.0f, 16f);
            }
        }
    }

    private void updateLevers(float delta, Lever leverTarget) {
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                lever.setProgress(0f);
                continue;
            }
            if (lever == leverTarget) {
                float next = lever.getProgress() + delta;
                if (next >= leverPullTime) {
                    lever.setActivated(true);
                    soundManager.playDoorAt(lever.getPosition().x, lever.getPosition().y,
                        player.getPosition().x, player.getPosition().y, 0.85f, 16f);
                    levelManager.addEcho(lever.getPosition().x, lever.getPosition().y, 12f, new Color(0.95f, 0.8f, 0.35f, 0.9f));
                    levelManager.alertEnemies(lever.getPosition().x, lever.getPosition().y, 12f);
                } else {
                    lever.setProgress(next);
                }
            } else {
                lever.setProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
    }

    private void updateGenerators(float delta, Generator repairTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) {
                lockLinkedPressurePlates(generator);
                continue;
            }
            if (generator == repairTarget) {
                float next = generator.getRepairProgress() + delta;
                if (next >= generatorRepairTime) {
                    generator.setRepaired(true);
                    generator.resetRepairNoise();
                    if (statsSink != null) {
                        statsSink.onGeneratorRepaired();
                    }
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

    private void lockLinkedPressurePlates(Generator generator) {
        if (generator.getPairingId() <= 0) {
            return;
        }
        openLinkedSoftwareDoors(generator);
        for (PressurePlate plate : levelManager.getPressurePlates()) {
            if (plate.getPairingId() == generator.getPairingId() && !plate.isLockedOpen()) {
                plate.lockOpen();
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
        soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
            player.getPosition().x, player.getPosition().y, 0.85f, 16f);
    }

    private void updatePressurePlates() {
        if (levelManager.getPressurePlates().isEmpty()) {
            return;
        }
        ArrayList<Vector2> positions = new ArrayList<>();
        positions.add(player.getPosition());
        for (PressurePlate plate : levelManager.getPressurePlates()) {
            plate.update(positions);
            // In singleplayer, stepping on a plate must permanently unlock its door,
            // otherwise remote plate-door setups become impossible to solve alone.
            if (plate.isPressed() && !plate.isLockedOpen()) {
                plate.lockOpen();
            }
            if (plate.isLockedOpen()) {
                openPlateDoor(plate);
                continue;
            }
            if (plate.isPressed()) {
                openPlateDoor(plate);
            } else {
                closePlateDoor(plate);
            }
        }
    }

    private void openPlateDoor(PressurePlate plate) {
        for (Door door : levelManager.getPlateDoors()) {
            if (door.getPairingId() == plate.getPairingId() && !door.isOpen()) {
                door.open();
                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                    player.getPosition().x, player.getPosition().y, 0.85f, 16f);
            }
        }
    }

    private void closePlateDoor(PressurePlate plate) {
        for (Door door : levelManager.getPlateDoors()) {
            if (door.getPairingId() == plate.getPairingId() && door.isOpen()) {
                door.close();
                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                    player.getPosition().x, player.getPosition().y, 0.6f, 16f);
            }
        }
    }

    private void updateAntidote(float delta, LabEnemy antidoteTarget) {
        if (antidoteTarget == null) {
            antidoteHoldTimer = 0f;
            return;
        }
        antidoteHoldTimer += delta;
        if (antidoteHoldTimer < ANTIDOTE_APPLY_TIME) {
            return;
        }
        if (player.tryApplyAntidote(antidoteTarget)) {
            if (statsSink != null) {
                statsSink.onAntidoteUsed();
            }
            levelManager.addEcho(antidoteTarget.getPosition().x, antidoteTarget.getPosition().y,
                8f, new Color(0.4f, 1f, 0.6f, 0.9f));
            soundManager.playCollectAt(antidoteTarget.getPosition().x, antidoteTarget.getPosition().y,
                player.getPosition().x, player.getPosition().y, 0.9f, 12f);
            levelManager.checkObjectiveCompletion();
        }
        antidoteHoldTimer = 0f;
    }

    private void updateAntidoteStations(float delta, AntidoteStation stationTarget) {
        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (!station.isAvailable()) {
                continue;
            }
            if (station == stationTarget) {
                float next = station.getProgress() + delta;
                if (next >= ANTIDOTE_CRAFT_TIME) {
                    player.hasAntidote = true;
                    station.markUsed();
                    soundManager.playCollectAt(station.getPosition().x, station.getPosition().y,
                        player.getPosition().x, player.getPosition().y, 0.8f, 12f);
                } else {
                    station.setProgress(next);
                }
            } else {
                station.setProgress(0f);
            }
        }
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) {
            return;
        }
        Rectangle bounds = levelManager.getExitZone().getBounds();
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && bounds.contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
    }

    private void handleExitOverlap() {
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().overlapsPlayer(player)) {
            exitHandler.onExitReached();
        }
    }

    private void emitRepairDangerPulse(Generator generator, float delta) {
        if (!generator.advanceRepairNoise(delta)) {
            return;
        }

        float x = generator.getPosition().x;
        float y = generator.getPosition().y;
        float listenerX = player.getPosition().x;
        float listenerY = player.getPosition().y;
        float radius = GameConfig.Generator.REPAIR_NOISE_RADIUS;
        soundManager.playDynamoAt(x, y, listenerX, listenerY, 0.8f, radius + 4f);
        levelManager.addEcho(x, y, radius, new Color(1f, 0.55f, 0.18f, 0.92f));
        levelManager.alertEnemies(x, y, radius, GameConfig.Generator.REPAIR_NOISE_AGGRO_TIME);
    }
}
