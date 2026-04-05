package ee.eotv.echoes.ui.overlay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Disposable;
import ee.eotv.echoes.ui.theme.UiFontFactory;

/**
 * Reusable paged intro/brief overlay with blocking input window after close.
 */
public class MissionBriefOverlay implements Disposable {
    private final ShapeRenderer shapeRenderer = new ShapeRenderer();
    private final Matrix4 projection = new Matrix4();
    private final int pageCount;
    private final float autoHideSeconds;

    private BitmapFont titleFont;
    private BitmapFont bodyFont;
    private int titlePx = -1;
    private int bodyPx = -1;

    private boolean visible = true;
    private float overlayTimer = 0f;
    private int page = 0;
    private float inputBlockTimer = 0f;

    public MissionBriefOverlay(int pageCount, float autoHideSeconds) {
        this.pageCount = pageCount;
        this.autoHideSeconds = autoHideSeconds;
    }

    public void hideNow() {
        visible = false;
        inputBlockTimer = 0f;
    }

    public void update(float delta, boolean interactJustPressed) {
        if (inputBlockTimer > 0f) {
            inputBlockTimer = Math.max(0f, inputBlockTimer - delta);
        }
        if (!visible) {
            return;
        }

        overlayTimer += delta;
        if (overlayTimer >= autoHideSeconds) {
            closeWithBlock();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            closeWithBlock();
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)
            || Gdx.input.isKeyJustPressed(Input.Keys.ENTER)
            || interactJustPressed
            || Gdx.input.justTouched()) {
            page++;
            if (page >= pageCount) {
                closeWithBlock();
            }
        }
    }

    public boolean isVisible() {
        return visible;
    }

    public boolean isInputBlocked() {
        return inputBlockTimer > 0f;
    }

    public int getPage() {
        return page;
    }

    public void render(Batch batch, String[] lines) {
        if (!visible || lines == null || lines.length == 0) {
            return;
        }
        ensureFonts();

        float viewportWidth = Gdx.graphics.getWidth();
        float viewportHeight = Gdx.graphics.getHeight();
        projection.setToOrtho2D(0f, 0f, viewportWidth, viewportHeight);

        float panelW = Math.max(760f, Math.min(viewportWidth * 0.72f, 1160f));
        float panelH = Math.max(280f, Math.min(viewportHeight * 0.38f, 400f));
        panelW = Math.min(panelW, viewportWidth - 80f);
        panelH = Math.min(panelH, viewportHeight - 120f);
        float panelX = (viewportWidth - panelW) * 0.5f;
        float panelY = (viewportHeight - panelH) * 0.50f;

        shapeRenderer.setProjectionMatrix(projection);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0f, 0f, 0f, 0.62f);
        shapeRenderer.rect(0f, 0f, viewportWidth, viewportHeight);
        shapeRenderer.setColor(0.14f, 0.10f, 0.08f, 0.92f);
        shapeRenderer.rect(panelX, panelY, panelW, panelH);
        shapeRenderer.setColor(0.48f, 0.35f, 0.22f, 0.95f);
        shapeRenderer.rect(panelX, panelY + panelH - 4f, panelW, 4f);
        shapeRenderer.end();

        batch.setProjectionMatrix(projection);
        batch.begin();

        titleFont.setColor(0.96f, 0.86f, 0.62f, 1f);
        titleFont.draw(batch, lines[0], panelX + 16f, panelY + panelH - 26f, panelW - 32f, Align.center, true);

        float lineStep = Math.max(30f, bodyFont.getCapHeight() + 12f);
        float textY = panelY + panelH - 92f;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i] == null ? "" : lines[i];
            String lower = line.toLowerCase();
            if (lower.startsWith("continue:") || lower.startsWith("close brief:")) {
                continue;
            }
            bodyFont.setColor(0.94f, 0.92f, 0.88f, 1f);
            bodyFont.draw(batch, line, panelX + 24f, textY, panelW - 48f, Align.center, true);
            textY -= lineStep;
        }

        bodyFont.setColor(0.86f, 0.92f, 1f, 1f);
        bodyFont.draw(batch, "Continue: SPACE / ENTER / E    Skip: ESC", panelX + 16f, panelY + 72f, panelW - 32f, Align.center, true);
        bodyFont.setColor(0.82f, 0.76f, 0.66f, 1f);
        bodyFont.draw(batch, (page + 1) + "/" + pageCount, panelX + 16f, panelY + 30f, panelW - 32f, Align.center, true);
        batch.end();
    }

    private void ensureFonts() {
        int targetTitle = Math.max(30, Math.min(52, Math.round(Gdx.graphics.getHeight() / 25f)));
        int targetBody = Math.max(20, Math.min(34, Math.round(Gdx.graphics.getHeight() / 43f)));
        if (targetTitle == titlePx && targetBody == bodyPx && titleFont != null && bodyFont != null) {
            return;
        }
        if (titleFont != null) {
            titleFont.dispose();
        }
        if (bodyFont != null) {
            bodyFont.dispose();
        }
        titleFont = UiFontFactory.createUiFont(targetTitle);
        bodyFont = UiFontFactory.createUiFont(targetBody);
        titlePx = targetTitle;
        bodyPx = targetBody;
    }

    private void closeWithBlock() {
        visible = false;
        inputBlockTimer = 0.25f;
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        if (titleFont != null) {
            titleFont.dispose();
        }
        if (bodyFont != null) {
            bodyFont.dispose();
        }
    }
}
