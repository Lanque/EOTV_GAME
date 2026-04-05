package ee.eotv.echoes.ui.overlay;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.utils.Align;

/**
 * Renders centered interaction prompts with an optional progress bar.
 */
public class InteractionPromptOverlay {
    private static final float DEFAULT_TEXT_Y_RATIO = 0.115f;
    private static final float DEFAULT_BAR_Y_RATIO = 0.072f;
    private static final float DEFAULT_BAR_WIDTH_RATIO = 0.22f;
    private static final float DEFAULT_BAR_HEIGHT_RATIO = 0.008f;
    private static final float DEFAULT_MIN_BAR_WIDTH = 140f;
    private static final float DEFAULT_MIN_BAR_HEIGHT = 6f;

    private final Stage stage;
    private final Batch batch;
    private final BitmapFont font;
    private final ShapeRenderer shapeRenderer;

    public InteractionPromptOverlay(Stage stage, Batch batch, BitmapFont font, ShapeRenderer shapeRenderer) {
        this.stage = stage;
        this.batch = batch;
        this.font = font;
        this.shapeRenderer = shapeRenderer;
    }

    public void renderPrompt(String text, float progress, boolean showProgress, Color progressColor) {
        renderPrompt(text, progress, showProgress, progressColor, DEFAULT_TEXT_Y_RATIO, DEFAULT_BAR_Y_RATIO);
    }

    public void renderPrompt(String text, float progress, boolean showProgress, Color progressColor,
                             float textYRatio, float barYRatio) {
        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        float clampedProgress = Math.max(0f, Math.min(progress, 1f));

        batch.setProjectionMatrix(stage.getCamera().combined);
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, text, 0f, viewportHeight * textYRatio, viewportWidth, Align.center, false);
        batch.end();

        if (!showProgress) {
            return;
        }

        float barWidth = Math.max(DEFAULT_MIN_BAR_WIDTH, viewportWidth * DEFAULT_BAR_WIDTH_RATIO);
        float barHeight = Math.max(DEFAULT_MIN_BAR_HEIGHT, viewportHeight * DEFAULT_BAR_HEIGHT_RATIO);
        float barX = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY = viewportHeight * barYRatio;

        shapeRenderer.setProjectionMatrix(stage.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        shapeRenderer.rect(barX, barY, barWidth, barHeight);
        shapeRenderer.setColor(progressColor);
        shapeRenderer.rect(barX, barY, barWidth * clampedProgress, barHeight);
        shapeRenderer.end();
    }

    public void renderWorldPrompt(String text, float progress, boolean showProgress, Color progressColor,
                                  OrthographicCamera worldCamera, float worldX, float worldY, float worldYOffset) {
        if (worldCamera == null) {
            renderPrompt(text, progress, showProgress, progressColor);
            return;
        }

        Vector3 screen = new Vector3(worldX, worldY + worldYOffset, 0f);
        worldCamera.project(screen);
        Vector2 stageCoords = stage.screenToStageCoordinates(new Vector2(screen.x, screen.y));

        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        float clampedProgress = Math.max(0f, Math.min(progress, 1f));
        float centerX = Math.max(100f, Math.min(viewportWidth - 100f, stageCoords.x));
        float textY = Math.max(56f, Math.min(viewportHeight - 26f, stageCoords.y));

        batch.setProjectionMatrix(stage.getCamera().combined);
        batch.begin();
        font.setColor(Color.WHITE);
        font.draw(batch, text, centerX - 110f, textY, 220f, Align.center, false);
        batch.end();

        if (!showProgress) {
            return;
        }

        float barWidth = 120f;
        float barHeight = 5f;
        float barX = centerX - barWidth * 0.5f;
        float barY = textY - 16f;

        shapeRenderer.setProjectionMatrix(stage.getCamera().combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0.12f, 0.12f, 0.14f, 0.85f);
        shapeRenderer.rect(barX, barY, barWidth, barHeight);
        shapeRenderer.setColor(progressColor);
        shapeRenderer.rect(barX, barY, barWidth * clampedProgress, barHeight);
        shapeRenderer.end();
    }
}
