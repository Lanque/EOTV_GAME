package ee.eotv.echoes.screens.replay;

import ee.eotv.echoes.entities.AntidoteStation;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.replay.ReplayData;
import ee.eotv.echoes.screens.menu.ReplayMenuScreen;
import ee.eotv.echoes.ui.render.WorldRenderer;
import ee.eotv.echoes.ui.theme.UiFontFactory;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

public class ReplayScreen implements Screen {
    private final Main game;
    private final ReplayData replayData;
    private final OrthographicCamera camera;
    private final LevelManager levelManager;
    private final WorldRenderer worldRenderer;
    private final Player player;
    private final BitmapFont overlayFont;
    private final Matrix4 overlayProjection = new Matrix4();

    private float playbackTime;
    private int frameIndex;
    private float playbackSpeed = 1f;
    private boolean paused;

    public ReplayScreen(Main game, ReplayData replayData) {
        this.game = game;
        this.replayData = replayData;
        this.camera = new OrthographicCamera();
        camera.setToOrtho(false, 40f, 30f);
        this.levelManager = new LevelManager(GameLevelRegistry.getAssetPath(replayData.levelIndex));
        this.worldRenderer = new WorldRenderer(game.getBatch(), levelManager);
        this.player = new Player(
            levelManager.getWorld(),
            levelManager.getRayHandler(),
            levelManager.getPlayerSpawnX(),
            levelManager.getPlayerSpawnY()
        );
        this.overlayFont = UiFontFactory.createUiFont(18);
        applyFrame(0);
    }

    @Override
    public void render(float delta) {
        handleInput();
        if (!paused) {
            playbackTime = Math.min(getDuration(), playbackTime + delta * playbackSpeed);
        }
        updateFrameIndex();
        applyFrame(frameIndex);
        worldRenderer.render(camera, player, null, null, false);

        overlayProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        game.getBatch().setProjectionMatrix(overlayProjection);
        game.getBatch().begin();
        overlayFont.setColor(Color.WHITE);
        overlayFont.draw(game.getBatch(), buildOverlayText(), 24f, Gdx.graphics.getHeight() - 24f);
        game.getBatch().end();
    }

