package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.config.GameConfig;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.managers.StoneManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.screens.menu.MainMenuScreen;
import ee.eotv.echoes.screens.menu.MultiplayerMenuScreen;
import ee.eotv.echoes.screens.menu.SettingsScreen;
import ee.eotv.echoes.screens.multiplayer.MultiplayerClientEffectsSystem;
import ee.eotv.echoes.screens.multiplayer.MultiplayerMenuOverlay;
import ee.eotv.echoes.screens.multiplayer.MultiplayerWorldStateApplier;
import ee.eotv.echoes.ui.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.Hud;
import ee.eotv.echoes.ui.InteractionPromptOverlay;
import ee.eotv.echoes.ui.MissionBriefOverlay;
import ee.eotv.echoes.ui.MissionBriefPages;
import ee.eotv.echoes.ui.UiFontFactory;
import ee.eotv.echoes.ui.UiSkinFactory;
import ee.eotv.echoes.ui.WorldRenderer;
import ee.eotv.echoes.world.GameLevelRegistry;
import ee.eotv.echoes.world.LevelManager;

public class MultiplayerGameScreen implements Screen, MultiplayerClientEffectsSystem.Callbacks {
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
    private InteractionPromptOverlay interactionPromptOverlay;
    private final MultiplayerWorldStateApplier worldStateApplier = new MultiplayerWorldStateApplier();
    private final MultiplayerClientEffectsSystem clientEffectsSystem;
    private MultiplayerMenuOverlay menuOverlay;

    private float reviveRange = GameConfig.Revive.RANGE;
    private float generatorRepairRange = GameConfig.Generator.REPAIR_RANGE;
    private float leverInteractRange = 1.25f;

    private boolean isGameOver = false;
    private boolean isVictory = false;
    private boolean debugDisableLighting = false;
    private final SanitySystem sanitySystem = new SanitySystem();
    private final Hud.SanityHint sanityHint = new Hud.SanityHint();
    private final float introAutoHideSeconds = 45f;
    private static final int INTRO_PAGE_COUNT = 3;
    public MultiplayerGameScreen(Main game, NetworkClient client, NetMessages.StartGame startGame) {
        this.game = game;
        this.client = client;
        this.localRole = Player.fromNetRole(startGame.role);
        this.localPlayerId = startGame.playerId;
        this.remotePlayerId = startGame.playerId == 1 ? 2 : 1;
        this.clientEffectsSystem = new MultiplayerClientEffectsSystem(
            client,
            localPlayerId,
            remotePlayerId,
            reviveRange,
            generatorRepairRange,
            leverInteractRange,
            worldStateApplier,
            sanitySystem,
            sanityHint,
            GameLevelRegistry.getFirstLevelIndex()
        );
        init();
    }

