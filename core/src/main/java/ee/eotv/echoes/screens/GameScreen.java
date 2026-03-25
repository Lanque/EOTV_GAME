package ee.eotv.echoes.screens;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.PressurePlate;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.world.LevelManager;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.MissionBriefOverlay;
import ee.eotv.echoes.ui.MissionBriefPages;
import ee.eotv.echoes.ui.UiFontFactory;
import ee.eotv.echoes.ui.UiSkinFactory;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.world.GameLevelRegistry;

import java.util.ArrayList;
import java.util.Iterator;

public class GameScreen implements Screen {

    private final Main game;
    private final int levelIndex;

    private LevelManager levelManager;
    private WorldRenderer worldRenderer;
    private Player player;

    private StoneManager stoneManager;
    private OrthographicCamera camera;
    private Hud hud;
    private SoundManager soundManager;
    private BitmapFont overlayFont;
    private ShapeRenderer overlayRenderer;
    private MissionBriefOverlay missionBrief;

    private float generatorRepairTime  = 10f;
    private float generatorRepairRange = 1.2f;
    private float leverPullTime        = 0.75f;
    private float leverInteractRange   = 1.25f;

    // [NEW] Level 3 — antidote
    private static final float ANTIDOTE_APPLY_TIME = 5f;
    private static final float ANTIDOTE_RANGE      = 1.2f;
    private float antidoteHoldTimer = 0f;

    private boolean isPaused        = false;
    private boolean debugDisableLighting = false;
    private boolean isVictory       = false;
    private boolean isGameOverState = false;

    private Stage stage;
    private Table menuTable;
    private Table victoryTable;
    private Table gameOverTable;
    private Skin skin;
    private DeveloperMenuOverlay developerMenu;
    private int debugGeneratorTeleportIndex = 0;
    private int debugLeverTeleportIndex     = 0;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private static final int INTRO_PAGE_COUNT = 3;

    public GameScreen(Main game, boolean loadFromSave) {
        this(game, loadFromSave, GameLevelRegistry.getFirstLevelIndex());
    }

    public GameScreen(Main game, boolean loadFromSave, int levelIndex) {
        this.game       = game;
        this.levelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);

        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager  = new LevelManager(GameLevelRegistry.getAssetPath(this.levelIndex));
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        Vector2 spawnPos = levelManager.getPlayerSpawnPosition();
        player = new Player(levelManager.world, levelManager.rayHandler, spawnPos.x, spawnPos.y);

        if (!levelManager.getEnemies().isEmpty()) {
            Main.zombiInstance = levelManager.getEnemies().get(0);
        }

