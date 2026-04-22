package ee.eotv.echoes.screens.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.AntidoteStation;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.screens.gameplay.MultiplayerGameScreen;
import ee.eotv.echoes.ui.overlay.InteractionPromptOverlay;
import ee.eotv.echoes.ui.render.Hud;
import ee.eotv.echoes.ui.render.WorldRenderer;
import ee.eotv.echoes.world.level.LevelManager;

import java.util.Queue;

public final class MultiplayerClientEffectsSystem {
    private static final float ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE = 10f;

    public interface Callbacks {
        void onDisconnected();
        void onLevelRebuild(int levelIndex);
        void setMatchState(boolean gameOver, boolean victory);
    }

    private static final float REVIVE_TIME_REQUIRED = GameConfig.Revive.TIME_REQUIRED;
    private static final float LEVER_PULL_TIME = 0.75f;
    private static final float GENERATOR_REPAIR_TIME = GameConfig.Generator.REPAIR_TIME;
    private static final float ANTIDOTE_APPLY_TIME = 5f;
    private static final float ANTIDOTE_CRAFT_TIME = 10f;
    private static final float ANTIDOTE_RANGE = 1.2f;
    private static final String ANTIDOTE_CRAFT_HINT_TEXT = "Press E to craft antidote";
    private static final String ANTIDOTE_CRAFT_HOLD_TEXT = "Hold E to craft antidote";
    private static final String ANTIDOTE_CRAFT_BLOCKED_TEXT =
        "Antidote crafting is a very detailed operation, it requires constant attention and light";
    private static final String SLINGSHOT_BLOCKED_TEXT =
        "This ancient crossbow can only be wielded by a true master";
    private static final float KEYCARD_DOOR_HINT_RANGE = 1.5f;
    private static final String KEYCARD_DOOR_HINT_TEXT = "This door needs a keycard";
    private static final float SOFTWARE_DOOR_HINT_RANGE = 1.5f;
    private static final String SOFTWARE_DOOR_HINT_TEXT =
        "Door interface offline. Awaiting software activation.";
    private static final float PLATE_DOOR_HINT_RANGE = 1.5f;
    private static final String PLATE_DOOR_HINT_TEXT =
        "The door mechanism seems linked to something on the floor...";
    private static final float INTERP_DELAY_SEC = 0.03f;
    private static final float MAX_POWER = GameConfig.Stone.MAX_POWER;
    private static final float MIN_THROW_POWER = GameConfig.Stone.MIN_THROW_POWER;

    private final NetworkClient client;
    private final int localPlayerId;
    private final int remotePlayerId;
    private final float reviveRange;
    private final float generatorRepairRange;
    private final float leverInteractRange;
    private final MultiplayerWorldStateApplier worldStateApplier;
    private final SanitySystem sanitySystem;
    private final Hud.SanityHint sanityHint;

    private float currentPower = 0f;
    private boolean isCharging = false;
    private boolean pendingLocalToggle = false;
    private float lastLocalAimAngle = 0f;
    private float reviveDisplayTimer = 0f;
    private float reviveGraceTimer = 0f;
    private float antidoteHoldTimer = 0f;
    private int currentLevelIndex;

    public MultiplayerClientEffectsSystem(NetworkClient client, int localPlayerId, int remotePlayerId, float reviveRange,
                                          float generatorRepairRange, float leverInteractRange,
                                          MultiplayerWorldStateApplier worldStateApplier, SanitySystem sanitySystem,
                                          Hud.SanityHint sanityHint, int initialLevelIndex) {
        this.client = client;
        this.localPlayerId = localPlayerId;
        this.remotePlayerId = remotePlayerId;
        this.reviveRange = reviveRange;
        this.generatorRepairRange = generatorRepairRange;
        this.leverInteractRange = leverInteractRange;
        this.worldStateApplier = worldStateApplier;
        this.sanitySystem = sanitySystem;
        this.sanityHint = sanityHint;
        this.currentLevelIndex = initialLevelIndex;
    }

    public int getCurrentLevelIndex() {
        return currentLevelIndex;
    }

    public void configureTrajectory(StoneManager trajectoryManager) {
        trajectoryManager.setMaxPower(MAX_POWER);
    }

