package ee.eotv.echoes.screens.replay;

import ee.eotv.echoes.entities.AntidoteStation;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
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
    private static final float TIMELINE_EVENT_SNAP_SECONDS = 1.25f;

    private final Main game;
    private final ReplayData replayData;
    private final OrthographicCamera camera;
    private LevelManager levelManager;
    private WorldRenderer worldRenderer;
    private Player player;
    private final BitmapFont overlayFont;
    private final GlyphLayout overlayGlyphLayout = new GlyphLayout();
    private final Matrix4 overlayProjection = new Matrix4();
    private final ShapeRenderer overlayRenderer = new ShapeRenderer();

    private float playbackTime;
    private int frameIndex;
    private float playbackSpeed = 1f;
    private boolean paused;
    private boolean draggingTimeline;

    private static final Color LEVEL_MARKER_COLOR = new Color(0.95f, 0.82f, 0.36f, 1f);
    private static final Color DOWNED_MARKER_COLOR = new Color(0.92f, 0.38f, 0.38f, 1f);
    private static final Color GAME_OVER_MARKER_COLOR = new Color(0.88f, 0.18f, 0.18f, 1f);
    private static final Color VICTORY_MARKER_COLOR = new Color(0.28f, 0.92f, 0.42f, 1f);

    private static final class TimelineEventInfo {
        private final float time;
        private final String label;

        private TimelineEventInfo(float time, String label) {
            this.time = time;
            this.label = label;
        }
    }

    public ReplayScreen(Main game, ReplayData replayData) {
        this.game = game;
        this.replayData = replayData;
        this.camera = new OrthographicCamera();
        camera.setToOrtho(false, 40f, 30f);
        this.overlayFont = UiFontFactory.createUiFont(18);
        loadLevel(getFrameLevelIndex(getFrame(0)));
        applyFrame(0);
    }

    @Override
    public void render(float delta) {
        handleInput();
        updateTimelineDrag();
        if (!paused) {
            playbackTime = Math.min(getDuration(), playbackTime + delta * playbackSpeed);
        }
        updateFrameIndex();
        applyFrame(frameIndex);
        worldRenderer.render(camera, player, null, null, false);

        overlayProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        renderTimeline();
        game.getBatch().setProjectionMatrix(overlayProjection);
        game.getBatch().begin();
        overlayFont.setColor(Color.WHITE);
        overlayFont.draw(game.getBatch(), buildOverlayText(), 24f, Gdx.graphics.getHeight() - 24f);
        renderTimelineLegendLabels();
        renderTimelineHoverInfo();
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

    private void updateTimelineDrag() {
        Rectangle timelineBounds = getTimelineBounds();
        float mouseX = Gdx.input.getX();
        float mouseY = Gdx.graphics.getHeight() - Gdx.input.getY();

        if (Gdx.input.justTouched() && timelineBounds.contains(mouseX, mouseY)) {
            draggingTimeline = true;
            scrubTimeline(mouseX, timelineBounds);
        }

        if (draggingTimeline) {
            if (Gdx.input.isButtonPressed(Input.Buttons.LEFT)) {
                scrubTimeline(mouseX, timelineBounds);
            } else {
                draggingTimeline = false;
            }
        }
    }

    private void seek(float targetTime) {
        playbackTime = MathUtils.clamp(targetTime, 0f, getDuration());
        updateFrameIndex();
        applyFrame(frameIndex);
    }

    private void scrubTimeline(float mouseX, Rectangle timelineBounds) {
        float alpha = timelineBounds.width <= 0f
            ? 0f
            : MathUtils.clamp((mouseX - timelineBounds.x) / timelineBounds.width, 0f, 1f);
        seek(getDuration() * alpha);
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
        ReplayData.Frame frame = getFrame(index);
        if (frame == null) {
            return;
        }
        ReplayData.Frame nextFrame = getFrame(index + 1);
        int frameLevelIndex = getFrameLevelIndex(frame);
        if (levelManager == null || levelManager.getLevelIndex() != frameLevelIndex) {
            loadLevel(frameLevelIndex);
        }
        float interpolationAlpha = computeInterpolationAlpha(frame, nextFrame);
        ReplayData.PlayerFrame nextPlayerFrame = canInterpolate(frame, nextFrame) ? nextFrame.player : null;
        player.setNetworkState(
            interpolate(frame.player.x, nextPlayerFrame == null ? frame.player.x : nextPlayerFrame.x, interpolationAlpha),
            interpolate(frame.player.y, nextPlayerFrame == null ? frame.player.y : nextPlayerFrame.y, interpolationAlpha),
            interpolate(frame.player.vx, nextPlayerFrame == null ? frame.player.vx : nextPlayerFrame.vx, interpolationAlpha),
            interpolate(frame.player.vy, nextPlayerFrame == null ? frame.player.vy : nextPlayerFrame.vy, interpolationAlpha),
            frame.player.lightOn,
            frame.player.running,
            frame.player.moving,
            interpolate(frame.player.stamina, nextPlayerFrame == null ? frame.player.stamina : nextPlayerFrame.stamina, interpolationAlpha),
            interpolate(frame.player.sanity, nextPlayerFrame == null ? frame.player.sanity : nextPlayerFrame.sanity, interpolationAlpha),
            frame.player.ammo,
            frame.player.hasKeycard,
            interpolateAngle(frame.player.aimAngle, nextPlayerFrame == null ? frame.player.aimAngle : nextPlayerFrame.aimAngle, interpolationAlpha),
            parseRole(frame.player.role),
            frame.player.downed,
            interpolate(
                frame.player.flashlightCharge,
                nextPlayerFrame == null ? frame.player.flashlightCharge : nextPlayerFrame.flashlightCharge,
                interpolationAlpha
            ),
            frame.player.infiniteFlashlight,
            frame.player.hasSlingshot,
            frame.player.hasAntidote
        );

        int enemyCount = Math.min(levelManager.getEnemies().size(), frame.enemies.size());
        for (int i = 0; i < enemyCount; i++) {
            ReplayData.EnemyFrame enemyFrame = frame.enemies.get(i);
            ReplayData.EnemyFrame nextEnemyFrame = getNextEnemyFrame(nextFrame, i);
            Enemy enemy = levelManager.getEnemies().get(i);
            boolean interpolateEnemy = canInterpolateEnemy(frame, nextFrame, enemyFrame, nextEnemyFrame);
            enemy.restoreState(
                interpolate(enemyFrame.x, interpolateEnemy ? nextEnemyFrame.x : enemyFrame.x, interpolationAlpha),
                interpolate(enemyFrame.y, interpolateEnemy ? nextEnemyFrame.y : enemyFrame.y, interpolationAlpha),
                interpolate(enemyFrame.vx, interpolateEnemy ? nextEnemyFrame.vx : enemyFrame.vx, interpolationAlpha),
                interpolate(enemyFrame.vy, interpolateEnemy ? nextEnemyFrame.vy : enemyFrame.vy, interpolationAlpha),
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

    private ReplayData.Frame getFrame(int index) {
        if (replayData.frames == null || replayData.frames.isEmpty()) {
            return null;
        }
        return replayData.frames.get(MathUtils.clamp(index, 0, replayData.frames.size() - 1));
    }

    private ReplayData.EnemyFrame getNextEnemyFrame(ReplayData.Frame frame, int index) {
        if (frame == null || frame.enemies == null || index < 0 || index >= frame.enemies.size()) {
            return null;
        }
        return frame.enemies.get(index);
    }

    private int getFrameLevelIndex(ReplayData.Frame frame) {
        if (frame == null || frame.levelIndex <= 0) {
            return replayData.levelIndex;
        }
        return frame.levelIndex;
    }

    private void loadLevel(int levelIndex) {
        if (worldRenderer != null) {
            worldRenderer.dispose();
        }
        if (player != null) {
            player.dispose();
        }
        if (levelManager != null) {
            levelManager.dispose();
        }
        levelManager = new LevelManager(GameLevelRegistry.getAssetPath(levelIndex));
        worldRenderer = new WorldRenderer(game.getBatch(), levelManager);
        player = new Player(
            levelManager.getWorld(),
            levelManager.getRayHandler(),
            levelManager.getPlayerSpawnX(),
            levelManager.getPlayerSpawnY()
        );
    }

    private float computeInterpolationAlpha(ReplayData.Frame frame, ReplayData.Frame nextFrame) {
        if (!canInterpolate(frame, nextFrame)) {
            return 0f;
        }
        float span = nextFrame.time - frame.time;
        if (span <= 0f) {
            return 0f;
        }
        return MathUtils.clamp((playbackTime - frame.time) / span, 0f, 1f);
    }

    private boolean canInterpolate(ReplayData.Frame currentFrame, ReplayData.Frame nextFrame) {
        return currentFrame != null
            && nextFrame != null
            && getFrameLevelIndex(currentFrame) == getFrameLevelIndex(nextFrame)
            && nextFrame.time > currentFrame.time;
    }

    private boolean canInterpolateEnemy(ReplayData.Frame currentFrame, ReplayData.Frame nextFrame,
                                        ReplayData.EnemyFrame currentEnemy, ReplayData.EnemyFrame nextEnemy) {
        return canInterpolate(currentFrame, nextFrame)
            && currentEnemy != null
            && nextEnemy != null
            && currentEnemy.active
            && nextEnemy.active
            && currentEnemy.chasing == nextEnemy.chasing
            && currentEnemy.stunned == nextEnemy.stunned;
    }

    private float interpolate(float from, float to, float alpha) {
        return MathUtils.lerp(from, to, alpha);
    }

    private float interpolateAngle(float from, float to, float alpha) {
        return MathUtils.lerpAngleDeg(from, to, alpha);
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

    private Rectangle getTimelineBounds() {
        float width = Math.min(720f, Gdx.graphics.getWidth() - 80f);
        float height = 16f;
        float x = (Gdx.graphics.getWidth() - width) * 0.5f;
        float y = 28f;
        return new Rectangle(x, y, width, height);
    }

    private void renderTimeline() {
        Rectangle timelineBounds = getTimelineBounds();
        float progress = getDuration() <= 0f ? 0f : MathUtils.clamp(playbackTime / getDuration(), 0f, 1f);
        float knobCenterX = timelineBounds.x + timelineBounds.width * progress;
        float knobRadius = 9f;

        overlayRenderer.setProjectionMatrix(overlayProjection);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.08f, 0.09f, 0.12f, 0.82f);
        overlayRenderer.rect(timelineBounds.x, timelineBounds.y, timelineBounds.width, timelineBounds.height);
        overlayRenderer.setColor(0.34f, 0.75f, 0.92f, 0.95f);
        overlayRenderer.rect(timelineBounds.x, timelineBounds.y, timelineBounds.width * progress, timelineBounds.height);
        renderTimelineMarkers(timelineBounds);
        overlayRenderer.setColor(0.92f, 0.95f, 0.98f, 1f);
        overlayRenderer.circle(knobCenterX, timelineBounds.y + timelineBounds.height * 0.5f, knobRadius, 24);
        renderTimelineLegendSwatches(timelineBounds);
        overlayRenderer.end();
    }

    private void renderTimelineLegendSwatches(Rectangle timelineBounds) {
        float panelWidth = 412f;
        float panelHeight = 30f;
        float panelX = timelineBounds.x + timelineBounds.width - panelWidth;
        float panelY = timelineBounds.y + timelineBounds.height + 12f;
        float swatchY = panelY + 8f;
        float swatchSize = 14f;

        overlayRenderer.setColor(0.08f, 0.09f, 0.12f, 0.82f);
        overlayRenderer.rect(panelX, panelY, panelWidth, panelHeight);

        drawLegendSwatch(panelX + 12f, swatchY, swatchSize, LEVEL_MARKER_COLOR);
        drawLegendSwatch(panelX + 118f, swatchY, swatchSize, DOWNED_MARKER_COLOR);
        drawLegendSwatch(panelX + 220f, swatchY, swatchSize, GAME_OVER_MARKER_COLOR);
        drawLegendSwatch(panelX + 332f, swatchY, swatchSize, VICTORY_MARKER_COLOR);
    }

    private void drawLegendSwatch(float x, float y, float size, Color color) {
        overlayRenderer.setColor(color);
        overlayRenderer.rect(x, y, size, size);
    }

    private void renderTimelineLegendLabels() {
        Rectangle timelineBounds = getTimelineBounds();
        float panelWidth = 412f;
        float panelX = timelineBounds.x + timelineBounds.width - panelWidth;
        float labelY = timelineBounds.y + timelineBounds.height + 33f;

        overlayFont.setColor(Color.WHITE);
        overlayFont.draw(game.getBatch(), "Level", panelX + 32f, labelY);
        overlayFont.draw(game.getBatch(), "Downed", panelX + 138f, labelY);
        overlayFont.draw(game.getBatch(), "Game Over", panelX + 240f, labelY);
        overlayFont.draw(game.getBatch(), "Victory", panelX + 352f, labelY);
        overlayFont.setColor(Color.WHITE);
    }

    private void renderTimelineHoverInfo() {
        Rectangle timelineBounds = getTimelineBounds();
        if (draggingTimeline || timelineBounds.contains(Gdx.input.getX(), Gdx.graphics.getHeight() - Gdx.input.getY())) {
            float hoverTime = getTimelineHoverTime(timelineBounds);
            String infoText = buildTimelineInfoText(hoverTime);
            overlayGlyphLayout.setText(overlayFont, infoText);
            float boxWidth = Math.max(180f, overlayGlyphLayout.width + 20f);
            float boxHeight = 28f;
            float boxX = MathUtils.clamp(
                Gdx.input.getX() - boxWidth * 0.5f,
                16f,
                Gdx.graphics.getWidth() - boxWidth - 16f
            );
            float boxY = timelineBounds.y + timelineBounds.height + 50f;

            game.getBatch().end();
            overlayRenderer.setProjectionMatrix(overlayProjection);
            overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
            overlayRenderer.setColor(0.08f, 0.09f, 0.12f, 0.9f);
            overlayRenderer.rect(boxX, boxY, boxWidth, boxHeight);
            overlayRenderer.end();
            game.getBatch().begin();

            overlayFont.setColor(Color.WHITE);
            overlayFont.draw(game.getBatch(), infoText, boxX + 10f, boxY + 20f);
        }
    }

    private float getTimelineHoverTime(Rectangle timelineBounds) {
        float mouseX = MathUtils.clamp(Gdx.input.getX(), timelineBounds.x, timelineBounds.x + timelineBounds.width);
        if (timelineBounds.width <= 0f) {
            return playbackTime;
        }
        float alpha = (mouseX - timelineBounds.x) / timelineBounds.width;
        return getDuration() * MathUtils.clamp(alpha, 0f, 1f);
    }

    private String buildTimelineInfoText(float hoverTime) {
        TimelineEventInfo nearestEvent = findNearestTimelineEvent(hoverTime);
        if (nearestEvent == null) {
            return formatTime(hoverTime);
        }
        return formatTime(hoverTime) + " | " + nearestEvent.label;
    }

    private TimelineEventInfo findNearestTimelineEvent(float targetTime) {
        TimelineEventInfo nearest = null;
        float nearestDelta = TIMELINE_EVENT_SNAP_SECONDS;
        ReplayData.Frame previousFrame = null;
        for (int i = 0; i < replayData.frames.size(); i++) {
            ReplayData.Frame frame = replayData.frames.get(i);
            if (frame == null) {
                continue;
            }
            if (previousFrame != null) {
                if (getFrameLevelIndex(previousFrame) != getFrameLevelIndex(frame)) {
                    nearest = pickNearestEvent(
                        nearest,
                        nearestDelta,
                        targetTime,
                        frame.time,
                        "Level " + getFrameLevelIndex(frame)
                    );
                    nearestDelta = nearest == null ? nearestDelta : Math.abs(nearest.time - targetTime);
                }
                if (!previousFrame.player.downed && frame.player.downed) {
                    nearest = pickNearestEvent(nearest, nearestDelta, targetTime, frame.time, "Player Downed");
                    nearestDelta = nearest == null ? nearestDelta : Math.abs(nearest.time - targetTime);
                }
            }
            previousFrame = frame;
        }

        if (replayData.gameOver) {
            nearest = pickNearestEvent(nearest, nearestDelta, targetTime, getDuration(), "Game Over");
            nearestDelta = nearest == null ? nearestDelta : Math.abs(nearest.time - targetTime);
        } else if (replayData.victory) {
            nearest = pickNearestEvent(nearest, nearestDelta, targetTime, getDuration(), "Victory");
        }
        return nearest;
    }

    private TimelineEventInfo pickNearestEvent(TimelineEventInfo currentNearest, float currentDelta,
                                               float targetTime, float eventTime, String label) {
        float delta = Math.abs(eventTime - targetTime);
        if (delta > TIMELINE_EVENT_SNAP_SECONDS || delta >= currentDelta) {
            return currentNearest;
        }
        return new TimelineEventInfo(eventTime, label);
    }

    private String formatTime(float timeSeconds) {
        int totalSeconds = Math.max(0, Math.round(timeSeconds));
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    private void renderTimelineMarkers(Rectangle timelineBounds) {
        ReplayData.Frame previousFrame = null;
        for (int i = 0; i < replayData.frames.size(); i++) {
            ReplayData.Frame frame = replayData.frames.get(i);
            if (frame == null) {
                continue;
            }
            if (previousFrame != null) {
                if (getFrameLevelIndex(previousFrame) != getFrameLevelIndex(frame)) {
                    drawTimelineMarker(timelineBounds, frame.time, LEVEL_MARKER_COLOR, 3f);
                }
                if (!previousFrame.player.downed && frame.player.downed) {
                    drawTimelineMarker(timelineBounds, frame.time, DOWNED_MARKER_COLOR, 2f);
                }
            }
            previousFrame = frame;
        }

        if (replayData.gameOver) {
            drawTimelineMarker(timelineBounds, getDuration(), GAME_OVER_MARKER_COLOR, 4f);
        } else if (replayData.victory) {
            drawTimelineMarker(timelineBounds, getDuration(), VICTORY_MARKER_COLOR, 4f);
        }
    }

    private void drawTimelineMarker(Rectangle timelineBounds, float eventTime, Color color, float width) {
        if (getDuration() <= 0f) {
            return;
        }
        float alpha = MathUtils.clamp(eventTime / getDuration(), 0f, 1f);
        float x = timelineBounds.x + timelineBounds.width * alpha;
        overlayRenderer.setColor(color);
        overlayRenderer.rect(x - width * 0.5f, timelineBounds.y - 4f, width, timelineBounds.height + 8f);
    }

    private String buildOverlayText() {
        return String.format(
            "Replay  Level %d  %.1fs / %.1fs  Speed %.2fx  %s\nSpace pause  Left/Right seek  Up/Down speed  Drag timeline  Esc back",
            levelManager == null ? replayData.levelIndex : levelManager.getLevelIndex(),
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
        overlayRenderer.dispose();
    }
}
