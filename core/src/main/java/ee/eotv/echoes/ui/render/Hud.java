package ee.eotv.echoes.ui.render;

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
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.ui.theme.UiFontFactory;
import ee.eotv.echoes.world.level.LevelManager;

public class Hud implements Disposable {
    private static final float LOW_DYNAMO_WARNING_SECONDS = 5f;
    private static final Color CHIP_BG = new Color(0.03f, 0.03f, 0.04f, 0.34f);
    private static final Color CHIP_BORDER = new Color(1f, 1f, 1f, 0.08f);
    private static final Color BAR_BG = new Color(0.05f, 0.05f, 0.06f, 0.48f);
    private static final Color SANITY = new Color(0.78f, 0.34f, 0.32f, 0.96f);
    private static final Color DYNAMO = new Color(0.90f, 0.78f, 0.34f, 0.94f);
    private static final Color STAMINA = new Color(0.42f, 0.78f, 0.38f, 0.92f);
    private static final Color SAFE = new Color(0.62f, 0.88f, 0.58f, 0.95f);
    private static final Color DANGER = new Color(0.96f, 0.42f, 0.36f, 0.95f);
    private static final Color CLEAR = new Color(0.86f, 0.84f, 0.78f, 0.88f);
    private static final Color OBJECTIVE = new Color(0.94f, 0.82f, 0.42f, 0.96f);
    private static final Color STONE_ICON = new Color(0.78f, 0.80f, 0.84f, 0.95f);
    private static final Color STONE_SHADOW = new Color(0.18f, 0.20f, 0.24f, 0.55f);
    private static final float BLINK_DURATION = 3.0f;
    private static final float BLINK_SPEED = 8.0f;
    private static final float OBJECTIVE_BANNER_DURATION = 4.5f;
    private static final int MAX_VISIBLE_STONE_ICONS = 6;

    private final ShapeRenderer shapeRenderer = new ShapeRenderer();
    private final SpriteBatch textBatch = new SpriteBatch();
    private final Matrix4 uiProjection = new Matrix4();
    private final GlyphLayout glyphLayout = new GlyphLayout();

    private BitmapFont titleFont;
    private BitmapFont bodyFont;
    private int lastTitlePx = -1;
    private int lastBodyPx = -1;

    private Texture antidoteTex;
    private Texture flashlightTex;
    private Texture slingshotTex;
    private float slingshotBlinkTimer = 0f;
    private float antidoteBlinkTimer = 0f;
    private boolean prevHasSlingshot = false;
    private boolean prevHasAntidote = false;

    private String lastObjectiveBannerText = null;
    private float objectiveBannerTimer = 0f;
    private boolean objectiveBannerPrimed = false;

    public Hud() {
        loadItemTextures();
    }

    public void render(Player player, OrthographicCamera camera, SanityHint hint) {
        render(player, camera, hint, null);
    }

