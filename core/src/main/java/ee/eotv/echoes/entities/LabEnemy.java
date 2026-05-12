package ee.eotv.echoes.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.physics.box2d.World;
import ee.eotv.echoes.util.GameLog;

public class LabEnemy extends Enemy {
    private static final float LAB_STONE_HIT_RADIUS = 0.62f;

    private boolean stunned = false;
    private float stunTimer = 0f;
    private static final float STUN_DURATION = 10f;

    private boolean dead = false;

    private Texture labTexture;
    private Animation<TextureRegion> walkAnimation;
    private Animation<TextureRegion> stunnedAnimation;
    private TextureRegion idleFrame;
    private TextureRegion stunnedFrame;
    private float stateTime = 0f;

    // Suund — eraldi muutuja, uueneb ainult kui kiirus > FLIP_THRESHOLD
    // See väldib värelemist seismisel
    private boolean facingRight = true;

    private static final int   FRAME_W = 64;
    private static final int   FRAME_H = 64;
    private static final float DEFAULT_DRAW_W  = 1.95f;
    private static final float DEFAULT_DRAW_H  = 1.52f;
    private static final float DEFAULT_DRAW_OFFSET_Y = 0.06f;
    private static float drawWidth = DEFAULT_DRAW_W;
    private static float drawHeight = DEFAULT_DRAW_H;
    private static float drawOffsetY = DEFAULT_DRAW_OFFSET_Y;

    // Aeglasem animatsioon — 0.1f oli liiga kiire
    private static final float WALK_FRAME_DURATION    = 0.18f;
    private static final float STUNNED_FRAME_DURATION = 0.45f;
    private static final int WALK_ROW = 1;
    private static final int STUNNED_ROW = 4;

    // Minimaalne kiirus suuna muutmiseks — väldib värelemist
    private static final float FLIP_THRESHOLD = 0.15f;

    public LabEnemy(World world, float x, float y) {
        super(world, x, y);
        body.setUserData("LAB_ENEMY");

        if (Gdx.gl != null) {
            labTexture = new Texture(Gdx.files.internal("images/goblin.png"));

            TextureRegion[] walkFrames = new TextureRegion[8];
            for (int i = 0; i < 8; i++) {
                walkFrames[i] = new TextureRegion(labTexture, i * FRAME_W, WALK_ROW * FRAME_H, FRAME_W, FRAME_H);
            }
            walkAnimation = new Animation<>(WALK_FRAME_DURATION, walkFrames);
            idleFrame = new TextureRegion(labTexture, 0, WALK_ROW * FRAME_H, FRAME_W, FRAME_H);

            TextureRegion[] stunnedFrames = new TextureRegion[2];
            for (int i = 0; i < 2; i++) {
                stunnedFrames[i] = new TextureRegion(labTexture, (i + 1) * FRAME_W, STUNNED_ROW * FRAME_H, FRAME_W, FRAME_H);
            }
            stunnedAnimation = new Animation<>(STUNNED_FRAME_DURATION, stunnedFrames);
            stunnedFrame = stunnedFrames[0];
        }
    }

    // -------------------------------------------------------------------------
    // Stun — kutsutakse kui kivi tabab
    // -------------------------------------------------------------------------
    public void stun() {
        if (dead) return;
        stunned = true;
        body.setUserData("LAB_ENEMY_STUNNED");
        stunTimer = STUN_DURATION;
        stateTime = 0f;
        forceReturnToPatrol();
        body.setLinearVelocity(0, 0);
        GameLog.debug("LabEnemy", "LabEnemy stunned.");
    }

    // -------------------------------------------------------------------------
    // setNetworkStunned — klient peegeldab serveri olekut
    // -------------------------------------------------------------------------
    public void setNetworkStunned(boolean value) {
        if (this.stunned != value) {
            this.stunned = value;
            stateTime = 0f;
        }
        body.setUserData(value ? "LAB_ENEMY_STUNNED" : "LAB_ENEMY");
        if (value) body.setLinearVelocity(0, 0);
    }

    // -------------------------------------------------------------------------
    // Antidote
    // -------------------------------------------------------------------------
    public void applyAntidote() {
        if (!stunned || dead) return;
        dead = true;
        body.setUserData("LAB_ENEMY_DEAD");
        setActive(false);
    }

    public void setDead(boolean dead) {
        this.dead = dead;
        if (dead) {
            body.setUserData("LAB_ENEMY_DEAD");
            setActive(false);
        } else if (!stunned) {
            body.setUserData("LAB_ENEMY");
        }
    }

    // -------------------------------------------------------------------------
    // Update
    // -------------------------------------------------------------------------
    @Override
    public void update(Player player, float delta) {
        if (dead || !isActive()) return;

        if (stunned) {
            stunTimer -= delta;
            body.setLinearVelocity(0, 0);
            if (stunTimer <= 0f) {
                stunned = false;
                body.setUserData("LAB_ENEMY");
                stateTime = 0f;
            }
            return;
        }

        super.update(player, delta);
    }

    // -------------------------------------------------------------------------
    // Render
    // -------------------------------------------------------------------------
    @Override
    public void render(SpriteBatch batch) {
        if (dead || !isActive()) return;
        if (labTexture == null) return;

        stateTime += Gdx.graphics.getDeltaTime();

        // Vali animatsiooni frame
        TextureRegion frame;
        if (stunned) {
            frame = stunnedAnimation != null
                ? stunnedAnimation.getKeyFrame(stateTime, true)
                : stunnedFrame;
        } else if (body.getLinearVelocity().len() > FLIP_THRESHOLD) {
            frame = walkAnimation.getKeyFrame(stateTime, true);
        } else {
            frame = idleFrame;
        }

        // Uuenda suunda ainult piisava kiirusega — väldib värelemist seismisel
        float vx = body.getLinearVelocity().x;
        if (!stunned) {
            if (vx < -FLIP_THRESHOLD) facingRight = false;
            else if (vx > FLIP_THRESHOLD) facingRight = true;
        }

        float drawX = body.getPosition().x - drawWidth / 2f;
        float drawY = body.getPosition().y - drawHeight / 2f + drawOffsetY;
        if (facingRight) {
            batch.draw(frame, drawX, drawY, drawWidth, drawHeight);
        } else {
            batch.draw(frame, drawX + drawWidth, drawY, -drawWidth, drawHeight);
        }
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------
    public boolean isStunned() { return stunned; }
    public boolean isDead()    { return dead; }
    @Override
    public float getStoneHitRadius() { return LAB_STONE_HIT_RADIUS; }
    public static float getDrawWidth() { return drawWidth; }
    public static float getDrawHeight() { return drawHeight; }
    public static float getDrawOffsetY() { return drawOffsetY; }

    public static void setDrawTuning(float width, float height, float offsetY) {
        drawWidth = Math.max(0.5f, width);
        drawHeight = Math.max(0.5f, height);
        drawOffsetY = MathUtils.clamp(offsetY, -1.5f, 1.5f);
    }

    public static void resetDrawTuning() {
        drawWidth = DEFAULT_DRAW_W;
        drawHeight = DEFAULT_DRAW_H;
        drawOffsetY = DEFAULT_DRAW_OFFSET_Y;
    }

    @Override
    public void dispose() {
        super.dispose();
        if (labTexture != null) labTexture.dispose();
    }
}
