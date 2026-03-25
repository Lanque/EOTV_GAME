package ee.eotv.echoes.entities;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;

/**
 * Level 3 pressure plate mechanic:
 *
 *   - While a player stands on the plate → paired plate_door opens
 *   - When player steps off → paired plate_door closes (unless lockedOpen)
 *   - When the paired computer is repaired → lockedOpen = true, door stays open permanently
 *
 * Pairing is done via pairing_id property in Tiled:
 *   pressure_plate id=1 → plate_door id=1 → computer id=1
 */
public class PressurePlate {

    private final Rectangle bounds;   // world-unit rectangle for overlap checks
    private final Vector2 center;
    private final int pairingId;

    private boolean pressed    = false; // true while a player overlaps
    private boolean lockedOpen = false; // true after paired computer is repaired

    public PressurePlate(float x, float y, float width, float height, int pairingId) {
        this.bounds    = new Rectangle(x, y, width, height);
        this.center    = new Vector2(x + width / 2f, y + height / 2f);
        this.pairingId = pairingId;
    }


    public boolean update(java.util.ArrayList<Vector2> playerPositions) {
        if (lockedOpen) {
            pressed = false; // no longer relevant
            return false;
        }

        boolean anyOnPlate = false;
        for (Vector2 pos : playerPositions) {
            if (bounds.contains(pos)) {
                anyOnPlate = true;
                break;
            }
        }

        if (anyOnPlate != pressed) {
            pressed = anyOnPlate;
            return true; // state changed — caller should open or close paired door
        }
        return false;
    }

    public void lockOpen() {
        lockedOpen = true;
        pressed    = false;
    }

    public void restoreState(boolean pressedValue, boolean lockedOpenValue) {
        lockedOpen = lockedOpenValue;
        pressed = lockedOpen ? false : pressedValue;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------
    public int       getPairingId() { return pairingId; }
    public boolean   isPressed()    { return pressed; }
    public boolean   isLockedOpen() { return lockedOpen; }
    public Rectangle getBounds()    { return bounds; }
    public Vector2   getCenter()    { return center; }
    public float     getX()         { return bounds.x; }
    public float     getY()         { return bounds.y; }
    public float     getWidth()     { return bounds.width; }
    public float     getHeight()    { return bounds.height; }
}
