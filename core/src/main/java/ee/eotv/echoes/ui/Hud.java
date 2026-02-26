package ee.eotv.echoes.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import ee.eotv.echoes.entities.Player;

public class Hud implements Disposable {
    private static final float FONT_REFERENCE_HEIGHT = 900f;
    private static final int BASE_FONT_SIZE = 18;
    private static final float PANEL_MARGIN = 24f;
    private static final Color C_DANGER = new Color(0.88f, 0.20f, 0.24f, 1f);
    private static final Color C_CLEAR = new Color(0.25f, 0.82f, 0.55f, 1f);
    private static final Color C_SAFE = new Color(0.30f, 0.86f, 0.64f, 1f);
    private static final Color C_OUT = new Color(0.55f, 0.55f, 0.58f, 1f);
    private static final Color C_RISK = new Color(0.92f, 0.53f, 0.16f, 1f);
    private static final Color C_LINKED = new Color(0.34f, 0.80f, 0.60f, 1f);
    private static final Color C_BOOST = new Color(0.25f, 0.78f, 0.96f, 1f);
    private static final Color C_BOOST_LIGHT = new Color(0.36f, 0.84f, 0.98f, 1f);
    private static final Color C_OFF = new Color(0.50f, 0.50f, 0.56f, 1f);
    private static final Color C_SANITY_HIGH = new Color(0.12f, 0.82f, 0.88f, 1f);
    private static final Color C_SANITY_MID = new Color(0.94f, 0.66f, 0.22f, 1f);
    private static final Color C_SANITY_LOW = new Color(0.90f, 0.24f, 0.26f, 1f);
    private static final Color C_TREND_UP = new Color(0.34f, 0.90f, 0.62f, 1f);
    private static final Color C_TREND_DOWN = new Color(0.96f, 0.42f, 0.30f, 1f);
    private static final Color C_TREND_FLAT = new Color(0.75f, 0.75f, 0.80f, 1f);
    private static final Color C_TITLE = new Color(0.60f, 0.93f, 0.96f, 1f);

    private final ShapeRenderer shapeRenderer;
    private final SpriteBatch textBatch;
    private BitmapFont statusFont;
    private BitmapFont titleFont;
    private final GlyphLayout glyphLayout;
    private final Matrix4 uiProjection;
    private int lastFontPixelSize;
    private float smoothedSanity = 100f;
    private float sanitySample = 100f;
    private float sanityTrendPerSecond = 0f;
    private float trendSampleTimer = 0f;
    private float pulseTimer = 0f;

    public Hud() {
        shapeRenderer = new ShapeRenderer();
        textBatch = new SpriteBatch();
        uiProjection = new Matrix4();
        glyphLayout = new GlyphLayout();
        lastFontPixelSize = -1;
        ensureStatusFont();
    }

    public void render(Player player, OrthographicCamera camera, SanityHint hint) {
        float dt = Gdx.graphics.getDeltaTime();
        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);

        float barX = camera.position.x - 18f;
        float barY = camera.position.y + 13f;

        // Stamina bar
        shapeRenderer.setColor(Color.DARK_GRAY);
        shapeRenderer.rect(barX, barY, 10f, 0.8f);

        if (player.stamina > 50f) {
            shapeRenderer.setColor(Color.GREEN);
        } else if (player.stamina > 20f) {
            shapeRenderer.setColor(Color.YELLOW);
        } else {
            shapeRenderer.setColor(Color.RED);
        }
        float staminaWidth = (player.stamina / player.maxStamina) * 10f;
        shapeRenderer.rect(barX, barY, staminaWidth, 0.8f);

        // Ammo dots
        shapeRenderer.setColor(Color.GRAY);
        for (int i = 0; i < player.ammo; i++) {
            shapeRenderer.circle(barX + 0.5f + i * 0.8f, barY - 1f, 0.3f, 8);
        }

