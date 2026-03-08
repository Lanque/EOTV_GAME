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
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.world.LevelManager;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.MissionBriefOverlay;
import ee.eotv.echoes.ui.MissionBriefPages;
import ee.eotv.echoes.ui.UiFontFactory;
import ee.eotv.echoes.ui.UiSkinFactory;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;

import java.util.Iterator;

public class GameScreen implements Screen {

    private final Main game;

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
    private float generatorRepairTime = 10f;
    private float generatorRepairRange = 1.2f;

    private boolean isPaused = false;
    private boolean debugDisableLighting = false;
    private boolean isVictory = false;
    private boolean isGameOverState = false;

    // -------------------------------------------------------------------------
    // Level transition
    // -------------------------------------------------------------------------
    private String currentLevel = "level1";
    private boolean levelTransitionPending = false;
    private float levelTransitionTimer = 0f;
    private static final float LEVEL_TRANSITION_DELAY = 2.0f;

    private Stage stage;
    private Table menuTable;
    private Table victoryTable;
    private Table gameOverTable;
    private Skin skin;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private static final int INTRO_PAGE_COUNT = 3;

    public GameScreen(Main game, boolean loadFromSave) {
        this.game = game;

        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager = new LevelManager();

        worldRenderer = new WorldRenderer(game.batch, levelManager);

        Vector2 spawnPos = levelManager.getPlayerSpawnPosition();
        player = new Player(levelManager.world, levelManager.rayHandler, spawnPos.x, spawnPos.y);

        if (!levelManager.getEnemies().isEmpty()) {
            Main.zombiInstance = levelManager.getEnemies().get(0);
        }

        soundManager = new SoundManager();
        stoneManager = new StoneManager(levelManager.world, levelManager, soundManager);
        stoneManager.setImpactListener((x, y, radius, color, enemyHit) -> {
            soundManager.playHitAt(x, y, player.getPosition().x, player.getPosition().y, 0.8f, 20f);
            worldRenderer.spawnStoneImpactParticles(x, y, enemyHit);
        });
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> {
            soundManager.playThrowAt(x, y, player.getPosition().x, player.getPosition().y, 0.9f, 18f);
            worldRenderer.spawnStoneThrowParticles(x, y, dirX, dirY);
        });
        stoneManager.setFlightListener((x, y, vx, vy) -> worldRenderer.spawnStoneFlightTrail(x, y, vx, vy));

        hud = new Hud();
        overlayFont = UiFontFactory.createUiFont(22);
        overlayRenderer = new ShapeRenderer();
        missionBrief = new MissionBriefOverlay(INTRO_PAGE_COUNT, 45f);

        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();

        createPauseMenu();
        createVictoryMenu();
        createGameOverMenu();