    public void render(Player player, OrthographicCamera camera, SanityHint hint, LevelManager levelManager) {
        ensureFonts();
        float delta = Gdx.graphics.getDeltaTime();
        uiProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        updateBlinkState(player, delta);
        updateObjectiveBanner(levelManager, delta);

        float scale = Math.max(1.2f, Math.min(1.8f, Gdx.graphics.getHeight() / 600f));
        float pad = 18f * scale;
        float barWidth = 200f * scale;
        float barHeight = 9f * scale;
        float barGap = 28f * scale;
        float chipHeight = 32f * scale;
        float topY = Gdx.graphics.getHeight() - pad - 22f * scale;
        float leftX = pad;

        boolean showDynamo = player.canUseFlashlight();
        boolean showStamina = player.isRunning() || safeRatio(player.getStamina(), player.getMaxStamina()) < 0.985f;
        boolean showStones = shouldShowStoneChip(player);
        boolean showKeycard = shouldShowKeycardChip(player, levelManager);
        boolean showAntidote = shouldShowAntidoteChip(player);

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        shapeRenderer.setProjectionMatrix(uiProjection);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        float currentY = topY;
        drawStatusBar(leftX, currentY, barWidth, barHeight, safeRatio(player.getSanity(), player.getMaxSanity()), SANITY);
        currentY -= barGap;

        if (showDynamo) {
            drawStatusBar(leftX, currentY, barWidth, barHeight, player.getFlashlightChargeRatio(), DYNAMO);
            currentY -= barGap;
        }

        if (showStamina) {
            drawStatusBar(leftX, currentY, barWidth, barHeight, safeRatio(player.getStamina(), player.getMaxStamina()), STAMINA);
        }

        float chipY = pad;
        int ammoCount = Math.max(0, player.getAmmo());
        int visibleStoneIcons = Math.min(ammoCount, MAX_VISIBLE_STONE_ICONS);
        int extraStoneCount = Math.max(0, ammoCount - visibleStoneIcons);
        float stoneChipWidth = computeStoneChipWidth(scale, visibleStoneIcons, extraStoneCount, player.hasSlingshot);
        if (showStones) {
            drawChip(leftX, chipY, stoneChipWidth, chipHeight);
            drawStoneAmmo(leftX, chipY, chipHeight, scale, visibleStoneIcons, player.hasSlingshot);
        }
        if (showKeycard) {
            float chipX = leftX + (showStones ? stoneChipWidth + 8f * scale : 0f);
            drawChip(chipX, chipY, 112f * scale, chipHeight);
        }
        if (showAntidote) {
            float antidoteX = Gdx.graphics.getWidth() - pad - 44f * scale;
            drawChip(antidoteX, chipY, 44f * scale, chipHeight);
        }

        if (objectiveBannerTimer > 0f && lastObjectiveBannerText != null) {
            float alpha = Math.min(1f, objectiveBannerTimer) * 0.92f;
            float bannerWidth = Math.max(180f * scale, Gdx.graphics.getWidth() * 0.18f);
            float bannerHeight = 28f * scale;
            float bannerX = Gdx.graphics.getWidth() * 0.5f - bannerWidth * 0.5f;
            float bannerY = Gdx.graphics.getHeight() - 52f * scale;
            shapeRenderer.setColor(0.02f, 0.02f, 0.03f, 0.28f * alpha);
            shapeRenderer.rect(bannerX, bannerY, bannerWidth, bannerHeight);
            shapeRenderer.setColor(1f, 1f, 1f, 0.07f * alpha);
            shapeRenderer.rect(bannerX, bannerY + bannerHeight - 1.5f * scale, bannerWidth, 1.5f * scale);
        }
        shapeRenderer.end();

        textBatch.setProjectionMatrix(uiProjection);
        textBatch.begin();
        bodyFont.setColor(resolveHintColor(hint));
        drawRightText(resolveHintText(hint), leftX + barWidth, topY + 28f * scale);

        bodyFont.setColor(0.90f, 0.88f, 0.84f, 0.96f);
        bodyFont.draw(textBatch, "SANITY", leftX, topY + 11f * scale);
        drawRightText(percent(safeRatio(player.getSanity(), player.getMaxSanity())), leftX + barWidth, topY + 11f * scale);

        float textY = topY - barGap + 11f * scale;
        if (showDynamo) {
            float flashlightSecondsLeft = player.getFlashlightSecondsLeft();
            bodyFont.setColor(flashlightSecondsLeft < LOW_DYNAMO_WARNING_SECONDS
                ? new Color(0.96f, 0.42f, 0.36f, 0.95f)
                : new Color(0.92f, 0.90f, 0.84f, 0.92f));
            String dynamoLabel = "DYNAMO";
            if (flashlightTex != null) {
                float iconSize = 14f * scale;
                float iconY = textY - iconSize + 3f * scale;
                bodyFont.draw(textBatch, dynamoLabel, leftX, textY);
                glyphLayout.setText(bodyFont, dynamoLabel);
                float iconX = leftX + glyphLayout.width + 6f * scale;
                textBatch.draw(flashlightTex, iconX, iconY, iconSize, iconSize);
            } else {
                bodyFont.draw(textBatch, dynamoLabel, leftX, textY);
            }
            drawRightText(String.format("%.1fs", flashlightSecondsLeft), leftX + barWidth, textY);
            textY -= barGap;
        }
        if (showStamina) {
            bodyFont.setColor(0.86f, 0.90f, 0.84f, 0.88f);
            bodyFont.draw(textBatch, "STAMINA", leftX, textY);
            drawRightText(percent(safeRatio(player.getStamina(), player.getMaxStamina())), leftX + barWidth, textY);
        }

        if (showStones && extraStoneCount > 0) {
            bodyFont.setColor(0.92f, 0.90f, 0.86f, 0.88f);
            bodyFont.draw(textBatch, "+" + extraStoneCount, leftX + stoneChipWidth - 16f * scale, chipY + 17f * scale);
        }

        if (showKeycard) {
            float chipX = leftX + (showStones ? stoneChipWidth + 8f * scale : 0f);
            bodyFont.setColor(player.hasKeycard()
                ? new Color(0.96f, 0.88f, 0.54f, 0.95f)
                : new Color(0.88f, 0.86f, 0.82f, 0.72f));
            bodyFont.draw(textBatch, player.hasKeycard() ? "KEYCARD READY" : "KEYCARD NEEDED", chipX + 8f * scale, chipY + 17f * scale);
        }

        if (showAntidote) {
            float antidoteX = Gdx.graphics.getWidth() - pad - 44f * scale;
            textBatch.setColor(1f, 1f, 1f, computeBlinkAlpha(antidoteBlinkTimer, player.hasAntidote));
            if (antidoteTex != null) {
                textBatch.draw(antidoteTex, antidoteX + 12f * scale, chipY + 4f * scale, 15f * scale, 15f * scale);
            }
            textBatch.setColor(1f, 1f, 1f, 1f);
        }

        if (objectiveBannerTimer > 0f && lastObjectiveBannerText != null) {
            float alpha = Math.min(1f, objectiveBannerTimer);
            titleFont.setColor(OBJECTIVE.r, OBJECTIVE.g, OBJECTIVE.b, alpha);
            titleFont.draw(
                textBatch,
                lastObjectiveBannerText,
                0f,
                Gdx.graphics.getHeight() - 32f * scale,
                Gdx.graphics.getWidth(),
                com.badlogic.gdx.utils.Align.center,
                false
            );
        }
        textBatch.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void updateBlinkState(Player player, float delta) {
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
    }

    private void updateObjectiveBanner(LevelManager levelManager, float delta) {
        objectiveBannerTimer = Math.max(0f, objectiveBannerTimer - delta);
        String nextText = buildObjectiveBannerText(levelManager);
        if (!objectiveBannerPrimed) {
            objectiveBannerPrimed = true;
            lastObjectiveBannerText = nextText;
            if (nextText != null) {
                objectiveBannerTimer = OBJECTIVE_BANNER_DURATION;
            }
            return;
        }
        boolean changed = nextText != null && !nextText.equals(lastObjectiveBannerText);
        if (changed) {
            lastObjectiveBannerText = nextText;
            objectiveBannerTimer = OBJECTIVE_BANNER_DURATION;
        }
    }

    private String buildObjectiveBannerText(LevelManager levelManager) {
        if (levelManager == null) {
            return null;
        }
        if (levelManager.areAllObjectivesCompleted()) {
            return levelManager.isExitUnlocked() ? "EXIT UNLOCKED" : "OBJECTIVES COMPLETE";
        }
        if (levelManager.getTotalLabEnemies() > 0) {
            return "LAB TARGETS " + levelManager.getKilledLabEnemyCount() + "/" + levelManager.getTotalLabEnemies();
        }
        int total = levelManager.getTotalObjectiveCount();
        if (total <= 0) {
            return null;
        }
        return "OBJECTIVES " + levelManager.getCompletedObjectiveCount() + "/" + total;
    }

    private boolean shouldShowStoneChip(Player player) {
        return (player.getRole() == Player.Role.STONES || player.getRole() == Player.Role.ALL)
            && (player.getAmmo() > 0 || player.hasSlingshot || slingshotBlinkTimer > 0f);
    }

    private boolean shouldShowKeycardChip(Player player, LevelManager levelManager) {
        if (player.hasKeycard()) {
            return true;
        }
        if (levelManager == null) {
            return false;
        }
        for (Door door : levelManager.getDoors()) {
            if (door.isKeycardControlled() && !door.isOpen()
                && player.getPosition().dst(door.getCenter()) <= 2.2f) {
                return true;
            }
        }
        return false;
    }

    private boolean shouldShowAntidoteChip(Player player) {
        return player.hasAntidote || antidoteBlinkTimer > 0f;
    }

    private void drawStatusBar(float x, float topY, float width, float height, float ratio, Color color) {
        float y = topY - height;
        shapeRenderer.setColor(CHIP_BG);
        shapeRenderer.rect(x - 4f, y - 7f, width + 8f, height + 14f);
        shapeRenderer.setColor(BAR_BG);
        shapeRenderer.rect(x, y, width, height);
        shapeRenderer.setColor(color);
        shapeRenderer.rect(x, y, width * Math.max(0f, Math.min(1f, ratio)), height);
        shapeRenderer.setColor(CHIP_BORDER);
        shapeRenderer.rect(x, y + height, width, 1f);
    }

    private void drawChip(float x, float y, float width, float height) {
        shapeRenderer.setColor(CHIP_BG);
        shapeRenderer.rect(x, y, width, height);
        shapeRenderer.setColor(CHIP_BORDER);
        shapeRenderer.rect(x, y + height - 1f, width, 1f);
    }

    private float computeStoneChipWidth(float scale, int visibleStoneIcons, int extraStoneCount, boolean hasSlingshot) {
        if (visibleStoneIcons <= 0 && extraStoneCount <= 0 && !hasSlingshot) {
            return 32f * scale;
        }
        float iconSpacing = 10f * scale;
        float width = 14f * scale + visibleStoneIcons * iconSpacing;
        if (extraStoneCount > 0) {
            width += 20f * scale;
        }
        if (hasSlingshot) {
            width += 24f * scale; // Extra space for slingshot icon
        }
        return Math.max(32f * scale, width);
    }

    private void drawStoneAmmo(float chipX, float chipY, float chipHeight, float scale, int visibleStoneIcons, boolean hasSlingshot) {
        shapeRenderer.end(); // End shape rendering to draw textures

        // Draw slingshot icon first if player has it
        if (hasSlingshot) {
            textBatch.setProjectionMatrix(uiProjection);
            textBatch.begin();
            textBatch.setColor(1f, 1f, 1f, computeBlinkAlpha(slingshotBlinkTimer, true));
            if (slingshotTex != null) {
                float slingshotSize = 18f * scale;
                float slingshotX = chipX + 6f * scale;
                float slingshotY = chipY + (chipHeight - slingshotSize) * 0.5f;
                textBatch.draw(slingshotTex, slingshotX, slingshotY, slingshotSize, slingshotSize);
            }
            textBatch.setColor(1f, 1f, 1f, 1f);
            textBatch.end();
        }

        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled); // Resume shape rendering

        if (visibleStoneIcons <= 0) {
            return;
        }
        float centerY = chipY + chipHeight * 0.5f;
        float startX = chipX + 8f * scale + (hasSlingshot ? 22f * scale : 0f);
        float iconSpacing = 10f * scale;
        float radius = 2.9f * scale;

        for (int i = 0; i < visibleStoneIcons; i++) {
            float x = startX + i * iconSpacing + radius;
            shapeRenderer.setColor(STONE_SHADOW);
            shapeRenderer.circle(x + 0.9f * scale, centerY - 0.8f * scale, radius + 0.5f * scale, 12);
            shapeRenderer.setColor(STONE_ICON);
            shapeRenderer.circle(x, centerY + 0.4f * scale, radius, 12);
            shapeRenderer.circle(x + 2.2f * scale, centerY - 1.0f * scale, radius * 0.72f, 10);
        }
    }

