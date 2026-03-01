package ee.eotv.echoes.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import ee.eotv.echoes.entities.Player;

public class Hud implements Disposable {
    private static final Color PANEL_BG = new Color(0.12f, 0.09f, 0.07f, 0.88f);
    private static final Color PANEL_HEAD = new Color(0.26f, 0.18f, 0.12f, 0.96f);
    private static final Color PANEL_BORDER = new Color(0.55f, 0.40f, 0.22f, 0.95f);
    private static final Color BAR_BG = new Color(0.18f, 0.14f, 0.11f, 1f);
    private static final Color STAMINA = new Color(0.36f, 0.74f, 0.32f, 1f);
    private static final Color SANITY = new Color(0.70f, 0.32f, 0.30f, 1f);
    private static final Color DYNAMO = new Color(0.88f, 0.73f, 0.28f, 1f);

    private final ShapeRenderer shapeRenderer;
    private final SpriteBatch textBatch;
    private final Matrix4 uiProjection;
    private final GlyphLayout glyphLayout;

    private BitmapFont titleFont;
    private BitmapFont bodyFont;
    private int lastTitlePx = -1;
    private int lastBodyPx = -1;

    public Hud() {
        shapeRenderer = new ShapeRenderer();
        textBatch = new SpriteBatch();
        uiProjection = new Matrix4();
        glyphLayout = new GlyphLayout();
    }

    public void render(Player player, OrthographicCamera camera, SanityHint hint) {
        ensureFonts();
        uiProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

        float scale = Math.max(0.85f, Math.min(1.25f, Gdx.graphics.getHeight() / 900f));
        float panelX = 16f * scale;
        float panelY = Gdx.graphics.getHeight() - (18f * scale) - (184f * scale);
        boolean showDynamo = player.canUseFlashlight();
        float panelW = 340f * scale;
        float panelH = (showDynamo ? 184f : 148f) * scale;
        float headH = 36f * scale;
        float pad = 14f * scale;
        float barH = 10f * scale;
        float rowStep = 38f * scale;

        float barX = panelX + pad;
        float barW = panelW - pad * 2f;
        float row1Y = panelY + panelH - headH - 24f * scale;
        float row2Y = row1Y - rowStep;
        float row3Y = row2Y - rowStep;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setProjectionMatrix(uiProjection);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        shapeRenderer.setColor(0f, 0f, 0f, 0.28f);
        shapeRenderer.rect(panelX + 3f * scale, panelY - 3f * scale, panelW, panelH);

        shapeRenderer.setColor(PANEL_BG);
        shapeRenderer.rect(panelX, panelY, panelW, panelH);
        shapeRenderer.setColor(PANEL_HEAD);
        shapeRenderer.rect(panelX, panelY + panelH - headH, panelW, headH);

        shapeRenderer.setColor(PANEL_BORDER);
        float b = 2f * scale;
        shapeRenderer.rect(panelX, panelY + panelH - b, panelW, b);
        shapeRenderer.rect(panelX, panelY, panelW, b);
        shapeRenderer.rect(panelX, panelY, b, panelH);
        shapeRenderer.rect(panelX + panelW - b, panelY, b, panelH);

        drawBar(barX, row1Y, barW, barH, safeRatio(player.stamina, player.maxStamina), STAMINA);
        drawBar(barX, row2Y, barW, barH, safeRatio(player.getSanity(), player.maxSanity), SANITY);
        if (showDynamo) {
            drawBar(barX, row3Y, barW, barH, player.getFlashlightChargeRatio(), DYNAMO);
        }

        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);

        textBatch.setProjectionMatrix(uiProjection);
        textBatch.begin();

        titleFont.setColor(0.94f, 0.86f, 0.64f, 1f);
        titleFont.draw(textBatch, "SURVIVAL KIT", panelX + pad - 1f, panelY + panelH - 10f * scale);

        bodyFont.setColor(0.93f, 0.90f, 0.84f, 1f);
        bodyFont.draw(textBatch, "Stamina", barX, row1Y + 17f * scale);
        bodyFont.draw(textBatch, "Sanity", barX, row2Y + 17f * scale);
        if (showDynamo) {
            bodyFont.draw(textBatch, "Dynamo", barX, row3Y + 17f * scale);
        }

        drawRightText(percent(safeRatio(player.stamina, player.maxStamina)), panelX + panelW - pad, row1Y + 17f * scale);
        drawRightText(percent(safeRatio(player.getSanity(), player.maxSanity)), panelX + panelW - pad, row2Y + 17f * scale);
        if (showDynamo) {
            drawRightText(String.format("%.1fs", player.getFlashlightSecondsLeft()), panelX + panelW - pad, row3Y + 17f * scale);
        }