        // Sanity bar
        float sanityY = barY - 2f;
        shapeRenderer.setColor(Color.DARK_GRAY);
        shapeRenderer.rect(barX, sanityY, 10f, 0.6f);

        float sanity = player.getSanity();
        if (sanity > 70f) {
            shapeRenderer.setColor(Color.CYAN);
        } else if (sanity > 40f) {
            shapeRenderer.setColor(Color.ORANGE);
        } else {
            shapeRenderer.setColor(Color.RED);
        }
        float sanityWidth = (sanity / player.maxSanity) * 10f;
        shapeRenderer.rect(barX, sanityY, sanityWidth, 0.6f);

        // Keycard indicator
        if (player.hasKeycard) {
            shapeRenderer.setColor(Color.GOLD);
            shapeRenderer.rect(barX + 5f, barY - 1.3f, 0.6f, 0.4f);
        }

        shapeRenderer.end();

        if (hint == null) {
            return;
        }

        float sanityNow = player.getSanity();
        smoothedSanity += (sanityNow - smoothedSanity) * Math.min(1f, dt * 8f);
        trendSampleTimer += dt;
        if (trendSampleTimer >= 0.45f) {
            sanityTrendPerSecond = (smoothedSanity - sanitySample) / trendSampleTimer;
            sanitySample = smoothedSanity;
            trendSampleTimer = 0f;
        }
        pulseTimer += dt * (smoothedSanity <= 30f ? 7f : 2.5f);

        uiProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        ensureStatusFont();
        boolean singleplayerHud = player.getRole() == Player.Role.ALL;
        String[] lines;
        String[] states;
        Color[] stateColors;
        if (singleplayerHud) {
            lines = new String[] {
                "Darkness",
                "Safe zone"
            };
            states = new String[] {
                hint.inDarkness ? "DANGER" : "CLEAR",
                hint.safeZone ? "SAFE" : "OUT"
            };
            stateColors = new Color[] {
                hint.inDarkness ? C_DANGER : C_CLEAR,
                hint.safeZone ? C_SAFE : C_OUT
            };
        } else {
            lines = new String[] {
                "Darkness",
                "Isolation",
                "Team regen",
                "Team light",
                "Safe zone"
            };
            states = new String[] {
                hint.inDarkness ? "DANGER" : "CLEAR",
                hint.alone ? "RISK" : "LINKED",
                hint.teamRegen ? "BOOST" : "OFF",
                hint.teamLightBonus ? "BOOST" : "OFF",
                hint.safeZone ? "SAFE" : "OUT"
            };
            stateColors = new Color[] {
                hint.inDarkness ? C_DANGER : C_CLEAR,
                hint.alone ? C_RISK : C_LINKED,
                hint.teamRegen ? C_BOOST : C_OFF,
                hint.teamLightBonus ? C_BOOST_LIGHT : C_OFF,
                hint.safeZone ? C_SAFE : C_OUT
            };
        }

        float lineHeight = Math.max(statusFont.getCapHeight() + 10f, 22f);
        float titleHeight = Math.max(titleFont.getCapHeight() + 8f, 24f);

        glyphLayout.setText(titleFont, "SANITY STATUS");
        float titleWidth = glyphLayout.width;
        glyphLayout.setText(statusFont, String.format("Sanity  %d%%", Math.round(smoothedSanity)));
        float sanityTextWidth = glyphLayout.width;
        glyphLayout.setText(statusFont, "Trend -");
        float trendTextWidth = glyphLayout.width;
        float maxLabelWidth = 0f;
        float maxStateWidth = 0f;
        for (int i = 0; i < lines.length; i++) {
            glyphLayout.setText(statusFont, lines[i]);
            maxLabelWidth = Math.max(maxLabelWidth, glyphLayout.width);
            glyphLayout.setText(statusFont, states[i]);
            maxStateWidth = Math.max(maxStateWidth, glyphLayout.width);
        }

