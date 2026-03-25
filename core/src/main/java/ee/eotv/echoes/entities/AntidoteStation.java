package ee.eotv.echoes.entities;

import com.badlogic.gdx.math.Vector2;

public class AntidoteStation {
    private final Vector2 position;
    private float progress = 0f;

    public AntidoteStation(float x, float y) {
        this.position = new Vector2(x, y);
    }

    public Vector2 getPosition() {
        return position;
    }

    public float getProgress() {
        return progress;
    }

    public void setProgress(float progress) {
        this.progress = Math.max(0f, progress);
    }

    private boolean used = false;

    public boolean isAvailable() { return !used; }
    public boolean isUsed() { return used; }

    public void markUsed() { used = true; progress = 0f; }

    public void restoreState(boolean usedValue, float progressValue) {
        used = usedValue;
        progress = used ? 0f : Math.max(0f, progressValue);
    }
}
