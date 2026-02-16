package ee.eotv.echoes.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import ee.eotv.echoes.entities.*;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.world.LevelManager;

public class WorldRenderer {

    private final SpriteBatch batch;
    private final ShapeRenderer shapeRenderer;
    private final LevelManager levelManager;

    // Set this to false if you're using door tiles instead of shapes
    private boolean renderDoorShapes = false;

    public WorldRenderer(SpriteBatch batch, LevelManager levelManager) {
        this.batch = batch;
        this.levelManager = levelManager;
        this.shapeRenderer = new ShapeRenderer();
    }

    public void render(
        OrthographicCamera camera,
        Player localPlayer,
        Player remotePlayer,
        StoneManager stoneManager,
        boolean showTrajectory) {

        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        camera.position.set(localPlayer.getPosition(), 0);
        camera.update();

        // ===== STEP 1: RENDER MAP AT FULL BRIGHTNESS =====
        // This must happen BEFORE lighting
        levelManager.renderMap(camera);

        // ===== STEP 2: RENDER SHAPE ENTITIES (doors, items, generators, exit) =====
        // These need to be rendered BEFORE lighting so they get darkened too
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        // Render doors (only if not using door tiles)
        if (renderDoorShapes) {
            for (Door door : levelManager.getDoors()) {
                door.render(shapeRenderer);
            }
        }

        // Render items (stones, keycard)
        for (Item item : levelManager.getItems()) {
            item.render(shapeRenderer);
        }

        // Render generators
        for (Generator generator : levelManager.getGenerators()) {
            generator.render(shapeRenderer);
        }

        // Render exit zone
        if (levelManager.getExitZone() != null) {
            levelManager.getExitZone().render(shapeRenderer);
        }

        shapeRenderer.end();

        // ===== STEP 3: RENDER SPRITE ENTITIES (players, enemies) =====
        batch.setProjectionMatrix(camera.combined);
        batch.begin();

        localPlayer.render(batch);

        if (remotePlayer != null) {
            remotePlayer.render(batch);
        }

        for (Enemy enemy : levelManager.getEnemies()) {
            enemy.render(batch);
        }

        batch.end();

        // ===== STEP 4: APPLY LIGHTING OVERLAY =====
        // This darkens everything except where lights shine
        if (levelManager.isLightingEnabled() && levelManager.rayHandler != null) {
            // CRITICAL: The lighting system needs to multiply/darken what's already rendered
            levelManager.rayHandler.setCombinedMatrix(
                camera.combined,
                camera.position.x,
                camera.position.y,
                camera.viewportWidth * camera.zoom,
                camera.viewportHeight * camera.zoom
            );
            levelManager.rayHandler.updateAndRender();
        }

        // ===== STEP 5: STONE TRAJECTORY (on top of lighting) =====
        if (showTrajectory && stoneManager != null && localPlayer.canThrowStones()) {
            stoneManager.renderTrajectory(localPlayer, camera);
        }

        // ===== STEP 6: DOWNED OVERLAY (on top of everything) =====
        if (localPlayer.isDowned()) {
            renderDownedOverlay(camera);
        }
    }

    private void renderDownedOverlay(OrthographicCamera camera) {
        float viewWidth = camera.viewportWidth * camera.zoom;
        float viewHeight = camera.viewportHeight * camera.zoom;
        float startX = camera.position.x - viewWidth / 2f;
        float startY = camera.position.y - viewHeight / 2f;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.6f, 0.0f, 0.0f, 0.35f);
        shapeRenderer.rect(startX, startY, viewWidth, viewHeight);
        shapeRenderer.end();

        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    public void dispose() {
        shapeRenderer.dispose();
    }
}
