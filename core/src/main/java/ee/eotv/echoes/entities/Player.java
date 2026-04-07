package ee.eotv.echoes.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Camera;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.physics.box2d.*;
import box2dLight.ConeLight;
import box2dLight.RayHandler;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

public class Player {
    public static final short CATEGORY_PLAYER = 0x0002;

    public interface ActionListener {
        void onStep(Player player);
        void onLightToggle(Player player, boolean lightOn);
        void onFlashlightCrank(Player player);
    }

    public enum Role {
        ALL,
        FLASHLIGHT,
        STONES
    }

    public static NetMessages.Role toNetRole(Role roleValue) {
        if (roleValue == null) return NetMessages.Role.FLASHLIGHT;
        if (roleValue == Role.STONES) return NetMessages.Role.STONES;
        return NetMessages.Role.FLASHLIGHT;
    }

    public static Role fromNetRole(NetMessages.Role roleValue) {
        if (roleValue == null) return Role.FLASHLIGHT;
        if (roleValue == NetMessages.Role.STONES) return Role.STONES;
        return Role.FLASHLIGHT;
    }

    private Body body;
    private ConeLight flashlight;
    private RayHandler rayHandler;

    private float walkSpeed = 4.0f;
    private float runSpeed = 8.0f;
    public boolean isRunning = false;
    public boolean isMoving = false;
    public boolean isLightOn = true;
    private Role role = Role.ALL;
    private ActionListener actionListener;

    // Stamina and sanity
    public float maxStamina = 100f;
    public float stamina = 100f;
    private boolean isExhausted = false;
    public float maxSanity = 100f;
    private float sanity = 100f;

    // Inventory
    public int ammo = 3;
    public boolean hasKeycard = false;
    public boolean hasSlingshot = false; // [NEW] Level 3 — STONES only
    public boolean hasAntidote  = false; // [NEW] Level 3 — FLASHLIGHT only

    private float stepTimer = 0;
    private float maxFlashlightCharge = GameConfig.Player.FLASHLIGHT_MAX_CHARGE;
    private float flashlightCharge = GameConfig.Player.FLASHLIGHT_MAX_CHARGE;
    private float flashlightDrainPerSecond = GameConfig.Player.FLASHLIGHT_DRAIN_PER_SECOND;
    private float flashlightChargePerSecond = GameConfig.Player.FLASHLIGHT_CHARGE_PER_SECOND;
    private static final float FLASHLIGHT_RELIGHT_THRESHOLD_SECONDS = 5f;
    private boolean infiniteFlashlight = false;
    private float crankPulseTimer = 0f;
    private float crankPulseInterval = 0.45f;
    private boolean lowBatteryFlickerOn = false;
    private float lowBatteryFlickerTimer = 0f;
    private float lowBatteryFlickerDuration = 0f;
    private boolean relightOnCharge = false;

    // Animation state
    private Texture texture;
    private Texture flashlightTexture;
    private Animation<TextureRegion> runAnimation;
    private TextureRegion idleFrame;
    private float stateTime;
    private boolean facingRight = true;
    private boolean isDowned = false;
    private boolean isFrozen = false;
    private boolean godMode = false;
    private float flashlightDistance = 30f;
    private int flashlightRays = 320;
    private float flashlightCone = 32f;
    private Color flashlightColor = new Color(1f, 1f, 0.9f, 1f);

    private float currentAngle = 0f;

    public Player(World world, RayHandler rayHandler, float x, float y) {
        this.rayHandler = rayHandler;
        BodyDef bodyDef = new BodyDef();
        bodyDef.type = BodyDef.BodyType.DynamicBody;
        bodyDef.position.set(x, y);
        bodyDef.fixedRotation = true;
        body = world.createBody(bodyDef);
        body.setUserData("PLAYER");

        CircleShape shape = new CircleShape();
        shape.setRadius(0.4f);
        Fixture fixture = body.createFixture(shape, 1.0f);
        Filter filter = fixture.getFilterData();
        filter.categoryBits = CATEGORY_PLAYER;
        fixture.setFilterData(filter);
        shape.dispose();

        if (rayHandler != null) {
            createFlashlight(x, y);
        }

        if (Gdx.gl != null) {
            texture = new Texture(Gdx.files.internal("images/characters.png"));

            int frameWidth = 20;
            int frameHeight = 35;
            int startX = 9;
            int startY = 35;
            int padding = 12;

            TextureRegion[] walkFrames = new TextureRegion[4];
            for (int i = 0; i < 4; i++) {
                walkFrames[i] = new TextureRegion(
                    texture,
                    startX + (i * (frameWidth + padding)),
                    startY,
                    frameWidth,
                    frameHeight
                );
            }
            runAnimation = new Animation<>(0.1f, walkFrames);
            idleFrame = new TextureRegion(texture, startX, startY, frameWidth, frameHeight);
            flashlightTexture = new Texture(Gdx.files.internal("images/flashlight_ui.png"));
            flashlightTexture.setFilter(Texture.TextureFilter.Nearest, Texture.TextureFilter.Nearest);
        }

        stateTime = 0f;
    }

