package ee.eotv.echoes.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.TimeUtils;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.Door;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.world.LevelManager;

import java.util.HashMap;
import java.util.Map;
import java.util.Queue;

public class MultiplayerGameScreen implements Screen {
    private final Main game;
    private final NetworkClient client;
    private final Player.Role localRole;
    private final int localPlayerId;
    private final int remotePlayerId;

    private LevelManager levelManager;
    private WorldRenderer worldRenderer; // UUS RENDERDAJA
    private Player localPlayer;
    private Player remotePlayer;
    private Player hostPlayer;
    private Player clientPlayer;

    private SoundManager soundManager;
    private StoneManager trajectoryManager;
    private Hud hud;
    private OrthographicCamera camera;
    private ShapeRenderer overlayRenderer;

    private Stage stage;
    private Skin skin;
    private Table pauseTable;
    private Table gameOverTable;
    private Table victoryTable;
    private boolean isPaused = false;
    private BitmapFont overlayFont;
    private BitmapFont introTitleFont;
    private BitmapFont introBodyFont;
    private final Matrix4 introProjection = new Matrix4();

    private static final float REVIVE_TIME_REQUIRED = 2.5f;
    private static final float GENERATOR_REPAIR_TIME = 10f;
    private static final float INTERP_DELAY_SEC = 0.03f;

    private float reviveRange = 1.8f;
    private float reviveDisplayTimer = 0f;

    private float generatorRepairRange = 1.2f;

    private float currentPower = 0f;
    private float maxPower = 2.0f;
    private boolean isCharging = false;

    private boolean isGameOver = false;
    private boolean isVictory = false;
    private boolean debugDisableLighting = false;

    private NetMessages.WorldState previousState;
    private NetMessages.WorldState currentState;
    private long previousStateTimeMs;
    private long currentStateTimeMs;
    private boolean pendingLocalToggle = false;
    private float lastLocalAimAngle = 0f;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private final Map<Integer, Item> networkItemsById = new HashMap<>();
    private boolean showIntroOverlay = true;
    private float introOverlayTimer = 0f;
    private final float introAutoHideSeconds = 45f;
    private int introPage = 0;
    private static final int INTRO_PAGE_COUNT = 3;
    private float introInputBlockTimer = 0f;
    private int introTitlePx = -1;
    private int introBodyPx = -1;
    public MultiplayerGameScreen(Main game, NetworkClient client, NetMessages.StartGame startGame) {
        this.game = game;
        this.client = client;
        this.localRole = Player.fromNetRole(startGame.role);
        this.localPlayerId = startGame.playerId;
        this.remotePlayerId = startGame.playerId == 1 ? 2 : 1;
        init();
    }

    private void init() {
        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager = new LevelManager();
        // Loome uue Renderdaja
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        soundManager = new SoundManager();
        trajectoryManager = new StoneManager(null, null, null);
        trajectoryManager.maxPower = maxPower;
        hud = new Hud();
        overlayRenderer = new ShapeRenderer();
        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();
        createPauseMenu();
        createVictoryMenu();
        overlayFont = createUiFont(22);
        introTitleFont = createUiFont(34);
        introBodyFont = createUiFont(22);

        Vector2 hostStart = new Vector2(2, 25);
        Vector2 clientStart = new Vector2(4, 25);

        Player.Role hostRole = (localPlayerId == 1) ? localRole : oppositeRole(localRole);
        Player.Role clientRole = (localPlayerId == 2) ? localRole : oppositeRole(localRole);

        hostPlayer = new Player(levelManager.world, levelManager.rayHandler, hostStart.x, hostStart.y);
        clientPlayer = new Player(levelManager.world, levelManager.rayHandler, clientStart.x, clientStart.y);
        hostPlayer.setRole(hostRole);
        clientPlayer.setRole(clientRole);

        if (localPlayerId == 1) {
            localPlayer = hostPlayer;
            remotePlayer = clientPlayer;
        } else {
            localPlayer = clientPlayer;
            remotePlayer = hostPlayer;
        }
    }

