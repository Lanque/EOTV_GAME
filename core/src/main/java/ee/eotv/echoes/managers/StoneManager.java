package ee.eotv.echoes.managers;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.box2d.*;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.ArrayList;
import java.util.Iterator;

public class StoneManager {
    public interface StoneImpactListener {
        void onStoneImpact(float x, float y, float radius, Color color, boolean enemyHit);
    }

    public interface StoneThrowListener {
        void onStoneThrow(float x, float y, float dirX, float dirY, float power);
    }

    public interface StoneFlightListener {
        void onStoneFlight(float x, float y, float vx, float vy);
    }

    private class Stone {
        Body body;
        float timeAlive = 0;
        float trailTimer = 0;
        Player thrower;
        public Stone(Body b, Player thrower) {
            this.body = b;
            this.thrower = thrower;
        }
    }

    private World world;
    private LevelManager levelManager;
    private SoundManager soundManager;
    private ArrayList<Stone> stones = new ArrayList<>();
    private ShapeRenderer shapeRenderer;

    public float currentPower = 0f;
    public float maxPower = GameConfig.Stone.MAX_POWER;
    public boolean isCharging = false;
    private StoneImpactListener impactListener;
    private StoneThrowListener throwListener;
    private StoneFlightListener flightListener;

    private static final float HIT_RADIUS = 0.8f;
    private static final float MIN_THROW_DISTANCE = GameConfig.Stone.MIN_THROW_DISTANCE;
    private static final float POWER_PER_WORLD_UNIT = GameConfig.Stone.POWER_PER_WORLD_UNIT;
    private static final float MIN_THROW_POWER = GameConfig.Stone.MIN_THROW_POWER;
    private static final float AIM_EPSILON = 0.0001f;

    public StoneManager(World world, LevelManager lm, SoundManager sm) {
        this.world = world;
        this.levelManager = lm;
        this.soundManager = sm;
    }

    public void setImpactListener(StoneImpactListener listener) { this.impactListener = listener; }
    public void setThrowListener(StoneThrowListener listener)   { this.throwListener = listener; }
    public void setFlightListener(StoneFlightListener listener) { this.flightListener = listener; }
    public void setChargeState(float power, boolean charging) {
        currentPower = Math.max(0f, Math.min(power, maxPower));
        isCharging = charging;
    }

    public void resetCharge() {
        currentPower = 0f;
        isCharging = false;
    }

    public void setMaxPower(float value) {
        maxPower = Math.max(0.1f, value);
        currentPower = Math.min(currentPower, maxPower);
    }

    public float getCurrentPower() {
        return currentPower;
    }

    public float getMaxPower() {
        return maxPower;
    }

    public boolean isCharging() {
        return isCharging;
    }

    public void handleInput(Player p, Camera cam) {
        if (!p.canThrowStones()) {
            resetCharge();
            return;
        }
        if (Gdx.input.isButtonPressed(Input.Buttons.LEFT) && p.getAmmo() > 0) {
            isCharging = true;
            currentPower = computeChargePower(p, cam);
        } else if (isCharging) {
            currentPower = computeChargePower(p, cam);
            Vector2 aimVector = getAimVector(p, cam);
            if (canReleaseThrow(aimVector, currentPower) && throwStone(p.getPosition(), aimVector.nor(), currentPower, p)) {
                if (throwListener != null) {
                    throwListener.onStoneThrow(p.getPosition().x, p.getPosition().y, aimVector.x, aimVector.y, currentPower);
                } else if (soundManager != null) {
                    soundManager.playThrow();
                }
                p.setAmmo(p.getAmmo() - 1);
            }
            resetCharge();
        }
    }

