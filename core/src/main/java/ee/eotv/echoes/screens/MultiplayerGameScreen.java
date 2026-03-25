package ee.eotv.echoes.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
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
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.SoundPlate;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.ui.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.MissionBriefOverlay;
import ee.eotv.echoes.ui.MissionBriefPages;
import ee.eotv.echoes.ui.UiFontFactory;
import ee.eotv.echoes.ui.UiSkinFactory;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.world.GameLevelRegistry;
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
    private WorldRenderer worldRenderer;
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
    private DeveloperMenuOverlay developerMenu;
    private boolean isPaused = false;
    private BitmapFont overlayFont;
    private MissionBriefOverlay missionBrief;

    private static final float REVIVE_TIME_REQUIRED    = 2.5f;
    private static final float GENERATOR_REPAIR_TIME   = 10f;
    private static final float LEVER_PULL_TIME         = 0.75f;
    private static final float ANTIDOTE_APPLY_TIME     = 5f;   // [NEW] aeg LabEnemy peal E hoidmiseks
    private static final float INTERP_DELAY_SEC        = 0.03f;

    private float reviveRange         = 1.8f;
    private float reviveDisplayTimer  = 0f;

    private float generatorRepairRange = 1.2f;
    private float leverInteractRange   = 1.25f;
    private float antidoteRange        = 1.2f; // [NEW]

    // [NEW] Antidote progress — ainult visuaalne, server arvutab tegeliku aja
    private float antidoteHoldTimer = 0f;

    private float currentPower = 0f;
    private float maxPower     = 2.0f;
    private boolean isCharging = false;

    private boolean isGameOver = false;
    private boolean isVictory  = false;
    private boolean debugDisableLighting = false;

    private NetMessages.WorldState previousState;
    private NetMessages.WorldState currentState;
    private long previousStateTimeMs;
    private long currentStateTimeMs;
    private boolean pendingLocalToggle = false;
    private float lastLocalAimAngle    = 0f;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private final Map<Integer, Item> networkItemsById = new HashMap<>();
    private final float introAutoHideSeconds = 45f;
    private static final int INTRO_PAGE_COUNT = 3;
    private int currentLevelIndex = GameLevelRegistry.getFirstLevelIndex();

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

        levelManager = new LevelManager(GameLevelRegistry.getAssetPath(currentLevelIndex));
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        soundManager = new SoundManager();
        soundManager.startGameplayMusic();
        trajectoryManager = new StoneManager(null, null, null);
        trajectoryManager.maxPower = maxPower;
        hud = new Hud();
        overlayRenderer = new ShapeRenderer();
        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();
        createPauseMenu();
        createVictoryMenu();
        overlayFont = UiFontFactory.createUiFont(22);
        missionBrief = new MissionBriefOverlay(INTRO_PAGE_COUNT, introAutoHideSeconds);
        developerMenu = new DeveloperMenuOverlay(stage, skin, this::handleDeveloperAction);

        Vector2 hostStart  = new Vector2(2, 25);
        Vector2 clientStart = new Vector2(4, 25);

        Player.Role hostRole   = (localPlayerId == 1) ? localRole : oppositeRole(localRole);
        Player.Role clientRole = (localPlayerId == 2) ? localRole : oppositeRole(localRole);

        hostPlayer   = new Player(levelManager.world, levelManager.rayHandler, hostStart.x, hostStart.y);
        clientPlayer = new Player(levelManager.world, levelManager.rayHandler, clientStart.x, clientStart.y);
        hostPlayer.setRole(hostRole);
        clientPlayer.setRole(clientRole);

        if (localPlayerId == 1) {
            localPlayer  = hostPlayer;
            remotePlayer = clientPlayer;
        } else {
            localPlayer  = clientPlayer;
            remotePlayer = hostPlayer;
        }
    }

    // =========================================================================
    // RENDER
    // =========================================================================
    @Override
    public void render(float delta) {
        missionBrief.update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));

        boolean allowInput = !missionBrief.isVisible() && !missionBrief.isInputBlocked();
        if (!isGameOver && !isVictory && !isPaused) {
            if (!developerMenu.isVisible()) {
                Gdx.input.setInputProcessor(null);
            }
            updateClient(delta, allowInput, developerMenu.isVisible());
        }
        if ((isGameOver || isVictory) && developerMenu.isVisible()) {
            developerMenu.setVisible(false);
            refreshInputProcessor();
        }

        boolean showTrajectory = localPlayer != null && localPlayer.canThrowStones();
        if (showTrajectory) {
            trajectoryManager.currentPower = currentPower;
            trajectoryManager.isCharging   = isCharging;
        } else {
            trajectoryManager.isCharging  = false;
            trajectoryManager.currentPower = 0f;
        }

        float chaseIntensity = (!isPaused && !isGameOver && !isVictory
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked())
            ? computeChaseMusicIntensity() : 0f;
        soundManager.setGameplayMusicPaused(isPaused || developerMenu.isVisible() || isGameOver || isVictory);
        soundManager.updateGameplayMusic(delta, chaseIntensity);

        worldRenderer.render(camera, localPlayer, remotePlayer, trajectoryManager, showTrajectory);

        hud.render(localPlayer, camera, sanityHint);
        if (!missionBrief.isVisible()) {
            renderRevivePrompt();
            renderGeneratorPrompt();
            renderAntidotePrompt();   // [NEW]
        }
        missionBrief.render(game.batch, MissionBriefPages.forMultiplayer(
            missionBrief.getPage(),
            localPlayer != null && localPlayer.canUseFlashlight()));

        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
            togglePause();
        }
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isGameOver && !isVictory && Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            toggleDeveloperMenu();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }

        if (developerMenu.isVisible()) {
            pauseTable.setVisible(false);
            gameOverTable.setVisible(false);
            if (victoryTable != null) victoryTable.setVisible(false);
            Gdx.input.setInputProcessor(stage);
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            stage.act(delta);
            stage.draw();
            Gdx.gl.glDisable(GL20.GL_BLEND);
        } else if (isPaused) {
            renderPauseMenu(delta);
        } else if (isGameOver) {
            renderGameOverMenu(delta);
        } else if (isVictory) {
            renderVictoryMenu(delta);
        }
    }

    // =========================================================================
    // UPDATE
    // =========================================================================
    private void updateClient(float delta, boolean allowInput, boolean overlayOpen) {
        if (client != null && client.isDisconnected()) {
            game.setScreen(new MainMenuScreen(game));
            return;
        }
        if (allowInput) {
            handleClientInput(overlayOpen);
        } else {
            isCharging  = false;
            currentPower = 0f;
        }
        applyWorldState();
        applyLocalVisuals();
        levelManager.updateClient(delta);
        handleEchoEvents();
        handleStoneFlightEvents();
        handleSoundEvents();
        updateSanityEffects(delta);

        // [NEW] antidote hold timer — ainult visuaalne, server otsustab
        if (allowInput && !overlayOpen) {
            updateReviveDisplayTimer(delta, KeybindManager.isPressed(KeybindManager.Action.INTERACT));
            updateAntidoteHoldTimer(delta, KeybindManager.isPressed(KeybindManager.Action.INTERACT));
        } else {
            reviveDisplayTimer  = 0f;
            antidoteHoldTimer   = 0f;
        }
    }

    // =========================================================================
    // INPUT
    // =========================================================================
    private void handleClientInput(boolean overlayOpen) {
        if (client == null) return;

        NetMessages.InputState input = new NetMessages.InputState();
        input.playerId    = localPlayerId;
        input.up          = KeybindManager.isPressed(KeybindManager.Action.MOVE_UP);
        input.down        = KeybindManager.isPressed(KeybindManager.Action.MOVE_DOWN);
        input.left        = KeybindManager.isPressed(KeybindManager.Action.MOVE_LEFT);
        input.right       = KeybindManager.isPressed(KeybindManager.Action.MOVE_RIGHT);
        input.run         = KeybindManager.isPressed(KeybindManager.Action.RUN);
        input.toggleLight = KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_FLASHLIGHT);
        input.crank       = KeybindManager.isPressed(KeybindManager.Action.CRANK_FLASHLIGHT);
        input.revive      = !overlayOpen && KeybindManager.isPressed(KeybindManager.Action.INTERACT);

        Vector3 mouse = new Vector3(Gdx.input.getX(), Gdx.input.getY(), 0);
        camera.unproject(mouse);
        float angleRad = (float) Math.atan2(mouse.y - localPlayer.getPosition().y,
            mouse.x - localPlayer.getPosition().x);
        input.aimAngle = (float) Math.toDegrees(angleRad);
        lastLocalAimAngle = input.aimAngle;
        client.sendInput(input);
        applyPredictedLocalMovement(input);

        boolean isHoldingRepair = input.revive;
        boolean isReviving  = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        boolean isUsingLever = !isReviving && !localPlayer.isDowned() && isHoldingRepair
            && findLeverTarget(localPlayer) != null;
        boolean isRepairing = !isUsingLever && !isReviving && !localPlayer.isDowned() && isHoldingRepair
            && findRepairTarget(localPlayer) != null;

        if (input.toggleLight) pendingLocalToggle = true;

        if (!overlayOpen && localPlayer.canThrowStones() && !isRepairing) {
            if (Gdx.input.isButtonPressed(Input.Buttons.LEFT) && localPlayer.ammo > 0) {
                isCharging   = true;
                currentPower = Math.min(currentPower + 2.4f * Gdx.graphics.getDeltaTime(), maxPower);
            } else if (isCharging) {
                NetMessages.ThrowStone throwStone = new NetMessages.ThrowStone();
                throwStone.playerId = localPlayerId;
                throwStone.targetX  = mouse.x;
                throwStone.targetY  = mouse.y;
                throwStone.power    = currentPower;
                client.sendThrow(throwStone);
                Vector2 dir = new Vector2(mouse.x - localPlayer.getPosition().x,
                    mouse.y - localPlayer.getPosition().y).nor();
                worldRenderer.spawnStoneThrowParticles(localPlayer.getPosition().x,
                    localPlayer.getPosition().y, dir.x, dir.y);
                currentPower = 0f;
                isCharging   = false;
            }
        } else {
            currentPower = 0f;
            isCharging   = false;
        }
    }

    // =========================================================================
    // APPLY WORLD STATE — [NEW] synkroniseeri pressure plates, LabEnemy, hasSlingshot/hasAntidote
    // =========================================================================
    private void applyWorldState() {
        NetMessages.WorldState latest = client.getLatestWorldState();
        if (latest != null && (currentState == null || latest.tick != currentState.tick)) {
            previousState      = currentState;
            previousStateTimeMs = currentStateTimeMs;
            currentState       = latest;
            currentStateTimeMs = TimeUtils.millis();
        }

        if (currentState == null) return;

        if (currentState.currentLevelIndex > 0 && currentState.currentLevelIndex != currentLevelIndex) {
            rebuildLevel(currentState.currentLevelIndex);
            previousState      = null;
            previousStateTimeMs = currentStateTimeMs;
        }

        float alpha = 1f;
        if (previousState != null) {
            long renderTime = TimeUtils.millis() - (long) (INTERP_DELAY_SEC * 1000f);
            long frameSpan  = Math.max(1L, currentStateTimeMs - previousStateTimeMs);
            alpha = (renderTime - previousStateTimeMs) / (float) frameSpan;
            if (alpha < 0f) alpha = 0f;
            if (alpha > 1f) alpha = 1f;
        }

        applyInterpolatedPlayers(alpha);
        applyInterpolatedEnemies(alpha);   // stunned + isLabEnemy synk on sees

        if (currentState.items != null)      applyItemSnapshot(currentState.items);
        if (currentState.itemDeltas != null) applyItemDeltas(currentState.itemDeltas);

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

        if (currentState.levers != null) {
            for (NetMessages.LeverState ls : currentState.levers) {
                if (ls == null || ls.index < 0 || ls.index >= levelManager.getLevers().size()) continue;
                Lever lever = levelManager.getLevers().get(ls.index);
                lever.setProgress(ls.progress);
                lever.setActivated(ls.activated);
            }
        }

        if (currentState.soundPlates != null) {
            for (NetMessages.SoundPlateState ps : currentState.soundPlates) {
                if (ps == null || ps.index < 0 || ps.index >= levelManager.getSoundPlates().size()) continue;
                SoundPlate plate = levelManager.getSoundPlates().get(ps.index);
                plate.setActivated(ps.activated);
            }
        }

        // [NEW] Pressure plates synk — server otsustab ukse avatuse, klient järgib lockedOpen
        if (currentState.pressurePlates != null) {
            for (NetMessages.PressurePlateState pps : currentState.pressurePlates) {
                if (pps == null) continue;
                if (pps.index < 0 || pps.index >= levelManager.getPressurePlates().size()) continue;
                ee.eotv.echoes.entities.PressurePlate plate =
                    levelManager.getPressurePlates().get(pps.index);
                if (pps.lockedOpen && !plate.isLockedOpen()) {
                    plate.lockOpen();
                }
            }
        }

        if (currentState.exitUnlocked != levelManager.isExitUnlocked()) {
            levelManager.setExitUnlocked(currentState.exitUnlocked);
        }

        isGameOver = currentState.gameOver;
        isVictory  = currentState.victory;
    }

    // =========================================================================
    // INTERPOLATED ENEMIES — [NEW] synkroniseeri stunned + isLabEnemy
    // =========================================================================
    private void applyInterpolatedEnemies(float alpha) {
        if (currentState.enemies == null) return;
        for (int i = 0; i < currentState.enemies.length; i++) {
            NetMessages.EnemyState currentEnemy = currentState.enemies[i];
            if (currentEnemy == null || currentEnemy.index < 0
                || currentEnemy.index >= levelManager.getEnemies().size()) continue;

            NetMessages.EnemyState previousEnemy = null;
            if (previousState != null && previousState.enemies != null
                && i < previousState.enemies.length) {
                previousEnemy = previousState.enemies[i];
            }

            float x  = currentEnemy.x;
            float y  = currentEnemy.y;
            float vx = currentEnemy.vx;
            float vy = currentEnemy.vy;
            if (previousEnemy != null) {
                x  = lerp(previousEnemy.x,  currentEnemy.x,  alpha);
                y  = lerp(previousEnemy.y,  currentEnemy.y,  alpha);
                vx = lerp(previousEnemy.vx, currentEnemy.vx, alpha);
                vy = lerp(previousEnemy.vy, currentEnemy.vy, alpha);
            }

            Enemy enemy = levelManager.getEnemies().get(currentEnemy.index);
            enemy.setNetworkState(x, y, vx, vy, currentEnemy.facingRight, currentEnemy.active);

            // [NEW] LabEnemy-spetsiifilised väljad
            if (currentEnemy.isLabEnemy && enemy instanceof LabEnemy) {
                LabEnemy lab = (LabEnemy) enemy;
                // Klient ei stuni ise — server saadab stunned-oleku, klient rakendab visuaalselt
                lab.setNetworkStunned(currentEnemy.stunned);
            }
        }
    }

    // =========================================================================
    // ANTIDOTE PROMPT + PROGRESS BAR — [NEW]
    // Ainult visuaalne kliendis — server arvutab tegeliku aja ja rakendab antidooti
    // =========================================================================
    private void renderAntidotePrompt() {
        if (isPaused || isGameOver || isVictory || developerMenu.isVisible()) return;
        if (localPlayer == null || localPlayer.isDowned()) return;
        if (!localPlayer.hasAntidote) return; // ainult FLASHLIGHT mängija, kes hoiab antidooti

        // Otsi lähedalolev stunned LabEnemy
        LabEnemy target = findStunnedLabEnemy(localPlayer);
        if (target == null) return;

        boolean isHolding = KeybindManager.isPressed(KeybindManager.Action.INTERACT);

        float viewportW = stage.getViewport().getWorldWidth();
        float viewportH = stage.getViewport().getWorldHeight();
        String text = isHolding ? "Manustamas antidooti..." : "Hoia E — manusta antidoot";
        float textY = viewportH * 0.145f; // natuke kõrgemal kui generator prompt

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(0.85f, 1.0f, 0.85f, 1f);
        overlayFont.draw(game.batch, text, 0f, textY, viewportW, Align.center, false);
        game.batch.end();

        float progress = Math.min(antidoteHoldTimer / ANTIDOTE_APPLY_TIME, 1f);
        if (!isHolding && progress <= 0f) return;

        float barWidth  = Math.max(140f, viewportW * 0.22f);
        float barHeight = Math.max(6f,   viewportH * 0.008f);
        float barX      = viewportW * 0.5f - barWidth * 0.5f;
        float barY      = viewportH * 0.105f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.15f, 0.15f, 0.15f, 0.85f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.35f, 0.95f, 0.45f, 0.95f); // roheline — antidoot
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    /** Uuendab antidote hoidmise taimerit kliendis (ainult visuaalne). */
    private void updateAntidoteHoldTimer(float delta, boolean isHolding) {
        if (localPlayer == null || !localPlayer.hasAntidote) {
            antidoteHoldTimer = 0f;
            return;
        }
        LabEnemy target = findStunnedLabEnemy(localPlayer);
        if (target != null && isHolding && !localPlayer.isDowned()) {
            antidoteHoldTimer = Math.min(antidoteHoldTimer + delta, ANTIDOTE_APPLY_TIME);
        } else {
            antidoteHoldTimer = 0f;
        }
    }

    /** Leiab lähima stunned LabEnemy, kes on antidoteRange ulatuses. */
    private LabEnemy findStunnedLabEnemy(Player player) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (!(enemy instanceof LabEnemy)) continue;
            LabEnemy lab = (LabEnemy) enemy;
            if (!lab.isStunned()) continue;
            if (player.getPosition().dst(lab.getPosition()) <= antidoteRange) {
                return lab;
            }
        }
        return null;
    }

    // =========================================================================
    // PLAYER STATE — sisaldab nüüd hasSlingshot + hasAntidote
    // =========================================================================
    private void applyLocalPlayerState(NetMessages.PlayerState current) {
        if (current == null || localPlayer == null) return;
        float dx = current.x - localPlayer.getPosition().x;
        float dy = current.y - localPlayer.getPosition().y;
        float errorSq = dx * dx + dy * dy;
        Player.Role roleValue = current.role == null ? null : Player.fromNetRole(current.role);

        if (errorSq < 0.04f) {
            localPlayer.syncNetworkStateNonPos(current.lightOn, current.running, current.moving, current.stamina,
                current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue, current.downed,
                current.flashlightCharge, current.infiniteFlashlight,
                current.hasSlingshot, current.hasAntidote); // [NEW]
            return;
        }

        float blend = errorSq > 2.25f ? 1.0f : 0.12f;
        float x  = lerp(localPlayer.getPosition().x, current.x, blend);
        float y  = lerp(localPlayer.getPosition().y, current.y, blend);
        float vx = lerp(localPlayer.getVelocity().x, current.vx, blend);
        float vy = lerp(localPlayer.getVelocity().y, current.vy, blend);
        localPlayer.setNetworkState(x, y, vx, vy, current.lightOn, current.running, current.moving,
            current.stamina, current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue,
            current.downed, current.flashlightCharge, current.infiniteFlashlight,
            current.hasSlingshot, current.hasAntidote); // [NEW]
    }

    private void applyPlayerState(Player target, NetMessages.PlayerState current,
                                  NetMessages.PlayerState previous, float alpha) {
        if (current == null || target == null) return;
        float x  = current.x;
        float y  = current.y;
        float vx = current.vx;
        float vy = current.vy;
        if (previous != null) {
            x  = lerp(previous.x,  current.x,  alpha);
            y  = lerp(previous.y,  current.y,  alpha);
            vx = lerp(previous.vx, current.vx, alpha);
            vy = lerp(previous.vy, current.vy, alpha);
        }
        Player.Role roleValue = current.role == null ? null : Player.fromNetRole(current.role);
        target.setNetworkState(x, y, vx, vy, current.lightOn, current.running, current.moving,
            current.stamina, current.sanity, current.ammo, current.hasKeycard, current.aimAngle, roleValue,
            current.downed, current.flashlightCharge, current.infiniteFlashlight,
            current.hasSlingshot, current.hasAntidote); // [NEW]
    }

    // =========================================================================
    // Ülejäänud meetodid (muutmata)
    // =========================================================================
    private void applyLocalVisuals() {
        if (localPlayer == null) return;
        localPlayer.setAimAngle(lastLocalAimAngle);
        if (pendingLocalToggle && !localPlayer.isDowned() && localPlayer.canUseFlashlight()) {
            localPlayer.setLightOn(!localPlayer.isLightOn);
        }
        pendingLocalToggle = false;
    }

    private void applyInterpolatedPlayers(float alpha) {
        NetMessages.PlayerState currentLocal  = findPlayerState(currentState, localPlayerId);
        NetMessages.PlayerState currentRemote = findPlayerState(currentState, remotePlayerId);
        NetMessages.PlayerState previousLocal  = previousState == null ? null : findPlayerState(previousState, localPlayerId);
        NetMessages.PlayerState previousRemote = previousState == null ? null : findPlayerState(previousState, remotePlayerId);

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
        predicted.up             = input.up;
        predicted.down           = input.down;
        predicted.left           = input.left;
        predicted.right          = input.right;
        predicted.wantsToRun     = input.run;
        predicted.toggleLight    = false;
        predicted.crankFlashlight = input.crank;
        predicted.aimAngle       = input.aimAngle;
        localPlayer.updateFromInput(Gdx.graphics.getDeltaTime(), predicted, null, null);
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
            if (d.removed) removeTrackedItem(d.id);
            else           spawnTrackedItem(d.id, d.type, d.x, d.y);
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
        if (existing != null) levelManager.getItems().remove(existing);
    }

    private float lerp(float from, float to, float alpha) {
        return from + (to - from) * alpha;
    }

    private void rebuildLevel(int levelIndex) {
        currentLevelIndex = levelIndex;
        if (localPlayer  != null) localPlayer.dispose();
        if (remotePlayer != null) remotePlayer.dispose();
        if (worldRenderer != null) worldRenderer.dispose();
        if (levelManager  != null) levelManager.dispose();

        levelManager  = new LevelManager(GameLevelRegistry.getAssetPath(levelIndex));
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        Vector2 spawn  = levelManager.getPlayerSpawnPosition();
        float localX   = localPlayerId == 1 ? spawn.x : spawn.x + 1.5f;
        float remoteX  = localPlayerId == 1 ? spawn.x + 1.5f : spawn.x;

        Player.Role remoteRole = oppositeRole(localRole);
        localPlayer  = new Player(levelManager.world, levelManager.rayHandler, localX, spawn.y);
        localPlayer.setRole(localRole);
        remotePlayer = new Player(levelManager.world, levelManager.rayHandler, remoteX, spawn.y);
        remotePlayer.setRole(remoteRole);

        if (localPlayerId == 1) { hostPlayer = localPlayer;  clientPlayer = remotePlayer; }
        else                   { hostPlayer = remotePlayer; clientPlayer = localPlayer; }

        networkItemsById.clear();
        currentPower  = 0f;
        isCharging    = false;
        antidoteHoldTimer = 0f;
    }

    private void handleEchoEvents() {
        Queue<NetMessages.EchoEvent> echoes = client.getEchoEvents();
        NetMessages.EchoEvent event;
        while ((event = echoes.poll()) != null) {
            Color c = new Color(event.r, event.g, event.b, event.a);
            if (event.isStoneImpact) levelManager.addStoneEcho(event.x, event.y, event.radius, c);
            else                     levelManager.addEcho(event.x, event.y, event.radius, c);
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
                boolean localImpact = localPlayer != null
                    && localPlayer.getPosition().dst(event.x, event.y) <= 9f;
                worldRenderer.spawnStoneImpactParticles(event.x, event.y,
                    isEnemyImpact(event.x, event.y), localImpact);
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
        if (remotePlayer != null
            && remotePlayer.getPosition().dst(x, y) < localPlayer.getPosition().dst(x, y)) {
            source = remotePlayer;
        }
        float angleRad = source.getAimAngle() * com.badlogic.gdx.math.MathUtils.degreesToRadians;
        return new Vector2(com.badlogic.gdx.math.MathUtils.cos(angleRad),
            com.badlogic.gdx.math.MathUtils.sin(angleRad));
    }

    private boolean isEnemyImpact(float x, float y) {
        final float hitRadius = 0.8f;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (enemy.getPosition().dst(x, y) <= hitRadius) return true;
        }
        return false;
    }

    private Player.Role oppositeRole(Player.Role role) {
        return role == Player.Role.FLASHLIGHT ? Player.Role.STONES : Player.Role.FLASHLIGHT;
    }

    private void renderRevivePrompt() {
        if (isPaused || isGameOver || isVictory || developerMenu.isVisible()
            || localPlayer == null || remotePlayer == null) return;
        boolean canRevive = !localPlayer.isDowned()
            && remotePlayer.isDowned()
            && localPlayer.getPosition().dst(remotePlayer.getPosition()) <= reviveRange;
        if (!canRevive) return;

        float viewportWidth  = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, "Hold E to revive", 0f, viewportHeight * 0.095f,
            viewportWidth, Align.center, false);
        game.batch.end();

        float progress  = Math.min(reviveDisplayTimer / REVIVE_TIME_REQUIRED, 1f);
        float barWidth  = Math.max(120f, viewportWidth * 0.20f);
        float barHeight = Math.max(6f,   viewportHeight * 0.008f);
        float barX      = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY      = viewportHeight * 0.05f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.8f, 0.2f, 0.2f, 0.9f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private void renderGeneratorPrompt() {
        if (isPaused || isGameOver || isVictory || developerMenu.isVisible()
            || localPlayer == null || localPlayer.isDowned()) return;
        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        boolean isReviving = isAttemptingRevive(localPlayer, remotePlayer, isHoldingRepair);
        if (isReviving) return;
        // Antidoot-prompt on tähtsam — kui antidoot-prompt kuvatakse, ära kuva generator-prompti
        if (localPlayer.hasAntidote && findStunnedLabEnemy(localPlayer) != null) return;

        Lever leverTarget = findLeverTarget(localPlayer);
        if (leverTarget != null && !leverTarget.isActivated()) {
            float viewportWidth  = stage.getViewport().getWorldWidth();
            float viewportHeight = stage.getViewport().getWorldHeight();
            String text = isHoldingRepair ? "Pulling lever..." : "Hold E to pull lever";
            game.batch.setProjectionMatrix(stage.getCamera().combined);
            game.batch.begin();
            overlayFont.setColor(1f, 1f, 1f, 1f);
            overlayFont.draw(game.batch, text, 0f, viewportHeight * 0.115f, viewportWidth, Align.center, false);
            game.batch.end();
            float progress  = Math.min(leverTarget.getProgress() / LEVER_PULL_TIME, 1f);
            if (!isHoldingRepair && progress <= 0f) return;
            float barWidth  = Math.max(140f, viewportWidth * 0.22f);
            float barHeight = Math.max(6f,   viewportHeight * 0.008f);
            float barX      = viewportWidth * 0.5f - barWidth * 0.5f;
            float barY      = viewportHeight * 0.072f;
            overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
            overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
            overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
            overlayRenderer.rect(barX, barY, barWidth, barHeight);
            overlayRenderer.setColor(0.9f, 0.72f, 0.24f, 0.95f);
            overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
            overlayRenderer.end();
            return;
        }

        Generator target = findRepairTarget(localPlayer);
        if (target == null || target.isRepaired()) return;
        float viewportWidth  = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        String text = isHoldingRepair ? "Repairing generator..." : "Hold E to repair";
        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, viewportHeight * 0.115f, viewportWidth, Align.center, false);
        game.batch.end();
        float progress  = Math.min(target.getRepairProgress() / GENERATOR_REPAIR_TIME, 1f);
        if (!isHoldingRepair && progress <= 0f) return;
        float barWidth  = Math.max(140f, viewportWidth * 0.22f);
        float barHeight = Math.max(6f,   viewportHeight * 0.008f);
        float barX      = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY      = viewportHeight * 0.072f;
        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.2f, 0.8f, 0.3f, 0.9f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private void togglePause() {
        isPaused = !isPaused;
        refreshInputProcessor();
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
            @Override public void clicked(InputEvent event, float x, float y) { togglePause(); }
        });
        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                game.setScreen(new SettingsScreen(game, soundManager, MultiplayerGameScreen.this));
            }
        });
        TextButton saveBtn = new TextButton("SAVE", skin);
        saveBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) { soundManager.playClick(); }
        });
        TextButton loadBtn = new TextButton("LOAD", skin);
        loadBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) { soundManager.playClick(); }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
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
        com.badlogic.gdx.scenes.scene2d.ui.Label gameOverLabel =
            new com.badlogic.gdx.scenes.scene2d.ui.Label("GAME OVER", skin);
        TextButton restartBtn = new TextButton("RESTART", skin);
        restartBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });
        TextButton gameOverExitBtn = new TextButton("EXIT TO MENU", skin);
        gameOverExitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });
        gameOverTable.add(gameOverLabel).padBottom(30).row();
        gameOverTable.add(restartBtn).width(200).height(50).pad(10).row();
        gameOverTable.add(gameOverExitBtn).width(200).height(50).pad(10);
        gameOverTable.setVisible(false);
        stage.addActor(gameOverTable);
    }

    private void createVictoryMenu() {
        victoryTable = new Table();
        victoryTable.setFillParent(true);
        com.badlogic.gdx.scenes.scene2d.ui.Label victoryLabel =
            new com.badlogic.gdx.scenes.scene2d.ui.Label("VICTORY", skin);
        TextButton restartBtn = new TextButton("RESTART", skin);
        restartBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });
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
        return UiSkinFactory.createBasicSkin(18, 0.2f, 0.4f, 0.3f, 0.9f, true);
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
        return GameplayRules.isAttemptingRevive(helper, target, isHolding, reviveRange);
    }

    private Generator findRepairTarget(Player player) {
        return GameplayRules.findRepairTarget(player, levelManager.getGenerators(), generatorRepairRange);
    }

    private Lever findLeverTarget(Player player) {
        return GameplayRules.findLeverTarget(player, levelManager.getLevers(), leverInteractRange);
    }

    private void playSoundWithDistance(NetMessages.SoundType type, float x, float y) {
        if (localPlayer == null) return;
        float listenerX = localPlayer.getPosition().x;
        float listenerY = localPlayer.getPosition().y;
        float maxDist   = getMaxDistance(type);
        switch (type) {
            case STEP:         soundManager.playStepAt(x, y, listenerX, listenerY, 0.4f, maxDist);  break;
            case THROW:        soundManager.playThrowAt(x, y, listenerX, listenerY, 0.9f, maxDist);  break;
            case HIT:          soundManager.playHitAt(x, y, listenerX, listenerY, 0.8f, maxDist);    break;
            case COLLECT:      soundManager.playCollectAt(x, y, listenerX, listenerY, 0.7f, maxDist); break;
            case DOOR:         soundManager.playDoorAt(x, y, listenerX, listenerY, 1.0f, maxDist);   break;
            case LIGHT_ON:     soundManager.playLightOnAt(x, y, listenerX, listenerY, 0.7f, maxDist); break;
            case LIGHT_OFF:    soundManager.playLightOffAt(x, y, listenerX, listenerY, 0.7f, maxDist); break;
            case DYNAMO:       soundManager.playDynamoAt(x, y, listenerX, listenerY, 0.85f, maxDist); break;
            case SANITY_SCREAM:soundManager.playHitAt(x, y, listenerX, listenerY, 0.45f, maxDist);   break;
        }
    }

    private float getMaxDistance(NetMessages.SoundType type) {
        switch (type) {
            case STEP:         return 10f;
            case LIGHT_ON:
            case LIGHT_OFF:    return 12f;
            case DYNAMO:       return 18f;
            case COLLECT:      return 9f;
            case DOOR:         return 16f;
            case THROW:        return 18f;
            case HIT:          return 20f;
            case SANITY_SCREAM:return 22f;
            default:           return 10f;
        }
    }

    private float computeChaseMusicIntensity() {
        if (localPlayer == null || levelManager == null || currentState == null
            || currentState.enemies == null) return 0f;
        float listenerX  = localPlayer.getPosition().x;
        float listenerY  = localPlayer.getPosition().y;
        float teammateX  = remotePlayer != null ? remotePlayer.getPosition().x : listenerX;
        float teammateY  = remotePlayer != null ? remotePlayer.getPosition().y : listenerY;
        float maxIntensity = 0f;
        final float chaseDistance = 7f;
        final float targetBias    = 1.5f;
        for (NetMessages.EnemyState enemyState : currentState.enemies) {
            if (enemyState == null || !enemyState.active) continue;
            if (enemyState.index < 0 || enemyState.index >= levelManager.getEnemies().size()) continue;
            float dx = enemyState.x - listenerX;
            float dy = enemyState.y - listenerY;
            float distToLocal = (float) Math.sqrt(dx * dx + dy * dy);
            if (!enemyState.chasing || distToLocal > chaseDistance) continue;
            Enemy localEnemy = levelManager.getEnemies().get(enemyState.index);
            if (!localEnemy.hasLineOfSightTo(localPlayer.getPosition())) continue;
            float tx = enemyState.x - teammateX;
            float ty = enemyState.y - teammateY;
            float distToTeammate = (float) Math.sqrt(tx * tx + ty * ty);
            boolean likelyChasingLocal = remotePlayer == null || distToLocal <= distToTeammate + targetBias;
            if (!likelyChasingLocal) continue;
            float chaseProximity = MathUtils.clamp(1f - (distToLocal / chaseDistance), 0f, 1f);
            float intensity      = 0.65f + chaseProximity * 0.35f;
            maxIntensity = Math.max(maxIntensity, intensity);
        }
        return MathUtils.clamp(maxIntensity, 0f, 1f);
    }

    private void updateSanityEffects(float delta) {
        if (localPlayer == null) return;
        SanitySystem.Outcome outcome = sanitySystem.updateEffectsOnly(localPlayer, delta);
        boolean nearTeammate    = remotePlayer == null
            || localPlayer.getPosition().dst(remotePlayer.getPosition()) <= 8f;
        boolean teammateLightOn = nearTeammate && remotePlayer != null && remotePlayer.isLightOn;
        boolean teamLightBonus  = nearTeammate && (localPlayer.isLightOn || teammateLightOn);
        sanityHint.inDarkness   = !(localPlayer.isLightOn || teammateLightOn);
        sanityHint.alone        = !nearTeammate;
        sanityHint.teamRegen    = nearTeammate;
        sanityHint.teamLightBonus = teamLightBonus;
        sanityHint.safeZone = levelManager.isInSafeZone(localPlayer.getPosition().x, localPlayer.getPosition().y);
        if (outcome.playHallucinationStep) {
            int pick = MathUtils.random(0, 2);
            if (pick == 0)      soundManager.playStep(0.18f);
            else if (pick == 1) soundManager.playDoor(0.15f);
            else                soundManager.playLightOff(0.2f);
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
        float dist  = MathUtils.random(6f, 10f);
        worldRenderer.spawnHallucinationRunner(
            targetX + MathUtils.cos(angle) * dist,
            targetY + MathUtils.sin(angle) * dist,
            targetX, targetY);
    }

    private void toggleDeveloperMenu() {
        developerMenu.setVisible(!developerMenu.isVisible());
        refreshInputProcessor();
    }

    private void refreshInputProcessor() {
        if (isPaused || developerMenu.isVisible() || isGameOver || isVictory) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }

    private void handleDeveloperAction(DeveloperMenuOverlay.Action action) {
        if (client == null) return;
        NetMessages.DebugCommand command = new NetMessages.DebugCommand();
        command.action = NetMessages.DebugAction.valueOf(action.name());
        client.sendDebugCommand(command);
    }

    @Override public void resize(int width, int height) {
        if (stage != null) stage.getViewport().update(width, height, true);
    }
    @Override public void show()   { refreshInputProcessor(); }
    @Override public void pause()  { }
    @Override public void resume() { }
    @Override public void hide()   { }

    @Override
    public void dispose() {
        if (overlayRenderer != null) overlayRenderer.dispose();
        if (worldRenderer   != null) worldRenderer.dispose();
        if (localPlayer     != null) localPlayer.dispose();
        if (remotePlayer    != null) remotePlayer.dispose();
        if (levelManager    != null) levelManager.dispose();
        if (hud             != null) hud.dispose();
        if (soundManager    != null) soundManager.dispose();
        if (stage           != null) stage.dispose();
        if (skin            != null) skin.dispose();
        if (overlayFont     != null) overlayFont.dispose();
        if (missionBrief    != null) missionBrief.dispose();
        if (client          != null) client.stop();
    }

}
