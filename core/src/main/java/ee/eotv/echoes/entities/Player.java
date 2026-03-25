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
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.LevelManager;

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
    private boolean isRunning = false;
    private boolean isMoving = false;
    private boolean isLightOn = true;
    private Role role = Role.ALL;
    private ActionListener actionListener;

    // Stamina and sanity
    private float maxStamina = 100f;
    private float stamina = 100f;
    private boolean isExhausted = false;
    private float maxSanity = 100f;
    private float sanity = 100f;

    // Inventory
    private int ammo = 3;
    private boolean hasKeycard = false;

    private float stepTimer = 0;
    private float maxFlashlightCharge = 100f;
    private float flashlightCharge = 100f;
    private float flashlightDrainPerSecond = 8f;
    private float flashlightChargePerSecond = 28f;
    private boolean infiniteFlashlight = false;
    private float crankPulseTimer = 0f;
    private float crankPulseInterval = 0.45f;
    private boolean lowBatteryFlickerOn = false;
    private float lowBatteryFlickerTimer = 0f;
    private float lowBatteryFlickerDuration = 0f;

    // Animation state
    private Texture texture;
    private Animation<TextureRegion> runAnimation;
    private TextureRegion idleFrame;
    private float stateTime;
    private boolean facingRight = true;
    private boolean isDowned = false;
    private boolean isFrozen = false;
    private float flashlightDistance = 30f;
    private int flashlightRays = 320;
    private float flashlightCone = 32f;
    private Color flashlightColor = new Color(1f, 1f, 0.9f, 1f);

    // Cached flashlight angle used during rendering.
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

        // The flashlight is positioned manually so direction and placement stay explicit.
        if (rayHandler != null) {
            createFlashlight(x, y);
        }

        // --- TEXTURE/ANIMATION (skip in headless) ---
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

        // Keep the flashlight aligned with the player body each frame.
        if (flashlight != null) {
            flashlight.setPosition(body.getPosition().x, body.getPosition().y);
            flashlight.setDirection(currentAngle);
            flashlight.setActive(!lowBatteryFlickerOn);
        }

        // Choose the correct frame for movement or idle.
        TextureRegion currentFrame;
        if (isMoving) {
            currentFrame = runAnimation.getKeyFrame(stateTime, true);
        } else {
            currentFrame = idleFrame;
        }

        // Flip the sprite to match movement direction.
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

        // Draw centered on the body position.
        batch.draw(currentFrame,
            body.getPosition().x - 0.5f,
            body.getPosition().y - 0.5f,
            1f, 1f);
    }

    public void collectItem(Item item) {
        if (item.getType() == Item.Type.STONE) {
            addAmmo(1);
        } else if (item.getType() == Item.Type.KEYCARD) {
            setHasKeycard(true);
        }
    }

    public void update(float delta, LevelManager levelManager, Camera camera, SoundManager soundManager) {
        handleInput(camera, delta, soundManager, levelManager);

        isMoving = body.getLinearVelocity().len() > 0.1f;
        updateMovementEffects(delta, levelManager, soundManager);
    }

    private void handleInput(Camera camera, float delta, SoundManager soundManager, LevelManager levelManager) {
        boolean toggleLight = KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_FLASHLIGHT);
        applyInput(buildInputFromDevice(camera, toggleLight), delta, soundManager, levelManager);
    }

    public void updateFromInput(float delta, PlayerInput input, SoundManager soundManager, LevelManager levelManager) {
        applyInput(input, delta, soundManager, levelManager);
        isMoving = body.getLinearVelocity().len() > 0.1f;
        updateMovementEffects(delta, levelManager, soundManager);
    }

    private PlayerInput buildInputFromDevice(Camera camera, boolean toggleLight) {
        PlayerInput input = new PlayerInput()
            .setToggleLight(toggleLight)
            .setWantsToRun(KeybindManager.isPressed(KeybindManager.Action.RUN))
            .setUp(KeybindManager.isPressed(KeybindManager.Action.MOVE_UP))
            .setDown(KeybindManager.isPressed(KeybindManager.Action.MOVE_DOWN))
            .setLeft(KeybindManager.isPressed(KeybindManager.Action.MOVE_LEFT))
            .setRight(KeybindManager.isPressed(KeybindManager.Action.MOVE_RIGHT))
            .setCrankFlashlight(KeybindManager.isPressed(KeybindManager.Action.CRANK_FLASHLIGHT));

        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        float angleRad = MathUtils.atan2(mouse.y - body.getPosition().y, mouse.x - body.getPosition().x);
        return input.setAimAngle(angleRad * MathUtils.radDeg);
    }

    private void applyInput(PlayerInput input, float delta, SoundManager soundManager, LevelManager levelManager) {
        if (input == null) return;

        if (isFrozen) {
            input.setUp(false)
                .setDown(false)
                .setLeft(false)
                .setRight(false)
                .setWantsToRun(false);
        }

        if (input.isToggleLight() && canUseFlashlight() && !isDowned && flashlightCharge > 0f) {
            setLightOn(!isLightOn);
            if (actionListener != null) {
                actionListener.onLightToggle(this, isLightOn);
            } else if (soundManager != null) {
                if (isLightOn) soundManager.playLightOn(); else soundManager.playLightOff();
            }
        }

        updateFlashlightEnergy(input.isCrankFlashlight() && !isDowned && canUseFlashlight(), delta);
        if (input.isCrankFlashlight() && !isDowned && canUseFlashlight()) {
            crankPulseTimer += delta;
            if (crankPulseTimer >= crankPulseInterval) {
                crankPulseTimer = 0f;
                emitDynamoPulse(soundManager, levelManager);
            }
        } else {
            crankPulseTimer = 0f;
        }

        boolean wantsToRun = input.isWantsToRun() && !isDowned;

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
        if (input.isUp()) vy = currentSpeed;
        if (input.isDown()) vy = -currentSpeed;
        if (input.isLeft()) vx = -currentSpeed;
        if (input.isRight()) vx = currentSpeed;
        if (isFrozen) {
            body.setLinearVelocity(0, 0);
        } else {
            body.setLinearVelocity(vx, vy);
        }

        currentAngle = input.getAimAngle();
    }

    private void updateMovementEffects(float delta, LevelManager levelManager, SoundManager soundManager) {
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

                if (levelManager != null) {
                    levelManager.addEcho(body.getPosition().x, body.getPosition().y, echoRadius, echoColor);
                }
                if (actionListener != null) {
                    actionListener.onStep(this);
                } else if (soundManager != null) {
                    soundManager.playStep();
                }
                if (isRunning && levelManager != null && actionListener == null) {
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(body.getPosition().x, body.getPosition().y);
                            enemy.triggerAggro(0.6f);
                        }
                    }
                }
                stepTimer = 0;
            }
        }
    }

    public Vector2 getPosition() { return body.getPosition(); }

    public Vector2 getVelocity() { return body.getLinearVelocity(); }

    public float getAimAngle() { return currentAngle; }

    public void setAimAngle(float angle) {
        currentAngle = angle;
    }

    public void setLightOn(boolean lightOn) {
        isLightOn = lightOn && canUseFlashlight() && flashlightCharge > 0f;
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
                                boolean moving, float staminaValue, float sanityValue, int ammoValue, boolean hasKeycardValue,
                                float aimAngle, Role roleValue, boolean downed, float flashlightChargeValue, boolean infiniteFlashlightValue) {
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
        if (roleValue != null) {
            role = roleValue;
        }
    }

    public void syncNetworkStateNonPos(boolean lightOn, boolean running, boolean moving, float staminaValue,
                                       float sanityValue, int ammoValue, boolean hasKeycardValue, float aimAngle, Role roleValue, boolean downed,
                                       float flashlightChargeValue, boolean infiniteFlashlightValue) {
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
        if (roleValue != null) {
            role = roleValue;
        }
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

    public boolean isRunning() {
        return isRunning;
    }

    public boolean isMoving() {
        return isMoving;
    }

    public boolean isLightOn() {
        return isLightOn;
    }

    public float getMaxStamina() {
        return maxStamina;
    }

    public float getStamina() {
        return stamina;
    }

    public void setStamina(float value) {
        stamina = Math.max(0f, Math.min(maxStamina, value));
    }

    public float getMaxSanity() {
        return maxSanity;
    }

    public int getAmmo() {
        return ammo;
    }

    public void setAmmo(int value) {
        ammo = Math.max(0, value);
    }

    public void addAmmo(int amount) {
        if (amount > 0) {
            ammo += amount;
        }
    }

    public boolean hasKeycard() {
        return hasKeycard;
    }

    public void setHasKeycard(boolean hasKeycard) {
        this.hasKeycard = hasKeycard;
    }

    public float getSanity() {
        return sanity;
    }

    public void setSanity(float value) {
        sanity = Math.max(0f, Math.min(maxSanity, value));
    }

    public boolean isSanityLow() {
        return sanity <= 40f;
    }

    public boolean isSanityCritical() {
        return sanity <= 20f;
    }

    public float getFlashlightCharge() {
        return flashlightCharge;
    }

    public void setFlashlightCharge(float value) {
        flashlightCharge = Math.max(0f, Math.min(maxFlashlightCharge, value));
        if (flashlightCharge <= 0f && isLightOn) {
            setLightOn(false);
        }
    }

    public boolean isInfiniteFlashlight() {
        return infiniteFlashlight;
    }

    public void setInfiniteFlashlight(boolean infiniteFlashlight) {
        this.infiniteFlashlight = infiniteFlashlight;
        if (infiniteFlashlight) {
            flashlightCharge = maxFlashlightCharge;
            if (canUseFlashlight()) {
                setLightOn(true);
            }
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
        private boolean up;
        private boolean down;
        private boolean left;
        private boolean right;
        private boolean wantsToRun;
        private boolean toggleLight;
        private boolean crankFlashlight;
        private float aimAngle;

        public boolean isUp() {
            return up;
        }

        public PlayerInput setUp(boolean up) {
            this.up = up;
            return this;
        }

        public boolean isDown() {
            return down;
        }

        public PlayerInput setDown(boolean down) {
            this.down = down;
            return this;
        }

        public boolean isLeft() {
            return left;
        }

        public PlayerInput setLeft(boolean left) {
            this.left = left;
            return this;
        }

        public boolean isRight() {
            return right;
        }

        public PlayerInput setRight(boolean right) {
            this.right = right;
            return this;
        }

        public boolean isWantsToRun() {
            return wantsToRun;
        }

        public PlayerInput setWantsToRun(boolean wantsToRun) {
            this.wantsToRun = wantsToRun;
            return this;
        }

        public boolean isToggleLight() {
            return toggleLight;
        }

        public PlayerInput setToggleLight(boolean toggleLight) {
            this.toggleLight = toggleLight;
            return this;
        }

        public boolean isCrankFlashlight() {
            return crankFlashlight;
        }

        public PlayerInput setCrankFlashlight(boolean crankFlashlight) {
            this.crankFlashlight = crankFlashlight;
            return this;
        }

        public float getAimAngle() {
            return aimAngle;
        }

        public PlayerInput setAimAngle(float aimAngle) {
            this.aimAngle = aimAngle;
            return this;
        }
    }

    public void dispose() {
        if (flashlight != null) {
            flashlight.remove();
            flashlight = null;
        }
        if (texture != null) texture.dispose();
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
                setLightOn(false);
            }
        }
        if (cranking) {
            flashlightCharge = Math.min(maxFlashlightCharge, flashlightCharge + flashlightChargePerSecond * delta);
        }
        updateLowBatteryFlicker(delta);
    }

    private void emitDynamoPulse(SoundManager soundManager, LevelManager levelManager) {
        if (actionListener != null) {
            actionListener.onFlashlightCrank(this);
            return;
        }
        if (soundManager != null) {
            soundManager.playDynamo();
        }
        if (levelManager != null) {
            float x = body.getPosition().x;
            float y = body.getPosition().y;
            float radius = 15f;
            levelManager.addEcho(x, y, radius, new Color(0.95f, 0.9f, 0.35f, 0.9f));
            levelManager.registerSoundPlatePulse(x, y, radius);
            for (Enemy enemy : levelManager.getEnemies()) {
                if (enemy.isActive()) {
                    enemy.investigate(x, y);
                    enemy.triggerAggro(1.6f);
                }
            }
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