    public void renderTrajectory(Player player, Camera camera) {
        if (!isCharging || currentPower < MIN_THROW_POWER) return;
        if (shapeRenderer == null) shapeRenderer = new ShapeRenderer();

        Vector2 startPos = player.getPosition();
        Vector2 aimVector = getAimVector(player, camera);
        if (aimVector.len2() <= AIM_EPSILON) {
            return;
        }
        Vector2 dir = aimVector.nor();

        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        float distance = (currentPower / 0.0628f) * 0.6f;

        shapeRenderer.setProjectionMatrix(camera.combined);
        shapeRenderer.begin(ShapeRenderer.ShapeType.Filled);
        int dots = 12;
        for (int i = 1; i <= dots; i++) {
            float step = (distance / dots) * i;
            float dotX = startPos.x + dir.x * (step + 0.7f);
            float dotY = startPos.y + dir.y * (step + 0.7f);
            float alpha = 1.0f - ((float) i / dots) * 0.5f;
            shapeRenderer.setColor(0.4f, 0.8f, 1f, alpha);
            float size = 0.12f - (i * 0.005f);
            shapeRenderer.circle(dotX, dotY, size, 8);
        }
        shapeRenderer.setColor(1, 1, 1, 0.8f);
        shapeRenderer.circle(startPos.x + dir.x * (distance + 0.7f),
            startPos.y + dir.y * (distance + 0.7f), 0.15f, 10);
        shapeRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    public float computeChargePower(Player player, Camera camera) {
        if (player == null || camera == null) {
            return 0f;
        }
        return computeChargePower(getAimVector(player, camera).len());
    }

    public void throwStoneFromNetwork(Player p, float targetX, float targetY, float power) {
        if (!p.canThrowStones() || p.getAmmo() <= 0) return;
        Vector2 pos = p.getPosition();
        Vector2 aimVector = new Vector2(targetX - pos.x, targetY - pos.y);
        float clampedPower = Math.min(power, maxPower);
        if (!canReleaseThrow(aimVector, clampedPower)) {
            return;
        }
        Vector2 dir = aimVector.nor();
        if (!throwStone(pos, dir, clampedPower, p)) {
            return;
        }
        p.setAmmo(p.getAmmo() - 1);
        if (throwListener != null) {
            throwListener.onStoneThrow(pos.x, pos.y, dir.x, dir.y, clampedPower);
        } else if (soundManager != null) {
            soundManager.playThrow();
        }
    }

    private boolean throwStone(Vector2 pos, Vector2 dir, float power, Player thrower) {
        if (world == null || pos == null || dir == null || dir.len2() <= AIM_EPSILON || power < MIN_THROW_POWER) {
            return false;
        }
        BodyDef def = new BodyDef();
        def.type = BodyDef.BodyType.DynamicBody;
        def.position.set(pos.x + dir.x * 0.7f, pos.y + dir.y * 0.7f);
        def.bullet = true;
        Body b = world.createBody(def);
        b.setUserData("STONE");
        CircleShape s = new CircleShape();
        s.setRadius(0.1f);
        FixtureDef fdef = new FixtureDef();
        fdef.shape = s;
        fdef.density = 2.0f;
        b.createFixture(fdef);
        s.dispose();
        b.applyLinearImpulse(new Vector2(dir).scl(power), b.getWorldCenter(), true);
        stones.add(new Stone(b, thrower));
        return true;
    }

    private float computeChargePower(float aimDistance) {
        float adjustedDistance = Math.max(0f, aimDistance - MIN_THROW_DISTANCE);
        return Math.min(adjustedDistance * POWER_PER_WORLD_UNIT, maxPower);
    }

    public static float computeChargePower(float aimDistance, float maxPower) {
        float adjustedDistance = Math.max(0f, aimDistance - MIN_THROW_DISTANCE);
        return Math.min(adjustedDistance * POWER_PER_WORLD_UNIT, Math.max(0f, maxPower));
    }

    private boolean canReleaseThrow(Vector2 aimVector, float power) {
        return aimVector != null && aimVector.len2() > AIM_EPSILON && power >= MIN_THROW_POWER;
    }

    private Vector2 getAimVector(Player player, Camera camera) {
        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        return new Vector2(mouse.x - player.getPosition().x, mouse.y - player.getPosition().y);
    }

    public void update(float delta) {
        Iterator<Stone> iter = stones.iterator();
        while (iter.hasNext()) {
            Stone s = iter.next();
            s.timeAlive += delta;
            s.trailTimer += delta;

            if (flightListener != null && s.trailTimer >= 0.03f) {
                s.trailTimer = 0f;
                Vector2 pos = s.body.getPosition();
                Vector2 vel = s.body.getLinearVelocity();
                flightListener.onStoneFlight(pos.x, pos.y, vel.x, vel.y);
            }

            if (s.timeAlive > 0.6f) {
                float echoX = s.body.getPosition().x;
                float echoY = s.body.getPosition().y;
                Color echoColor = new Color(0.4f, 0.7f, 1f, 1f);

                levelManager.addStoneEcho(echoX, echoY, 11f, echoColor);
                if (impactListener == null && soundManager != null) soundManager.playHit();

                boolean enemyHit = handleEnemyImpact(echoX, echoY, s.thrower);

                if (levelManager != null) {
                    levelManager.alertEnemies(echoX, echoY, 11f);
                }

                if (impactListener != null) {
                    impactListener.onStoneImpact(echoX, echoY, 11f, echoColor, enemyHit);
                }

                levelManager.spawnItem(Item.Type.STONE, echoX, echoY);

                world.destroyBody(s.body);
                iter.remove();
            }
        }
    }

    /**
     * Kontrollib kas kivi tabas vaenlast.
     *
     * LabEnemy stun tingimused:
     *   - STONES roll + hasSlingshot → stun (multiplayer normaalne)
     *   - ALL roll (singleplayer)    → stun alati, slingshot pole nõutud
     *   - FLASHLIGHT roll            → ei stuni (vale roll)
     *   - thrower == null            → stun alati (server-side kivi, roll pole teada)
     */
    private boolean handleEnemyImpact(float x, float y, Player thrower) {
        if (levelManager == null) return false;
        boolean hit = false;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (enemy.getPosition().dst(x, y) > HIT_RADIUS) continue;
            hit = true;
            if (enemy instanceof LabEnemy) {
                LabEnemy lab = (LabEnemy) enemy;
                if (lab.isStunned() || lab.isDead()) continue;

                boolean canStun;
                if (thrower == null) {
                    // Server-side — luba alati
                    canStun = true;
                } else if (thrower.getRole() == Player.Role.ALL) {
                    // Singleplayer — luba alati (slingshot pole nõutud)
                    canStun = true;
                } else {
                    // Multiplayer STONES roll — vajab slingshot'i
                    canStun = thrower.hasSlingshot;
                }

                if (canStun) {
                    lab.stun();
                    GameLog.debug("StoneManager", "LabEnemy stunned at (" + x + ", " + y + ").");
                }
            }
        }
        return hit;
    }
}