        soundManager = new SoundManager();
        soundManager.startGameplayMusic();
        stoneManager = new StoneManager(levelManager.world, levelManager, soundManager);
        stoneManager.setImpactListener((x, y, radius, color, enemyHit) -> {
            levelManager.registerSoundPlatePulse(x, y, radius);
            soundManager.playHitAt(x, y, player.getPosition().x, player.getPosition().y, 0.8f, 20f);
            worldRenderer.spawnStoneImpactParticles(x, y, enemyHit);
            // [NEW] Kivi tabab LabEnemy → stun
            if (enemyHit && GameLevelRegistry.isLabLevel(this.levelIndex)) {
                stunLabEnemyNear(x, y);
            }
        });
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> {
            soundManager.playThrowAt(x, y, player.getPosition().x, player.getPosition().y, 0.9f, 18f);
            worldRenderer.spawnStoneThrowParticles(x, y, dirX, dirY);
        });
        stoneManager.setFlightListener((x, y, vx, vy) -> worldRenderer.spawnStoneFlightTrail(x, y, vx, vy));

        hud             = new Hud();
        overlayFont     = UiFontFactory.createUiFont(22);
        overlayRenderer = new ShapeRenderer();
        missionBrief    = new MissionBriefOverlay(INTRO_PAGE_COUNT, 45f);

        stage = new Stage(new FitViewport(1280, 720));
        skin  = createBasicSkin();

        createPauseMenu();
        createVictoryMenu();
        createGameOverMenu();
        developerMenu = new DeveloperMenuOverlay(stage, skin, this::handleDeveloperAction);

        if (loadFromSave && SaveManager.hasSave()) {
            SaveManager.loadGame(player);
            missionBrief.hideNow();
        }
    }

    // =========================================================================
    // RENDER
    // =========================================================================
    @Override
    public void render(float delta) {
        missionBrief.update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));

        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isVictory && !isGameOverState
            && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
            togglePause();
        }
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isVictory && !isGameOverState
            && Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            toggleDeveloperMenu();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }

        if (!isPaused && !isVictory && !isGameOverState
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked()) {

            if (levelManager.contactListener.isGameOver) {
                isGameOverState = true;
                gameOverTable.setVisible(true);
                Gdx.input.setInputProcessor(stage);
            } else {
                boolean allowMouseActions = !developerMenu.isVisible();
                boolean holdRepair = allowMouseActions
                    && KeybindManager.isPressed(KeybindManager.Action.INTERACT);

                Lever leverTarget      = (!player.isDowned() && holdRepair)
                    ? findLeverTarget(player) : null;
                Generator repairTarget = (!player.isDowned() && holdRepair && leverTarget == null)
                    ? findRepairTarget(player) : null;

                // [NEW] Level 3 — antidoot: FLASHLIGHT mängija E stunned LabEnemy juures
                LabEnemy antidoteTarget = null;
                if (GameLevelRegistry.isLabLevel(levelIndex)
                    && !player.isDowned() && holdRepair
                    && leverTarget == null && repairTarget == null) {
                    antidoteTarget = findStunnedLabEnemy(player);
                }

                player.setFrozen(repairTarget != null || leverTarget != null || antidoteTarget != null);
                player.update(delta, levelManager, camera, soundManager);
                updateSanityEffects(delta);

                if (allowMouseActions && repairTarget == null && antidoteTarget == null) {
                    stoneManager.handleInput(player, camera);
                }

                levelManager.update(delta);
                levelManager.checkObjectiveCompletion();
                stoneManager.update(delta);

                // [NEW] Pressure plates — ainult level 3-s
                if (GameLevelRegistry.isLabLevel(levelIndex)) {
                    updatePressurePlates();
                }

                for (Enemy enemy : levelManager.getEnemies()) {
                    if (!enemy.isActive()) continue;
                    enemy.update(player, delta);
                }

                // Item pickup
                Iterator<Item> itemIter = levelManager.getItems().iterator();
                while (itemIter.hasNext()) {
                    Item item = itemIter.next();
                    if (item.isActive()) {
                        if (player.getPosition().dst(item.getPosition()) < 0.8f) {
                            boolean collected = player.collectItem(item);
                            if (collected) {
                                soundManager.playCollectAt(
                                    item.getPosition().x, item.getPosition().y,
                                    player.getPosition().x, player.getPosition().y, 0.7f, 9f);
                                item.collect();
                                itemIter.remove();
                            }
                        }
                    }
                }

                // Uksed
                for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
                    if (!door.isOpen()) {
                        if (player.getPosition().dst(door.getCenter()) < 1.5f) {
                            if (player.hasKeycard) {
                                door.open();
                                soundManager.playDoorAt(
                                    door.getCenter().x, door.getCenter().y,
                                    player.getPosition().x, player.getPosition().y, 1.0f, 16f);
                            }
                        }
                    }
                }

                updateLevers(delta, allowMouseActions ? leverTarget : null);
                updateGenerators(delta, allowMouseActions ? repairTarget : null);

                // [NEW] Antidote hold
                if (allowMouseActions) {
                    updateAntidoteHold(delta, antidoteTarget);
                } else {
                    antidoteHoldTimer = 0f;
                }

                // Exit
                if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
                    Rectangle playerRect = new Rectangle(
                        player.getPosition().x - 0.2f,
                        player.getPosition().y - 0.2f, 0.4f, 0.4f);
                    if (playerRect.overlaps(levelManager.getExitZone().getBounds())) {
                        handleExitReached();
                    }
                }
            }
        }

        if ((isVictory || isGameOverState) && developerMenu.isVisible()) {
            developerMenu.setVisible(false);
            refreshInputProcessor();
        }

        float chaseIntensity = (!isPaused && !isVictory && !isGameOverState
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked())
            ? computeChaseMusicIntensity() : 0f;
        soundManager.setGameplayMusicPaused(
            isPaused || developerMenu.isVisible() || isVictory || isGameOverState);
        soundManager.updateGameplayMusic(delta, chaseIntensity);

        worldRenderer.render(camera, player, null, stoneManager, true);

        hud.render(player, camera, sanityHint);
        if (!missionBrief.isVisible()) {
            renderGeneratorPrompt();
            if (GameLevelRegistry.isLabLevel(levelIndex)) {
                renderAntidotePrompt();  // [NEW]
            }
        }
        missionBrief.render(game.batch, MissionBriefPages.forSingleplayer(missionBrief.getPage()));

        if (isPaused || developerMenu.isVisible() || isVictory || isGameOverState) {
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            stage.act(delta);
            stage.draw();
        }
    }

    // =========================================================================
    // [NEW] PRESSURE PLATES
    // =========================================================================
    private void updatePressurePlates() {
        if (levelManager.getPressurePlates() == null) return;

        ArrayList<Vector2> positions = new ArrayList<>();
        positions.add(player.getPosition());

        for (PressurePlate plate : levelManager.getPressurePlates()) {
            boolean changed = plate.update(positions);
            if (changed) {
                for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
                    if (door.getPairingId() != plate.getPairingId()) continue;
                    if (plate.isPressed() || plate.isLockedOpen()) {
                        if (!door.isOpen()) {
                            door.open();
                            soundManager.playDoorAt(
                                door.getCenter().x, door.getCenter().y,
                                player.getPosition().x, player.getPosition().y, 0.85f, 16f);
                        }
                    } else {
                        if (door.isOpen()) {
                            door.close();
                            soundManager.playDoorAt(
                                door.getCenter().x, door.getCenter().y,
                                player.getPosition().x, player.getPosition().y, 0.6f, 16f);
                        }
                    }
                }
            }
            // Seotud generator parandatud → lockOpen
            for (Generator gen : levelManager.getGenerators()) {
                if (gen.getPairingId() == plate.getPairingId()
                    && gen.isRepaired() && !plate.isLockedOpen()) {
                    plate.lockOpen();
                }
            }
        }
    }

    // =========================================================================
    // [NEW] ANTIDOTE
    // =========================================================================
    private LabEnemy findStunnedLabEnemy(Player player) {
        if (!player.hasAntidote) return null;
        if (player.getRole() != Player.Role.FLASHLIGHT && player.getRole() != Player.Role.ALL) return null;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (!(enemy instanceof LabEnemy)) continue;
            LabEnemy lab = (LabEnemy) enemy;
            if (!lab.isStunned()) continue;
            if (player.getPosition().dst(lab.getPosition()) <= ANTIDOTE_RANGE) return lab;
        }
        return null;
    }

    private void updateAntidoteHold(float delta, LabEnemy target) {
        if (target == null) {
            antidoteHoldTimer = 0f;
            return;
        }
        antidoteHoldTimer += delta;
        if (antidoteHoldTimer >= ANTIDOTE_APPLY_TIME) {
            player.tryApplyAntidote(target);
            antidoteHoldTimer = 0f;
            levelManager.addEcho(target.getPosition().x, target.getPosition().y,
                8f, new Color(0.4f, 1f, 0.6f, 0.9f));
            soundManager.playCollectAt(
                target.getPosition().x, target.getPosition().y,
                player.getPosition().x, player.getPosition().y, 0.9f, 12f);
            levelManager.checkObjectiveCompletion();
        }
    }

    private void renderAntidotePrompt() {
        if (isPaused || isVictory || isGameOverState
            || developerMenu.isVisible() || player.isDowned()) return;
        LabEnemy target = findStunnedLabEnemy(player);
        if (target == null) return;

        boolean isHolding = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        float viewportW   = stage.getViewport().getWorldWidth();
        float viewportH   = stage.getViewport().getWorldHeight();

        String text = isHolding ? "Manustamas antidooti..." : "Hoia E — manusta antidoot";

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(0.75f, 1.0f, 0.80f, 1f);
        overlayFont.draw(game.batch, text, 0f, viewportH * 0.145f, viewportW, Align.center, false);
        game.batch.end();

        float progress  = Math.min(antidoteHoldTimer / ANTIDOTE_APPLY_TIME, 1f);
        if (!isHolding && progress <= 0f) return;

        float barWidth  = Math.max(140f, viewportW * 0.22f);
        float barHeight = Math.max(6f,   viewportH * 0.008f);
        float barX      = viewportW * 0.5f - barWidth * 0.5f;
        float barY      = viewportH * 0.105f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.15f, 0.15f, 0.15f, 0.85f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        overlayRenderer.setColor(0.35f, 0.95f, 0.45f, 0.95f);
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    // =========================================================================
    // [NEW] Kivi tabab LabEnemy → stun
    // =========================================================================
    private void stunLabEnemyNear(float x, float y) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            if (!(enemy instanceof LabEnemy)) continue;
            if (enemy.getPosition().dst(x, y) <= 1.0f) {
                ((LabEnemy) enemy).stun();
                levelManager.addEcho(x, y, 6f, new Color(0.6f, 0.4f, 0.9f, 0.85f));
            }
        }
    }

    // =========================================================================
    // FIND TARGETS
    // Level 3-s kasutab findRepairTarget getGenerators() — LevelManager
    // laeb arvutid generaatoritena Tiled object layer-ist, seega töötab automaatselt
    // =========================================================================
    private Generator findRepairTarget(Player player) {
        return GameplayRules.findRepairTarget(
            player, levelManager.getGenerators(), generatorRepairRange);
    }

    private Lever findLeverTarget(Player player) {
        return GameplayRules.findLeverTarget(
            player, levelManager.getLevers(), leverInteractRange);
    }

    // =========================================================================
    // LEVERS
    // =========================================================================
    private void updateLevers(float delta, Lever leverTarget) {
        for (Lever lever : levelManager.getLevers()) {
            if (lever.isActivated()) {
                lever.setProgress(0f);
                continue;
            }
            if (lever == leverTarget) {
                float next = lever.getProgress() + delta;
                if (next >= leverPullTime) {
                    lever.setActivated(true);
                    soundManager.playDoorAt(
                        lever.getPosition().x, lever.getPosition().y,
                        player.getPosition().x, player.getPosition().y, 0.85f, 16f);
                    levelManager.addEcho(lever.getPosition().x, lever.getPosition().y,
                        12f, new Color(0.95f, 0.8f, 0.35f, 0.9f));
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(lever.getPosition().x, lever.getPosition().y);
                        }
                    }
                } else {
                    lever.setProgress(next);
                }
            } else {
                lever.setProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
    }

    // =========================================================================
    // GENERATORS
    // =========================================================================
    private void updateGenerators(float delta, Generator repairTarget) {
        for (Generator generator : levelManager.getGenerators()) {
            if (generator.isRepaired()) {
                // [NEW] Level 3 — seotud pressure plate lockOpen
                if (GameLevelRegistry.isLabLevel(levelIndex)
                    && levelManager.getPressurePlates() != null) {
                    for (PressurePlate plate : levelManager.getPressurePlates()) {
                        if (plate.getPairingId() == generator.getPairingId()
                            && !plate.isLockedOpen()) {
                            plate.lockOpen();
                        }
                    }
                }
                continue;
            }
            if (generator == repairTarget) {
                float next = generator.getRepairProgress() + delta;
                if (next >= generatorRepairTime) {
                    generator.setRepaired(true);
                } else {
                    generator.setRepairProgress(next);
                }
            } else {
                generator.setRepairProgress(0f);
            }
        }
        levelManager.checkObjectiveCompletion();
        if (levelManager.isExitUnlocked()) {
            clearEnemiesInSafeZone();
        }
    }

    private void clearEnemiesInSafeZone() {
        if (levelManager.getExitZone() == null) return;
        Rectangle bounds = levelManager.getExitZone().getBounds();
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy.isActive() && bounds.contains(enemy.getPosition())) {
                enemy.setActive(false);
            }
        }
    }

    // =========================================================================
    // GENERATOR / LEVER PROMPT
    // =========================================================================
    private void renderGeneratorPrompt() {
        if (isPaused || isVictory || isGameOverState
            || developerMenu.isVisible() || player.isDowned()) return;

        // Antidoot-prompt on tähtsam
        if (GameLevelRegistry.isLabLevel(levelIndex)
            && player.hasAntidote && findStunnedLabEnemy(player) != null) return;

        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        Lever leverTarget = findLeverTarget(player);

        if (leverTarget != null && !leverTarget.isActivated()) {
            float viewportWidth  = stage.getViewport().getWorldWidth();
            float viewportHeight = stage.getViewport().getWorldHeight();
            String text = isHoldingRepair ? "Pulling lever..." : "Hold E to pull lever";

            game.batch.setProjectionMatrix(stage.getCamera().combined);
            game.batch.begin();
            overlayFont.setColor(1f, 1f, 1f, 1f);
            overlayFont.draw(game.batch, text, 0f, viewportHeight * 0.115f,
                viewportWidth, Align.center, false);
            game.batch.end();

            float progress  = Math.min(leverTarget.getProgress() / leverPullTime, 1f);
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

        Generator target = findRepairTarget(player);
        if (target == null || target.isRepaired()) return;

        float viewportWidth  = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        String text = isHoldingRepair ? "Repairing generator..." : "Hold E to repair";

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, viewportHeight * 0.115f,
            viewportWidth, Align.center, false);
        game.batch.end();

        float progress  = Math.min(target.getRepairProgress() / generatorRepairTime, 1f);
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

    // =========================================================================
    // SANITY
    // =========================================================================
    private void updateSanityEffects(float delta) {
        SanitySystem.Context context = new SanitySystem.Context();
        context.hasTeammate      = false;
        context.inDarkness       = !player.isLightOn;
        context.nearTeammate     = false;
        context.teammateLightOn  = false;
        context.inSafeZone       = levelManager.isInSafeZone(
            player.getPosition().x, player.getPosition().y);
        SanitySystem.Outcome outcome = sanitySystem.update(player, delta, context);
        sanityHint.inDarkness   = context.inDarkness;
        sanityHint.alone        = false;
        sanityHint.teamRegen    = false;
        sanityHint.teamLightBonus = false;
        sanityHint.safeZone     = context.inSafeZone;

        if (outcome.playHallucinationStep) {
            float fx = player.getPosition().x + MathUtils.random(-5f, 5f);
            float fy = player.getPosition().y + MathUtils.random(-5f, 5f);
            int pick = MathUtils.random(0, 2);
            if (pick == 0)      soundManager.playStepAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.18f, 10f);
            else if (pick == 1) soundManager.playDoorAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.15f, 16f);
            else                soundManager.playLightOffAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.2f, 12f);
            if (MathUtils.randomBoolean(0.25f)) {
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }
        if (outcome.triggerPhantomRush) {
            spawnSanityPhantomRush(player.getPosition().x, player.getPosition().y);
        }
        if (outcome.triggerScream) {
            levelManager.registerSoundPlatePulse(
                player.getPosition().x, player.getPosition().y, outcome.screamRadius);
            soundManager.playHitAt(player.getPosition().x, player.getPosition().y,
                player.getPosition().x, player.getPosition().y, 0.35f, 22f);
            worldRenderer.spawnSanityScreamEffect(player.getPosition().x, player.getPosition().y);
            levelManager.addEcho(player.getPosition().x, player.getPosition().y,
                outcome.screamRadius, new Color(1f, 0.2f, 0.2f, 0.95f));
            for (Enemy enemy : levelManager.getEnemies()) {
                if (enemy.isActive()) {
                    enemy.investigate(player.getPosition().x, player.getPosition().y);
                    enemy.triggerAggro(4.0f);
                }
            }
        }
    }

    private float computeChaseMusicIntensity() {
        if (player == null || levelManager == null) return 0f;
        float maxIntensity = 0f;
        final float chaseDistance = 7f;
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy == null || !enemy.isActive()) continue;
            float dist = enemy.getPosition().dst(player.getPosition());
            if (!enemy.isChasing() || dist > chaseDistance) continue;
            if (!enemy.hasLineOfSightTo(player.getPosition())) continue;
            float chaseProximity = MathUtils.clamp(1f - (dist / chaseDistance), 0f, 1f);
            float intensity      = 0.65f + chaseProximity * 0.35f;
            maxIntensity = Math.max(maxIntensity, intensity);
        }
        return MathUtils.clamp(maxIntensity, 0f, 1f);
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist  = MathUtils.random(6f, 10f);
        worldRenderer.spawnHallucinationRunner(
            targetX + MathUtils.cos(angle) * dist,
            targetY + MathUtils.sin(angle) * dist,
            targetX, targetY);
    }

    // =========================================================================
    // EXIT
    // =========================================================================
    private void handleExitReached() {
        if (GameLevelRegistry.hasNextLevel(levelIndex)) {
            GameScreen nextScreen = new GameScreen(game, false, levelIndex + 1);
            nextScreen.applyCarryoverFrom(player);
            game.setScreen(nextScreen);
            return;
        }
        isVictory = true;
        victoryTable.setVisible(true);
        Gdx.input.setInputProcessor(stage);
    }

    private void applyCarryoverFrom(Player previousPlayer) {
        if (previousPlayer == null || player == null) return;
        player.ammo          = previousPlayer.ammo;
        player.hasKeycard    = previousPlayer.hasKeycard;
        player.stamina       = previousPlayer.stamina;
        player.setSanity(previousPlayer.getSanity());
        player.setFlashlightCharge(previousPlayer.getFlashlightCharge());
        player.setLightOn(previousPlayer.isLightOn);
        player.setInfiniteFlashlight(previousPlayer.isInfiniteFlashlight());
        // [NEW] Level 3 itemid ei kandu üle (antidote ja slingshot on level-spetsiifilised)
    }

    // =========================================================================
    // UI — Pause / Victory / GameOver
    // =========================================================================
    private void createPauseMenu() {
        menuTable = new Table();
        menuTable.setFillParent(true);
        menuTable.setVisible(false);

        TextButton resumeBtn = new TextButton("RESUME", skin);
        resumeBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick(); togglePause();
            }
        });
        TextButton saveBtn = new TextButton("SAVE GAME", skin);
        saveBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                SaveManager.saveGame(player, levelIndex);
            }
        });
        TextButton loadBtn = new TextButton("LOAD GAME", skin);
        loadBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                if (SaveManager.hasSave()) {
                    soundManager.playClick();
                    game.setScreen(new GameScreen(game, true, SaveManager.getSavedLevelIndex()));
                }
            }
        });
        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new SettingsScreen(game, soundManager, GameScreen.this));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                soundManager.stopMenuMusic();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        menuTable.add(resumeBtn).width(200).height(50).pad(10).row();
        menuTable.add(saveBtn).width(200).height(50).pad(10).row();
        menuTable.add(loadBtn).width(200).height(50).pad(10).row();
        menuTable.add(settingsBtn).width(200).height(50).pad(10).row();
        menuTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(menuTable);
    }

    private void createVictoryMenu() {
        victoryTable = new Table();
        victoryTable.setFillParent(true);
        victoryTable.setVisible(false);

        Label winLabel = new Label("VICTORY!", new Label.LabelStyle(skin.getFont("default"), Color.GREEN));
        winLabel.setFontScale(2.0f);

        TextButton restartBtn = new TextButton("PLAY AGAIN", skin);
        restartBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false, levelIndex));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        victoryTable.add(winLabel).padBottom(50).row();
        victoryTable.add(restartBtn).width(200).height(50).pad(10).row();
        victoryTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(victoryTable);
    }

    private void createGameOverMenu() {
        gameOverTable = new Table();
        gameOverTable.setFillParent(true);
        gameOverTable.setVisible(false);

        Label loseLabel = new Label("GAME OVER", new Label.LabelStyle(skin.getFont("default"), Color.RED));
        loseLabel.setFontScale(2.0f);

        TextButton restartBtn = new TextButton("TRY AGAIN", skin);
        restartBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false, levelIndex));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new MainMenuScreen(game));
            }
        });

        gameOverTable.add(loseLabel).padBottom(50).row();
        gameOverTable.add(restartBtn).width(200).height(50).pad(10).row();
        gameOverTable.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(gameOverTable);
    }

    private void togglePause() {
        if (isVictory || isGameOverState) return;
        isPaused = !isPaused;
        menuTable.setVisible(isPaused);
        refreshInputProcessor();
    }

    private Skin createBasicSkin() {
        return UiSkinFactory.createOverlaySkin(18, false);
    }

    // =========================================================================
    // DEVELOPER MENU
    // =========================================================================
    private void toggleDeveloperMenu() {
        developerMenu.setVisible(!developerMenu.isVisible());
        refreshInputProcessor();
    }

    private void refreshInputProcessor() {
        if (isPaused || developerMenu.isVisible() || isVictory || isGameOverState) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }

    private void handleDeveloperAction(DeveloperMenuOverlay.Action action) {
        switch (action) {
            case SANITY_MINUS_25:       player.setSanity(player.getSanity() - 25f); break;
            case SANITY_PLUS_25:        player.setSanity(player.getSanity() + 25f); break;
            case SANITY_ZERO:           player.setSanity(0f); break;
            case SANITY_FULL:           player.setSanity(player.maxSanity); break;
            case TELEPORT_GENERATOR:    teleportPlayerNearGenerator(); break;
            case TELEPORT_LEVER:        teleportPlayerNearLever(); break;
            case TELEPORT_EXIT:         teleportPlayerNearExit(); break;
            case ADD_STONES:            player.ammo += 3; break;
            case TOGGLE_KEYCARD:        player.hasKeycard = !player.hasKeycard; break;
            case REFILL_FLASHLIGHT:
                player.setFlashlightCharge(100f);
                player.setLightOn(true);
                break;
            case TOGGLE_INFINITE_DYNAMO:
                player.setInfiniteFlashlight(!player.isInfiniteFlashlight());
                break;
            case REVIVE_SELF:           player.setDowned(false); break;
            case REPAIR_ALL_GENERATORS: levelManager.repairAllGenerators(); break;
            case ACTIVATE_ALL_LEVERS:   levelManager.activateAllLevers(); break;
            case ACTIVATE_ALL_SOUND_PLATES: levelManager.activateAllSoundPlates(); break;
            case UNLOCK_EXIT:           levelManager.setExitUnlocked(true); break;
        }
    }

    private void teleportPlayerNearGenerator() {
        if (levelManager.getGenerators().isEmpty()) return;
        Generator g = levelManager.getGenerators().get(
            debugGeneratorTeleportIndex % levelManager.getGenerators().size());
        debugGeneratorTeleportIndex++;
        teleportNear(g.getPosition().x, g.getPosition().y);
    }

    private void teleportPlayerNearLever() {
        if (levelManager.getLevers().isEmpty()) return;
        Lever l = levelManager.getLevers().get(
            debugLeverTeleportIndex % levelManager.getLevers().size());
        debugLeverTeleportIndex++;
        teleportNear(l.getPosition().x, l.getPosition().y);
    }

    private void teleportPlayerNearExit() {
        if (levelManager.getExitZone() == null) return;
        Rectangle bounds = levelManager.getExitZone().getBounds();
        teleportNear(bounds.x, bounds.y + bounds.height * 0.5f);
    }

    private void teleportNear(float targetX, float targetY) {
        player.setPosition(targetX - 1.35f, targetY);
    }

    // =========================================================================
    // LIFECYCLE
    // =========================================================================
    @Override public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }
    @Override public void show()   { refreshInputProcessor(); }
    @Override public void pause()  { }
    @Override public void resume() { }
    @Override public void hide()   { }

    @Override
    public void dispose() {
        if (worldRenderer   != null) worldRenderer.dispose();
        if (player          != null) player.dispose();
        if (levelManager    != null) levelManager.dispose();
        if (hud             != null) hud.dispose();
        if (soundManager    != null) soundManager.dispose();
        if (stage           != null) stage.dispose();
        if (skin            != null) skin.dispose();
        if (overlayFont     != null) overlayFont.dispose();
        if (missionBrief    != null) missionBrief.dispose();
        if (overlayRenderer != null) overlayRenderer.dispose();
    }
}