    @Override
    public void render(float delta) {
        updateIntroOverlay(delta);
        if (introInputBlockTimer > 0f) {
            introInputBlockTimer = Math.max(0f, introInputBlockTimer - delta);
        }

        // --- 1. GAME LOOP LOOGIKA ---
        if (!isGameOver && !isVictory && !isPaused && !showIntroOverlay && introInputBlockTimer <= 0f) {
            Gdx.input.setInputProcessor(null);
            updateClient(delta);
        }

        // --- 2. JÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¾RGMINE RIDA ON NÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œD KOGU JOONISTAMINE ---
        boolean showTrajectory = localPlayer != null && localPlayer.canThrowStones();
        if (showTrajectory) {
            trajectoryManager.currentPower = currentPower;
            trajectoryManager.isCharging = isCharging;
        } else {
            trajectoryManager.isCharging = false;
            trajectoryManager.currentPower = 0f;
        }
        worldRenderer.render(camera, localPlayer, remotePlayer, trajectoryManager, showTrajectory);

        // --- 3. UI JA MENÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â¦ÃƒÂ¢Ã¢â€šÂ¬Ã…â€œD ---
        hud.render(localPlayer, camera, sanityHint);
        if (!showIntroOverlay) {
            renderRevivePrompt();
            renderGeneratorPrompt();
        }
        renderIntroOverlay();

        if (!showIntroOverlay && introInputBlockTimer <= 0f && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
            togglePause();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }

        if (isPaused) {
            renderPauseMenu(delta);
        } else if (isGameOver) {
            renderGameOverMenu(delta);
        } else if (isVictory) {
            renderVictoryMenu(delta);
        }
    }

    // --- LOGIC METHODS ---

    private void updateClient(float delta) {
        if (client != null && client.isDisconnected()) {
            game.setScreen(new MainMenuScreen(game));
            return;
        }
        handleClientInput();
        applyWorldState();
        applyLocalVisuals();
        levelManager.updateClient(delta);
        handleEchoEvents();
        handleStoneFlightEvents();
        handleSoundEvents();
        updateSanityEffects(delta);
        updateReviveDisplayTimer(delta, KeybindManager.isPressed(KeybindManager.Action.INTERACT));
    }

    private void handleClientInput() {
        if (client == null) return;

        NetMessages.InputState input = new NetMessages.InputState();
        input.playerId = localPlayerId;
        input.up = KeybindManager.isPressed(KeybindManager.Action.MOVE_UP);
        input.down = KeybindManager.isPressed(KeybindManager.Action.MOVE_DOWN);
        input.left = KeybindManager.isPressed(KeybindManager.Action.MOVE_LEFT);
        input.right = KeybindManager.isPressed(KeybindManager.Action.MOVE_RIGHT);
        input.run = KeybindManager.isPressed(KeybindManager.Action.RUN);
        input.toggleLight = KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_FLASHLIGHT);
        input.crank = KeybindManager.isPressed(KeybindManager.Action.CRANK_FLASHLIGHT);
        input.revive = KeybindManager.isPressed(KeybindManager.Action.INTERACT);

        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        float angleRad = (float) Math.atan2(mouse.y - localPlayer.getPosition().y, mouse.x - localPlayer.getPosition().x);
        input.aimAngle = (float) Math.toDegrees(angleRad);
        lastLocalAimAngle = input.aimAngle;
        client.sendInput(input);
        applyPredictedLocalMovement(input);

        boolean isHoldingRepair = input.revive;
        boolean isReviving = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        boolean isRepairing = !isReviving && !localPlayer.isDowned() && isHoldingRepair && findRepairTarget(localPlayer) != null;

        if (input.toggleLight) {
            pendingLocalToggle = true;
        }

