package ee.eotv.echoes.entities;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import ee.eotv.echoes.config.GameConfig;

public class Generator {
    private final Vector2 position;
    private boolean repaired = false;
    private float repairProgress = 0f;
    private float repairNoiseTimer = 0f;
    private int pairingId = 0; // [NEW] Level 3 — links computer to pressure_plate group (0 = not paired)

    public Generator(float x, float y) {
        this.position = new Vector2(x, y);
    }

    public void render(ShapeRenderer shapeRenderer) {
        Color bodyColor = repaired ? new Color(0.2f, 0.9f, 0.3f, 1f) : new Color(0.7f, 0.2f, 0.2f, 1f);
        shapeRenderer.setColor(bodyColor);
        shapeRenderer.rect(position.x - 0.35f, position.y - 0.3f, 0.7f, 0.6f);
        shapeRenderer.setColor(0.15f, 0.15f, 0.15f, 1f);
        shapeRenderer.rect(position.x - 0.25f, position.y + 0.1f, 0.5f, 0.15f);
        if (!repaired && repairProgress > 0f) {
            float ratio = Math.min(repairProgress / GameConfig.Generator.REPAIR_TIME, 1f);
            shapeRenderer.setColor(0.14f, 0.14f, 0.14f, 0.9f);
            shapeRenderer.rect(position.x - 0.36f, position.y - 0.48f, 0.72f, 0.08f);
            shapeRenderer.setColor(0.95f, 0.66f, 0.18f, 0.95f);
            shapeRenderer.rect(position.x - 0.36f, position.y - 0.48f, 0.72f * ratio, 0.08f);
        }
    }

    public Vector2 getPosition() { return position; }

    public boolean isRepaired() { return repaired; }

    public void setRepaired(boolean repaired) {
        this.repaired = repaired;
        if (repaired) repairProgress = 0f;
    }

    public float getRepairProgress() { return repairProgress; }

    public void setRepairProgress(float progress) {
        repairProgress = Math.max(0f, progress);
    }

    public boolean advanceRepairNoise(float delta) {
        repairNoiseTimer += delta;
        if (repairNoiseTimer < GameConfig.Generator.REPAIR_NOISE_INTERVAL) {
            return false;
        }
        repairNoiseTimer = 0f;
        return true;
    }

    public void resetRepairNoise() {
        repairNoiseTimer = 0f;
    }

    // [NEW] Pairing support for level 3 computer → pressure_plate mechanic
    public int  getPairingId()       { return pairingId; }
    public void setPairingId(int id) { this.pairingId = id; }
    public boolean isPaired()        { return pairingId > 0; }
}
