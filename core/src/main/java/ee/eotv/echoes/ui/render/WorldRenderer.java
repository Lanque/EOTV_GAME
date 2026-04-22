package ee.eotv.echoes.ui.render;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.ui.effects.ParticleEffects;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

public class WorldRenderer {

    private final SpriteBatch batch;
    private final ShapeRenderer shapeRenderer;
    private final LevelManager levelManager;
    private final ParticleEffects particleEffects;
    private float shakeTimeRemaining = 0f;
    private float shakeIntensity = 0f;
    private float objectivePulseTime = 0f;

    // Set this to false if you're using door tiles instead of shapes
    private boolean renderDoorShapes = false;

    public WorldRenderer(SpriteBatch batch, LevelManager levelManager) {
        this.batch = batch;
        this.levelManager = levelManager;
        this.shapeRenderer = new ShapeRenderer();
        this.particleEffects = new ParticleEffects();
    }

    public void render(
        OrthographicCamera camera,
        Player localPlayer,
        Player remotePlayer,
        StoneManager stoneManager,
        boolean showTrajectory) {

        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        float delta = Gdx.graphics.getDeltaTime();
        updateShake(delta);
        objectivePulseTime += delta;
        camera.position.set(localPlayer.getPosition(), 0);
        if (shakeTimeRemaining > 0f) {
            float t = shakeTimeRemaining / 0.08f;
            float scale = Math.max(0f, t);
            camera.position.x += MathUtils.random(-shakeIntensity, shakeIntensity) * scale;
            camera.position.y += MathUtils.random(-shakeIntensity, shakeIntensity) * scale;
        }
        camera.update();
        particleEffects.update(delta, localPlayer, remotePlayer);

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

        // Render generators (skip computers with pairingId > 0)
        if (GameLevelRegistry.shouldRenderGenerators(levelManager.getLevelIndex())) {
            for (Generator generator : levelManager.getGenerators()) {
                if (generator.getPairingId() > 0) continue; // Computer, not a visual generator
                generator.render(shapeRenderer);
            }
        }

        renderObjectiveHighlights();

        for (Lever lever : levelManager.getLevers()) {
            lever.render(shapeRenderer);
        }

        for (SoundPlate soundPlate : levelManager.getSoundPlates()) {
            soundPlate.render(shapeRenderer);
        }

        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
            levelManager.getExitZone().render(shapeRenderer);
        }

        shapeRenderer.end();

        // ===== STEP 3: RENDER SPRITE ENTITIES (players, enemies) =====
        batch.setProjectionMatrix(camera.combined);
        batch.begin();

        for (Item item : levelManager.getItems()) {
            item.render(batch);
        }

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
        if (levelManager.isLightingEnabled() && levelManager.getRayHandler() != null) {
            levelManager.getRayHandler().setCombinedMatrix(
                camera.combined,
                camera.position.x,
                camera.position.y,
                camera.viewportWidth * camera.zoom,
                camera.viewportHeight * camera.zoom
            );
            levelManager.getRayHandler().updateAndRender();
        }
        particleEffects.render(camera, shapeRenderer);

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

    public void spawnStoneImpactParticles(float x, float y, boolean enemyHit) {
        spawnStoneImpactParticles(x, y, enemyHit, true);
    }

    public void spawnStoneThrowParticles(float x, float y, float dirX, float dirY) {
        particleEffects.spawnStoneThrowEffect(x, y, dirX, dirY);
    }

    public void spawnStoneFlightTrail(float x, float y, float vx, float vy) {
        particleEffects.spawnStoneFlightTrail(x, y, vx, vy);
    }

    public void spawnStoneImpactParticles(float x, float y, boolean enemyHit, boolean withShake) {
        particleEffects.spawnStoneImpact(
            x, y, enemyHit ? ParticleEffects.ImpactType.ENEMY_DARK : ParticleEffects.ImpactType.WORLD_DUST
        );
        if (withShake) {
            shakeTimeRemaining = 0.08f;
            shakeIntensity = enemyHit ? 0.09f : 0.06f;
        }
    }

    public void spawnSanityScreamEffect(float x, float y) {
        particleEffects.spawnSanityScream(x, y);
        shakeTimeRemaining = 0.14f;
        shakeIntensity = 0.12f;
    }

    public void spawnHallucinationRunner(float fromX, float fromY, float toX, float toY) {
        particleEffects.spawnHallucinationRush(fromX, fromY, toX, toY);
        shakeTimeRemaining = Math.max(shakeTimeRemaining, 0.06f);
        shakeIntensity = Math.max(shakeIntensity, 0.05f);
    }

    private void updateShake(float delta) {
        if (shakeTimeRemaining <= 0f) return;
        shakeTimeRemaining -= delta;
        if (shakeTimeRemaining < 0f) shakeTimeRemaining = 0f;
    }

    private void renderObjectiveHighlights() {
        float pulse = 0.55f + 0.45f * MathUtils.sin(objectivePulseTime * 2.6f);
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                continue;
            }
            shapeRenderer.setColor(0.95f, 0.78f, 0.28f, 0.08f + pulse * 0.08f);
            shapeRenderer.rect(lever.getPosition().x - 0.52f, lever.getPosition().y - 0.58f, 1.04f, 1.16f);
        }
    }

    public void dispose() {
        shapeRenderer.dispose();
    }
}