        float infoY = panelY + 18f * scale;
        bodyFont.setColor(0.88f, 0.82f, 0.70f, 1f);
        bodyFont.draw(textBatch, "Stones: " + player.ammo, barX, infoY);

        String card = player.hasKeycard ? "Keycard: Collected" : "Keycard: Not Found";
        bodyFont.setColor(player.hasKeycard ? new Color(0.95f, 0.82f, 0.40f, 1f) : new Color(0.66f, 0.56f, 0.45f, 1f));
        drawRightText(card, panelX + panelW - pad, infoY);

        if (hint != null) {
            String state = hint.safeZone ? "SAFE" : (hint.inDarkness ? "DANGER" : "CLEAR");
            Color stateColor = hint.safeZone
                ? new Color(0.56f, 0.84f, 0.50f, 1f)
                : (hint.inDarkness ? new Color(0.90f, 0.35f, 0.32f, 1f) : new Color(0.86f, 0.78f, 0.58f, 1f));
            bodyFont.setColor(stateColor);
            drawRightText(state, panelX + panelW - pad, panelY + panelH - headH + 12f * scale);
        }

        textBatch.end();
    }

    private void drawBar(float x, float y, float w, float h, float ratio, Color fill) {
        float value = Math.max(0f, Math.min(1f, ratio));
        shapeRenderer.setColor(BAR_BG);
        shapeRenderer.rect(x, y, w, h);
        shapeRenderer.setColor(fill);
        shapeRenderer.rect(x, y, w * value, h);
    }

    private void drawRightText(String text, float rightX, float y) {
        glyphLayout.setText(bodyFont, text);
        bodyFont.draw(textBatch, text, rightX - glyphLayout.width, y);
    }

    private float safeRatio(float value, float max) {
        if (max <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, value / max));
    }

    private String percent(float ratio) {
        return Math.round(Math.max(0f, Math.min(1f, ratio)) * 100f) + "%";
    }

    private void ensureFonts() {
        int targetTitle = Math.max(18, Math.min(30, Math.round(Gdx.graphics.getHeight() / 45f)));
        int targetBody = Math.max(14, Math.min(24, Math.round(Gdx.graphics.getHeight() / 60f)));
        if (targetTitle == lastTitlePx && targetBody == lastBodyPx && titleFont != null && bodyFont != null) {
            return;
        }
        if (titleFont != null) titleFont.dispose();
        if (bodyFont != null) bodyFont.dispose();
        titleFont = createUiFont(targetTitle);
        bodyFont = createUiFont(targetBody);
        lastTitlePx = targetTitle;
        lastBodyPx = targetBody;
    }

    private BitmapFont createUiFont(int size) {
        int oversample = 2;
        int rasterSize = size * oversample;

        String[] assetCandidates = { "fonts/Inter-Regular.ttf", "fonts/Roboto-Regular.ttf", "fonts/NotoSans-Regular.ttf" };
        for (String path : assetCandidates) {
            FileHandle file = Gdx.files.internal(path);
            if (file.exists()) return generateFont(file, rasterSize, size);
        }
        FileHandle windowsSegoe = Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf");
        if (windowsSegoe.exists()) {
            return generateFont(windowsSegoe, rasterSize, size);
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        fallback.setUseIntegerPositions(false);
        return fallback;
    }

    private BitmapFont generateFont(FileHandle file, int rasterSize, int visualSize) {
        FreeTypeFontGenerator gen = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = rasterSize;
        p.hinting = FreeTypeFontGenerator.Hinting.AutoMedium;
        p.minFilter = TextureFilter.Linear;
        p.magFilter = TextureFilter.Linear;
        p.genMipMaps = false;
        p.characters = FreeTypeFontGenerator.DEFAULT_CHARS;
        BitmapFont font = gen.generateFont(p);
        font.getData().setScale((float) visualSize / rasterSize);
        font.setUseIntegerPositions(false);
        gen.dispose();
        return font;
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        textBatch.dispose();
        if (titleFont != null) titleFont.dispose();
        if (bodyFont != null) bodyFont.dispose();
    }

    public static class SanityHint {
        public boolean inDarkness;
        public boolean alone;
        public boolean teamRegen;
        public boolean teamLightBonus;
        public boolean safeZone;
    }
}