        if (loadFromSave && SaveManager.hasSave()) {
            SaveManager.loadGame(player);
            missionBrief.hideNow();
        }
    }

    @Override
    public void render(float delta) {

        // ── Level transition: black screen for 2 seconds then switch ──────────
        if (levelTransitionPending) {
            levelTransitionTimer += delta;
            Gdx.gl.glClearColor(0, 0, 0, 1);
            Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
            if (levelTransitionTimer >= LEVEL_TRANSITION_DELAY) {
                transitionToLevel("level2");
            }
            return;
        }

        missionBrief.update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));

        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isVictory && !isGameOverState
            && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
            togglePause();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }

        if (!isPaused && !isVictory && !isGameOverState && !missionBrief.isVisible() && !missionBrief.isInputBlocked()) {

            if (levelManager.contactListener.isGameOver) {
                isGameOverState = true;
                gameOverTable.setVisible(true);
                Gdx.input.setInputProcessor(stage);
            } else {
                boolean holdRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
                Generator repairTarget = (!player.isDowned() && holdRepair) ? findRepairTarget(player) : null;
                player.setFrozen(repairTarget != null);

                player.update(delta, levelManager, camera, soundManager);
                updateSanityEffects(delta);
                if (repairTarget == null) {
                    stoneManager.handleInput(player, camera);
                }
                levelManager.update(delta);

                levelManager.checkGeneratorCompletion();

                stoneManager.update(delta);

                for (Enemy enemy : levelManager.getEnemies()) {
                    if (!enemy.isActive()) continue;
                    enemy.update(player, delta);
                }

                Iterator<Item> itemIter = levelManager.getItems().iterator();
                while (itemIter.hasNext()) {
                    Item item = itemIter.next();
                    if (item.isActive()) {
                        if (player.getPosition().dst(item.getPosition()) < 0.8f) {
                            player.collectItem(item);
                            soundManager.playCollectAt(item.getPosition().x, item.getPosition().y,
                                player.getPosition().x, player.getPosition().y, 0.7f, 9f);
                            item.collect();
                            itemIter.remove();
                        }
                    }
                }

                for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
                    if (!door.isOpen()) {
                        // Skip computer doors — those are only opened by computers
                        if (levelManager.getComputerDoors().contains(door)) continue;
                        if (player.getPosition().dst(door.getCenter()) < 1.5f) {
                            if (player.hasKeycard) {
                                door.open();
                                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                                    player.getPosition().x, player.getPosition().y, 1.0f, 16f);
                            }
                        }
                    }
                }

                updateGenerators(delta, repairTarget);

                if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null) {
                    Rectangle playerRect = new Rectangle(
                        player.getPosition().x - 0.2f,
                        player.getPosition().y - 0.2f,
                        0.4f, 0.4f
                    );
                    if (playerRect.overlaps(levelManager.getExitZone().getBounds())) {
                        if (currentLevel.equals("level1")) {
                            // Transition to level 2 instead of victory
                            levelTransitionPending = true;
                        } else {
                            // Level 2 complete — real victory!
                            isVictory = true;
                            victoryTable.setVisible(true);
                            Gdx.input.setInputProcessor(stage);
                        }
                    }
                }
            }
        }

        worldRenderer.render(camera, player, null, stoneManager, true);

        hud.render(player, camera, sanityHint);
        if (!missionBrief.isVisible()) {
            renderGeneratorPrompt();
        }
        missionBrief.render(game.batch, MissionBriefPages.forSingleplayer(missionBrief.getPage()));

        if (isPaused || isVictory || isGameOverState) {
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            stage.act(delta);
            stage.draw();
        }
    }

    // -------------------------------------------------------------------------
    // Level transition
    // -------------------------------------------------------------------------

    private void transitionToLevel(String levelName) {
        currentLevel = levelName;

        // Dispose old level resources
        levelManager.dispose();
        if (worldRenderer != null) worldRenderer.dispose();

        // Load new level
        levelManager = new LevelManager(levelName, true);
        worldRenderer = new WorldRenderer(game.batch, levelManager);

        // Respawn player at new level's spawn point
        float spawnX = levelManager.getPlayerSpawnX();
        float spawnY = levelManager.getPlayerSpawnY();
        player.dispose();
        player = new Player(levelManager.world, levelManager.rayHandler, spawnX, spawnY);
        player.setRole(Player.Role.ALL);

        // Re-create stone manager with new world
        stoneManager = new StoneManager(levelManager.world, levelManager, soundManager);
        stoneManager.setImpactListener((x, y, radius, color, enemyHit) -> {
            soundManager.playHitAt(x, y, player.getPosition().x, player.getPosition().y, 0.8f, 20f);
            worldRenderer.spawnStoneImpactParticles(x, y, enemyHit);
        });
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> {
            soundManager.playThrowAt(x, y, player.getPosition().x, player.getPosition().y, 0.9f, 18f);
            worldRenderer.spawnStoneThrowParticles(x, y, dirX, dirY);
        });
        stoneManager.setFlightListener((x, y, vx, vy) -> worldRenderer.spawnStoneFlightTrail(x, y, vx, vy));

        // Reset transition state
        levelTransitionPending = false;
        levelTransitionTimer = 0f;

        System.out.println("GameScreen: Transitioned to " + levelName);
    }

    private void createPauseMenu() {
        menuTable = new Table();
        menuTable.setFillParent(true);
        menuTable.setVisible(false);

        TextButton resumeBtn = new TextButton("RESUME", skin);
        resumeBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                togglePause();
            }
        });

        TextButton saveBtn = new TextButton("SAVE GAME", skin);
        saveBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                SaveManager.saveGame(player);
            }
        });

        TextButton loadBtn = new TextButton("LOAD GAME", skin);
        loadBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (SaveManager.hasSave()) {
                    soundManager.playClick();
                    SaveManager.loadGame(player);
                    togglePause();
                }
            }
        });
        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new SettingsScreen(game, soundManager, GameScreen.this));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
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
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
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
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new GameScreen(game, false));
            }
        });
        TextButton exitBtn = new TextButton("EXIT TO MENU", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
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
        if (isPaused) Gdx.input.setInputProcessor(stage);
        else Gdx.input.setInputProcessor(null);
    }

    private Skin createBasicSkin() {
        return UiSkinFactory.createBasicSkin(18, 0.3f, 0.5f, 0.4f, 0.9f, false);
    }

    private Generator findRepairTarget(Player player) {
        java.util.ArrayList<Generator> targets = currentLevel.equals("level2")
            ? levelManager.getComputers()
            : levelManager.getGenerators();
        return GameplayRules.findRepairTarget(player, targets, generatorRepairRange);
    }

    private void updateGenerators(float delta, Generator repairTarget) {
        java.util.ArrayList<Generator> targets = currentLevel.equals("level2")
            ? levelManager.getComputers()
            : levelManager.getGenerators();

        for (Generator generator : targets) {
            if (generator.isRepaired()) continue;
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

        levelManager.checkGeneratorCompletion();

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

    private void renderGeneratorPrompt() {
        if (isPaused || isVictory || isGameOverState || player.isDowned()) return;
        boolean isHoldingRepair = KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        Generator target = findRepairTarget(player);
        if (target == null || target.isRepaired()) return;

        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();

        // Show level-appropriate prompt text
        String text = isHoldingRepair
            ? (currentLevel.equals("level2") ? "Running program..." : "Repairing generator...")
            : (currentLevel.equals("level2") ? "Hold E to use computer" : "Hold E to repair");

        float textY = viewportHeight * 0.085f;

        game.batch.setProjectionMatrix(stage.getCamera().combined);
        game.batch.begin();
        overlayFont.setColor(1f, 1f, 1f, 1f);
        overlayFont.draw(game.batch, text, 0f, textY, viewportWidth, Align.center, false);
        game.batch.end();

        float progress = Math.min(target.getRepairProgress() / generatorRepairTime, 1f);
        if (!isHoldingRepair && progress <= 0f) return;

        float barWidth = Math.max(140f, viewportWidth * 0.22f);
        float barHeight = Math.max(6f, viewportHeight * 0.008f);
        float barX = viewportWidth * 0.5f - barWidth * 0.5f;
        float barY = viewportHeight * 0.058f;

        overlayRenderer.setProjectionMatrix(stage.getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.2f, 0.2f, 0.2f, 0.8f);
        overlayRenderer.rect(barX, barY, barWidth, barHeight);
        // Blue bar on level 2, green on level 1
        if (currentLevel.equals("level2")) {
            overlayRenderer.setColor(0.2f, 0.5f, 1.0f, 0.9f);
        } else {
            overlayRenderer.setColor(0.2f, 0.8f, 0.3f, 0.9f);
        }
        overlayRenderer.rect(barX, barY, barWidth * progress, barHeight);
        overlayRenderer.end();
    }

    private void updateSanityEffects(float delta) {
        SanitySystem.Context context = new SanitySystem.Context();
        context.hasTeammate = false;
        context.inDarkness = !player.isLightOn;
        context.nearTeammate = false;
        context.teammateLightOn = false;
        context.inSafeZone = levelManager.isInSafeZone(player.getPosition().x, player.getPosition().y);
        SanitySystem.Outcome outcome = sanitySystem.update(player, delta, context);
        sanityHint.inDarkness = context.inDarkness;
        sanityHint.alone = false;
        sanityHint.teamRegen = false;
        sanityHint.teamLightBonus = false;
        sanityHint.safeZone = context.inSafeZone;
        if (outcome.playHallucinationStep) {
            float fx = player.getPosition().x + MathUtils.random(-5f, 5f);
            float fy = player.getPosition().y + MathUtils.random(-5f, 5f);
            int pick = MathUtils.random(0, 2);
            if (pick == 0) soundManager.playStepAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.18f, 10f);
            else if (pick == 1) soundManager.playDoorAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.15f, 16f);
            else soundManager.playLightOffAt(fx, fy, player.getPosition().x, player.getPosition().y, 0.2f, 12f);
            if (MathUtils.randomBoolean(0.25f)) {
                worldRenderer.spawnStoneImpactParticles(fx, fy, false, false);
            }
        }
        if (outcome.triggerPhantomRush) {
            spawnSanityPhantomRush(player.getPosition().x, player.getPosition().y);
        }
        if (outcome.triggerScream) {
            soundManager.playHitAt(player.getPosition().x, player.getPosition().y,
                player.getPosition().x, player.getPosition().y, 0.35f, 22f);
            worldRenderer.spawnSanityScreamEffect(player.getPosition().x, player.getPosition().y);
            levelManager.addEcho(player.getPosition().x, player.getPosition().y, outcome.screamRadius, new Color(1f, 0.2f, 0.2f, 0.95f));
            for (Enemy enemy : levelManager.getEnemies()) {
                if (enemy.isActive()) {
                    enemy.investigate(player.getPosition().x, player.getPosition().y);
                    enemy.triggerAggro(4.0f);
                }
            }
        }
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }

    @Override public void resize(int width, int height) { stage.getViewport().update(width, height, true); }
    @Override
    public void show() {
        if (isPaused || isVictory || isGameOverState) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }
    @Override public void pause() {}
    @Override public void resume() {}
    @Override public void hide() {}

    @Override
    public void dispose() {
        levelManager.dispose();
        hud.dispose();
        soundManager.dispose();
        stage.dispose();
        skin.dispose();
        player.dispose();
        overlayFont.dispose();
        missionBrief.dispose();
        overlayRenderer.dispose();

        if (worldRenderer != null) worldRenderer.dispose();

        for (ee.eotv.echoes.entities.Enemy enemy : levelManager.getEnemies()) {
            enemy.dispose();
        }
    }
}