    private void loadItemTextures() {
        if (Gdx.gl == null) {
            return;
        }
        try {
            antidoteTex = new Texture(Gdx.files.internal("images/antidote.png"));
            antidoteTex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        } catch (Exception ignored) {
            antidoteTex = null;
        }
        try {
            flashlightTex = new Texture(Gdx.files.internal("images/flashlight_ui.png"));
            flashlightTex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        } catch (Exception ignored) {
            flashlightTex = null;
        }
        try {
            slingshotTex = new Texture(Gdx.files.internal("images/slingshot.png"));
            slingshotTex.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        } catch (Exception ignored) {
            slingshotTex = null;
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

    private String resolveHintText(SanityHint hint) {
        if (hint == null) {
            return "";
        }
        if (hint.isSafeZone()) {
            return "SAFE";
        }
        if (hint.isInDarkness()) {
            return "DANGER";
        }
        return "CLEAR";
    }

    private Color resolveHintColor(SanityHint hint) {
        if (hint == null) {
            return CLEAR;
        }
        if (hint.isSafeZone()) {
            return SAFE;
        }
        if (hint.isInDarkness()) {
            return DANGER;
        }
        return CLEAR;
    }

    private void ensureFonts() {
        int targetTitle = Math.max(16, Math.min(24, Math.round(Gdx.graphics.getHeight() / 52f)));
        int targetBody = Math.max(12, Math.min(18, Math.round(Gdx.graphics.getHeight() / 72f)));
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
        if (antidoteTex != null) {
            antidoteTex.dispose();
        }
        if (flashlightTex != null) {
            flashlightTex.dispose();
        }
        if (slingshotTex != null) {
            slingshotTex.dispose();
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
