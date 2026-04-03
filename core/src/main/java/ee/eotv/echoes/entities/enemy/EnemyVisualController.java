package ee.eotv.echoes.entities.enemy;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;

public class EnemyVisualController {
    private static final String TEXTURE_PATH = "images/characters.png";
    private static final int FRAME_WIDTH = 20;
    private static final int FRAME_HEIGHT = 35;
    private static final int START_X = 9;
    private static final int START_Y = 3;
    private static final int PADDING = 12;
    private static final float FRAME_DURATION = 0.15f;

    private final float width;
    private final float height;
    private final float drawOffsetX;
    private final float drawOffsetY;

    private Texture texture;
    private Animation<TextureRegion> walkAnimation;
    private TextureRegion idleFrame;
    private float stateTime;
    private boolean facingRight = true;

    public EnemyVisualController(float width, float height, float drawOffsetX, float drawOffsetY) {
        this.width = width;
        this.height = height;
        this.drawOffsetX = drawOffsetX;
        this.drawOffsetY = drawOffsetY;
        loadTexture();
    }

    private void loadTexture() {
        if (Gdx.gl == null) {
            return;
        }
        texture = new Texture(Gdx.files.internal(TEXTURE_PATH));
        TextureRegion[] walkFrames = new TextureRegion[4];
        for (int i = 0; i < walkFrames.length; i++) {
            walkFrames[i] = new TextureRegion(
                texture,
                START_X + (i * (FRAME_WIDTH + PADDING)),
                START_Y,
                FRAME_WIDTH,
                FRAME_HEIGHT
            );
        }
        walkAnimation = new Animation<>(FRAME_DURATION, walkFrames);
        idleFrame = new TextureRegion(texture, START_X, START_Y, FRAME_WIDTH, FRAME_HEIGHT);
    }

    public void updateFacing(float velocityX) {
        if (velocityX > 0f) {
            facingRight = true;
        } else if (velocityX < 0f) {
            facingRight = false;
        }
    }

    public void setFacingRight(boolean facingRight) {
        this.facingRight = facingRight;
    }

    public boolean isFacingRight() {
        return facingRight;
    }

    public void render(SpriteBatch batch, Vector2 position, Vector2 velocity) {
        if (texture == null || walkAnimation == null || idleFrame == null) {
            return;
        }

        stateTime += Gdx.graphics.getDeltaTime();
        TextureRegion frame = velocity.len() > 0.1f
            ? walkAnimation.getKeyFrame(stateTime, true)
            : idleFrame;

        float drawX = position.x - (width / 2f) + drawOffsetX;
        float drawY = position.y - (height / 2f) + drawOffsetY;
        if (facingRight) {
            batch.draw(frame, drawX, drawY, width, height);
            return;
        }
        batch.draw(frame, drawX + width, drawY, -width, height);
    }

    public void dispose() {
        if (texture != null) {
            texture.dispose();
        }
    }
}
