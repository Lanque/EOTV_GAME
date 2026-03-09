package ee.eotv.echoes.entities;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;

public class Lever {
    private final Vector2 position;
    private boolean activated;
    private float progress;

    public Lever(float x, float y) {
        this.position = new Vector2(x, y);
    }

    public void render(ShapeRenderer shapeRenderer) {
        shapeRenderer.setColor(0.16f, 0.13f, 0.1f, 1f);
        shapeRenderer.rect(position.x - 0.12f, position.y - 0.28f, 0.24f, 0.56f);

        shapeRenderer.setColor(activated ? new Color(0.9f, 0.72f, 0.28f, 1f) : new Color(0.82f, 0.82f, 0.82f, 1f));
        shapeRenderer.rect(position.x - 0.35f, position.y - 0.4f, 0.7f, 0.18f);

        float handleHeight = activated ? -0.12f : 0.26f;
        shapeRenderer.setColor(activated ? new Color(0.95f, 0.82f, 0.4f, 1f) : new Color(0.72f, 0.72f, 0.72f, 1f));
        shapeRenderer.rectLine(position.x, position.y - 0.05f, position.x + 0.22f, position.y + handleHeight, 0.08f);
        shapeRenderer.circle(position.x + 0.22f, position.y + handleHeight, 0.08f, 14);

        if (!activated && progress > 0f) {
            shapeRenderer.setColor(0.18f, 0.18f, 0.18f, 0.85f);
            shapeRenderer.rect(position.x - 0.32f, position.y - 0.62f, 0.64f, 0.08f);
            shapeRenderer.setColor(0.9f, 0.75f, 0.26f, 0.95f);
            shapeRenderer.rect(position.x - 0.32f, position.y - 0.62f, 0.64f * Math.min(progress, 1f), 0.08f);
        }
    }

    public Vector2 getPosition() {
        return position;
    }

    public boolean isActivated() {
        return activated;
    }

    public void setActivated(boolean activated) {
        this.activated = activated;
        if (activated) {
            progress = 0f;
        }
    }

    public float getProgress() {
        return progress;
    }

    public void setProgress(float progress) {
        this.progress = Math.max(0f, progress);
    }
}
