package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Screen;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.TimeUtils;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Item;
import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.ui.overlay.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.overlay.InteractionPromptOverlay;
import ee.eotv.echoes.ui.overlay.MissionBriefOverlay;
import ee.eotv.echoes.ui.overlay.MissionBriefPages;
import ee.eotv.echoes.ui.render.Hud;
import ee.eotv.echoes.ui.render.WorldRenderer;
import ee.eotv.echoes.ui.theme.UiFontFactory;
import ee.eotv.echoes.ui.theme.UiSkinFactory;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SettingsManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.replay.ReplayData;
import ee.eotv.echoes.replay.ReplayRecorder;
import ee.eotv.echoes.replay.ReplayStorage;
import ee.eotv.echoes.screens.menu.MainMenuScreen;
import ee.eotv.echoes.screens.menu.SettingsScreen;
import ee.eotv.echoes.screens.singleplayer.SingleplayerInteractionSystem;
import ee.eotv.echoes.screens.singleplayer.SingleplayerMenuOverlay;
import ee.eotv.echoes.screens.singleplayer.SingleplayerSanityEffectsSystem;

import java.util.Iterator;
public class GameScreen implements Screen {

    private final Main game;
    private final int levelIndex;
    private final String loadSaveId;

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
    private InteractionPromptOverlay interactionPromptOverlay;
    private float generatorRepairTime = GameConfig.Generator.REPAIR_TIME;
    private float generatorRepairRange = GameConfig.Generator.REPAIR_RANGE;
    private float leverPullTime = 0.75f;
    private float leverInteractRange = 1.25f;

    private boolean isPaused = false;
    private boolean debugDisableLighting = false;
    private boolean isVictory = false;
    private boolean isGameOverState = false;

    private Stage stage;
    private Table menuTable;
    private Table victoryTable;
    private Table gameOverTable;
    private Skin skin;
    private DeveloperMenuOverlay developerMenu;
    private int debugGeneratorTeleportIndex = 0;
    private int debugLeverTeleportIndex = 0;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private static final int INTRO_PAGE_COUNT = 3;
    private boolean objectiveAutosaveTriggered = false;
    private SingleplayerInteractionSystem interactionSystem;
    private SingleplayerSanityEffectsSystem sanityEffectsSystem;
    private SingleplayerMenuOverlay menuOverlay;
    private final Matrix4 replayUiProjection = new Matrix4();
    private ReplayRecorder replayRecorder;
    private String replayStatusMessage;
    private float replayStatusTimer;
    private boolean wasPlayerDowned = false;
    private boolean wasEndState = false;
    private boolean replayRecorderTransferred = false;
    private final NetMessages.PlayerStats runStats = new NetMessages.PlayerStats();
    private boolean playerWasDownedForStats = false;
    private boolean initialAutosaveTriggered = false;

    public GameScreen(Main game, boolean loadFromSave) {
        this(game, loadFromSave, GameLevelRegistry.getFirstLevelIndex(), null, null, null, true);
    }

    public GameScreen(Main game, boolean loadFromSave, int levelIndex) {
        this(game, loadFromSave, levelIndex, null, null, null, true);
    }

    public GameScreen(Main game, boolean loadFromSave, int levelIndex, String loadSaveId) {
        this(game, loadFromSave, levelIndex, null, null, loadSaveId, true);
    }

    public GameScreen(Main game, boolean loadFromSave, int levelIndex, ReplayRecorder replayRecorder, NetMessages.PlayerStats carryoverStats) {
        this(game, loadFromSave, levelIndex, replayRecorder, carryoverStats, null, true);
    }