    public void updateTrajectoryPreview(Player localPlayer, StoneManager trajectoryManager) {
        boolean showTrajectory = localPlayer != null && localPlayer.canThrowStones();
        if (showTrajectory) {
            trajectoryManager.setChargeState(currentPower, isCharging);
        } else {
            trajectoryManager.resetCharge();
        }
    }

    public void updateClient(float delta, boolean allowInput, boolean overlayOpen, LevelManager levelManager,
                             Player localPlayer, Player remotePlayer, WorldRenderer worldRenderer,
                             SoundManager soundManager, OrthographicCamera camera, Callbacks callbacks) {
        if (client != null && client.isDisconnected()) {
            callbacks.onDisconnected();
            return;
        }

        if (allowInput) {
            handleClientInput(overlayOpen, localPlayer, remotePlayer, levelManager, worldRenderer, camera);
        } else {
            isCharging = false;
            currentPower = 0f;
        }

        if (!applyWorldState(levelManager, localPlayer, remotePlayer, callbacks)) {
            return;
        }

        applyLocalVisuals(localPlayer);
        levelManager.updateClient(delta);
        handleEchoEvents(levelManager, localPlayer);
        handleStoneFlightEvents(worldRenderer);
        handleSoundEvents(localPlayer, remotePlayer, levelManager, worldRenderer, soundManager);
        updateSanityEffects(delta, localPlayer, remotePlayer, levelManager, worldRenderer, soundManager);

        if (allowInput && !overlayOpen) {
            updateReviveDisplayTimer(delta, localPlayer, remotePlayer, KeybindManager.isPressed(KeybindManager.Action.INTERACT));
            updateAntidoteHoldTimer(delta, localPlayer, KeybindManager.isPressed(KeybindManager.Action.INTERACT));
        } else {
            reviveDisplayTimer = 0f;
            reviveGraceTimer = 0f;
            antidoteHoldTimer = 0f;
        }
    }

    public void renderRevivePrompt(InteractionPromptOverlay overlay, boolean paused, boolean gameOver, boolean victory,
                                   boolean developerMenuVisible, Player localPlayer, Player remotePlayer,
                                   OrthographicCamera worldCamera) {
        if (paused || gameOver || victory || developerMenuVisible || localPlayer == null || remotePlayer == null) {
            return;
        }

        boolean canRevive = !localPlayer.isDowned()
            && remotePlayer.isDowned()
            && localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange;
        boolean canShowGrace = !localPlayer.isDowned()
            && remotePlayer.isDowned()
            && reviveDisplayTimer > 0f
            && localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange + 0.6f;
        if (!canRevive && !canShowGrace) {
            return;
        }

        float progress = Math.min(reviveDisplayTimer / REVIVE_TIME_REQUIRED, 1f);
        boolean holdingInteract = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        String text = canRevive && holdingInteract
            ? "Hold E to revive"
            : (progress > 0f ? "Press E to resume revive" : "Press E to revive");
        overlay.renderPrompt(text, progress, true, new Color(0.8f, 0.2f, 0.2f, 0.9f), 0.17f, 0.135f);
    }

