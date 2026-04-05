package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.physics.box2d.World;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.screens.menu.LevelSelectScreen;

public final class LabEnemyTestScreen implements Screen {
    private static final float MOVE_RANGE = 2.2f;
    private static final float MOVE_SPEED = 1.8f;
    private static final float WIDTH_STEP = 0.02f;
    private static final float HEIGHT_STEP = 0.02f;
    private static final float OFFSET_STEP = 0.01f;

    private final Main game;
    private final SoundManager soundManager;
    private final OrthographicCamera camera;
    private final FitViewport viewport;
    private final ShapeRenderer shapeRenderer;
    private final BitmapFont font;
    private final Matrix4 uiProjection = new Matrix4();
    private final World world;
    private final Player player;
    private final LabEnemy enemy;
    private final float originalDrawWidth;
    private final float originalDrawHeight;
    private final float originalDrawOffsetY;

    private float enemyBaseX = 10f;
    private float enemyBaseY = 5.1f;
    private float animTimer = 0f;
    private boolean animate = true;

    public LabEnemyTestScreen(Main game, SoundManager soundManager) {
        this.game = game;
        this.soundManager = soundManager;
        this.camera = new OrthographicCamera();
        this.viewport = new FitViewport(20f, 11.25f, camera);
        this.shapeRenderer = new ShapeRenderer();
        this.font = new BitmapFont();
        this.world = new World(com.badlogic.gdx.math.Vector2.Zero, true);
        this.originalDrawWidth = LabEnemy.getDrawWidth();
        this.originalDrawHeight = LabEnemy.getDrawHeight();
        this.originalDrawOffsetY = LabEnemy.getDrawOffsetY();
        this.player = new Player(world, null, 6f, 5f);
        this.enemy = new LabEnemy(world, enemyBaseX, enemyBaseY);
        camera.position.set(10f, 5.625f, 0f);
        camera.update();
    }

    @Override
    public void show() {
        Gdx.input.setInputProcessor(null);
    }

    @Override
    public void render(float delta) {
        handleInput();
        updatePreview(delta);

        Gdx.gl.glClearColor(0.06f, 0.06f, 0.08f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        viewport.apply();
        camera.update();
        renderBackdrop();

        game.getBatch().setProjectionMatrix(camera.combined);
        game.getBatch().begin();
        player.render(game.getBatch());
        enemy.render(game.getBatch());
        game.getBatch().end();

        uiProjection.setToOrtho2D(0f, 0f, viewport.getScreenWidth(), viewport.getScreenHeight());
        game.getBatch().setProjectionMatrix(uiProjection);
        game.getBatch().begin();
        font.draw(game.getBatch(), "Lab Enemy Size Test", 24f, viewport.getScreenHeight() - 24f);
        font.draw(game.getBatch(), String.format("Width: %.2f   Height: %.2f   OffsetY: %.2f",
            LabEnemy.getDrawWidth(), LabEnemy.getDrawHeight(), LabEnemy.getDrawOffsetY()),
            24f, viewport.getScreenHeight() - 52f);
        font.draw(game.getBatch(), "Left/Right = width   Up/Down = height   Q/A = offset",
            24f, viewport.getScreenHeight() - 80f);
        font.draw(game.getBatch(), "Space = pause move   R = reset defaults   Esc = back",
            24f, viewport.getScreenHeight() - 108f);
        font.draw(game.getBatch(), "Player is left reference. Enemy moves on the right.",
            24f, viewport.getScreenHeight() - 136f);
        game.getBatch().end();
    }

    private void handleInput() {
        float width = LabEnemy.getDrawWidth();
        float height = LabEnemy.getDrawHeight();
        float offsetY = LabEnemy.getDrawOffsetY();

        if (Gdx.input.isKeyJustPressed(Input.Keys.LEFT)) {
            width -= WIDTH_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.RIGHT)) {
            width += WIDTH_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.DOWN)) {
            height -= HEIGHT_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.UP)) {
            height += HEIGHT_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.Q)) {
            offsetY += OFFSET_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.A)) {
            offsetY -= OFFSET_STEP;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.R)) {
            LabEnemy.resetDrawTuning();
        } else {
            LabEnemy.setDrawTuning(width, height, offsetY);
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)) {
            animate = !animate;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            soundManager.playClick();
            game.setScreen(new LevelSelectScreen(game, soundManager));
        }
    }

    private void updatePreview(float delta) {
        if (animate) {
            animTimer += delta * MOVE_SPEED;
        }
        float offset = MathUtils.sin(animTimer) * MOVE_RANGE;
        float velocityX = MathUtils.cos(animTimer) * MOVE_RANGE * MOVE_SPEED;
        float x = enemyBaseX + offset;
        enemy.setNetworkState(x, enemyBaseY, velocityX, 0f, velocityX >= 0f, true);
        player.setPosition(6f, 5f);
    }

    private void renderBackdrop() {
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Line);
        shapeRenderer.setColor(new Color(0.14f, 0.14f, 0.18f, 1f));
        for (int x = 0; x <= 20; x++) {
            shapeRenderer.line(x, 0, x, 12);
        }
        for (int y = 0; y <= 12; y++) {
            shapeRenderer.line(0, y, 20, y);
        }
        shapeRenderer.setColor(new Color(0.36f, 0.36f, 0.44f, 1f));
        shapeRenderer.line(0, 4.5f, 20, 4.5f);
        shapeRenderer.end();
    }

    @Override
    public void resize(int width, int height) {
        viewport.update(width, height, true);
    }

    @Override public void pause() { }
    @Override public void resume() { }
    @Override
    public void hide() {
        restoreOriginalTuning();
    }

    @Override
    public void dispose() {
        restoreOriginalTuning();
        shapeRenderer.dispose();
        font.dispose();
        player.dispose();
        enemy.dispose();
        world.dispose();
    }

    private void restoreOriginalTuning() {
        LabEnemy.setDrawTuning(originalDrawWidth, originalDrawHeight, originalDrawOffsetY);
    }
}
