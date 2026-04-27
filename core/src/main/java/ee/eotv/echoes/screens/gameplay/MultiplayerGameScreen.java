package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.math.Vector2;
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
import ee.eotv.echoes.screens.multiplayer.MultiplayerWorldStateApplier;
import ee.eotv.echoes.ui.overlay.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.overlay.MissionBriefPages;
import ee.eotv.echoes.ui.render.Hud;
import ee.eotv.echoes.ui.render.WorldRenderer;
import ee.eotv.echoes.world.level.GameLevelRegistry;
import ee.eotv.echoes.world.level.LevelManager;

public class MultiplayerGameScreen implements Screen, MultiplayerClientEffectsSystem.Callbacks {
    private final Main game;
    private final NetworkClient client;
    private final Player.Role initialLocalRole;
    private final int localPlayerId;
    private final int remotePlayerId;
    private final int lobbyId;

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

    private MultiplayerGameScreenUi ui;
    private boolean isPaused = false;
    private final MultiplayerWorldStateApplier worldStateApplier = new MultiplayerWorldStateApplier();
    private final MultiplayerClientEffectsSystem clientEffectsSystem;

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
    private final String restoreCode;
    private boolean wasLocalPlayerDowned = false;
    private boolean wasEndState = false;

    public MultiplayerGameScreen(Main game, NetworkClient client, NetMessages.StartGame startGame,
                                 String restoreCode, int lobbyId) {
        this.game = game;
        this.client = client;
        this.restoreCode = restoreCode == null ? "" : restoreCode.trim();
        this.lobbyId = lobbyId;
        this.initialLocalRole = Player.fromNetRole(startGame.role);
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
        ui = new MultiplayerGameScreenUi(game, soundManager, new MultiplayerGameScreenUi.Actions() {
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
            public void onSwitchRole() {
                if (client == null || localPlayer == null) {
                    return;
                }
                if (worldStateApplier.hasPlayerState(remotePlayerId)) {
                    ui.setPauseStatus("Role switch is only available while solo in the lobby.", false);
                    return;
                }
                Player.Role desiredRole =
                    localPlayer.getRole() == Player.Role.STONES ? Player.Role.FLASHLIGHT : Player.Role.STONES;
                client.sendSwitchRoleRequest(desiredRole);
                ui.setPauseStatus("Role switch requested.", true);
            }

            @Override
            public void onRespawn() {
                if (client != null) {
                    client.sendRestartLevelRequest();
                }
            }

            @Override
            public void onRestart() {
                soundManager.stopAllAudio();
                if (client != null) {
                    client.stop();
                }
                game.setScreen(new MultiplayerMenuScreen(game));
            }

            @Override
            public void onExitToMenu() {
                soundManager.stopAllAudio();
                if (client != null) {
                    client.stop();
                }
                game.setScreen(new MainMenuScreen(game));
            }

            @Override
            public void onCopySecretCode() {
                copySecretCode();
            }

            @Override
            public void onDeveloperAction(DeveloperMenuOverlay.Action action) {
                handleDeveloperAction(action);
            }
        }, INTRO_PAGE_COUNT, introAutoHideSeconds, localPlayerId == 1 ? this.restoreCode : "", lobbyId);

        Vector2 hostStart = new Vector2(2, 25);
        Vector2 clientStart = new Vector2(4, 25);

        Player.Role hostRole = (localPlayerId == 1) ? initialLocalRole : oppositeRole(initialLocalRole);
        Player.Role clientRole = (localPlayerId == 2) ? initialLocalRole : oppositeRole(initialLocalRole);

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
        ui.getMissionBrief().update(delta, KeybindManager.isJustPressed(KeybindManager.Action.INTERACT));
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
        ui.processPersistenceResponses(client);
        boolean allowInput = !ui.getMissionBrief().isVisible() && !ui.getMissionBrief().isInputBlocked();
        if (!isPaused && !ui.isDeveloperMenuVisible() && !isGameOver && !isVictory) {
            Gdx.input.setInputProcessor(null);
        }
        updateClient(
            delta,
            allowInput && !isPaused && !isGameOver && !isVictory,
            ui.isDeveloperMenuVisible() || isPaused || isGameOver || isVictory
        );
        updateSessionInfo();
        if ((isGameOver || isVictory) && ui.isDeveloperMenuVisible()) {
            ui.setDeveloperMenuVisible(false);
            refreshInputProcessor();
        }
    }