    public GameScreen(Main game, boolean loadFromSave, int levelIndex,
                       ReplayRecorder replayRecorder, NetMessages.PlayerStats carryoverStats, String loadSaveId, boolean allowAutoRecord) {
        this.game = game;
        this.levelIndex = GameLevelRegistry.clampLevelIndex(levelIndex);
        this.loadSaveId = loadSaveId;
        this.replayRecorder = replayRecorder;
        this.runStats.playerId = 1;
        applyStatsCarryover(carryoverStats);

        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager = new LevelManager(GameLevelRegistry.getAssetPath(this.levelIndex));

        worldRenderer = new WorldRenderer(game.getBatch(), levelManager);

        Vector2 spawnPos = levelManager.getPlayerSpawnPosition();
        player = new Player(levelManager.getWorld(), levelManager.getRayHandler(), spawnPos.x, spawnPos.y);

        soundManager = new SoundManager();
        soundManager.startGameplayMusic();
        stoneManager = new StoneManager(levelManager.getWorld(), levelManager, soundManager);
        stoneManager.setImpactListener((x, y, radius, color, enemyHit) -> {
            levelManager.registerSoundPlatePulse(x, y, radius);
            soundManager.playHitAt(x, y, player.getPosition().x, player.getPosition().y, 0.8f, 20f);
            worldRenderer.spawnStoneImpactParticles(x, y, enemyHit);
            if (enemyHit) {
                stunLabEnemyNear(x, y);
            }
        });
        stoneManager.setThrowListener((x, y, dirX, dirY, power) -> {
            runStats.stonesThrown++;
            soundManager.playThrowAt(x, y, player.getPosition().x, player.getPosition().y, 0.9f, 18f);
            worldRenderer.spawnStoneThrowParticles(x, y, dirX, dirY);
        });
        stoneManager.setFlightListener((x, y, vx, vy) -> worldRenderer.spawnStoneFlightTrail(x, y, vx, vy));

        hud = new Hud();
        overlayFont = UiFontFactory.createUiFont(16);
        overlayRenderer = new ShapeRenderer();
        missionBrief = new MissionBriefOverlay(INTRO_PAGE_COUNT, 45f);

        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();
        interactionPromptOverlay = new InteractionPromptOverlay(stage, game.getBatch(), overlayFont, overlayRenderer);

        menuOverlay = new SingleplayerMenuOverlay(stage, skin, new SingleplayerMenuOverlay.Actions() {
            @Override
            public void onResume() {
                soundManager.playClick();
                togglePause();
            }

            @Override
            public void onSave() {
                soundManager.playClick();
                SaveManager.saveGame(player, levelIndex, levelManager, "Manual Save", runStats);
            }

            @Override
            public void onLoadSave(String saveId) {
                if (SaveManager.hasSave()) {
                    finishReplayRecordingIfNeeded();
                    soundManager.stopAllAudio();
                    game.setScreen(new GameScreen(game, true, SaveManager.getSavedLevelIndex(saveId), null, runStats, saveId, true));
                }
            }

            @Override
            public void onDeleteSave() {
                soundManager.playClick();
                SaveManager.clearSave();
            }

            @Override
            public void onSettings() {
                soundManager.playClick();
                game.setScreen(new SettingsScreen(game, soundManager, GameScreen.this));
            }

            @Override
            public void onExitToMenu() {
                finishReplayRecordingIfNeeded();
                soundManager.stopAllAudio();
                game.setScreen(new MainMenuScreen(game));
            }

            @Override
            public void onRestartLevel() {
                finishReplayRecordingIfNeeded();
                soundManager.stopAllAudio();
                game.setScreen(createRestartScreen());
            }

            @Override
            public void onTryAgain() {
                finishReplayRecordingIfNeeded();
                soundManager.stopAllAudio();
                boolean canRestoreCheckpoint = SaveManager.hasSave() && SaveManager.hasSaveForLevel(levelIndex);
                if (canRestoreCheckpoint) {
                    String restartSaveId = SaveManager.getLatestSaveIdForLevel(levelIndex);
                    game.setScreen(new GameScreen(game, true, levelIndex, null, runStats, restartSaveId, true));
                } else {
                    game.setScreen(createRestartScreen());
                }
            }
        });
        menuTable = menuOverlay.getPauseTable();
        victoryTable = menuOverlay.getVictoryTable();
        gameOverTable = menuOverlay.getGameOverTable();
        developerMenu = new DeveloperMenuOverlay(stage, skin, this::handleDeveloperAction);
        interactionSystem = new SingleplayerInteractionSystem(
            levelManager,
            player,
            soundManager,
            this::handleExitReached,
            generatorRepairTime,
            generatorRepairRange,
            leverPullTime,
            leverInteractRange,
            new SingleplayerInteractionSystem.StatsSink() {
                @Override
                public void onGeneratorRepaired() {
                    runStats.generatorsRepaired++;
                    autosaveProgress("Autosaved: generator repaired");
                }

                @Override
                public void onAntidoteUsed() {
                    runStats.antidotesUsed++;
                    autosaveProgress("Autosaved: antidote applied");
                }
            }
        );
        sanityEffectsSystem = new SingleplayerSanityEffectsSystem(
            sanitySystem,
            sanityHint,
            levelManager,
            player,
            soundManager,
            worldRenderer
        );

        if (loadFromSave && SaveManager.hasSave()) {
            if (SaveManager.loadGame(player, levelManager, loadSaveId, runStats)) {
                missionBrief.hideNow();
                objectiveAutosaveTriggered = levelManager.areAllObjectivesCompleted();
                initialAutosaveTriggered = true;
            }
        }

        if (allowAutoRecord && !loadFromSave && this.replayRecorder == null && SettingsManager.isAutoRecordReplays()) {
            startReplayRecording("Replay auto-recording started");
        }

        maybeAutosaveLevelStart(loadFromSave);
    }

