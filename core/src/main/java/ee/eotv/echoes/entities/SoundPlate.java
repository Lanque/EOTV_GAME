package ee.eotv.echoes.entities;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.TimeUtils;

/**
 * Objective plate that activates when a sound pulse reaches it.
 */
public class SoundPlate {
    private final Rectangle bounds;
    private final Vector2 center;
    private boolean activated = false;

    public SoundPlate(float x, float y, float width, float height) {
        float safeWidth = Math.max(0.75f, width);
        float safeHeight = Math.max(0.75f, height);
        this.bounds = new Rectangle(x, y, safeWidth, safeHeight);
        this.center = new Vector2(x + safeWidth * 0.5f, y + safeHeight * 0.5f);
    }

    public boolean tryActivate(float soundX, float soundY, float soundRadius) {
        if (activated || soundRadius <= 0f) {
            return false;
        }

        Rectangle expanded = new Rectangle(bounds);
        expanded.x -= soundRadius;
        expanded.y -= soundRadius;
        expanded.width += soundRadius * 2f;
        expanded.height += soundRadius * 2f;
        if (!expanded.contains(soundX, soundY)) {
            return false;
        }

        float nearestX = Math.max(bounds.x, Math.min(soundX, bounds.x + bounds.width));
        float nearestY = Math.max(bounds.y, Math.min(soundY, bounds.y + bounds.height));
        float dx = soundX - nearestX;
        float dy = soundY - nearestY;
        if ((dx * dx) + (dy * dy) > soundRadius * soundRadius) {
            return false;
        }

        activated = true;
        return true;
    }

    public void render(ShapeRenderer shapeRenderer) {
        float pulse = 0.5f + 0.5f * (float) Math.sin(TimeUtils.millis() * 0.008f + center.x * 0.7f + center.y * 0.35f);
        if (activated) {
            shapeRenderer.setColor(1f, 0.72f, 0.18f, 0.16f + pulse * 0.14f);
            shapeRenderer.rect(bounds.x - 0.16f, bounds.y - 0.16f, bounds.width + 0.32f, bounds.height + 0.32f);
            shapeRenderer.setColor(1f, 0.88f, 0.42f, 0.28f + pulse * 0.16f);
            shapeRenderer.rect(bounds.x - 0.06f, bounds.y - 0.06f, bounds.width + 0.12f, bounds.height + 0.12f);
        } else {
            shapeRenderer.setColor(0.14f, 0.24f, 0.42f, 0.16f + pulse * 0.06f);
            shapeRenderer.rect(bounds.x - 0.05f, bounds.y - 0.05f, bounds.width + 0.1f, bounds.height + 0.1f);
        }

        Color fill = activated
            ? new Color(0.92f, 0.68f, 0.16f, 1f)
            : new Color(0.25f, 0.45f, 0.75f, 1f);
        shapeRenderer.setColor(fill);
        shapeRenderer.rect(bounds.x, bounds.y, bounds.width, bounds.height);
        shapeRenderer.setColor(0.08f, 0.08f, 0.08f, 1f);
        shapeRenderer.rect(bounds.x + 0.12f, bounds.y + 0.12f, bounds.width - 0.24f, bounds.height - 0.24f);

        if (activated) {
            for (int i = 0; i < 3; i++) {
                float phase = (TimeUtils.millis() * 0.0012f) + i * 0.9f + center.x * 0.15f;
                float sparkX = center.x + (float) Math.sin(phase * 2.1f) * 0.18f;
                float sparkY = bounds.y + bounds.height + 0.08f + (phase - (float) Math.floor(phase)) * 0.55f;
                float sparkSize = 0.04f + (i * 0.01f);
                shapeRenderer.setColor(1f, 0.9f, 0.55f, 0.6f - i * 0.12f);
                shapeRenderer.circle(sparkX, sparkY, sparkSize, 10);
            }
        }
    }

    public Rectangle getBounds() {
        return bounds;
    }

    public Vector2 getCenter() {
        return center;
    }

    public boolean isActivated() {
        return activated;
    }

    public void setActivated(boolean activated) {
        this.activated = activated;
    }
}