    private void handleInput() {
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            game.setScreen(new ReplayMenuScreen(game));
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
            paused = !paused;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) {
            seek(playbackTime + 3f);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) {
            seek(playbackTime - 3f);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.UP)) {
            playbackSpeed = Math.min(4f, playbackSpeed + 0.25f);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.DOWN)) {
            playbackSpeed = Math.max(0.25f, playbackSpeed - 0.25f);
        }
    }

    private void seek(float targetTime) {
        playbackTime = MathUtils.clamp(targetTime, 0f, getDuration());
        updateFrameIndex();
        applyFrame(frameIndex);
    }

    private void updateFrameIndex() {
        int lastIndex = 0;
        for (int i = 0; i < replayData.frames.size(); i++) {
            if (replayData.frames.get(i).time > playbackTime) {
                break;
            }
            lastIndex = i;
        }
        frameIndex = lastIndex;
    }

    private void applyFrame(int index) {
        if (replayData.frames == null || replayData.frames.isEmpty()) {
            return;
        }
        ReplayData.Frame frame = replayData.frames.get(MathUtils.clamp(index, 0, replayData.frames.size() - 1));
        player.setNetworkState(
            frame.player.x,
            frame.player.y,
            frame.player.vx,
            frame.player.vy,
            frame.player.lightOn,
            frame.player.running,
            frame.player.moving,
            frame.player.stamina,
            frame.player.sanity,
            frame.player.ammo,
            frame.player.hasKeycard,
            frame.player.aimAngle,
            parseRole(frame.player.role),
            frame.player.downed,
            frame.player.flashlightCharge,
            frame.player.infiniteFlashlight,
            frame.player.hasSlingshot,
            frame.player.hasAntidote
        );

        int enemyCount = Math.min(levelManager.getEnemies().size(), frame.enemies.size());
        for (int i = 0; i < enemyCount; i++) {
            ReplayData.EnemyFrame enemyFrame = frame.enemies.get(i);
            Enemy enemy = levelManager.getEnemies().get(i);
            enemy.restoreState(
                enemyFrame.x,
                enemyFrame.y,
                enemyFrame.vx,
                enemyFrame.vy,
                enemyFrame.facingRight,
                enemyFrame.active,
                enemyFrame.chasing
            );
            if (enemy instanceof LabEnemy) {
                ((LabEnemy) enemy).setNetworkStunned(enemyFrame.stunned);
            }
        }
        int itemCount = Math.min(levelManager.getItems().size(), frame.items.size());
        for (int i = 0; i < itemCount; i++) {
            levelManager.getItems().get(i).setActive(frame.items.get(i).active);
        }
        int doorCount = Math.min(levelManager.getDoors().size(), frame.doors.size());
        for (int i = 0; i < doorCount; i++) {
            Door door = levelManager.getDoors().get(i);
            if (frame.doors.get(i).open) {
                door.open();
            } else {
                door.close();
            }
        }
        int generatorCount = Math.min(levelManager.getGenerators().size(), frame.generators.size());
        for (int i = 0; i < generatorCount; i++) {
            ReplayData.GeneratorFrame generatorFrame = frame.generators.get(i);
            Generator generator = levelManager.getGenerators().get(i);
            generator.setRepaired(generatorFrame.repaired);
            generator.setRepairProgress(generatorFrame.progress);
        }
        int leverCount = Math.min(levelManager.getLevers().size(), frame.levers.size());
        for (int i = 0; i < leverCount; i++) {
            ReplayData.LeverFrame leverFrame = frame.levers.get(i);
            Lever lever = levelManager.getLevers().get(i);
            lever.setActivated(leverFrame.activated);
            lever.setProgress(leverFrame.progress);
        }
        int plateCount = Math.min(levelManager.getSoundPlates().size(), frame.soundPlates.size());
        for (int i = 0; i < plateCount; i++) {
            SoundPlate soundPlate = levelManager.getSoundPlates().get(i);
            soundPlate.setActivated(frame.soundPlates.get(i).activated);
        }
        int pressurePlateCount = Math.min(levelManager.getPressurePlates().size(), frame.pressurePlates.size());
        for (int i = 0; i < pressurePlateCount; i++) {
            PressurePlate pressurePlate = levelManager.getPressurePlates().get(i);
            ReplayData.PressurePlateFrame pressurePlateFrame = frame.pressurePlates.get(i);
            pressurePlate.restoreState(pressurePlateFrame.pressed, pressurePlateFrame.lockedOpen);
        }
        int antidoteStationCount = Math.min(levelManager.getAntidoteStations().size(), frame.antidoteStations.size());
        for (int i = 0; i < antidoteStationCount; i++) {
            AntidoteStation antidoteStation = levelManager.getAntidoteStations().get(i);
            ReplayData.AntidoteStationFrame antidoteStationFrame = frame.antidoteStations.get(i);
            antidoteStation.restoreState(antidoteStationFrame.used, antidoteStationFrame.progress);
        }
        levelManager.setExitUnlocked(frame.exitUnlocked);
    }

    private Player.Role parseRole(String roleValue) {
        if (roleValue == null || roleValue.trim().isEmpty()) {
            return Player.Role.ALL;
        }
        try {
            return Player.Role.valueOf(roleValue);
        } catch (IllegalArgumentException ignored) {
            return Player.Role.ALL;
        }
    }

    private float getDuration() {
        return replayData == null ? 0f : replayData.duration;
    }

    private String buildOverlayText() {
        return String.format(
            "Replay  Level %d  %.1fs / %.1fs  Speed %.2fx  %s\nSpace pause  Left/Right seek  Up/Down speed  Esc back",
            replayData.levelIndex,
            playbackTime,
            getDuration(),
            playbackSpeed,
            paused ? "PAUSED" : "PLAYING"
        );
    }

    @Override public void resize(int width, int height) { }
    @Override public void show() { }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { }

    @Override
    public void dispose() {
        worldRenderer.dispose();
        player.dispose();
        levelManager.dispose();
        overlayFont.dispose();
    }
}
