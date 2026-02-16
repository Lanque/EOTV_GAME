package ee.eotv.echoes.ui;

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
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.world.LevelManager;

public class WorldRenderer {
    private final SpriteBatch batch;
    private final ShapeRenderer shapeRenderer;
    private final LevelManager levelManager;
    private final ParticleEffects particleEffects;
    private float shakeTimeRemaining = 0f;
    private float shakeIntensity = 0f;

    public WorldRenderer(SpriteBatch batch, LevelManager levelManager) {
        this.batch = batch;
        this.levelManager = levelManager;
        this.shapeRenderer = new ShapeRenderer();
        this.particleEffects = new ParticleEffects();
    }

    public void render(OrthographicCamera camera, Player localPlayer, Player remotePlayer, StoneManager stoneManager, boolean showTrajectory) {
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        float delta = Gdx.graphics.getDeltaTime();
        updateShake(delta);
        camera.position.set(localPlayer.getPosition(), 0);
        if (shakeTimeRemaining > 0f) {
            float t = shakeTimeRemaining / 0.08f;
            float scale = Math.max(0f, t);
            camera.position.x += MathUtils.random(-shakeIntensity, shakeIntensity) * scale;
            camera.position.y += MathUtils.random(-shakeIntensity, shakeIntensity) * scale;
        }
        camera.update();

        particleEffects.update(delta, localPlayer, remotePlayer);

        drawStaticWorld(camera);
        drawInteractiveObjects(camera);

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

        if (levelManager.isLightingEnabled()) {
            levelManager.rayHandler.setCombinedMatrix(camera.combined, camera.position.x, camera.position.y,
                camera.viewportWidth * camera.zoom, camera.viewportHeight * camera.zoom);
            levelManager.rayHandler.updateAndRender();
        }

        particleEffects.render(camera, shapeRenderer);

        if (showTrajectory && stoneManager != null && localPlayer.canThrowStones()) {
            stoneManager.renderTrajectory(localPlayer, camera);
        }

        if (localPlayer.isDowned()) {
            renderDownedOverlay(camera);
        }
    }

    private void drawStaticWorld(OrthographicCamera camera) {
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        String[] layout = levelManager.getLevelLayout();
        float tileSize = 1.0f;

        for (int y = 0; y < layout.length; y++) {
            String row = layout[y];
            for (int x = 0; x < row.length(); x++) {
                float worldX = x * tileSize;
                float worldY = (layout.length - 1 - y) * tileSize;

                char tile = row.charAt(x);
                if (tile == '#') {
                    shapeRenderer.setColor(0.3f, 0.3f, 0.3f, 1f);
                    shapeRenderer.rect(worldX, worldY, tileSize, tileSize);
                } else {
                    shapeRenderer.setColor(0.05f, 0.05f, 0.05f, 1f);
                    shapeRenderer.rect(worldX, worldY, tileSize, tileSize);
                }
            }
        }

        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
            levelManager.getExitZone().render(shapeRenderer);
        }

        shapeRenderer.end();
    }

    private void drawInteractiveObjects(OrthographicCamera camera) {
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        for (Item item : levelManager.getItems()) item.render(shapeRenderer);
        for (Door door : levelManager.getDoors()) door.render(shapeRenderer);
        for (Generator generator : levelManager.getGenerators()) generator.render(shapeRenderer);

        shapeRenderer.end();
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

    private void updateShake(float delta) {
        if (shakeTimeRemaining <= 0f) return;
        shakeTimeRemaining -= delta;
        if (shakeTimeRemaining < 0f) shakeTimeRemaining = 0f;
    }

    public void dispose() {
        shapeRenderer.dispose();
    }
}