    public void render(SpriteBatch batch) {
        if (texture == null || runAnimation == null || idleFrame == null) return;
        if (!isLightOn && flashlight != null) {
            flashlight.remove();
            flashlight = null;
        } else if (isLightOn && flashlight == null && rayHandler != null) {
            createFlashlight(body.getPosition().x, body.getPosition().y);
        }
        stateTime += Gdx.graphics.getDeltaTime();

        if (flashlight != null) {
            flashlight.setPosition(body.getPosition().x, body.getPosition().y);
            flashlight.setDirection(currentAngle);
            flashlight.setActive(!lowBatteryFlickerOn);
        }

        TextureRegion currentFrame;
        if (isMoving) {
            currentFrame = runAnimation.getKeyFrame(stateTime, true);
        } else {
            currentFrame = idleFrame;
        }

        float velocityX = body.getLinearVelocity().x;
        if (velocityX < -0.1f) {
            facingRight = false;
        } else if (velocityX > 0.1f) {
            facingRight = true;
        }

        if (!facingRight && !currentFrame.isFlipX()) {
            currentFrame.flip(true, false);
        } else if (facingRight && currentFrame.isFlipX()) {
            currentFrame.flip(true, false);
        }

        batch.draw(currentFrame,
            body.getPosition().x - 0.5f,
            body.getPosition().y - 0.5f,
            1f, 1f);

        if (canUseFlashlight() && isLightOn && flashlightTexture != null) {
            float flashlightWidth = 0.56f;
            float flashlightHeight = 0.22f;
            float pivotX = body.getPosition().x + (facingRight ? 0.18f : -0.18f);
            float pivotY = body.getPosition().y - 0.08f;
            float drawX = pivotX - flashlightWidth * 0.18f;
            float drawY = pivotY - flashlightHeight * 0.5f;
            float rotation = currentAngle;
            batch.draw(
                flashlightTexture,
                drawX,
                drawY,
                flashlightWidth * 0.18f,
                flashlightHeight * 0.5f,
                flashlightWidth,
                flashlightHeight,
                1f,
                1f,
                rotation,
                0,
                0,
                flashlightTexture.getWidth(),
                flashlightTexture.getHeight(),
                false,
                false
            );
        }

        // [NEW] Render slingshot on player if equipped
        if (hasSlingshot) {
            TextureRegion slingshotRegion = Item.getSlingshotRegion();
            if (slingshotRegion != null) {
                float slingshotSize = 0.6f;
                float offsetX = facingRight ? 0.35f : -0.35f;
                float offsetY = 0.2f;
                float drawX = body.getPosition().x + offsetX - slingshotSize * 0.5f;
                float drawY = body.getPosition().y + offsetY - slingshotSize * 0.5f;
                if (facingRight) {
                    batch.draw(slingshotRegion, drawX, drawY, slingshotSize, slingshotSize);
                } else {
                    batch.draw(slingshotRegion, drawX + slingshotSize, drawY, -slingshotSize, slingshotSize);
                }
            }
        }
    }

    /**
     * Collect an item, respecting role restrictions:
     *   SLINGSHOT — only STONES (or ALL) can pick up
     *   ANTIDOTE  — only FLASHLIGHT (or ALL) can pick up
     *   STONE, KEYCARD — unchanged
     *
     * Returns true if the item was actually collected.
     */
    public boolean collectItem(Item item) {
        switch (item.getType()) {
            case STONE:
                ammo++;
                return true;
            case KEYCARD:
                hasKeycard = true;
                return true;
            case SLINGSHOT:
                // [NEW] Only STONES role can pick up slingshot
                if (role == Role.STONES || role == Role.ALL) {
                    hasSlingshot = true;
                    return true;
                }
                return false;
            case ANTIDOTE:
                // [NEW] Only FLASHLIGHT role can pick up antidote
                if (role == Role.FLASHLIGHT || role == Role.ALL) {
                    hasAntidote = true;
                    return true;
                }
                return false;
            default:
                return false;
        }
    }