    public void renderGeneratorPrompt(InteractionPromptOverlay overlay, boolean paused, boolean gameOver, boolean victory,
                                      boolean developerMenuVisible, Player localPlayer, Player remotePlayer,
                                      LevelManager levelManager, OrthographicCamera worldCamera) {
        if (paused || gameOver || victory || developerMenuVisible || localPlayer == null || localPlayer.isDowned()) {
            return;
        }

        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        boolean isReviving = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        if (isReviving) {
            return;
        }

        if (findStunnedLabEnemy(localPlayer, levelManager) != null) {
            return;
        }

        Item blockedSlingshot = findBlockedSlingshotHintTarget(localPlayer, levelManager);
        if (blockedSlingshot != null) {
            overlay.renderPrompt(
                SLINGSHOT_BLOCKED_TEXT,
                0f,
                false,
                new Color(0.9f, 0.68f, 0.3f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Lever leverTarget = findLeverTarget(localPlayer, levelManager);
        if (leverTarget != null && !leverTarget.isActivated()) {
            String text = isHoldingRepair ? "Hold E to pull lever" : "Press E to pull lever";
            float progress = Math.min(leverTarget.getProgress() / LEVER_PULL_TIME, 1f);
            overlay.renderPrompt(text, progress, true, new Color(0.9f, 0.72f, 0.24f, 0.95f), 0.17f, 0.135f);
            return;
        }

        Door blockedKeycardDoor = findBlockedKeycardDoorHintTarget(localPlayer, levelManager);
        if (blockedKeycardDoor != null) {
            overlay.renderPrompt(
                KEYCARD_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.95f, 0.85f, 0.35f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Door blockedSoftwareDoor = findBlockedSoftwareDoorHintTarget(localPlayer, levelManager);
        if (blockedSoftwareDoor != null) {
            overlay.renderPrompt(
                SOFTWARE_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.55f, 0.8f, 0.95f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Door blockedPlateDoor = findBlockedPlateDoorHintTarget(localPlayer, levelManager);
        if (blockedPlateDoor != null) {
            overlay.renderPrompt(
                PLATE_DOOR_HINT_TEXT,
                0f,
                false,
                new Color(0.72f, 0.82f, 0.95f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        Generator target = findRepairTarget(localPlayer, levelManager);
        if (target == null || target.isRepaired()) {
            return;
        }

        String text = isHoldingRepair ? "Hold E to repair" : "Press E to repair";
        float progress = Math.min(target.getRepairProgress() / GENERATOR_REPAIR_TIME, 1f);
        overlay.renderPrompt(text, progress, true, new Color(0.2f, 0.8f, 0.3f, 0.9f), 0.17f, 0.135f);
    }

    public void renderAntidotePrompt(InteractionPromptOverlay overlay, boolean paused, boolean gameOver, boolean victory,
                                     boolean developerMenuVisible, Player localPlayer, LevelManager levelManager,
                                     OrthographicCamera worldCamera) {
        if (paused || gameOver || victory || developerMenuVisible || localPlayer == null || localPlayer.isDowned()) {
            return;
        }
        LabEnemy target = findStunnedLabEnemy(localPlayer, levelManager);
        if (target != null) {
            boolean holdingInteract = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
            float progress = Math.min(antidoteHoldTimer / ANTIDOTE_APPLY_TIME, 1f);
            overlay.renderPrompt(
                holdingInteract ? "Hold E to apply antidote" : "Press E to apply antidote",
                progress,
                true,
                new Color(0.35f, 0.95f, 0.45f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        AntidoteStation stationTarget = findAntidoteStationTarget(localPlayer, levelManager);
        if (stationTarget != null) {
            boolean holdingInteract = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
            float progress = Math.min(stationTarget.getProgress() / ANTIDOTE_CRAFT_TIME, 1f);
            overlay.renderPrompt(
                holdingInteract ? ANTIDOTE_CRAFT_HOLD_TEXT : ANTIDOTE_CRAFT_HINT_TEXT,
                progress,
                true,
                new Color(0.55f, 0.85f, 1f, 0.95f),
                0.17f,
                0.135f
            );
            return;
        }

        AntidoteStation blockedStation = findBlockedAntidoteStationHintTarget(localPlayer, levelManager);
        if (blockedStation != null) {
            overlay.renderPrompt(
                ANTIDOTE_CRAFT_BLOCKED_TEXT,
                0f,
                false,
                new Color(0.55f, 0.85f, 1f, 0.95f),
                0.17f,
                0.135f
            );
        }
    }

    public float computeChaseMusicIntensity(LevelManager levelManager, Player localPlayer, Player remotePlayer) {
        NetMessages.WorldState currentState = worldStateApplier.getCurrentState();
        if (localPlayer == null || levelManager == null || currentState == null || currentState.enemies == null) {
            return 0f;
        }

        float listenerX = localPlayer.getPosition().x;
        float listenerY = localPlayer.getPosition().y;
        float teammateX = remotePlayer != null ? remotePlayer.getPosition().x : listenerX;
        float teammateY = remotePlayer != null ? remotePlayer.getPosition().y : listenerY;
        float maxIntensity = 0f;
        final float chaseDistance = 7f;
        final float targetBias = 1.5f;

        for (NetMessages.EnemyState enemyState : currentState.enemies) {
            if (enemyState == null || !enemyState.active) {
                continue;
            }
            if (enemyState.index < 0 || enemyState.index >= levelManager.getEnemies().size()) {
                continue;
            }

            float dx = enemyState.x - listenerX;
            float dy = enemyState.y - listenerY;
            float distToLocal = (float) Math.sqrt(dx * dx + dy * dy);
            if (!enemyState.chasing || distToLocal > chaseDistance) {
                continue;
            }

            Enemy localEnemy = levelManager.getEnemies().get(enemyState.index);
            if (!localEnemy.hasLineOfSightTo(localPlayer.getPosition())) {
                continue;
            }

            float tx = enemyState.x - teammateX;
            float ty = enemyState.y - teammateY;
            float distToTeammate = (float) Math.sqrt(tx * tx + ty * ty);
            boolean likelyChasingLocal = remotePlayer == null || distToLocal <= distToTeammate + targetBias;
            if (!likelyChasingLocal) {
                continue;
            }

            float chaseProximity = MathUtils.clamp(1f - (distToLocal / chaseDistance), 0f, 1f);
            float intensity = 0.65f + chaseProximity * 0.35f;
            maxIntensity = Math.max(maxIntensity, intensity);
        }

        return MathUtils.clamp(maxIntensity, 0f, 1f);
    }

    private void handleClientInput(boolean overlayOpen, Player localPlayer, Player remotePlayer, LevelManager levelManager,
                                   WorldRenderer worldRenderer, OrthographicCamera camera) {
        if (client == null || localPlayer == null) {
            return;
        }

        NetMessages.InputState input = new NetMessages.InputState();
        input.playerId = localPlayerId;
        input.up = KeybindManager.isPressed(KeybindManager.Action.MOVE_UP);
        input.down = KeybindManager.isPressed(KeybindManager.Action.MOVE_DOWN);
        input.left = KeybindManager.isPressed(KeybindManager.Action.MOVE_LEFT);
        input.right = KeybindManager.isPressed(KeybindManager.Action.MOVE_RIGHT);
        input.run = KeybindManager.isPressed(KeybindManager.Action.RUN);
        input.toggleLight = KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_FLASHLIGHT);
        input.crank = KeybindManager.isPressed(KeybindManager.Action.CRANK_FLASHLIGHT);
        input.revive = !overlayOpen && KeybindManager.isPressed(KeybindManager.Action.INTERACT);

        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        float angleRad = (float) Math.atan2(mouse.y - localPlayer.getPosition().y, mouse.x - localPlayer.getPosition().x);
        input.aimAngle = (float) Math.toDegrees(angleRad);
        lastLocalAimAngle = input.aimAngle;
        client.sendInput(input);
        applyPredictedLocalMovement(input, localPlayer);

        boolean isHoldingRepair = input.revive;
        boolean isReviving = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        boolean isUsingLever = !isReviving && !localPlayer.isDowned() && isHoldingRepair
            && findLeverTarget(localPlayer, levelManager) != null;
        boolean isRepairing = !isUsingLever && !isReviving && !localPlayer.isDowned() && isHoldingRepair
            && findRepairTarget(localPlayer, levelManager) != null;

        if (input.toggleLight) {
            pendingLocalToggle = true;
        }

        if (!overlayOpen && localPlayer.canThrowStones() && !isRepairing) {
            if (Gdx.input.isButtonPressed(Input.Buttons.LEFT) && localPlayer.getAmmo() > 0) {
                isCharging = true;
                currentPower = computeStonePower(localPlayer, mouse.x, mouse.y);
            } else if (isCharging) {
                currentPower = computeStonePower(localPlayer, mouse.x, mouse.y);
                Vector2 aimVector = new Vector2(mouse.x - localPlayer.getPosition().x, mouse.y - localPlayer.getPosition().y);
                if (aimVector.len2() > 0.0001f && currentPower >= MIN_THROW_POWER) {
                    NetMessages.ThrowStone throwStone = new NetMessages.ThrowStone();
                    throwStone.playerId = localPlayerId;
                    throwStone.targetX = mouse.x;
                    throwStone.targetY = mouse.y;
                    throwStone.power = currentPower;
                    client.sendThrow(throwStone);
                    Vector2 dir = aimVector.nor();
                    worldRenderer.spawnStoneThrowParticles(localPlayer.getPosition().x, localPlayer.getPosition().y, dir.x, dir.y);
                }
                currentPower = 0f;
                isCharging = false;
            }
        } else {
            currentPower = 0f;
            isCharging = false;
        }
    }

    private boolean applyWorldState(LevelManager levelManager, Player localPlayer, Player remotePlayer, Callbacks callbacks) {
        MultiplayerWorldStateApplier.Result result = worldStateApplier.applyLatestState(
            client,
            levelManager,
            localPlayer,
            remotePlayer,
            localPlayerId,
            remotePlayerId,
            currentLevelIndex,
            INTERP_DELAY_SEC
        );
        if (!result.hasState()) {
            return true;
        }
        if (result.isLevelChanged()) {
            currentLevelIndex = result.getLevelIndex();
            callbacks.onLevelRebuild(result.getLevelIndex());
            worldStateApplier.resetAfterLevelRebuild();
            return false;
        }
        callbacks.setMatchState(result.isGameOver(), result.isVictory());
        return true;
    }

    private void applyLocalVisuals(Player localPlayer) {
        if (localPlayer == null) {
            return;
        }
        localPlayer.setAimAngle(lastLocalAimAngle);
        if (pendingLocalToggle && !localPlayer.isDowned() && localPlayer.canUseFlashlight()) {
            localPlayer.setLightOn(!localPlayer.isLightOn());
        }
        pendingLocalToggle = false;
    }

    private void applyPredictedLocalMovement(NetMessages.InputState input, Player localPlayer) {
        if (localPlayer == null || input == null) {
            return;
        }
        Player.PlayerInput predicted = new Player.PlayerInput()
            .setUp(input.up)
            .setDown(input.down)
            .setLeft(input.left)
            .setRight(input.right)
            .setWantsToRun(input.run)
            .setToggleLight(false)
            .setCrankFlashlight(input.crank)
            .setAimAngle(input.aimAngle);
        localPlayer.updateFromInput(Gdx.graphics.getDeltaTime(), predicted, null, null);
    }

    private float computeStonePower(Player localPlayer, float targetX, float targetY) {
        float distance = localPlayer.getPosition().dst(targetX, targetY);
        return StoneManager.computeChargePower(distance, MAX_POWER);
    }

    private void handleEchoEvents(LevelManager levelManager, Player localPlayer) {
        Queue<NetMessages.EchoEvent> echoes = client.getEchoEvents();
        NetMessages.EchoEvent event;
        while ((event = echoes.poll()) != null) {
            if (event.isEnemyScreamPulse && !shouldRenderEnemyScreamPulse(event.x, event.y, localPlayer, levelManager)) {
                continue;
            }
            Color color = new Color(event.r, event.g, event.b, event.a);
            if (event.isStoneImpact) {
                levelManager.addStoneEcho(event.x, event.y, event.radius, color);
            } else {
                levelManager.addEcho(event.x, event.y, event.radius, color);
            }
        }
    }

    private void handleSoundEvents(Player localPlayer, Player remotePlayer, LevelManager levelManager,
                                   WorldRenderer worldRenderer, SoundManager soundManager) {
        Queue<NetMessages.SoundEvent> sounds = client.getSoundEvents();
        NetMessages.SoundEvent event;
        while ((event = sounds.poll()) != null) {
            if (event.type == NetMessages.SoundType.THROW) {
                Vector2 dir = estimateThrowDirection(event.x, event.y, localPlayer, remotePlayer);
                worldRenderer.spawnStoneThrowParticles(event.x, event.y, dir.x, dir.y);
            }
            if (event.type == NetMessages.SoundType.HIT) {
                boolean localImpact = localPlayer != null && localPlayer.getPosition().dst(event.x, event.y) <= 9f;
                worldRenderer.spawnStoneImpactParticles(event.x, event.y, isEnemyImpact(event.x, event.y, levelManager), localImpact);
            }
            if (event.type == NetMessages.SoundType.SANITY_SCREAM) {
                worldRenderer.spawnSanityScreamEffect(event.x, event.y);
            }
            playSoundWithDistance(event.type, event.x, event.y, localPlayer, levelManager, soundManager);
        }
    }

    private void handleStoneFlightEvents(WorldRenderer worldRenderer) {
        Queue<NetMessages.StoneFlightEvent> flights = client.getStoneFlightEvents();
        NetMessages.StoneFlightEvent event;
        while ((event = flights.poll()) != null) {
            worldRenderer.spawnStoneFlightTrail(event.x, event.y, event.vx, event.vy);
        }
    }

    private Vector2 estimateThrowDirection(float x, float y, Player localPlayer, Player remotePlayer) {
        Player source = localPlayer;
        if (localPlayer != null && remotePlayer != null
            && remotePlayer.getPosition().dst(x, y) < localPlayer.getPosition().dst(x, y)) {
            source = remotePlayer;
        }
        if (source == null) {
            return new Vector2(1f, 0f);
        }
        float angleRad = source.getAimAngle() * MathUtils.degreesToRadians;
        return new Vector2(MathUtils.cos(angleRad), MathUtils.sin(angleRad));
    }

    private boolean isEnemyImpact(float x, float y, LevelManager levelManager) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) {
                continue;
            }
            if (enemy.getPosition().dst(x, y) <= enemy.getStoneHitRadius()) {
                return true;
            }
        }
        return false;
    }

    private void playSoundWithDistance(NetMessages.SoundType type, float x, float y, Player localPlayer,
                                       LevelManager levelManager, SoundManager soundManager) {
        if (localPlayer == null) {
            return;
        }
        float listenerX = localPlayer.getPosition().x;
        float listenerY = localPlayer.getPosition().y;
        float maxDist = getMaxDistance(type);

        switch (type) {
            case STEP:
                soundManager.playStepAt(x, y, listenerX, listenerY, 0.4f, maxDist);
                break;
            case THROW:
                soundManager.playThrowAt(x, y, listenerX, listenerY, 0.9f, maxDist);
                break;
            case HIT:
                soundManager.playHitAt(x, y, listenerX, listenerY, 0.8f, maxDist);
                break;
            case COLLECT:
                soundManager.playCollectAt(x, y, listenerX, listenerY, 0.7f, maxDist);
                break;
            case DOOR:
                soundManager.playDoorAt(x, y, listenerX, listenerY, 1.0f, maxDist);
                break;
            case LIGHT_ON:
                soundManager.playLightOnAt(x, y, listenerX, listenerY, 0.7f, maxDist);
                break;
            case LIGHT_OFF:
                soundManager.playLightOffAt(x, y, listenerX, listenerY, 0.7f, maxDist);
                break;
            case DYNAMO:
                soundManager.playDynamoAt(x, y, listenerX, listenerY, 0.85f, maxDist);
                break;
            case SANITY_SCREAM:
                soundManager.playHitAt(x, y, listenerX, listenerY, 0.45f, maxDist);
                break;
            case ENEMY_GROWL:
                if (isEnemySoundAudible(x, y, localPlayer, levelManager, maxDist, true)) {
                    boolean occluded = isOccluded(x, y, localPlayer, levelManager);
                    soundManager.playEnemyGrowlAt(
                        x, y, listenerX, listenerY,
                        occluded ? 0.07f : 0.16f,
                        occluded ? 4f : 7f
                    );
                }
                break;
            case ENEMY_SCREAM:
                if (isEnemySoundAudible(x, y, localPlayer, levelManager, maxDist, false)) {
                    boolean occluded = isOccluded(x, y, localPlayer, levelManager);
                    soundManager.playEnemyScreamAt(
                        x, y, listenerX, listenerY,
                        occluded ? 0.24f : 0.62f,
                        occluded ? 6.5f : 10f
                    );
                }
                break;
        }
    }

    private float getMaxDistance(NetMessages.SoundType type) {
        switch (type) {
            case STEP:
                return 10f;
            case LIGHT_ON:
            case LIGHT_OFF:
                return 12f;
            case DYNAMO:
                return 18f;
            case COLLECT:
                return 9f;
            case DOOR:
                return 16f;
            case THROW:
                return 18f;
            case HIT:
                return 20f;
            case SANITY_SCREAM:
                return 22f;
            case ENEMY_GROWL:
                return 7f;
            case ENEMY_SCREAM:
                return 10f;
            default:
                return 10f;
        }
    }

    private boolean isEnemySoundAudible(float x, float y, Player localPlayer, LevelManager levelManager,
                                        float maxDistance, boolean strictWhenOccluded) {
        if (localPlayer == null) {
            return false;
        }
        float distance = localPlayer.getPosition().dst(x, y);
        if (distance > maxDistance) {
            return false;
        }
        if (levelManager == null) {
            return true;
        }
        if (!isOccluded(x, y, localPlayer, levelManager)) {
            return true;
        }
        if (!strictWhenOccluded) {
            return true;
        }
        return distance <= maxDistance * 0.55f;
    }

    private boolean isOccluded(float x, float y, Player localPlayer, LevelManager levelManager) {
        if (localPlayer == null || levelManager == null) {
            return false;
        }
        return !levelManager.isNavigationLineClear(new Vector2(x, y), localPlayer.getPosition(), 0.2f);
    }

    private boolean shouldRenderEnemyScreamPulse(float x, float y, Player localPlayer, LevelManager levelManager) {
        if (localPlayer == null || levelManager == null) {
            return false;
        }
        if (localPlayer.getPosition().dst2(x, y)
            > ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE * ENEMY_SCREAM_PULSE_VISIBILITY_DISTANCE) {
            return false;
        }
        return !isOccluded(x, y, localPlayer, levelManager);
    }

    private void updateReviveDisplayTimer(float delta, Player localPlayer, Player remotePlayer, boolean isHoldingRevive) {
        boolean hasReviveTarget = localPlayer != null
            && remotePlayer != null
            && !localPlayer.isDowned()
            && remotePlayer.isDowned();
        if (!hasReviveTarget) {
            reviveDisplayTimer = 0f;
            reviveGraceTimer = 0f;
            return;
        }

        boolean canRevive = localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange;
        if (canRevive && isHoldingRevive) {
            reviveDisplayTimer = Math.min(reviveDisplayTimer + delta, REVIVE_TIME_REQUIRED);
            reviveGraceTimer = GameConfig.Revive.GRACE_WINDOW;
        } else {
            reviveGraceTimer = Math.max(0f, reviveGraceTimer - delta);
            if (reviveGraceTimer <= 0f) {
                reviveDisplayTimer = 0f;
            }
        }
    }

    private void updateAntidoteHoldTimer(float delta, Player localPlayer, boolean isHoldingInteract) {
        if (localPlayer == null || !isHoldingInteract) {
            antidoteHoldTimer = 0f;
            return;
        }
        antidoteHoldTimer = Math.min(ANTIDOTE_APPLY_TIME, antidoteHoldTimer + delta);
    }

    private boolean isAttemptingRevive(Player helper, Player target, boolean isHolding) {
        return GameplayRules.isAttemptingRevive(helper, target, isHolding, reviveRange);
    }

    private Generator findRepairTarget(Player player, LevelManager levelManager) {
        return GameplayRules.findRepairTarget(player, levelManager.getInteractiveRepairTargets(), generatorRepairRange);
    }

    private Lever findLeverTarget(Player player, LevelManager levelManager) {
        return GameplayRules.findLeverTarget(player, levelManager.getLevers(), leverInteractRange);
    }

    private LabEnemy findStunnedLabEnemy(Player player, LevelManager levelManager) {
        if (player == null || !player.hasAntidote) {
            return null;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            return null;
        }
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!(enemy instanceof LabEnemy) || !enemy.isActive()) {
                continue;
            }
            LabEnemy labEnemy = (LabEnemy) enemy;
            if (labEnemy.isStunned() && player.getPosition().dst(labEnemy.getPosition()) <= ANTIDOTE_RANGE) {
                return labEnemy;
            }
        }
        return null;
    }

    private AntidoteStation findAntidoteStationTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null || player.hasAntidote) {
            return null;
        }
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) {
            return null;
        }
        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (station.isAvailable() && player.getPosition().dst(station.getPosition()) <= ANTIDOTE_RANGE) {
                return station;
            }
        }
        return null;
    }

    private AntidoteStation findBlockedAntidoteStationHintTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null || player.hasAntidote) {
            return null;
        }
        if (player.getRole() == Player.Role.FLASHLIGHT || player.getRole() == Player.Role.ALL) {
            return null;
        }
        for (AntidoteStation station : levelManager.getAntidoteStations()) {
            if (station.isAvailable() && player.getPosition().dst(station.getPosition()) <= ANTIDOTE_RANGE) {
                return station;
            }
        }
        return null;
    }

    private Item findBlockedSlingshotHintTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null) {
            return null;
        }
        if (player.getRole() == Player.Role.STONES || player.getRole() == Player.Role.ALL) {
            return null;
        }
        for (Item item : levelManager.getItems()) {
            if (item == null || !item.isActive() || item.getType() != Item.Type.SLINGSHOT) {
                continue;
            }
            if (player.getPosition().dst(item.getPosition()) <= GameConfig.Interaction.ITEM_PICKUP_RANGE) {
                return item;
            }
        }
        return null;
    }

    private Door findBlockedKeycardDoorHintTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null || player.hasKeycard()) {
            return null;
        }
        for (Door door : levelManager.getDoors()) {
            if (door.isOpen() || !door.isKeycardControlled()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) <= KEYCARD_DOOR_HINT_RANGE) {
                return door;
            }
        }
        return null;
    }

    private Door findBlockedSoftwareDoorHintTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null) {
            return null;
        }
        for (Door door : levelManager.getDoors()) {
            if (door.isOpen() || !door.isSoftwareControlled()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) > SOFTWARE_DOOR_HINT_RANGE) {
                continue;
            }
            if (isSoftwareDoorActivated(door, levelManager)) {
                continue;
            }
            return door;
        }
        return null;
    }

    private boolean isSoftwareDoorActivated(Door door, LevelManager levelManager) {
        if (door == null || levelManager == null || !door.isSoftwareControlled() || door.getPairingId() <= 0) {
            return false;
        }
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.getPairingId() == door.getPairingId() && generator.isRepaired()) {
                return true;
            }
        }
        return false;
    }

    private Door findBlockedPlateDoorHintTarget(Player player, LevelManager levelManager) {
        if (player == null || levelManager == null) {
            return null;
        }
        for (Door door : levelManager.getPlateDoors()) {
            if (door.isOpen() || !door.isPaired()) {
                continue;
            }
            if (player.getPosition().dst(door.getCenter()) > PLATE_DOOR_HINT_RANGE) {
                continue;
            }
            if (isPlateDoorCurrentlyUnlocking(door.getPairingId(), levelManager)) {
                continue;
            }
            return door;
        }
        return null;
    }

    private boolean isPlateDoorCurrentlyUnlocking(int pairingId, LevelManager levelManager) {
        for (PressurePlate plate : levelManager.getPressurePlates()) {
            if (plate.getPairingId() == pairingId && (plate.isPressed() || plate.isLockedOpen())) {
                return true;
            }
        }
        return false;
    }

    private void updateSanityEffects(float delta, Player localPlayer, Player remotePlayer, LevelManager levelManager,
                                     WorldRenderer worldRenderer, SoundManager soundManager) {
        if (localPlayer == null) {
            return;
        }

        SanitySystem.Outcome outcome = sanitySystem.updateEffectsOnly(localPlayer, delta);
        boolean nearTeammate = remotePlayer == null || localPlayer.getPosition().dst(remotePlayer.getPosition()) <= 8f;
        boolean teammateLightOn = nearTeammate && remotePlayer != null && remotePlayer.isLightOn();
        boolean teamLightBonus = nearTeammate && (localPlayer.isLightOn() || teammateLightOn);
        boolean inSafeZone = levelManager.isInSafeZone(localPlayer.getPosition().x, localPlayer.getPosition().y);
        boolean inDarkness = !inSafeZone && !(localPlayer.isLightOn() || teammateLightOn);
        sanityHint.setState(
            inDarkness,
            !nearTeammate,
            nearTeammate,
            teamLightBonus,
            inSafeZone
        );

        if (outcome.shouldPlayHallucinationStep()) {
            int pick = MathUtils.random(0, 2);
            if (pick == 0) {
                soundManager.playStep(0.18f);
            } else if (pick == 1) {
                soundManager.playDoor(0.15f);
            } else {
                soundManager.playLightOff(0.2f);
            }
            if (MathUtils.randomBoolean(0.25f)) {
                float fx = localPlayer.getPosition().x + MathUtils.random(-5f, 5f);
                float fy = localPlayer.getPosition().y + MathUtils.random(-5f, 5f);
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }
        if (outcome.shouldTriggerPhantomRush()) {
            spawnSanityPhantomRush(localPlayer.getPosition().x, localPlayer.getPosition().y, worldRenderer);
        }
    }

    private void spawnSanityPhantomRush(float targetX, float targetY, WorldRenderer worldRenderer) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }
}
