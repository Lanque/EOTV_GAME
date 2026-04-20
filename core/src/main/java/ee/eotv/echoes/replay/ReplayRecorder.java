package ee.eotv.echoes.replay;

import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.world.level.LevelManager;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class ReplayRecorder {
    private static final float CAPTURE_INTERVAL = 1f / 30f;

    private final ReplayData replayData = new ReplayData();
    private int currentLevelIndex;
    private float elapsed;
    private float captureAccumulator;

    public ReplayRecorder(int levelIndex) {
        currentLevelIndex = levelIndex;
        replayData.levelIndex = levelIndex;
        replayData.recordedAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        replayData.replayName = "run-" +
            LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.ROOT));
    }

    public void update(float delta, LevelManager levelManager, Player player) {
        if (levelManager == null || player == null) {
            return;
        }
        elapsed += delta;
        captureAccumulator += delta;
        if (replayData.frames.isEmpty()) {
            captureAccumulator = 0f;
            captureFrame(levelManager, player, elapsed);
            return;
        }
        while (captureAccumulator >= CAPTURE_INTERVAL) {
            captureAccumulator -= CAPTURE_INTERVAL;
            captureFrame(levelManager, player, elapsed - captureAccumulator);
        }
    }

    public ReplayData finish(LevelManager levelManager, Player player, boolean victory, boolean gameOver) {
        if (levelManager != null && player != null) {
            if (replayData.frames.isEmpty() || replayData.frames.get(replayData.frames.size() - 1).time < elapsed) {
                captureFrame(levelManager, player, elapsed);
            }
        }
        replayData.duration = elapsed;
        replayData.victory = victory;
        replayData.gameOver = gameOver;
        return replayData;
    }

    public float getElapsedSeconds() {
        return elapsed;
    }

    public void transitionToLevel(int nextLevelIndex, LevelManager levelManager, Player player) {
        if (levelManager != null && player != null) {
            captureFrame(levelManager, player, elapsed);
        }
        currentLevelIndex = nextLevelIndex;
        captureAccumulator = 0f;
    }

    private void captureFrame(LevelManager levelManager, Player player, float time) {
        ReplayData.Frame frame = new ReplayData.Frame();
        frame.time = time;
        frame.levelIndex = currentLevelIndex;
        capturePlayer(frame.player, player);
        for (Enemy enemy : levelManager.getEnemies()) {
            ReplayData.EnemyFrame enemyFrame = new ReplayData.EnemyFrame();
            enemyFrame.x = enemy.getPosition().x;
            enemyFrame.y = enemy.getPosition().y;
            enemyFrame.vx = enemy.getVelocity().x;
            enemyFrame.vy = enemy.getVelocity().y;
            enemyFrame.facingRight = enemy.isFacingRight();
            enemyFrame.active = enemy.isActive();
            enemyFrame.chasing = enemy.isChasing();
            enemyFrame.stunned = enemy.isStunned();
            frame.enemies.add(enemyFrame);
        }
        for (Item item : levelManager.getItems()) {
            ReplayData.ItemFrame itemFrame = new ReplayData.ItemFrame();
            itemFrame.active = item.isActive();
            frame.items.add(itemFrame);
        }
        for (Door door : levelManager.getDoors()) {
            ReplayData.DoorFrame doorFrame = new ReplayData.DoorFrame();
            doorFrame.open = door.isOpen();
            frame.doors.add(doorFrame);
        }
        for (Generator generator : levelManager.getGenerators()) {
            ReplayData.GeneratorFrame generatorFrame = new ReplayData.GeneratorFrame();
            generatorFrame.repaired = generator.isRepaired();
            generatorFrame.progress = generator.getRepairProgress();
            frame.generators.add(generatorFrame);
        }
        for (Lever lever : levelManager.getLevers()) {
            ReplayData.LeverFrame leverFrame = new ReplayData.LeverFrame();
            leverFrame.activated = lever.isActivated();
            leverFrame.progress = lever.getProgress();
            frame.levers.add(leverFrame);
        }
        for (SoundPlate soundPlate : levelManager.getSoundPlates()) {
            ReplayData.SoundPlateFrame soundPlateFrame = new ReplayData.SoundPlateFrame();
            soundPlateFrame.activated = soundPlate.isActivated();
            frame.soundPlates.add(soundPlateFrame);
        }
        for (PressurePlate pressurePlate : levelManager.getPressurePlates()) {
            ReplayData.PressurePlateFrame pressurePlateFrame = new ReplayData.PressurePlateFrame();
            pressurePlateFrame.pressed = pressurePlate.isPressed();
            pressurePlateFrame.lockedOpen = pressurePlate.isLockedOpen();
            frame.pressurePlates.add(pressurePlateFrame);
        }
        for (AntidoteStation antidoteStation : levelManager.getAntidoteStations()) {
            ReplayData.AntidoteStationFrame antidoteStationFrame = new ReplayData.AntidoteStationFrame();
            antidoteStationFrame.used = antidoteStation.isUsed();
            antidoteStationFrame.progress = antidoteStation.getProgress();
            frame.antidoteStations.add(antidoteStationFrame);
        }
        frame.exitUnlocked = levelManager.isExitUnlocked();
        replayData.frames.add(frame);
    }

    private void capturePlayer(ReplayData.PlayerFrame out, Player player) {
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
        out.role = player.getRole().name();
        out.downed = player.isDowned();
        out.flashlightCharge = player.getFlashlightCharge();
        out.infiniteFlashlight = player.isInfiniteFlashlight();
        out.hasSlingshot = player.hasSlingshot;
        out.hasAntidote = player.hasAntidote;
    }
}