        float sidePad = 18f;
        float chipInnerPad = 16f;
        float rowGap = 24f;
        float widthForTitle = titleWidth + sidePad * 2f;
        float widthForTopRow = sanityTextWidth + trendTextWidth + sidePad * 2f + 20f;
        float widthForRows = maxLabelWidth + (maxStateWidth + chipInnerPad) + sidePad * 2f + rowGap;
        float requiredWidth = Math.max(widthForTitle, Math.max(widthForTopRow, widthForRows));
        float targetRatio = singleplayerHud ? 0.24f : 0.28f;
        float roomyByScreen = Math.max(singleplayerHud ? 300f : 340f, Math.min(560f, Gdx.graphics.getWidth() * targetRatio));
        float extra = singleplayerHud ? 24f : 40f;
        float panelWidth = Math.max(requiredWidth + extra, roomyByScreen);
        panelWidth = Math.min(panelWidth, Math.max(220f, Gdx.graphics.getWidth() - PANEL_MARGIN * 2f));
        float headerHeight = Math.max(34f, titleHeight + 8f);
        float topInfoHeight = Math.max(statusFont.getCapHeight(), 14f);
        float panelHeight = 14f + headerHeight + topInfoHeight + 8f + 8f + 12f + (lineHeight * lines.length) + 12f;

        float panelX = Math.max(8f, Gdx.graphics.getWidth() - PANEL_MARGIN - panelWidth);
        float panelY = Gdx.graphics.getHeight() - PANEL_MARGIN - panelHeight;

        float pulse = smoothedSanity <= 30f ? (0.5f + 0.5f * (float) Math.sin(pulseTimer)) : 0f;
        float panelDangerAlpha = smoothedSanity <= 30f ? (0.10f + 0.10f * pulse) : 0f;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setProjectionMatrix(uiProjection);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        shapeRenderer.setColor(0f, 0f, 0f, 0.35f);
        shapeRenderer.rect(panelX + 3f, panelY - 3f, panelWidth, panelHeight);
        shapeRenderer.setColor(0.06f, 0.07f, 0.10f, 0.78f);
        shapeRenderer.rect(panelX, panelY, panelWidth, panelHeight);
        shapeRenderer.setColor(0.12f, 0.16f, 0.20f, 0.92f);
        shapeRenderer.rect(panelX, panelY + panelHeight - headerHeight, panelWidth, headerHeight);
        if (panelDangerAlpha > 0f) {
            shapeRenderer.setColor(0.85f, 0.14f, 0.16f, panelDangerAlpha);
            shapeRenderer.rect(panelX, panelY, panelWidth, panelHeight);
        }

        float sanityBarX = panelX + sidePad;
        float sanityBarW = panelWidth - sidePad * 2f;
        float topInfoY = panelY + panelHeight - headerHeight - 6f;
        float sanityBarY = topInfoY - topInfoHeight - 14f;
        shapeRenderer.setColor(0.16f, 0.18f, 0.22f, 1f);
        shapeRenderer.rect(sanityBarX, sanityBarY, sanityBarW, 8f);
        float sanityFill = Math.max(0f, Math.min(1f, smoothedSanity / Math.max(1f, player.maxSanity)));
        Color sanityColor = smoothedSanity > 65f ? C_SANITY_HIGH : (smoothedSanity > 35f ? C_SANITY_MID : C_SANITY_LOW);
        shapeRenderer.setColor(sanityColor);
        shapeRenderer.rect(sanityBarX, sanityBarY, sanityBarW * sanityFill, 8f);

