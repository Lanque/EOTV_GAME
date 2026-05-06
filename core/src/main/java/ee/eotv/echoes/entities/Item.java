package ee.eotv.echoes.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import ee.eotv.echoes.net.NetMessages;

public class Item {
    private static final String TILESET_PATH = "tiles/ProjectUtumno_supplemental.png";
    private static final int TILE_SIZE_PX = 32;
    private static final int SLINGSHOT_TILE_ID = 1732;
    private static final int ANTIDOTE_TILE_ID = 1737;
    private static final float ITEM_DRAW_SIZE = 0.8f;

    private static Texture itemTilesetTexture;
    private static TextureRegion slingshotRegion;
    private static TextureRegion antidoteRegion;

    public enum Type {
        STONE,
        KEYCARD,
        SLINGSHOT,
        ANTIDOTE
    }

    public static NetMessages.ItemType toNetType(Type type) {
        if (type == null) return NetMessages.ItemType.STONE;
        switch (type) {
            case KEYCARD:   return NetMessages.ItemType.KEYCARD;
            case SLINGSHOT: return NetMessages.ItemType.SLINGSHOT;
            case ANTIDOTE:  return NetMessages.ItemType.ANTIDOTE;
            default:        return NetMessages.ItemType.STONE;
        }
    }

    public static Type fromNetType(NetMessages.ItemType type) {
        if (type == null) return Type.STONE;
        switch (type) {
            case KEYCARD:   return Type.KEYCARD;
            case SLINGSHOT: return Type.SLINGSHOT;
            case ANTIDOTE:  return Type.ANTIDOTE;
            default:        return Type.STONE;
        }
    }

    private final Vector2 position;
    private final Type type;
    private final boolean glowsInDarkness;
    private boolean active = true;

    public Item(Type type, float x, float y) {
        this(type, x, y, false);
    }

    public Item(Type type, float x, float y, boolean glowsInDarkness) {
        this.type = type;
        this.position = new Vector2(x, y);
        this.glowsInDarkness = glowsInDarkness;
    }

    public void render(ShapeRenderer shapeRenderer) {
        if (!active) return;

        switch (type) {
            case STONE:
                shapeRenderer.setColor(Color.GRAY);
                shapeRenderer.circle(position.x, position.y, 0.15f, 8);
                break;
            case KEYCARD:
                shapeRenderer.setColor(Color.GOLD);
                shapeRenderer.rect(position.x - 0.15f, position.y - 0.1f, 0.3f, 0.2f);
                break;
            case SLINGSHOT:
                if (hasTileRegion(Type.SLINGSHOT)) return;
                shapeRenderer.setColor(Color.ORANGE);
                shapeRenderer.rectLine(position.x, position.y, position.x - 0.15f, position.y + 0.2f, 0.05f);
                shapeRenderer.rectLine(position.x, position.y, position.x + 0.15f, position.y + 0.2f, 0.05f);
                break;
            case ANTIDOTE:
                if (hasTileRegion(Type.ANTIDOTE)) return;
                shapeRenderer.setColor(Color.GREEN);
                shapeRenderer.rect(position.x - 0.08f, position.y - 0.18f, 0.16f, 0.36f);
                break;
        }
    }

    public void render(SpriteBatch batch) {
        if (!active) return;
        if (type != Type.SLINGSHOT && type != Type.ANTIDOTE) return;

        TextureRegion region = getTileRegion(type);
        if (region == null) return;

        float half = ITEM_DRAW_SIZE * 0.5f;
        batch.draw(region, position.x - half, position.y - half, ITEM_DRAW_SIZE, ITEM_DRAW_SIZE);
    }

    private static boolean hasTileRegion(Type type) {
        return getTileRegion(type) != null;
    }

    private static TextureRegion getTileRegion(Type type) {
        ensureTilesLoaded();
        if (type == Type.SLINGSHOT) return slingshotRegion;
        if (type == Type.ANTIDOTE) return antidoteRegion;
        return null;
    }

    public static TextureRegion getSlingshotRegion() {
        ensureTilesLoaded();
        return slingshotRegion;
    }

    public static TextureRegion getAntidoteRegion() {
        ensureTilesLoaded();
        return antidoteRegion;
    }

    private static void ensureTilesLoaded() {
        if (slingshotRegion != null && antidoteRegion != null) return;
        if (Gdx.gl == null) return;

        if (itemTilesetTexture == null) {
            itemTilesetTexture = new Texture(Gdx.files.internal(TILESET_PATH));
        }

        slingshotRegion = regionFromTileId(itemTilesetTexture, SLINGSHOT_TILE_ID);
        antidoteRegion = regionFromTileId(itemTilesetTexture, ANTIDOTE_TILE_ID);
    }

    private static TextureRegion regionFromTileId(Texture texture, int tileId) {
        int columns = Math.max(1, texture.getWidth() / TILE_SIZE_PX);
        int tileX = (tileId % columns) * TILE_SIZE_PX;
        int tileY = (tileId / columns) * TILE_SIZE_PX;
        return new TextureRegion(texture, tileX, tileY, TILE_SIZE_PX, TILE_SIZE_PX);
    }

    public static void disposeSharedResources() {
        if (itemTilesetTexture != null) {
            itemTilesetTexture.dispose();
            itemTilesetTexture = null;
            slingshotRegion = null;
            antidoteRegion = null;
        }
    }

    public Vector2 getPosition() { return position; }
    public Type getType() { return type; }
    public boolean glowsInDarkness() { return glowsInDarkness; }
    public boolean isActive() { return active; }
    public void collect() { this.active = false; }
    public void setActive(boolean value) { this.active = value; }
}
