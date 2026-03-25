package ee.eotv.echoes.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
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
    private static final float BLINK_DURATION = 3.0f;
    private static final float BLINK_SPEED = 8.0f;

    private final ShapeRenderer shapeRenderer = new ShapeRenderer();
    private final SpriteBatch textBatch = new SpriteBatch();
    private final Matrix4 uiProjection = new Matrix4();
    private final GlyphLayout glyphLayout = new GlyphLayout();

    private BitmapFont titleFont;
    private BitmapFont bodyFont;
    private int lastTitlePx = -1;
    private int lastBodyPx = -1;

    private Texture slingshotTex;
    private Texture antidoteTex;
    private float slingshotBlinkTimer = 0f;
    private float antidoteBlinkTimer = 0f;
    private boolean prevHasSlingshot = false;
    private boolean prevHasAntidote = false;

    public Hud() {
        loadItemTextures();
    }

    public void render(Player player, OrthographicCamera camera, SanityHint hint) {
        ensureFonts();
        float delta = Gdx.graphics.getDeltaTime();
        uiProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());

        if (player.hasSlingshot && !prevHasSlingshot) {
            slingshotBlinkTimer = BLINK_DURATION;
        }
        if (player.hasAntidote && !prevHasAntidote) {
            antidoteBlinkTimer = BLINK_DURATION;
        }
        if (!player.hasSlingshot) {
            slingshotBlinkTimer = 0f;
        }
        if (!player.hasAntidote) {
            antidoteBlinkTimer = 0f;
        }
        prevHasSlingshot = player.hasSlingshot;
        prevHasAntidote = player.hasAntidote;
        slingshotBlinkTimer = Math.max(0f, slingshotBlinkTimer - delta);
        antidoteBlinkTimer = Math.max(0f, antidoteBlinkTimer - delta);

        float slingshotAlpha = computeBlinkAlpha(slingshotBlinkTimer, player.hasSlingshot);
        float antidoteAlpha = computeBlinkAlpha(antidoteBlinkTimer, player.hasAntidote);
        float scale = Math.max(0.85f, Math.min(1.25f, Gdx.graphics.getHeight() / 900f));
        boolean showDynamo = player.canUseFlashlight();

        float panelX = 16f * scale;
        float panelW = 340f * scale;
        float panelH = (showDynamo ? 184f : 148f) * scale;
        float panelY = Gdx.graphics.getHeight() - (18f * scale) - panelH;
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

        float border = 2f * scale;
        shapeRenderer.setColor(PANEL_BORDER);
        shapeRenderer.rect(panelX, panelY + panelH - border, panelW, border);
        shapeRenderer.rect(panelX, panelY, panelW, border);
        shapeRenderer.rect(panelX, panelY, border, panelH);
        shapeRenderer.rect(panelX + panelW - border, panelY, border, panelH);

        drawBar(barX, row1Y, barW, barH, safeRatio(player.getStamina(), player.getMaxStamina()), STAMINA);
        drawBar(barX, row2Y, barW, barH, safeRatio(player.getSanity(), player.getMaxSanity()), SANITY);
        if (showDynamo) {
            drawBar(barX, row3Y, barW, barH, player.getFlashlightChargeRatio(), DYNAMO);
        }
        shapeRenderer.end();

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

        drawRightText(percent(safeRatio(player.getStamina(), player.getMaxStamina())), panelX + panelW - pad, row1Y + 17f * scale);
        drawRightText(percent(safeRatio(player.getSanity(), player.getMaxSanity())), panelX + panelW - pad, row2Y + 17f * scale);
        if (showDynamo) {
            drawRightText(String.format("%.1fs", player.getFlashlightSecondsLeft()), panelX + panelW - pad, row3Y + 17f * scale);
        }

        float infoY = panelY + 18f * scale;
        float iconSize = 18f * scale;
        boolean isStones = player.getRole() == Player.Role.STONES || player.getRole() == Player.Role.ALL;
        if (isStones && player.hasSlingshot && slingshotTex != null) {
            textBatch.setColor(1f, 1f, 1f, slingshotAlpha);
            textBatch.draw(slingshotTex, barX, infoY - iconSize * 0.15f, iconSize, iconSize);
            textBatch.setColor(1f, 1f, 1f, 1f);
            bodyFont.setColor(0.88f, 0.82f, 0.70f, 1f);
            bodyFont.draw(textBatch, "x" + player.getAmmo(), barX + iconSize + 4f * scale, infoY + 14f * scale);
        } else {
            bodyFont.setColor(0.88f, 0.82f, 0.70f, 1f);
            bodyFont.draw(textBatch, "Stones: " + player.getAmmo(), barX, infoY);
        }

        if (player.canUseFlashlight() && player.hasAntidote && antidoteTex != null) {
            float iconX = panelX + panelW - pad - iconSize;
            textBatch.setColor(1f, 1f, 1f, antidoteAlpha);
            textBatch.draw(antidoteTex, iconX, infoY - iconSize * 0.15f, iconSize, iconSize);
            textBatch.setColor(1f, 1f, 1f, 1f);

            String cardText = player.hasKeycard() ? "Keycard OK" : "No Keycard";
            bodyFont.setColor(player.hasKeycard()
                ? new Color(0.95f, 0.82f, 0.40f, 1f)
                : new Color(0.66f, 0.56f, 0.45f, 1f));
            glyphLayout.setText(bodyFont, cardText);
            float cardX = iconX - glyphLayout.width - 6f * scale;
            bodyFont.draw(textBatch, cardText, cardX, infoY + 14f * scale);
        } else {
            String cardText = player.hasKeycard() ? "Keycard: Collected" : "Keycard: Not Found";
            bodyFont.setColor(player.hasKeycard()
                ? new Color(0.95f, 0.82f, 0.40f, 1f)
                : new Color(0.66f, 0.56f, 0.45f, 1f));
            drawRightText(cardText, panelX + panelW - pad, infoY);
        }

        if (hint != null) {
            String state = hint.isSafeZone() ? "SAFE" : (hint.isInDarkness() ? "DANGER" : "CLEAR");
            Color stateColor = hint.isSafeZone()
                ? new Color(0.56f, 0.84f, 0.50f, 1f)
                : (hint.isInDarkness()
                ? new Color(0.90f, 0.35f, 0.32f, 1f)
                : new Color(0.86f, 0.78f, 0.58f, 1f));
            bodyFont.setColor(stateColor);
            drawRightText(state, panelX + panelW - pad, panelY + panelH - headH + 12f * scale);
        }
        textBatch.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void loadItemTextures() {
        if (Gdx.gl == null) {
            return;
        }
        try {
            slingshotTex = new Texture(Gdx.files.internal("images/slingshot.png"));
            slingshotTex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        } catch (Exception ignored) {
            slingshotTex = null;
        }
        try {
            antidoteTex = new Texture(Gdx.files.internal("images/antidote.png"));
            antidoteTex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        } catch (Exception ignored) {
            antidoteTex = null;
        }
    }

    private float computeBlinkAlpha(float blinkTimer, boolean hasItem) {
        if (!hasItem) {
            return 0f;
        }
        if (blinkTimer <= 0f) {
            return 1f;
        }
        float sin = (float) Math.sin(blinkTimer * BLINK_SPEED);
        return 0.35f + 0.65f * (sin * 0.5f + 0.5f);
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
        if (max <= 0f) {
            return 0f;
        }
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
        if (titleFont != null) {
            titleFont.dispose();
        }
        if (bodyFont != null) {
            bodyFont.dispose();
        }
        titleFont = UiFontFactory.createUiFont(targetTitle);
        bodyFont = UiFontFactory.createUiFont(targetBody);
        lastTitlePx = targetTitle;
        lastBodyPx = targetBody;
    }

    @Override
    public void dispose() {
        shapeRenderer.dispose();
        textBatch.dispose();
        if (titleFont != null) {
            titleFont.dispose();
        }
        if (bodyFont != null) {
            bodyFont.dispose();
        }
        if (slingshotTex != null) {
            slingshotTex.dispose();
        }
        if (antidoteTex != null) {
            antidoteTex.dispose();
        }
    }

    public static class SanityHint {
        private boolean inDarkness;
        private boolean alone;
        private boolean teamRegen;
        private boolean teamLightBonus;
        private boolean safeZone;

        public boolean isInDarkness() { return inDarkness; }
        public boolean isAlone() { return alone; }
        public boolean hasTeamRegen() { return teamRegen; }
        public boolean hasTeamLightBonus() { return teamLightBonus; }
        public boolean isSafeZone() { return safeZone; }

        public void setState(boolean inDarknessValue, boolean aloneValue, boolean teamRegenValue,
                             boolean teamLightBonusValue, boolean safeZoneValue) {
            inDarkness = inDarknessValue;
            alone = aloneValue;
            teamRegen = teamRegenValue;
            teamLightBonus = teamLightBonusValue;
            safeZone = safeZoneValue;
        }
    }
}