        float rowY = sanityBarY - 10f;
        for (int i = 0; i < lines.length; i++) {
            float y = rowY - i * lineHeight;
            shapeRenderer.setColor(0.15f, 0.17f, 0.21f, 0.9f);
            shapeRenderer.rect(panelX + 10f, y - lineHeight + 4f, panelWidth - 20f, lineHeight - 3f);

            glyphLayout.setText(statusFont, states[i]);
            float chipW = glyphLayout.width + 16f;
            float chipH = Math.max(statusFont.getCapHeight() + 6f, 16f);
            float chipX = panelX + panelWidth - sidePad - chipW;
            float chipY = y - chipH - 2f;
            Color chipColor = stateColors[i];
            shapeRenderer.setColor(chipColor.r, chipColor.g, chipColor.b, 0.94f);
            shapeRenderer.rect(chipX, chipY, chipW, chipH);
        }
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);

        textBatch.setProjectionMatrix(uiProjection);
        textBatch.begin();
        titleFont.setColor(C_TITLE);
        float titleY = panelY + panelHeight - (headerHeight - titleFont.getCapHeight()) * 0.5f - 2f;
        titleFont.draw(textBatch, "SANITY STATUS", panelX + sidePad, titleY);

        String trendLabel = sanityTrendPerSecond > 0.05f ? "+" : (sanityTrendPerSecond < -0.05f ? "-" : "=");
        Color trendColor = sanityTrendPerSecond > 0.05f ? C_TREND_UP : (sanityTrendPerSecond < -0.05f ? C_TREND_DOWN : C_TREND_FLAT);
        statusFont.setColor(Color.WHITE);
        String sanityText = String.format("Sanity  %d%%", Math.round(smoothedSanity));
        String trendText = "Trend " + trendLabel;
        glyphLayout.setText(statusFont, sanityText);
        float sanityTextWidthPx = glyphLayout.width;
        glyphLayout.setText(statusFont, trendText);
        float trendTextWidthPx = glyphLayout.width;
        float infoBaseline = topInfoY - 1f;
        float leftX = panelX + sidePad;
        float rightTrendX = panelX + panelWidth - sidePad - trendTextWidthPx;
        if (rightTrendX - (leftX + sanityTextWidthPx) < 24f) {
            trendText = trendLabel;
            glyphLayout.setText(statusFont, trendText);
            trendTextWidthPx = glyphLayout.width;
            rightTrendX = panelX + panelWidth - sidePad - trendTextWidthPx;
        }
        statusFont.draw(textBatch, sanityText, leftX, infoBaseline);
        statusFont.setColor(trendColor);
        statusFont.draw(textBatch, trendText, rightTrendX, infoBaseline);

        float textRowY = sanityBarY - 10f;
        for (int i = 0; i < lines.length; i++) {
            float y = textRowY - i * lineHeight;
            statusFont.setColor(0.92f, 0.94f, 0.98f, 1f);
            statusFont.draw(textBatch, lines[i], panelX + sidePad + 4f, y - 2f);

            glyphLayout.setText(statusFont, states[i]);
            float chipW = glyphLayout.width + 16f;
            float chipX = panelX + panelWidth - sidePad - chipW;
            statusFont.setColor(0.07f, 0.08f, 0.10f, 1f);
            statusFont.draw(textBatch, states[i], chipX + 8f, y - 2f);
        }
        textBatch.end();
    }

    private void ensureStatusFont() {
        float heightScale = Gdx.graphics.getHeight() / FONT_REFERENCE_HEIGHT;
        float widthScale = Gdx.graphics.getWidth() / 1600f;
        float scale = Math.min(heightScale, widthScale * 1.15f);
        int targetSize = Math.max(14, Math.round(BASE_FONT_SIZE * scale));
        if (statusFont != null && targetSize == lastFontPixelSize) {
            return;
        }
        if (statusFont != null) {
            statusFont.dispose();
        }
        if (titleFont != null) {
            titleFont.dispose();
        }
        statusFont = createUiFont(targetSize);
        titleFont = createUiFont(targetSize + 7);
        lastFontPixelSize = targetSize;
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
        if (statusFont != null) statusFont.dispose();
        if (titleFont != null) titleFont.dispose();
    }

    public static class SanityHint {
        public boolean inDarkness;
        public boolean alone;
        public boolean teamRegen;
        public boolean teamLightBonus;
        public boolean safeZone;
    }
}