    private void updateTrajectoryPreview() {
        clientEffectsSystem.updateTrajectoryPreview(localPlayer, trajectoryManager);
    }

    private void renderGameplayFrame(float delta) {
        boolean showTrajectory = localPlayer != null && localPlayer.canThrowStones();
        boolean localPlayerDowned = localPlayer != null && localPlayer.isDowned();
        if (localPlayerDowned != wasLocalPlayerDowned) {
            soundManager.resetWorldAudioState();
            wasLocalPlayerDowned = localPlayerDowned;
        }
        boolean endState = isGameOver || isVictory;
        if (endState && !wasEndState) {
            soundManager.stopAllSoundEffects();
        }
        wasEndState = endState;
        float chaseIntensity = (!isPaused && !isGameOver && !isVictory
            && !ui.getMissionBrief().isVisible() && !ui.getMissionBrief().isInputBlocked())
            ? computeChaseMusicIntensity()
            : 0f;
        soundManager.setRuntimeLoopsSuppressed(
            isPaused || ui.isDeveloperMenuVisible() || isGameOver || isVictory || localPlayerDowned
        );
        if (localPlayer != null && levelManager != null) {
            soundManager.updateRuntimeLoops(
                delta,
                localPlayer.getPosition().x,
                localPlayer.getPosition().y,
                localPlayer.getMaxStamina() <= 0f ? 0f : localPlayer.getStamina() / localPlayer.getMaxStamina(),
                localPlayer.isLightOn(),
                levelManager.getGenerators(),
                levelManager.getVentilationSources(),
                levelManager.getEnemies(),
                levelManager.getWaterDropSources(),
                levelManager.getWaterPipeSources(),
                levelManager.getAmbientScareSources()
            );
        }
        soundManager.setGameplayMusicPaused(
            isPaused || ui.isDeveloperMenuVisible() || isGameOver || isVictory || localPlayerDowned
        );
        soundManager.updateGameplayMusic(delta, chaseIntensity);

        worldRenderer.render(camera, localPlayer, remotePlayer, trajectoryManager, showTrajectory);

        hud.render(localPlayer, camera, sanityHint, levelManager);
        if (!ui.getMissionBrief().isVisible()) {
            renderRevivePrompt();
            renderGeneratorPrompt();
            renderAntidotePrompt();
        }
        ui.getMissionBrief().render(
            game.getBatch(),
            MissionBriefPages.forMultiplayer(ui.getMissionBrief().getPage(), localPlayer != null && localPlayer.canUseFlashlight())
        );
    }

    private void handleGlobalShortcuts() {
        if (!ui.getMissionBrief().isVisible() && !ui.getMissionBrief().isInputBlocked()
            && !isGameOver && !isVictory
            && Gdx.input.isKeyJustPressed(Input.Keys.F10)) {
            toggleDeveloperMenu();
            return;
        }
        boolean pausePressed = !ui.getMissionBrief().isVisible()
            && !ui.getMissionBrief().isInputBlocked()
            && !Gdx.input.isKeyJustPressed(Input.Keys.F10)
            && KeybindManager.isJustPressed(KeybindManager.Action.PAUSE);
        if (!ui.getMissionBrief().isVisible() && !ui.getMissionBrief().isInputBlocked()
            && pausePressed) {
            togglePause();
        }
        if (Gdx.input.isKeyJustPressed(Input.Keys.L)) {
            debugDisableLighting = !debugDisableLighting;
            levelManager.setLightingEnabled(!debugDisableLighting);
        }
    }