    @Override
    public void render(float delta) {
        missionBrief.update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));
        handleGlobalShortcuts();
        if (shouldUpdateGameplay()) {
            updateGameplay(delta);
        }
        hideDeveloperMenuOnEndState();
        renderGameplayFrame(delta);
    }

    private void handleGlobalShortcuts() {
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isVictory && !isGameOverState
            && Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            toggleDeveloperMenu();
            return;
        }
        boolean pausePressed = !missionBrief.isVisible()
            && !missionBrief.isInputBlocked()
            && !isVictory
            && !isGameOverState
            && !Gdx.input.isKeyJustPressed(Input.Keys.F10)
            && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE);
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && !isVictory && !isGameOverState
            && pausePressed) {
            togglePause();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked()
            && KeybindManager.isJustPressed(KeybindManager.Action.TOGGLE_REPLAY_RECORDING)) {
            toggleReplayRecording();
        }
    }

    private boolean shouldUpdateGameplay() {
        return !isPaused && !isVictory && !isGameOverState
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked();
    }

    private void updateGameplay(float delta) {
        runStats.elapsedSeconds += Math.max(0f, delta);
        if (player.isGodMode()) {
            levelManager.getContactListener().clearGameOver();
        }
        if (levelManager.getContactListener().isGameOver()) {
            isGameOverState = true;
            runStats.timesDowned++;
            finishReplayRecordingIfNeeded();
            gameOverTable.setVisible(true);
            Gdx.input.setInputProcessor(stage);
            return;
        }

        boolean allowMouseActions = !developerMenu.isVisible();
        boolean holdRepair = allowMouseActions && KeybindManager.isPressed(KeybindManager.Action.INTERACT);
        SingleplayerInteractionSystem.InteractionTargets interactionTargets = interactionSystem.resolveTargets(holdRepair);
        player.setFrozen(interactionTargets.hasBlockingInteraction());

        player.update(delta, levelManager, camera, soundManager);
        sanityEffectsSystem.update(delta);
        if (allowMouseActions && interactionTargets.getRepairTarget() == null) {
            stoneManager.handleInput(player, camera);
        }
        levelManager.update(delta);

        levelManager.checkObjectiveCompletion();
        maybeAutosaveObjectiveCompletion();
        stoneManager.update(delta);
        interactionSystem.updateWorld(
            delta,
            allowMouseActions
                ? interactionTargets
                : new SingleplayerInteractionSystem.InteractionTargets(null, null, null, null)
        );
        sampleDownedStats();
    }

    private void stunLabEnemyNear(float x, float y) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (enemy instanceof LabEnemy && enemy.isActive() && enemy.getPosition().dst(x, y) <= 1.0f) {
                ((LabEnemy) enemy).stun();
            }
        }
    }

    private void updateEnemies(float delta) {
        for (Enemy enemy : levelManager.getEnemies()) {
            if (!enemy.isActive()) continue;
            enemy.update(player, delta);
        }
    }

    private void updateCollectibles() {
        Iterator<Item> itemIter = levelManager.getItems().iterator();
        while (itemIter.hasNext()) {
            Item item = itemIter.next();
            if (!item.isActive()) {
                continue;
            }
            if (player.getPosition().dst(item.getPosition()) < 0.8f) {
                player.collectItem(item);
                soundManager.playCollectAt(item.getPosition().x, item.getPosition().y,
                    player.getPosition().x, player.getPosition().y, 0.7f, 9f);
                item.collect();
            }
        }
    }

    private void updateDoors() {
        for (ee.eotv.echoes.entities.Door door : levelManager.getDoors()) {
            if (!door.isOpen() && player.getPosition().dst(door.getCenter()) < 1.5f && player.hasKeycard()) {
                door.open();
                soundManager.playDoorAt(door.getCenter().x, door.getCenter().y,
                    player.getPosition().x, player.getPosition().y, 1.0f, 16f);
            }
        }
    }

    private void handleExitOverlap() {
        if (levelManager.isExitUnlocked() && levelManager.getExitZone() != null
            && levelManager.getExitZone().overlapsPlayer(player)) {
            handleExitReached();
        }
    }

    private void hideDeveloperMenuOnEndState() {
        if ((isVictory || isGameOverState) && developerMenu.isVisible()) {
            developerMenu.setVisible(false);
            refreshInputProcessor();
        }
    }

    private void renderGameplayFrame(float delta) {
        boolean playerDowned = player != null && player.isDowned();
        if (playerDowned != wasPlayerDowned) {
            soundManager.resetWorldAudioState();
            wasPlayerDowned = playerDowned;
        }
        boolean endState = isVictory || isGameOverState;
        if (endState && !wasEndState) {
            soundManager.stopAllSoundEffects();
        }
        wasEndState = endState;
        float chaseIntensity = (!isPaused && !isVictory && !isGameOverState
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked())
            ? computeChaseMusicIntensity()
            : 0f;
        soundManager.setRuntimeLoopsSuppressed(
            isPaused || developerMenu.isVisible() || isVictory || isGameOverState || playerDowned
        );
        if (player != null && levelManager != null) {
            soundManager.updateRuntimeLoops(
                delta,
                player.getPosition().x,
                player.getPosition().y,
                player.getMaxStamina() <= 0f ? 0f : player.getStamina() / player.getMaxStamina(),
                player.isLightOn(),
                levelManager.getGenerators(),
                levelManager.getVentilationSources(),
                levelManager.getEnemies(),
                levelManager.getWaterDropSources(),
                levelManager.getWaterPipeSources(),
                levelManager.getAmbientScareSources()
            );
        }
        soundManager.setGameplayMusicPaused(
            isPaused || developerMenu.isVisible() || isVictory || isGameOverState || playerDowned
        );
        soundManager.updateGameplayMusic(delta, chaseIntensity);

        worldRenderer.render(camera, player, null, stoneManager, true);

        hud.render(player, camera, sanityHint, levelManager);
        renderReplayStatus(delta);
        if (!missionBrief.isVisible()) {
            renderGeneratorPrompt();
        }
        missionBrief.render(game.getBatch(), MissionBriefPages.forSingleplayer(missionBrief.getPage()));

        if (isPaused || developerMenu.isVisible() || isVictory || isGameOverState) {
            menuOverlay.renderBlockingMenu(delta, isPaused, developerMenu.isVisible(), isVictory, isGameOverState);
        }
    }

    private void togglePause() {
        if (isVictory || isGameOverState) return;
        isPaused = !isPaused;
        if (isPaused) {
            menuOverlay.showPauseMenu();
        } else {
            menuOverlay.hidePauseMenus();
        }
        refreshInputProcessor();
    }

    private Skin createBasicSkin() {
        return UiSkinFactory.createOverlaySkin(18, false);
    }

    private void renderGeneratorPrompt() {
        interactionSystem.renderInteractionPrompt(
            interactionPromptOverlay,
            isPaused,
            isVictory,
            isGameOverState,
            developerMenu.isVisible(),
            KeybindManager.isPressed(KeybindManager.Action.INTERACT),
            camera
        );
    }

    private void updateSanityEffects(float delta) {
        sanityEffectsSystem.update(delta);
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
            float intensity = 0.65f + chaseProximity * 0.35f;
            maxIntensity = Math.max(maxIntensity, intensity);
        }
        return MathUtils.clamp(maxIntensity, 0f, 1f);
    }

    private void spawnSanityPhantomRush(float targetX, float targetY) {
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float dist = MathUtils.random(6f, 10f);
        float fromX = targetX + MathUtils.cos(angle) * dist;
        float fromY = targetY + MathUtils.sin(angle) * dist;
        worldRenderer.spawnHallucinationRunner(fromX, fromY, targetX, targetY);
    }

    private void handleExitReached() {
        if (GameLevelRegistry.hasNextLevel(levelIndex)) {
            int nextLevelIndex = levelIndex + 1;
            if (replayRecorder != null) {
                replayRecorder.transitionToLevel(nextLevelIndex, levelManager, player);
                replayRecorderTransferred = true;
            }
            GameScreen nextScreen = new GameScreen(game, false, nextLevelIndex, replayRecorder, runStats, null, false);
            nextScreen.applyCarryoverFrom(player);
            nextScreen.autosaveProgress("Autosaved: next level");
            soundManager.stopAllAudio();
            game.setScreen(nextScreen);
            return;
        }
        isVictory = true;
        autosaveProgress("Autosaved: victory");
        finishReplayRecordingIfNeeded();
        menuOverlay.setVictoryStats(runStats);
        victoryTable.setVisible(true);
        Gdx.input.setInputProcessor(stage);
    }

    private void sampleDownedStats() {
        boolean downed = player != null && player.isDowned();
        if (downed && !playerWasDownedForStats) {
            runStats.timesDowned++;
        }
        playerWasDownedForStats = downed;
    }

    private void applyStatsCarryover(NetMessages.PlayerStats previousStats) {
        if (previousStats == null) {
            return;
        }
        runStats.elapsedSeconds = previousStats.elapsedSeconds;
        runStats.generatorsRepaired = previousStats.generatorsRepaired;
        runStats.antidotesUsed = previousStats.antidotesUsed;
        runStats.stonesThrown = previousStats.stonesThrown;
        runStats.timesDowned = previousStats.timesDowned;
    }

    private void applyCarryoverFrom(Player previousPlayer) {
        if (previousPlayer == null || player == null) {
            return;
        }
        player.setHasKeycard(false);
        player.setAmmo(previousPlayer.getAmmo());
        player.setStamina(previousPlayer.getStamina());
        player.setSanity(previousPlayer.getSanity());
        player.setFlashlightCharge(previousPlayer.getFlashlightCharge());
        player.setLightOn(previousPlayer.isLightOn());
        player.setInfiniteFlashlight(previousPlayer.isInfiniteFlashlight());
        player.setGodMode(previousPlayer.isGodMode());
    }
    private void saveProgress() {
        SaveManager.saveGame(player, levelIndex, levelManager, "Manual Save", runStats);
    }

    private void autosaveProgress(String message) {
        SaveManager.autosaveGame(player, levelIndex, levelManager, message, runStats);
        setReplayStatus(message);
    }

    private GameScreen createRestartScreen() {
        // Create a fresh level instance (not loading from a mid-level save)
        GameScreen restarted = new GameScreen(game, false, levelIndex, null, runStats);
        
        // Clear keycard explicitly
        player.setHasKeycard(false);
        
        // Carry over stats from the current (failing) run to the fresh start
        // This ensures things like ammo/sanity from the *previous* level entry are preserved
        // if we use applyCarryoverFrom, but for a "pure" level restart, 
        // we might want to just let it use the default spawn values or 
        // carry over from the entry state.
        
        // Decision: We use applyCarryoverFrom to keep the player's persistent inventory/state
        // but start at the fresh map layout.
        restarted.applyCarryoverFrom(player);
        restarted.applyStatsCarryover(runStats);
        
        return restarted;
    }

    private void maybeAutosaveLevelStart(boolean loadFromSave) {
        if (loadFromSave || initialAutosaveTriggered) {
            return;
        }
        player.setHasKeycard(false); // Ensure keycard is cleared at level start
        autosaveProgress("Autosaved: level start");
        initialAutosaveTriggered = true;
    }

    private void maybeAutosaveObjectiveCompletion() {
        boolean objectivesCompleted = levelManager.areAllObjectivesCompleted();
        if (!objectiveAutosaveTriggered && objectivesCompleted) {
            autosaveProgress("Autosaved: objectives complete");
            objectiveAutosaveTriggered = true;
        } else if (!objectivesCompleted) {
            objectiveAutosaveTriggered = false;
        }
    }


    @Override public void resize(int width, int height) { stage.getViewport().update(width, height, true); }
    @Override
    public void show() {
        refreshInputProcessor();
    }
    @Override public void pause() {}
    @Override public void resume() {}
    @Override
    public void hide() {
        if (soundManager != null) {
            soundManager.setGameplayMusicPaused(true);
            soundManager.setRuntimeLoopsSuppressed(true);
        }
    }

    @Override
    public void dispose() {
        if (!replayRecorderTransferred) {
            finishReplayRecordingIfNeeded();
        }
        if (worldRenderer != null) worldRenderer.dispose();
        if (player != null) player.dispose();
        if (levelManager != null) levelManager.dispose();
        if (hud != null) hud.dispose();
        if (soundManager != null) soundManager.dispose();
        if (stage != null) stage.dispose();
        if (skin != null) skin.dispose();
        if (overlayFont != null) overlayFont.dispose();
        if (missionBrief != null) missionBrief.dispose();
        if (overlayRenderer != null) overlayRenderer.dispose();
    }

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

    private void toggleReplayRecording() {
        if (replayRecorder == null) {
            startReplayRecording("Replay recording started");
            return;
        }
        finishReplayRecordingIfNeeded();
    }

    private void startReplayRecording(String statusMessage) {
        replayRecorder = new ReplayRecorder(levelIndex);
        setReplayStatus(statusMessage);
    }

    private void finishReplayRecordingIfNeeded() {
        if (replayRecorder == null) {
            return;
        }
        ReplayData replayData = replayRecorder.finish(levelManager, player, isVictory, isGameOverState);
        replayRecorder = null;
        ReplayStorage.save(replayData);
        setReplayStatus("Replay saved");
    }

    private void renderReplayStatus(float delta) {
        if (shouldUpdateGameplay() && replayRecorder != null) {
            replayRecorder.update(delta, levelManager, player);
        }
        replayUiProjection.setToOrtho2D(0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        if (replayRecorder != null) {
            float badgeWidth = 236f;
            float badgeHeight = 58f;
            float badgeX = Gdx.graphics.getWidth() - badgeWidth - 20f;
            float badgeY = Gdx.graphics.getHeight() - badgeHeight - 18f;
            float pulse = 0.62f + 0.38f * (0.5f + 0.5f * MathUtils.sin(TimeUtils.millis() * 0.012f));

            overlayRenderer.setProjectionMatrix(replayUiProjection);
            overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
            overlayRenderer.setColor(0.04f, 0.05f, 0.07f, 0.86f);
            overlayRenderer.rect(badgeX, badgeY, badgeWidth, badgeHeight);
            overlayRenderer.setColor(1f, 1f, 1f, 0.08f);
            overlayRenderer.rect(badgeX, badgeY + badgeHeight - 2f, badgeWidth, 2f);
            overlayRenderer.setColor(0.92f, 0.18f, 0.18f, pulse);
            overlayRenderer.circle(badgeX + 20f, badgeY + badgeHeight * 0.5f, 6f, 20);
            overlayRenderer.end();

            game.getBatch().setProjectionMatrix(replayUiProjection);
            game.getBatch().begin();
            overlayFont.setColor(1f, 0.95f, 0.95f, 1f);
            overlayFont.draw(game.getBatch(), "REC", badgeX + 34f, badgeY + 40f);
            overlayFont.setColor(0.98f, 0.98f, 0.98f, 0.96f);
            overlayFont.draw(game.getBatch(), formatReplayTime(replayRecorder.getElapsedSeconds()), badgeX + 74f, badgeY + 40f);
            overlayFont.setColor(0.78f, 0.84f, 0.92f, 0.88f);
            overlayFont.draw(
                game.getBatch(),
                "Press " + KeybindManager.keyName(KeybindManager.getKey(KeybindManager.Action.TOGGLE_REPLAY_RECORDING)) + " to stop",
                badgeX + 16f,
                badgeY + 18f
            );
            game.getBatch().end();
        }
        if (replayStatusTimer <= 0f || replayStatusMessage == null) {
            return;
        }
        replayStatusTimer = Math.max(0f, replayStatusTimer - delta);
        float toastWidth = 236f;
        float toastHeight = 34f;
        float toastX = Gdx.graphics.getWidth() - toastWidth - 20f;
        float toastY = Gdx.graphics.getHeight() - (replayRecorder != null ? 102f : 52f);

        overlayRenderer.setProjectionMatrix(replayUiProjection);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.04f, 0.05f, 0.07f, 0.84f);
        overlayRenderer.rect(toastX, toastY, toastWidth, toastHeight);
        overlayRenderer.end();

        game.getBatch().setProjectionMatrix(replayUiProjection);
        game.getBatch().begin();
        overlayFont.setColor(Color.WHITE);
        overlayFont.draw(game.getBatch(), replayStatusMessage, toastX + 14f, toastY + 22f);
        game.getBatch().end();
    }

    private String formatReplayTime(float elapsedSeconds) {
        int totalSeconds = Math.max(0, Math.round(elapsedSeconds));
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    private void setReplayStatus(String message) {
        replayStatusMessage = message;
        replayStatusTimer = 3.5f;
    }

    private void handleDeveloperAction(DeveloperMenuOverlay.Action action) {
        switch (action) {
            case SANITY_MINUS_25:
                player.setSanity(player.getSanity() - 25f);
                break;
            case SANITY_PLUS_25:
                player.setSanity(player.getSanity() + 25f);
                break;
            case SANITY_ZERO:
                player.setSanity(0f);
                break;
            case SANITY_FULL:
                player.setSanity(player.getMaxSanity());
                break;
            case TELEPORT_GENERATOR:
                teleportPlayerNearGenerator();
                break;
            case TELEPORT_LEVER:
                teleportPlayerNearLever();
                break;
            case TELEPORT_EXIT:
                teleportPlayerNearExit();
                break;
            case ADD_STONES:
                player.addAmmo(3);
                break;
            case TOGGLE_KEYCARD:
                player.setHasKeycard(!player.hasKeycard());
                break;
            case TOGGLE_GOD_MODE:
                player.setGodMode(!player.isGodMode());
                break;
            case REFILL_FLASHLIGHT:
                player.setFlashlightCharge(player.getMaxFlashlightCharge());
                player.setLightOn(true);
                break;
            case TOGGLE_INFINITE_DYNAMO:
                player.setInfiniteFlashlight(!player.isInfiniteFlashlight());
                break;
            case REVIVE_SELF:
                player.setDowned(false);
                break;
            case REPAIR_ALL_GENERATORS:
                levelManager.repairAllGenerators();
                break;
            case ACTIVATE_ALL_LEVERS:
                levelManager.activateAllLevers();
                break;
            case ACTIVATE_ALL_SOUND_PLATES:
                levelManager.activateAllSoundPlates();
                break;
            case UNLOCK_EXIT:
                levelManager.setExitUnlocked(true);
                break;
            case TOGGLE_ANTIDOTE:
                player.hasAntidote = !player.hasAntidote;
                break;
        }
    }

    private void teleportPlayerNearGenerator() {
        if (levelManager.getGenerators().isEmpty()) {
            return;
        }
        Generator generator = levelManager.getGenerators().get(debugGeneratorTeleportIndex % levelManager.getGenerators().size());
        debugGeneratorTeleportIndex++;
        teleportNear(generator.getPosition().x, generator.getPosition().y);
    }

    private void teleportPlayerNearLever() {
        if (levelManager.getLevers().isEmpty()) {
            return;
        }
        Lever lever = levelManager.getLevers().get(debugLeverTeleportIndex % levelManager.getLevers().size());
        debugLeverTeleportIndex++;
        teleportNear(lever.getPosition().x, lever.getPosition().y);
    }

    private void teleportPlayerNearExit() {
        if (levelManager.getExitZone() == null) {
            return;
        }
        Rectangle bounds = levelManager.getExitZone().getBounds();
        teleportNear(bounds.x, bounds.y + bounds.height * 0.5f);
    }

    private void teleportNear(float targetX, float targetY) {
        player.setPosition(targetX - 1.35f, targetY);
    }
}