    private void init() {
        camera = new OrthographicCamera();
        camera.setToOrtho(false, 40, 30);

        levelManager = new LevelManager(GameLevelRegistry.getAssetPath(clientEffectsSystem.getCurrentLevelIndex()));
        worldRenderer = new WorldRenderer(game.getBatch(), levelManager);

        soundManager = new SoundManager();
        soundManager.startGameplayMusic();
        trajectoryManager = new StoneManager(null, null, null);
        clientEffectsSystem.configureTrajectory(trajectoryManager);
        hud = new Hud();
        overlayRenderer = new ShapeRenderer();
        stage = new Stage(new FitViewport(1280, 720));
        skin = createBasicSkin();
        menuOverlay = new MultiplayerMenuOverlay(stage, skin, new MultiplayerMenuOverlay.Actions() {
            @Override
            public void onResume() {
                togglePause();
            }

            @Override
            public void onSettings() {
                game.setScreen(new SettingsScreen(game, soundManager, MultiplayerGameScreen.this));
            }

            @Override
            public void onSave() {
                if (client != null) {
                    client.sendSaveRoomRequest();
                }
            }

            @Override
            public void onLoad() {
                if (client != null) {
                    client.sendLoadRoomRequest();
                }
            }

            @Override
            public void onDeleteSave() {
                if (client != null) {
                    client.sendDeleteRoomSaveRequest();
                }
            }

            @Override
            public void onRestart() {
                if (client != null) client.stop();
                game.setScreen(new MultiplayerMenuScreen(game));
            }

            @Override
            public void onExitToMenu() {
                if (client != null) client.stop();
                game.setScreen(new MainMenuScreen(game));
            }
        });
        pauseTable = menuOverlay.getPauseTable();
        gameOverTable = menuOverlay.getGameOverTable();
        victoryTable = menuOverlay.getVictoryTable();
        overlayFont = UiFontFactory.createUiFont(16);
        interactionPromptOverlay = new InteractionPromptOverlay(stage, game.getBatch(), overlayFont, overlayRenderer);
        missionBrief = new MissionBriefOverlay(INTRO_PAGE_COUNT, introAutoHideSeconds);
        developerMenu = new DeveloperMenuOverlay(stage, skin, this::handleDeveloperAction);

        Vector2 hostStart = new Vector2(2, 25);
        Vector2 clientStart = new Vector2(4, 25);

        Player.Role hostRole = (localPlayerId == 1) ? localRole : oppositeRole(localRole);
        Player.Role clientRole = (localPlayerId == 2) ? localRole : oppositeRole(localRole);

        hostPlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), hostStart.x, hostStart.y);
        clientPlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), clientStart.x, clientStart.y);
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
        missionBrief.update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));
        updateActiveGameplay(delta);
        if (game.getScreen() != this) {
            return;
        }
        updateTrajectoryPreview();
        renderGameplayFrame(delta);
        handleGlobalShortcuts();
        renderOverlayState(delta);
    }

    private void updateActiveGameplay(float delta) {
        processPersistenceResponses();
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
    }

    private void processPersistenceResponses() {
        if (client == null) {
            return;
        }
        NetMessages.RoomPersistenceResponse response;
        while ((response = client.getPersistenceResponses().poll()) != null) {
            if (menuOverlay != null) {
                menuOverlay.setPersistenceStatus(response.message, response.success);
            }
        }
    }

    private void updateTrajectoryPreview() {
        clientEffectsSystem.updateTrajectoryPreview(localPlayer, trajectoryManager);
    }

    private void renderGameplayFrame(float delta) {
        boolean showTrajectory = localPlayer != null && localPlayer.canThrowStones();
        float chaseIntensity = (!isPaused && !isGameOver && !isVictory
            && !missionBrief.isVisible() && !missionBrief.isInputBlocked())
            ? computeChaseMusicIntensity()
            : 0f;
        soundManager.setGameplayMusicPaused(isPaused || developerMenu.isVisible() || isGameOver || isVictory);
        soundManager.updateGameplayMusic(delta, chaseIntensity);

        worldRenderer.render(camera, localPlayer, remotePlayer, trajectoryManager, showTrajectory);

        hud.render(localPlayer, camera, sanityHint, levelManager);
        if (!missionBrief.isVisible()) {
            renderRevivePrompt();
            renderGeneratorPrompt();
            renderAntidotePrompt();
        }
        missionBrief.render(game.getBatch(),
            MissionBriefPages.forMultiplayer(missionBrief.getPage(), localPlayer != null && localPlayer.canUseFlashlight()));
    }

    private void handleGlobalShortcuts() {
        if (!missionBrief.isVisible() && !missionBrief.isInputBlocked() && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE)) {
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
    }

    private void renderOverlayState(float delta) {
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


    private void updateClient(float delta, boolean allowInput, boolean overlayOpen) {
        clientEffectsSystem.updateClient(
            delta,
            allowInput,
            overlayOpen,
            levelManager,
            localPlayer,
            remotePlayer,
            worldRenderer,
            soundManager,
            camera,
            this
        );
    }

    private void rebuildLevel(int levelIndex) {
        if (localPlayer != null) {
            localPlayer.dispose();
        }
        if (remotePlayer != null) {
            remotePlayer.dispose();
        }
        if (worldRenderer != null) {
            worldRenderer.dispose();
        }
        if (levelManager != null) {
            levelManager.dispose();
        }

        levelManager = new LevelManager(GameLevelRegistry.getAssetPath(levelIndex));
        worldRenderer = new WorldRenderer(game.getBatch(), levelManager);

        Vector2 spawn = levelManager.getPlayerSpawnPosition();
        float localX = localPlayerId == 1 ? spawn.x : spawn.x + 1.5f;
        float remoteX = localPlayerId == 1 ? spawn.x + 1.5f : spawn.x;

        Player.Role remoteRole = oppositeRole(localRole);
        localPlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), localX, spawn.y);
        localPlayer.setRole(localRole);
        remotePlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), remoteX, spawn.y);
        remotePlayer.setRole(remoteRole);

        if (localPlayerId == 1) {
            hostPlayer = localPlayer;
            clientPlayer = remotePlayer;
        } else {
            hostPlayer = remotePlayer;
            clientPlayer = localPlayer;
        }
        clientEffectsSystem.configureTrajectory(trajectoryManager);
    }

    private Player.Role oppositeRole(Player.Role role) {
        return role == Player.Role.FLASHLIGHT ? Player.Role.STONES : Player.Role.FLASHLIGHT;
    }

    private void renderRevivePrompt() {
        clientEffectsSystem.renderRevivePrompt(
            interactionPromptOverlay,
            isPaused,
            isGameOver,
            isVictory,
            developerMenu.isVisible(),
            localPlayer,
            remotePlayer,
            camera
        );
    }

    private void renderGeneratorPrompt() {
        clientEffectsSystem.renderGeneratorPrompt(
            interactionPromptOverlay,
            isPaused,
            isGameOver,
            isVictory,
            developerMenu.isVisible(),
            localPlayer,
            remotePlayer,
            levelManager,
            camera
        );
    }

    private void renderAntidotePrompt() {
        clientEffectsSystem.renderAntidotePrompt(
            interactionPromptOverlay,
            isPaused,
            isGameOver,
            isVictory,
            developerMenu.isVisible(),
            localPlayer,
            levelManager,
            camera
        );
    }


    private void togglePause() {
        isPaused = !isPaused;
        refreshInputProcessor();
    }

    private void renderPauseMenu(float delta) {
        menuOverlay.renderPause(delta);
    }

    private void renderGameOverMenu(float delta) {
        menuOverlay.renderGameOver(delta);
    }

    private void renderVictoryMenu(float delta) {
        menuOverlay.renderVictory(delta);
    }

    private Skin createBasicSkin() {
        return UiSkinFactory.createBasicSkin(18, 0.2f, 0.4f, 0.3f, 0.9f, true);
    }

    private float computeChaseMusicIntensity() {
        return clientEffectsSystem.computeChaseMusicIntensity(levelManager, localPlayer, remotePlayer);
    }

    @Override
    public void onDisconnected() {
        game.setScreen(new MainMenuScreen(game));
    }

    @Override
    public void onLevelRebuild(int levelIndex) {
        rebuildLevel(levelIndex);
    }

    @Override
    public void setMatchState(boolean gameOver, boolean victory) {
        isGameOver = gameOver;
        isVictory = victory;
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
        if (client == null) {
            return;
        }
        NetMessages.DebugCommand command = new NetMessages.DebugCommand();
        command.action = NetMessages.DebugAction.valueOf(action.name());
        client.sendDebugCommand(command);
    }

    @Override
    public void resize(int width, int height) {
        if (stage != null) {
            stage.getViewport().update(width, height, true);
        }
    }
    @Override
    public void show() {
        refreshInputProcessor();
    }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { }

    @Override
    public void dispose() {
        if (overlayRenderer != null) overlayRenderer.dispose();
        if (worldRenderer != null) worldRenderer.dispose();
        if (localPlayer != null) localPlayer.dispose();
        if (remotePlayer != null) remotePlayer.dispose();
        if (levelManager != null) levelManager.dispose();
        if (hud != null) hud.dispose();
        if (soundManager != null) soundManager.dispose();
        if (stage != null) stage.dispose();
        if (skin != null) skin.dispose();
        if (overlayFont != null) overlayFont.dispose();
        if (missionBrief != null) missionBrief.dispose();
        if (client != null) client.stop();
    }
}