    private void copySecretCode() {
        if (restoreCode.isEmpty()) {
            return;
        }
        try {
            Gdx.app.getClipboard().setContents(restoreCode);
            ui.setPauseStatus("Secret code copied.", true);
        } catch (RuntimeException e) {
            ui.setPauseStatus("Failed to access clipboard.", false);
        }
    }

    private void renderOverlayState(float delta) {
        ui.renderOverlayState(delta, isPaused, isGameOver, isVictory);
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
        soundManager.resetWorldAudioState();
        Player.Role nextLocalRole = localPlayer == null ? Player.Role.FLASHLIGHT : localPlayer.getRole();
        Player.Role nextRemoteRole = remotePlayer == null ? oppositeRole(nextLocalRole) : remotePlayer.getRole();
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

        localPlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), localX, spawn.y);
        localPlayer.setRole(nextLocalRole);
        remotePlayer = new Player(levelManager.getWorld(), levelManager.getRayHandler(), remoteX, spawn.y);
        remotePlayer.setRole(nextRemoteRole);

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
            ui.getInteractionPromptOverlay(),
            isPaused,
            isGameOver,
            isVictory,
            ui.isDeveloperMenuVisible(),
            localPlayer,
            remotePlayer,
            camera
        );
    }

    private void renderGeneratorPrompt() {
        clientEffectsSystem.renderGeneratorPrompt(
            ui.getInteractionPromptOverlay(),
            isPaused,
            isGameOver,
            isVictory,
            ui.isDeveloperMenuVisible(),
            localPlayer,
            remotePlayer,
            levelManager,
            camera
        );
    }

    private void renderAntidotePrompt() {
        clientEffectsSystem.renderAntidotePrompt(
            ui.getInteractionPromptOverlay(),
            isPaused,
            isGameOver,
            isVictory,
            ui.isDeveloperMenuVisible(),
            localPlayer,
            levelManager,
            camera
        );
    }


    private void togglePause() {
        isPaused = !isPaused;
        refreshInputProcessor();
    }

    private float computeChaseMusicIntensity() {
        return clientEffectsSystem.computeChaseMusicIntensity(levelManager, localPlayer, remotePlayer);
    }

    @Override
    public void onDisconnected() {
        soundManager.stopAllAudio();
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
        ui.toggleDeveloperMenu();
        refreshInputProcessor();
    }

    private void refreshInputProcessor() {
        ui.refreshInputProcessor(isPaused, isGameOver, isVictory);
    }

    private void updateSessionInfo() {
        String info = lobbyId > 0 ? "Lobby ID: " + lobbyId : "";
        if (localPlayer != null) {
            info += (info.isEmpty() ? "" : "  |  ") + "Role: " + localPlayer.getRole().name();
        }
        ui.setSessionInfo(info);
        NetMessages.WorldState currentState = worldStateApplier.getCurrentState();
        if (currentState != null) {
            ui.setVictoryStats(currentState.playerStats, localPlayerId);
        }

        boolean partnerConnected = worldStateApplier.hasPlayerState(remotePlayerId);
        if (partnerConnected) {
            ui.setSessionAlert("", false);
            return;
        }
        ui.setSessionAlert("Partner disconnected. Lobby stays open for rejoin.", true);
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
        if (ui != null) {
            ui.resize(width, height);
        }
    }
    @Override
    public void show() {
        if (ui != null) {
            ui.show(isPaused, isGameOver, isVictory);
        }
    }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override
    public void hide() {
        if (soundManager != null) {
            soundManager.stopAllSoundEffects();
            soundManager.setGameplayMusicPaused(true);
            soundManager.setRuntimeLoopsSuppressed(true);
        }
    }

    @Override
    public void dispose() {
        if (worldRenderer != null) worldRenderer.dispose();
        if (localPlayer != null) localPlayer.dispose();
        if (remotePlayer != null) remotePlayer.dispose();
        if (levelManager != null) levelManager.dispose();
        if (hud != null) hud.dispose();
        if (soundManager != null) soundManager.dispose();
        if (ui != null) ui.dispose();
        if (client != null) client.stop();
    }
}