    /**
     * Try to apply antidote to a nearby stunned LabEnemy.
     * Called by GameScreen / GameRoom when player presses E near a LabEnemy.
     * Only FLASHLIGHT (or ALL) with hasAntidote can do this.
     *
     * Returns true if antidote was consumed.
     */
    public boolean tryApplyAntidote(LabEnemy enemy) {
        if (!hasAntidote) return false;
        if (role != Role.FLASHLIGHT && role != Role.ALL) return false;
        if (!enemy.isStunned()) return false;
        enemy.applyAntidote();
        hasAntidote = false;
        return true;
    }

    public void update(float delta, LevelManager lm, Camera camera, SoundManager sm) {
        handleInput(camera, delta, sm, lm);
        isMoving = body.getLinearVelocity().len() > 0.1f;
        updateMovementEffects(delta, lm, sm);
    }

    private void handleInput(Camera camera, float delta, SoundManager sm, LevelManager lm) {
        boolean toggleLight = KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_FLASHLIGHT);
        applyInput(buildInputFromDevice(camera, toggleLight), delta, sm, lm);
    }

    public void updateFromInput(float delta, PlayerInput input, SoundManager sm, LevelManager lm) {
        applyInput(input, delta, sm, lm);
        isMoving = body.getLinearVelocity().len() > 0.1f;
        updateMovementEffects(delta, lm, sm);
    }

    private PlayerInput buildInputFromDevice(Camera camera, boolean toggleLight) {
        PlayerInput input = new PlayerInput();
        input.toggleLight = toggleLight;
        input.wantsToRun = KeybindManager.isPressed(KeybindManager.Action.RUN);
        input.up = KeybindManager.isPressed(KeybindManager.Action.MOVE_UP);
        input.down = KeybindManager.isPressed(KeybindManager.Action.MOVE_DOWN);
        input.left = KeybindManager.isPressed(KeybindManager.Action.MOVE_LEFT);
        input.right = KeybindManager.isPressed(KeybindManager.Action.MOVE_RIGHT);
        input.crankFlashlight = KeybindManager.isPressed(KeybindManager.Action.CRANK_FLASHLIGHT);

        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        float angleRad = MathUtils.atan2(mouse.y - body.getPosition().y, mouse.x - body.getPosition().x);
        input.aimAngle = angleRad * MathUtils.radDeg;
        return input;
    }

    private void applyInput(PlayerInput input, float delta, SoundManager sm, LevelManager lm) {
        if (input == null) return;

        if (isFrozen) {
            input.up = false;
            input.down = false;
            input.left = false;
            input.right = false;
            input.wantsToRun = false;
        }

        if (input.toggleLight && canUseFlashlight() && !isDowned && flashlightCharge > 0f) {
            setLightOn(!isLightOn);
            if (!isLightOn) {
                relightOnCharge = false;
            }
            if (actionListener != null) {
                actionListener.onLightToggle(this, isLightOn);
            } else if (sm != null) {
                if (isLightOn) sm.playLightOn(); else sm.playLightOff();
            }
        }

        updateFlashlightEnergy(input.crankFlashlight && !isDowned && canUseFlashlight(), delta);
        if (input.crankFlashlight && !isDowned && canUseFlashlight()) {
            crankPulseTimer += delta;
            if (crankPulseTimer >= crankPulseInterval) {
                crankPulseTimer = 0f;
                emitDynamoPulse(sm, lm);
            }
        } else {
            crankPulseTimer = 0f;
        }

        boolean wantsToRun = input.wantsToRun && !isDowned;

        if (isExhausted) {
            if (stamina > 25f) isExhausted = false;
            wantsToRun = false;
        }

        if (wantsToRun && stamina > 0 && isMoving) {
            isRunning = true;
            stamina -= delta * 30f;
            if (stamina <= 0) {
                stamina = 0;
                isExhausted = true;
            }
        } else {
            isRunning = false;
            if (stamina < maxStamina) {
                stamina += delta * 15f;
                if (stamina > maxStamina) stamina = maxStamina;
            }
        }

        float currentSpeed = (isRunning ? runSpeed : walkSpeed) * (isDowned ? 0.25f : 1f);
        float vx = 0, vy = 0;
        if (input.up) vy = currentSpeed;
        if (input.down) vy = -currentSpeed;
        if (input.left) vx = -currentSpeed;
        if (input.right) vx = currentSpeed;
        if (isFrozen) {
            body.setLinearVelocity(0, 0);
        } else {
            body.setLinearVelocity(vx, vy);
        }

        currentAngle = input.aimAngle;
    }

    private void updateMovementEffects(float delta, LevelManager lm, SoundManager sm) {
        if (isMoving) {
            stepTimer += delta;
            float currentInterval = isRunning ? 0.3f : 0.6f;

            if (runAnimation != null) {
                runAnimation.setFrameDuration(isRunning ? 0.07f : 0.15f);
            }

            if (stepTimer >= currentInterval) {
                float echoRadius = isRunning ? 32f : 18f;
                Color echoColor = isRunning ?
                    new Color(0.5f, 0.7f, 1f, 0.65f) :
                    new Color(0.4f, 0.5f, 0.8f, 0.6f);
                if (isLightOn && canUseFlashlight()) {
                    echoRadius *= 0.6f;
                    echoColor.a *= 0.55f;
                }

                if (lm != null) {
                    lm.addEcho(body.getPosition().x, body.getPosition().y, echoRadius, echoColor);
                }
                if (actionListener != null) {
                    actionListener.onStep(this);
                } else if (sm != null) {
                    sm.playStep();
                }
                if (isRunning && lm != null && actionListener == null) {
                    lm.alertEnemies(body.getPosition().x, body.getPosition().y, 14f);
                }
                stepTimer = 0;
            }
        }
    }

    public Vector2 getPosition() { return body.getPosition(); }
    public Vector2 getVelocity() { return body.getLinearVelocity(); }
    public float getAimAngle() { return currentAngle; }
    public void setAimAngle(float angle) { currentAngle = angle; }

    public void setLightOn(boolean lightOn) {
        isLightOn = lightOn && canUseFlashlight() && flashlightCharge > 0f;
        if (isLightOn) {
            relightOnCharge = true;
        }
        if (!isLightOn) {
            if (flashlight != null) {
                flashlight.remove();
                flashlight = null;
            }
            return;
        }
        if (flashlight == null && rayHandler != null) {
            createFlashlight(body.getPosition().x, body.getPosition().y);
        }
    }

    public void setPosition(float x, float y) {
        body.setTransform(x, y, body.getAngle());
        body.setLinearVelocity(0f, 0f);
        if (flashlight != null) {
            flashlight.setPosition(x, y);
        }
    }

    public void setNetworkState(float x, float y, float vx, float vy, boolean lightOn, boolean running,
                                boolean moving, float staminaValue, float sanityValue, int ammoValue,
                                boolean hasKeycardValue, float aimAngle, Role roleValue, boolean downed,
                                float flashlightChargeValue, boolean infiniteFlashlightValue,
                                boolean hasSlingshotValue, boolean hasAntidoteValue) {
        body.setTransform(x, y, body.getAngle());
        body.setLinearVelocity(vx, vy);
        infiniteFlashlight = infiniteFlashlightValue;
        flashlightCharge = Math.max(0f, Math.min(maxFlashlightCharge, flashlightChargeValue));
        setLightOn(lightOn && canUseFlashlight(roleValue));
        isRunning = running;
        isMoving = moving;
        stamina = staminaValue;
        sanity = sanityValue;
        ammo = ammoValue;
        hasKeycard = hasKeycardValue;
        currentAngle = aimAngle;
        isDowned = downed;
        if (roleValue != null) role = roleValue;
        hasSlingshot = hasSlingshotValue; // [NEW]
        hasAntidote  = hasAntidoteValue;  // [NEW]
    }

    public void setNetworkState(float x, float y, float vx, float vy, boolean lightOn, boolean running,
                                boolean moving, float staminaValue, float sanityValue, int ammoValue,
                                boolean hasKeycardValue, float aimAngle, Role roleValue, boolean downed,
                                float flashlightChargeValue, boolean infiniteFlashlightValue) {
        setNetworkState(
            x, y, vx, vy, lightOn, running, moving, staminaValue, sanityValue, ammoValue,
            hasKeycardValue, aimAngle, roleValue, downed, flashlightChargeValue, infiniteFlashlightValue,
            hasSlingshot, hasAntidote
        );
    }

    public void syncNetworkStateNonPos(boolean lightOn, boolean running, boolean moving, float staminaValue,
                                       float sanityValue, int ammoValue, boolean hasKeycardValue, float aimAngle,
                                       Role roleValue, boolean downed, float flashlightChargeValue,
                                       boolean infiniteFlashlightValue,
                                       boolean hasSlingshotValue, boolean hasAntidoteValue) {
        infiniteFlashlight = infiniteFlashlightValue;
        flashlightCharge = Math.max(0f, Math.min(maxFlashlightCharge, flashlightChargeValue));
        setLightOn(lightOn && canUseFlashlight(roleValue));
        isRunning = running;
        isMoving = moving;
        stamina = staminaValue;
        sanity = sanityValue;
        ammo = ammoValue;
        hasKeycard = hasKeycardValue;
        currentAngle = aimAngle;
        isDowned = downed;
        if (roleValue != null) role = roleValue;
        hasSlingshot = hasSlingshotValue; // [NEW]
        hasAntidote  = hasAntidoteValue;  // [NEW]
    }

    public void syncNetworkStateNonPos(boolean lightOn, boolean running, boolean moving, float staminaValue,
                                       float sanityValue, int ammoValue, boolean hasKeycardValue, float aimAngle,
                                       Role roleValue, boolean downed, float flashlightChargeValue,
                                       boolean infiniteFlashlightValue) {
        syncNetworkStateNonPos(
            lightOn, running, moving, staminaValue, sanityValue, ammoValue, hasKeycardValue, aimAngle,
            roleValue, downed, flashlightChargeValue, infiniteFlashlightValue, hasSlingshot, hasAntidote
        );
    }

    public Role getRole() { return role; }

    public void setRole(Role role) {
        this.role = role;
        if (!canUseFlashlight()) {
            setLightOn(false);
        }
    }

    public boolean isDowned() { return isDowned; }

    public void setDowned(boolean downed) {
        if (downed && godMode) {
            isDowned = false;
            return;
        }
        isDowned = downed;
        if (isDowned) {
            isRunning = false;
            setLightOn(false);
        }
    }

    public void setFrozen(boolean frozen) {
        isFrozen = frozen;
        if (isFrozen) {
            body.setLinearVelocity(0, 0);
        }
    }

    public void setActionListener(ActionListener listener) {
        this.actionListener = listener;
    }

    public boolean canUseFlashlight() { return canUseFlashlight(role); }
    public boolean canThrowStones() { return !isDowned && (role == Role.ALL || role == Role.STONES); }
    public boolean isRunning() { return isRunning; }
    public boolean isMoving() { return isMoving; }
    public boolean isLightOn() { return isLightOn; }
    public boolean isGodMode() { return godMode; }
    public void setGodMode(boolean value) {
        godMode = value;
        if (godMode) {
            isDowned = false;
        }
    }
    public float getMaxStamina() { return maxStamina; }
    public float getStamina() { return stamina; }
    public void setStamina(float value) { stamina = Math.max(0f, Math.min(maxStamina, value)); }
    public float getMaxSanity() { return maxSanity; }
    public int getAmmo() { return ammo; }
    public void setAmmo(int ammoValue) { ammo = Math.max(0, ammoValue); }
    public void addAmmo(int amount) { ammo = Math.max(0, ammo + amount); }
    public boolean hasKeycard() { return hasKeycard; }
    public void setHasKeycard(boolean value) { hasKeycard = value; }

    public float getSanity() { return sanity; }
    public void setSanity(float value) { sanity = Math.max(0f, Math.min(maxSanity, value)); }
    public boolean isSanityLow() { return sanity <= 40f; }
    public boolean isSanityCritical() { return sanity <= 20f; }

    public float getFlashlightCharge() { return flashlightCharge; }
    public float getMaxFlashlightCharge() { return maxFlashlightCharge; }
    public void setFlashlightCharge(float value) {
        flashlightCharge = Math.max(0f, Math.min(maxFlashlightCharge, value));
        if (flashlightCharge <= 0f && isLightOn) setLightOn(false);
    }

    public boolean isInfiniteFlashlight() { return infiniteFlashlight; }
    public void setInfiniteFlashlight(boolean infiniteFlashlight) {
        this.infiniteFlashlight = infiniteFlashlight;
        if (infiniteFlashlight) {
            flashlightCharge = maxFlashlightCharge;
            relightOnCharge = true;
            if (canUseFlashlight()) setLightOn(true);
        }
    }

    public float getFlashlightChargeRatio() {
        if (maxFlashlightCharge <= 0f) return 0f;
        return Math.max(0f, Math.min(1f, flashlightCharge / maxFlashlightCharge));
    }

    public float getFlashlightSecondsLeft() {
        if (flashlightDrainPerSecond <= 0f) return 0f;
        return flashlightCharge / flashlightDrainPerSecond;
    }

    private boolean canUseFlashlight(Role roleValue) {
        return roleValue == Role.ALL || roleValue == Role.FLASHLIGHT;
    }

    public static class PlayerInput {
        public boolean up;
        public boolean down;
        public boolean left;
        public boolean right;
        public boolean wantsToRun;
        public boolean toggleLight;
        public boolean crankFlashlight;
        public float aimAngle;

        public PlayerInput setUp(boolean value) { up = value; return this; }
        public PlayerInput setDown(boolean value) { down = value; return this; }
        public PlayerInput setLeft(boolean value) { left = value; return this; }
        public PlayerInput setRight(boolean value) { right = value; return this; }
        public PlayerInput setWantsToRun(boolean value) { wantsToRun = value; return this; }
        public PlayerInput setToggleLight(boolean value) { toggleLight = value; return this; }
        public PlayerInput setCrankFlashlight(boolean value) { crankFlashlight = value; return this; }
        public PlayerInput setAimAngle(float value) { aimAngle = value; return this; }
    }

    public void dispose() {
        if (flashlight != null) {
            flashlight.remove();
            flashlight = null;
        }
        if (texture != null) texture.dispose();
        if (flashlightTexture != null) flashlightTexture.dispose();
    }

    private void createFlashlight(float x, float y) {
        flashlight = new ConeLight(rayHandler, flashlightRays, flashlightColor, flashlightDistance, x, y, currentAngle, flashlightCone);
        flashlight.setContactFilter((short) 0x0001, (short) 0, (short) ~CATEGORY_PLAYER);
        flashlight.setSoft(true);
        flashlight.setXray(false);
    }

    private void updateFlashlightEnergy(boolean cranking, float delta) {
        if (infiniteFlashlight) {
            flashlightCharge = maxFlashlightCharge;
            lowBatteryFlickerOn = false;
            lowBatteryFlickerTimer = 0f;
            lowBatteryFlickerDuration = 0f;
            return;
        }
        if (isLightOn) {
            flashlightCharge = Math.max(0f, flashlightCharge - flashlightDrainPerSecond * delta);
            if (flashlightCharge <= 0f) {
                relightOnCharge = true;
                setLightOn(false);
            }
        }
        if (cranking) {
            flashlightCharge = Math.min(maxFlashlightCharge, flashlightCharge + flashlightChargePerSecond * delta);
            if (!isLightOn && relightOnCharge
                && getFlashlightSecondsLeft() >= FLASHLIGHT_RELIGHT_THRESHOLD_SECONDS
                && canUseFlashlight()) {
                setLightOn(true);
            }
        }
        updateLowBatteryFlicker(delta);
    }

    private void emitDynamoPulse(SoundManager sm, LevelManager lm) {
        if (actionListener != null) {
            actionListener.onFlashlightCrank(this);
            return;
        }
        if (sm != null) sm.playDynamo();
        if (lm != null) {
            float x = body.getPosition().x;
            float y = body.getPosition().y;
            float radius = GameConfig.Player.DYNAMO_PULSE_RADIUS;
            lm.addEcho(x, y, radius, new Color(0.95f, 0.9f, 0.35f, 0.9f));
            lm.registerSoundPlatePulse(x, y, radius);
            lm.alertEnemies(x, y, radius);
        }
    }

    private void updateLowBatteryFlicker(float delta) {
        if (!isLightOn) {
            lowBatteryFlickerOn = false;
            lowBatteryFlickerTimer = 0f;
            lowBatteryFlickerDuration = 0f;
            return;
        }

        float ratio = getFlashlightChargeRatio();
        if (ratio > 0.22f) {
            lowBatteryFlickerOn = false;
            lowBatteryFlickerDuration = 0f;
            return;
        }

        if (lowBatteryFlickerDuration > 0f) {
            lowBatteryFlickerDuration -= delta;
            lowBatteryFlickerOn = lowBatteryFlickerDuration > 0f;
            return;
        }

        lowBatteryFlickerOn = false;
        lowBatteryFlickerTimer -= delta;
        if (lowBatteryFlickerTimer > 0f) return;

        float intensity = (0.22f - ratio) / 0.22f;
        float chance = 0.14f + 0.28f * intensity;
        if (MathUtils.random() < chance) {
            lowBatteryFlickerDuration = MathUtils.random(0.03f, 0.08f);
            lowBatteryFlickerOn = true;
        }
        lowBatteryFlickerTimer = MathUtils.random(0.35f, 0.9f);
    }
}
