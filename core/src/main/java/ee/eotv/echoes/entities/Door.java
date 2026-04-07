package ee.eotv.echoes.entities;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.*;

public class Door {
    public enum ControlType {
        KEYCARD,
        SOFTWARE,
        PRESSURE_PLATE,
        EXIT
    }

    private Body body;
    private Vector2 position;
    private boolean isOpen = false;
    private float width;
    private float height;
    private int pairingId = 0; // [NEW] 0 = not paired; >0 links to a pressure_plate group
    private ControlType controlType = ControlType.KEYCARD;

    /** Full constructor — uses actual size from map */
    public Door(World world, float x, float y, float width, float height) {
        this.position = new Vector2(x, y);
        this.width  = Math.max(width,  1f);
        this.height = Math.max(height, 1f);

        BodyDef bdef = new BodyDef();
        bdef.type = BodyDef.BodyType.StaticBody;
        bdef.position.set(x + this.width / 2, y + this.height / 2);

        body = world.createBody(bdef);
        PolygonShape shape = new PolygonShape();
        shape.setAsBox(this.width / 2, this.height / 2);

        body.createFixture(shape, 0.0f);
        body.setUserData("DOOR");
        shape.dispose();
    }

    /** Backwards-compatible 1x1 constructor — keeps level 1 working */
    public Door(World world, float x, float y) {
        this(world, x, y, 1f, 1f);
    }

    public void render(ShapeRenderer shapeRenderer) {
        if (isOpen) return;

        shapeRenderer.setColor(new Color(0.6f, 0.3f, 0.0f, 1f));
        shapeRenderer.rect(position.x, position.y, width, height);

        shapeRenderer.setColor(Color.BLACK);
        shapeRenderer.circle(position.x + 0.8f, position.y + 0.5f, 0.1f, 8);
    }

    public void open() {
        if (!isOpen) {
            isOpen = true;
            body.setActive(false);
        }
    }

    public void close() {
        if (isOpen) {
            isOpen = false;
            body.setActive(true);
        }
    }

    public Vector2 getPosition() { return position; }

    public Vector2 getCenter() {
        return new Vector2(position.x + width / 2, position.y + height / 2);
    }

    public float getWidth()  { return width; }
    public float getHeight() { return height; }

    public boolean isOpen() { return isOpen; }

    // [NEW] Pairing support for level 3 pressure_plate mechanic
    public int  getPairingId()          { return pairingId; }
    public void setPairingId(int id)    { this.pairingId = id; }
    public boolean isPaired()           { return pairingId > 0; }
    public ControlType getControlType() { return controlType; }
    public void setControlType(ControlType controlType) {
        this.controlType = controlType == null ? ControlType.KEYCARD : controlType;
    }
    public boolean isKeycardControlled() { return controlType == ControlType.KEYCARD; }
    public boolean isSoftwareControlled() { return controlType == ControlType.SOFTWARE; }
    public boolean isPressurePlateControlled() { return controlType == ControlType.PRESSURE_PLATE; }
    public boolean isExitControlled() { return controlType == ControlType.EXIT; }
}