        if (localPlayer.canThrowStones() && !isRepairing) {
            if (Gdx.input.isButtonPressed(Input.Buttons.LEFT) && localPlayer.ammo > 0) {
                isCharging = true;
                currentPower = Math.min(currentPower + 2.4f * Gdx.graphics.getDeltaTime(), maxPower);
            } else if (isCharging) {
                NetMessages.ThrowStone throwStone = new NetMessages.ThrowStone();
                throwStone.playerId = localPlayerId;
                throwStone.targetX = mouse.x;
                throwStone.targetY = mouse.y;
                throwStone.power = currentPower;
                client.sendThrow(throwStone);
                Vector2 dir = new Vector2(mouse.x - localPlayer.getPosition().x, mouse.y - localPlayer.getPosition().y).nor();
                worldRenderer.spawnStoneThrowParticles(localPlayer.getPosition().x, localPlayer.getPosition().y, dir.x, dir.y);
                currentPower = 0f;
                isCharging = false;
            }
        } else if (isRepairing) {
            currentPower = 0f;
            isCharging = false;
        }
    }

    private void applyWorldState() {
        NetMessages.WorldState latest = client.getLatestWorldState();
        if (latest != null && (currentState == null || latest.tick != currentState.tick)) {
            previousState = currentState;
            previousStateTimeMs = currentStateTimeMs;
            currentState = latest;
            currentStateTimeMs = TimeUtils.millis();
        }

        if (currentState == null) return;

        float alpha = 1f;
        if (previousState != null) {
            long renderTime = TimeUtils.millis() - (long) (INTERP_DELAY_SEC * 1000f);
            long frameSpan = Math.max(1L, currentStateTimeMs - previousStateTimeMs);
            alpha = (renderTime - previousStateTimeMs) / (float) frameSpan;
            if (alpha < 0f) alpha = 0f;
            if (alpha > 1f) alpha = 1f;
        }

        applyInterpolatedPlayers(alpha);
        applyInterpolatedEnemies(alpha);

        if (currentState.items != null) {
            applyItemSnapshot(currentState.items);
        }
        if (currentState.itemDeltas != null) {
            applyItemDeltas(currentState.itemDeltas);
        }

        if (currentState.doors != null) {
            for (NetMessages.DoorState ds : currentState.doors) {
                for (Door door : levelManager.getDoors()) {
                    if (Math.abs(door.getPosition().x - ds.x) < 0.01f &&
                        Math.abs(door.getPosition().y - ds.y) < 0.01f) {
                        if (ds.open && !door.isOpen()) door.open();
                    }
                }
            }
        }

        if (currentState.generators != null) {
            for (NetMessages.GeneratorState gs : currentState.generators) {
                if (gs == null || gs.index < 0 || gs.index >= levelManager.getGenerators().size()) continue;
                Generator generator = levelManager.getGenerators().get(gs.index);
                generator.setRepairProgress(gs.progress);
                generator.setRepaired(gs.repaired);
            }
        }

        if (currentState.exitUnlocked != levelManager.isExitUnlocked()) {
            levelManager.setExitUnlocked(currentState.exitUnlocked);
        }

        isGameOver = currentState.gameOver;
        isVictory = currentState.victory;
    }

    private void applyLocalVisuals() {
        if (localPlayer == null) return;
        localPlayer.setAimAngle(lastLocalAimAngle);
        if (pendingLocalToggle && !localPlayer.isDowned() && localPlayer.canUseFlashlight()) {
            localPlayer.setLightOn(!localPlayer.isLightOn);
        }
        pendingLocalToggle = false;
    }

    private void applyInterpolatedPlayers(float alpha) {
        NetMessages.PlayerState currentLocal = findPlayerState(currentState, localPlayerId);
        NetMessages.PlayerState currentRemote = findPlayerState(currentState, remotePlayerId);
        NetMessages.PlayerState previousLocal = previousState == null ? null : findPlayerState(previousState, localPlayerId);
        NetMessages.PlayerState previousRemote = previousState == null ? null : findPlayerState(previousState, remotePlayerId);

        // Local player uses server correction blended into client-side prediction.
        applyLocalPlayerState(currentLocal);
        if (currentRemote == null && remotePlayer != null) {
            remotePlayer.setLightOn(false);
            remotePlayer.setPosition(-1000f, -1000f);
            return;
        }
        applyPlayerState(remotePlayer, currentRemote, previousRemote, alpha);
    }

    private void applyPredictedLocalMovement(NetMessages.InputState input) {
        if (localPlayer == null || input == null) return;
        Player.PlayerInput predicted = new Player.PlayerInput();
        predicted.up = input.up;
        predicted.down = input.down;
        predicted.left = input.left;
        predicted.right = input.right;
        predicted.wantsToRun = input.run;
        predicted.toggleLight = false;
        predicted.crankFlashlight = input.crank;
        predicted.aimAngle = input.aimAngle;
        localPlayer.updateFromInput(Gdx.graphics.getDeltaTime(), predicted, null, null);
    }

    private void applyLocalPlayerState(NetMessages.PlayerState current) {
        if (current == null || localPlayer == null) return;
        float dx = current.x - localPlayer.getPosition().x;
        float dy = current.y - localPlayer.getPosition().y;
        float errorSq = dx * dx + dy * dy;
        Player.Role roleValue = current.role == null ? null : Player.fromNetRole(current.role);

        if (errorSq < 0.04f) {
            localPlayer.syncNetworkStateNonPos(current.lightOn, current.running, current.moving, current.stamina,
                current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue, current.downed, current.flashlightCharge);
            return;
        }

        float blend = errorSq > 2.25f ? 1.0f : 0.12f;
        float x = lerp(localPlayer.getPosition().x, current.x, blend);
        float y = lerp(localPlayer.getPosition().y, current.y, blend);
        float vx = lerp(localPlayer.getVelocity().x, current.vx, blend);
        float vy = lerp(localPlayer.getVelocity().y, current.vy, blend);
        localPlayer.setNetworkState(x, y, vx, vy, current.lightOn, current.running, current.moving,
            current.stamina, current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue, current.downed, current.flashlightCharge);
    }

    private void applyPlayerState(Player target, NetMessages.PlayerState current, NetMessages.PlayerState previous, float alpha) {
        if (current == null || target == null) return;
        float x = current.x;
        float y = current.y;
        float vx = current.vx;
        float vy = current.vy;
        if (previous != null) {
            x = lerp(previous.x, current.x, alpha);
            y = lerp(previous.y, current.y, alpha);
            vx = lerp(previous.vx, current.vx, alpha);
            vy = lerp(previous.vy, current.vy, alpha);
        }
        Player.Role roleValue = current.role == null ? null : Player.fromNetRole(current.role);
        target.setNetworkState(x, y, vx, vy, current.lightOn, current.running, current.moving,
            current.stamina, current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue, current.downed, current.flashlightCharge);
    }

    private void applyInterpolatedEnemies(float alpha) {
        if (currentState.enemies == null) return;
        for (int i = 0; i < currentState.enemies.length; i++) {
            NetMessages.EnemyState currentEnemy = currentState.enemies[i];
            if (currentEnemy == null || currentEnemy.index < 0 || currentEnemy.index >= levelManager.getEnemies().size()) continue;
            NetMessages.EnemyState previousEnemy = null;
            if (previousState != null && previousState.enemies != null && i < previousState.enemies.length) {
                previousEnemy = previousState.enemies[i];
            }
            float x = currentEnemy.x;
            float y = currentEnemy.y;
            float vx = currentEnemy.vx;
            float vy = currentEnemy.vy;
            if (previousEnemy != null) {
                x = lerp(previousEnemy.x, currentEnemy.x, alpha);
                y = lerp(previousEnemy.y, currentEnemy.y, alpha);
                vx = lerp(previousEnemy.vx, currentEnemy.vx, alpha);
                vy = lerp(previousEnemy.vy, currentEnemy.vy, alpha);
            }
            levelManager.getEnemies().get(currentEnemy.index)
                .setNetworkState(x, y, vx, vy, currentEnemy.facingRight, currentEnemy.active);
        }
    }

    private NetMessages.PlayerState findPlayerState(NetMessages.WorldState state, int playerId) {
        if (state == null || state.players == null) return null;
        for (NetMessages.PlayerState ps : state.players) {
            if (ps != null && ps.id == playerId) return ps;
        }
        return null;
    }

    private void applyItemSnapshot(NetMessages.ItemState[] snapshot) {
        levelManager.getItems().clear();
        networkItemsById.clear();
        for (NetMessages.ItemState is : snapshot) {
            if (is == null) continue;
            spawnTrackedItem(is.id, is.type, is.x, is.y);
        }
    }

    private void applyItemDeltas(NetMessages.ItemDelta[] deltas) {
        for (NetMessages.ItemDelta d : deltas) {
            if (d == null) continue;
            if (d.removed) {
                removeTrackedItem(d.id);
            } else {
                spawnTrackedItem(d.id, d.type, d.x, d.y);
            }
        }
    }

    private void spawnTrackedItem(int id, NetMessages.ItemType type, float x, float y) {
        removeTrackedItem(id);
        levelManager.spawnItem(Item.fromNetType(type), x, y);
        int lastIndex = levelManager.getItems().size() - 1;
        if (lastIndex >= 0) {
            networkItemsById.put(id, levelManager.getItems().get(lastIndex));
        }
    }

    private void removeTrackedItem(int id) {
        Item existing = networkItemsById.remove(id);
        if (existing != null) {
            levelManager.getItems().remove(existing);
        }
    }

    private float lerp(float from, float to, float alpha) {
        return from + (to - from) * alpha;
    }

    private void handleEchoEvents() {
        Queue<NetMessages.EchoEvent> echoes = client.getEchoEvents();
        NetMessages.EchoEvent event;
        while ((event = echoes.poll()) != null) {
            Color c = new Color(event.r, event.g, event.b, event.a);
            if (event.isStoneImpact) {
                levelManager.addStoneEcho(event.x, event.y, event.radius, c);
            } else {
                levelManager.addEcho(event.x, event.y, event.radius, c);
            }
        }
    }

    private void handleSoundEvents() {
        Queue<NetMessages.SoundEvent> sounds = client.getSoundEvents();
        NetMessages.SoundEvent event;
        while ((event = sounds.poll()) != null) {
            if (event.type == NetMessages.SoundType.THROW) {
                Vector2 dir = estimateThrowDirection(event.x, event.y);
                worldRenderer.spawnStoneThrowParticles(event.x, event.y, dir.x, dir.y);
            }
            if (event.type == NetMessages.SoundType.HIT) {
                boolean localImpact = localPlayer != null && localPlayer.getPosition().dst(event.x, event.y) <= 9f;
                worldRenderer.spawnStoneImpactParticles(event.x, event.y, isEnemyImpact(event.x, event.y), localImpact);
            }
            if (event.type == NetMessages.SoundType.SANITY_SCREAM) {
                worldRenderer.spawnSanityScreamEffect(event.x, event.y);
            }
            playSoundWithDistance(event.type, event.x, event.y);
        }
    }

    private void handleStoneFlightEvents() {
        Queue<NetMessages.StoneFlightEvent> flights = client.getStoneFlightEvents();
        NetMessages.StoneFlightEvent event;
        while ((event = flights.poll()) != null) {
            worldRenderer.spawnStoneFlightTrail(event.x, event.y, event.vx, event.vy);
        }
    }

    private Vector2 estimateThrowDirection(float x, float y) {
        Player source = localPlayer;
        if (remotePlayer != null && remotePlayer.getPosition().dst(x, y) < localPlayer.getPosition().dst(x, y)) {
            source = remotePlayer;
        }
        float angleRad = source.getAimAngle() * com.badlogic.gdx.math.MathUtils.degreesToRadians;
        return new Vector2(com.badlogic.gdx.math.MathUtils.cos(angleRad), com.badlogic.gdx.math.MathUtils.sin(angleRad));
    }

    private boolean isEnemyImpact(float x, float y) {
        final float hitRadius = 0.8f;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (enemy.getPosition().dst(x, y) <= hitRadius) {
                return true;
            }
        }
        return false;
    }

    private Player.Role oppositeRole(Player.Role role) {
        return role == Player.Role.FLASHLIGHT ? Player.Role.STONES : Player.Role.FLASHLIGHT;
    }

    private void renderRevivePrompt() {
        boolean canRevive = !localPlayer.isDowned()
            && remotePlayer.isDowned()
            && localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange;

        if (!canRevive) return;

        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        String text = "Hold E to revive";
        float textY = viewportHeight * 0.06f;

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, textY, viewportWidth, Align.center, false);
        game.batch.end();

        float progress = Math.min(reviveDisplayTimer / REVIVE_TIME_REQUIRED, 1f);
        float barWidth = Math.max(120f, viewportWidth * 0.20f);
        float barHeight = Math.max(6f, viewportHeight * 0.008f);
        float barX = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY = viewportHeight * 0.032f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.8f, 0.2f, 0.2f, 0.9f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private void renderGeneratorPrompt() {
        if (localPlayer.isDowned()) return;
        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        boolean isReviving = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        if (isReviving) return;

        Generator target = findRepairTarget(localPlayer);
        if (target == null || target.isRepaired()) return;

        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        String text = isHoldingRepair ? "Repairing generator..." : "Hold E to repair";
        float textY = viewportHeight * 0.085f;

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, textY, viewportWidth, Align.center, false);
        game.batch.end();

        float progress = Math.min(target.getRepairProgress() / GENERATOR_REPAIR_TIME, 1f);
        if (!isHoldingRepair && progress <= 0f) return;

        float barWidth = Math.max(140f, viewportWidth * 0.22f);
        float barHeight = Math.max(6f, viewportHeight * 0.008f);
        float barX = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY = viewportHeight * 0.058f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.2f, 0.8f, 0.3f, 0.9f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private BitmapFont createUiFont(int size) {
        int oversample = 2;
        int rasterSize = size * oversample;

        String[] assetCandidates = { "fonts/Inter-Regular.ttf", "fonts/Roboto-Regular.ttf", "fonts/NotoSans-Regular.ttf" };
        for (String path : assetCandidates) {
            if (Gdx.files.internal(path).exists()) return generateFont(Gdx.files.internal(path), rasterSize, size);
        }
        if (Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf").exists()) {
            return generateFont(Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf"), rasterSize, size);
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        fallback.setUseIntegerPositions(false);
        return fallback;
    }

    private BitmapFont generateFont(com.badlogic.gdx.files.FileHandle file, int rasterSize, int visualSize) {
        FreeTypeFontGenerator gen = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = rasterSize;
        p.hinting = FreeTypeFontGenerator.Hinting.AutoMedium;
        p.minFilter = TextureFilter.Linear;
        p.magFilter = TextureFilter.Linear;
        p.genMipMaps = false;
        p.characters = FreeTypeFontGenerator.DEFAULT_CHARS;
        BitmapFont font = gen.generateFont(p);
        font.getData().setScale((float) visualSize / rasterSize);
        font.setUseIntegerPositions(false);
        gen.dispose();
        return font;
    }

    private void togglePause() {
        isPaused = !isPaused;
        if (isPaused) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }

    private void renderPauseMenu(float delta) {
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        pauseTable.setVisible(true);
        gameOverTable.setVisible(false);
        stage.act(delta);
        stage.draw();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void createPauseMenu() {
        pauseTable = new Table();
        pauseTable.setFillParent(true);

        TextButton resumeBtn = new TextButton("RESUME", skin);
        resumeBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                togglePause();
            }
        });

        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                game.setScreen(new SettingsScreen(game, soundManager, MultiplayerGameScreen.this));
            }
        });

        TextButton saveBtn = new TextButton("SAVE", skin);
        saveBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
            }
        });

        TextButton loadBtn = new TextButton("LOAD", skin);
        loadBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
            }
        });

        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        pauseTable.add(resumeBtn).width(200).height(50).pad(10).row();
        pauseTable.add(settingsBtn).width(200).height(50).pad(10).row();
        pauseTable.add(saveBtn).width(200).height(50).pad(10).row();
        pauseTable.add(loadBtn).width(200).height(50).pad(10).row();
        pauseTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(pauseTable);

        gameOverTable = new Table();
        gameOverTable.setFillParent(true);

        TextButton restartBtn = new TextButton("RESTART", skin);
        restartBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });

        TextButton gameOverExitBtn = new TextButton("EXIT TO MENU", skin);
        gameOverExitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        com.badlogic.gdx.scenes.scene2d.ui.Label gameOverLabel =
            new com.badlogic.gdx.scenes.scene2d.ui.Label("GAME OVER", skin);

        gameOverTable.add(gameOverLabel).padBottom(30).row();
        gameOverTable.add(restartBtn).width(200).height(50).pad(10).row();
        gameOverTable.add(gameOverExitBtn).width(200).height(50).pad(10);
        gameOverTable.setVisible(false);
        stage.addActor(gameOverTable);
    }

    private void createVictoryMenu() {
        victoryTable = new Table();
        victoryTable.setFillParent(true);

        TextButton restartBtn = new TextButton("RESTART", skin);
        restartBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });

        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        com.badlogic.gdx.scenes.scene2d.ui.Label victoryLabel =
            new com.badlogic.gdx.scenes.scene2d.ui.Label("VICTORY", skin);

        victoryTable.add(victoryLabel).padBottom(30).row();
        victoryTable.add(restartBtn).width(200).height(50).pad(10).row();
        victoryTable.add(exitBtn).width(200).height(50).pad(10);
        victoryTable.setVisible(false);
        stage.addActor(victoryTable);
    }

    private void renderGameOverMenu(float delta) {
        gameOverTable.setVisible(true);
        pauseTable.setVisible(false);
        if (victoryTable != null) victoryTable.setVisible(false);
        Gdx.input.setInputProcessor(stage);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        stage.act(delta);
        stage.draw();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private void renderVictoryMenu(float delta) {
        if (victoryTable == null) return;
        victoryTable.setVisible(true);
        pauseTable.setVisible(false);
        gameOverTable.setVisible(false);
        Gdx.input.setInputProcessor(stage);
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        stage.act(delta);
        stage.draw();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }

    private Skin createBasicSkin() {
        Skin skin = new Skin();
        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(1, 1, 1, 1);
        pixmap.fill();
        skin.add("white", new Texture(pixmap));
        pixmap.dispose();
        skin.add("default", createUiFont(18));

        skin.add("default", new com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle(skin.getFont("default"), Color.WHITE));

        TextButton.TextButtonStyle style = new TextButton.TextButtonStyle();
        style.up = skin.newDrawable("white", 0.2f, 0.2f, 0.2f, 0.9f);
        style.down = skin.newDrawable("white", 0.4f, 0.4f, 0.4f, 0.9f);
        style.over = skin.newDrawable("white", 0.3f, 0.3f, 0.3f, 0.9f);
        style.font = skin.getFont("default");
        skin.add("default", style);
        return skin;
    }

    private void updateReviveDisplayTimer(float delta, boolean isHoldingRevive) {
        boolean canRevive = !localPlayer.isDowned()
            && remotePlayer.isDowned()
            && localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange;
        if (canRevive && isHoldingRevive) {
            reviveDisplayTimer = Math.min(reviveDisplayTimer + delta, REVIVE_TIME_REQUIRED);
        } else {
            reviveDisplayTimer = 0f;
        }
    }

    private boolean isAttemptingRevive(Player helper, Player target, boolean isHolding) {
        return isHolding
            && !helper.isDowned()
            && target.isDowned()
            && helper.getPosition().dst(target.getPosition()) <= reviveRange;
    }

    private Generator findRepairTarget(Player player) {
        Generator closest = null;
        float bestDist = generatorRepairRange;
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) continue;
            float dist = player.getPosition().dst(generator.getPosition());
            if (dist <= bestDist) {
                bestDist = dist;
                closest = generator;
            }
        }
        return closest;
    }

    private void playSoundWithDistance(NetMessages.SoundType type, float x, float y) {
        if (localPlayer == null) return;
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
            default:
                return 10f;
        }
    }

    private void updateSanityEffects(float delta) {
        if (localPlayer == null) return;
        SanitySystem.Outcome outcome = sanitySystem.updateEffectsOnly(localPlayer, delta);
        boolean nearTeammate = remotePlayer == null || localPlayer.getPosition().dst(remotePlayer.getPosition()) <= 8f;
        boolean teammateLightOn = nearTeammate && remotePlayer != null && remotePlayer.isLightOn;
        boolean teamLightBonus = nearTeammate && (localPlayer.isLightOn || teammateLightOn);
        sanityHint.inDarkness = !(localPlayer.isLightOn || teammateLightOn);
        sanityHint.alone = !nearTeammate;
        sanityHint.teamRegen = nearTeammate;
        sanityHint.teamLightBonus = teamLightBonus;
        sanityHint.safeZone = levelManager.isInSafeZone(localPlayer.getPosition().x, localPlayer.getPosition().y);
        if (outcome.playHallucinationStep) {
            int pick = MathUtils.random(0, 2);
            if (pick == 0) soundManager.playStep(0.18f);
            else if (pick == 1) soundManager.playDoor(0.15f);
            else soundManager.playLightOff(0.2f);
            if (MathUtils.randomBoolean(0.25f)) {
                float fx = localPlayer.getPosition().x + MathUtils.random(-5f, 5f);
                float fy = localPlayer.getPosition().y + MathUtils.random(-5f, 5f);
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }
        if (outcome.triggerPhantomRush) {
            spawnSanityPhantomRush(localPlayer.getPosition().x, localPlayer.getPosition().y);
        }
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }

    private void updateIntroOverlay(float delta) {
        if (!showIntroOverlay) return;
        introOverlayTimer += delta;
        if (introOverlayTimer >= introAutoHideSeconds) {
            showIntroOverlay = false;
            introInputBlockTimer = 0.25f;
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.ESCAPE)) {
            showIntroOverlay = false;
            introInputBlockTimer = 0.25f;
            return;
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.SPACE)
            || Gdx.input.isKeyJustPressed(Input.Keys.ENTER)
            || KeybindManager.isJustPressed(KeybindManager.Action.INTERACT)
            || Gdx.input.justTouched()) {
            introPage++;
            if (introPage >= INTRO_PAGE_COUNT) {
                showIntroOverlay = false;
                introInputBlockTimer = 0.25f;
            }
        }
    }

    private void renderIntroOverlay() {
        if (!showIntroOverlay || localPlayer == null) return;
        ensureIntroFonts();

        float viewportWidth = Gdx.graphics.getWidth();
        float viewportHeight = Gdx.graphics.getHeight();
        introProjection.setToOrtho2D(0f, 0f, viewportWidth, viewportHeight);
        float panelW = Math.max(760f, Math.min(viewportWidth * 0.72f, 1160f));
        float panelH = Math.max(280f, Math.min(viewportHeight * 0.38f, 400f));
        panelW = Math.min(panelW, viewportWidth - 80f);
        panelH = Math.min(panelH, viewportHeight - 120f);
        float panelX = (viewportWidth - panelW) * 0.5f;
        float panelY = (viewportHeight - panelH) * 0.50f;

        overlayRenderer.setProjectionMatrix(introProjection);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0f, 0f, 0f, 0.62f);
        overlayRenderer.rect(0f, 0f, viewportWidth, viewportHeight);
        overlayRenderer.setColor(0.14f, 0.10f, 0.08f, 0.92f);
        overlayRenderer.rect(panelX, panelY, panelW, panelH);
        overlayRenderer.setColor(0.48f, 0.35f, 0.22f, 0.95f);
        overlayRenderer.rect(panelX, panelY + panelH - 4f, panelW, 4f);
        overlayRenderer.end();

        String[] lines = getIntroLinesForPage(introPage);

        game.batch.setProjectionMatrix(introProjection);
        game.batch.begin();
        introTitleFont.setColor(0.96f, 0.86f, 0.62f, 1f);
        introTitleFont.draw(game.batch, lines[0], panelX + 16f, panelY + panelH - 26f, panelW - 32f, Align.center, true);

        float lineStep = Math.max(30f, introBodyFont.getCapHeight() + 12f);
        float textY = panelY + panelH - 92f;
        for (int i = 1; i < lines.length; i++) {
            String line = lines[i] == null ? "" : lines[i];
            String lower = line.toLowerCase();
            if (lower.startsWith("continue:") || lower.startsWith("close brief:")) {
                continue;
            }
            introBodyFont.setColor(0.94f, 0.92f, 0.88f, 1f);
            introBodyFont.draw(game.batch, line, panelX + 24f, textY, panelW - 48f, Align.center, true);
            textY -= lineStep;
        }
        introBodyFont.setColor(0.86f, 0.92f, 1f, 1f);
        introBodyFont.draw(game.batch, "Continue: SPACE / ENTER / E    Skip: ESC", panelX + 16f, panelY + 72f, panelW - 32f, Align.center, true);
        introBodyFont.setColor(0.82f, 0.76f, 0.66f, 1f);
        introBodyFont.draw(game.batch, (introPage + 1) + "/" + INTRO_PAGE_COUNT, panelX + 16f, panelY + 30f, panelW - 32f, Align.center, true);
        game.batch.end();
    }

    private void ensureIntroFonts() {
        int targetTitle = Math.max(30, Math.min(52, Math.round(Gdx.graphics.getHeight() / 25f)));
        int targetBody = Math.max(20, Math.min(34, Math.round(Gdx.graphics.getHeight() / 43f)));
        if (targetTitle == introTitlePx && targetBody == introBodyPx && introTitleFont != null && introBodyFont != null) {
            return;
        }
        if (introTitleFont != null) introTitleFont.dispose();
        if (introBodyFont != null) introBodyFont.dispose();
        introTitleFont = createUiFont(targetTitle);
        introBodyFont = createUiFont(targetBody);
        introTitlePx = targetTitle;
        introBodyPx = targetBody;
    }

    private String[] getIntroLinesForPage(int page) {
        switch (page) {
            case 0:
                return new String[] {
                    "MISSION BRIEF I",
                    "Something ruptured in the lower levels of the Aeterna facility.",
                    "The generators failed, plunging the entire sector into absolute darkness.",
                    "You are trapped.",
                    "Continue: SPACE / ENTER / E"
                };
            case 1:
                return new String[] {
                    "MISSION BRIEF II",
                    "Something moves in the dark. It cannot see, but it hears every step.",
                    "Your objective: restore power, find the exit, and stay alive.",
                    "Silence is your only weapon. Light is a risk.",
                    "Continue: SPACE / ENTER / E"
                };
            case 2:
            default:
                String roleLine = localPlayer.canUseFlashlight()
                    ? "Role: FLASHLIGHT  |  Flashlight: F  |  Charge Dynamo: Hold R"
                    : "Role: STONES  |  Throw Rock: Hold Left Mouse Button, release to throw";
                return new String[] {
                    "CONTROLS",
                    "Move: WASD  |  Sprint: SHIFT",
                    "Interact/Revive: E",
                    roleLine,
                    "Close Brief: SPACE / ENTER / E  |  Skip: ESC"
                };
        }
    }


    @Override
    public void resize(int width, int height) {
        if (stage != null) {
            stage.getViewport().update(width, height, true);
        }
    }
    @Override
    public void show() {
        if (isPaused || isGameOver || isVictory) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { }

    @Override
    public void dispose() {
        if (overlayRenderer != null) overlayRenderer.dispose();
        levelManager.dispose();
        hud.dispose();
        soundManager.dispose();
        localPlayer.dispose();
        remotePlayer.dispose();
        if (stage != null) stage.dispose();
        if (skin != null) skin.dispose();
        if (overlayFont != null) overlayFont.dispose();
        if (introTitleFont != null) introTitleFont.dispose();
        if (introBodyFont != null) introBodyFont.dispose();
        if (client != null) client.stop();
        if (worldRenderer != null) worldRenderer.dispose(); // UUS DISPOSE
    }
}
