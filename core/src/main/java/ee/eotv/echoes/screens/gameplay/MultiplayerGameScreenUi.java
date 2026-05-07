package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.glutils.ShapeRenderer;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.screens.multiplayer.MultiplayerMenuOverlay;
import ee.eotv.echoes.ui.overlay.DeveloperMenuOverlay;
import ee.eotv.echoes.ui.overlay.InteractionPromptOverlay;
import ee.eotv.echoes.ui.overlay.MissionBriefOverlay;
import ee.eotv.echoes.ui.theme.UiFontFactory;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

final class MultiplayerGameScreenUi {
    interface Actions {
        void onResume();
        void onSettings();
        void onSave();
        void onLoad();
        void onDeleteSave();
        void onSwitchRole();
        void onRespawn();
        void onRestart();
        void onExitToMenu();
        void onCopySecretCode();
        void onDeveloperAction(DeveloperMenuOverlay.Action action);
    }

    private final Main game;
    private final Actions actions;
    private final Stage stage;
    private final ShapeRenderer overlayRenderer;
    private final MissionBriefOverlay missionBrief;
    private BitmapFont overlayFont;
    private Skin skin;
    private InteractionPromptOverlay interactionPromptOverlay;
    private MultiplayerMenuOverlay menuOverlay;
    private DeveloperMenuOverlay developerMenu;
    private final String restoreCode;
    private final int lobbyId;
    private String pauseStatusText = "";
    private boolean pauseStatusSuccess = true;
    private String sessionInfoText = "";
    private String sessionAlertText = "";
    private boolean sessionAlertWarning = false;
    private NetMessages.PlayerStats[] victoryStats;
    private int victoryStatsLocalPlayerId;
    private String toastMessage;
    private float toastTimer;
    private int lastOverlayFontPx = -1;
    private int lastSkinFontPx = -1;

    MultiplayerGameScreenUi(
        Main game,
        SoundManager soundManager,
        Actions actions,
        int introPageCount,
        float introAutoHideSeconds,
        String restoreCode,
        int lobbyId
    ) {
        this.game = game;
        this.actions = actions;
        this.restoreCode = restoreCode;
        this.lobbyId = lobbyId;
        this.stage = new Stage(new FitViewport(1280, 720));
        this.overlayRenderer = new ShapeRenderer();
        this.missionBrief = new MissionBriefOverlay(introPageCount, introAutoHideSeconds);
        rebuildResponsiveUi();
    }

    InteractionPromptOverlay getInteractionPromptOverlay() {
        return interactionPromptOverlay;
    }

    MissionBriefOverlay getMissionBrief() {
        return missionBrief;
    }

    boolean isDeveloperMenuVisible() {
        return developerMenu.isVisible();
    }

    void setDeveloperMenuVisible(boolean visible) {
        developerMenu.setVisible(visible);
    }

    void toggleDeveloperMenu() {
        developerMenu.setVisible(!developerMenu.isVisible());
    }

    void processPersistenceResponses(NetworkClient client) {
        if (client == null) {
            return;
        }
        NetMessages.RoomPersistenceResponse response;
        while ((response = client.getPersistenceResponses().poll()) != null) {
            menuOverlay.setPersistenceStatus(response.message, response.success);
            showToast(response.message);
        }
    }

    void setPauseStatus(String text, boolean success) {
        pauseStatusText = text == null ? "" : text;
        pauseStatusSuccess = success;
        menuOverlay.setPersistenceStatus(pauseStatusText, pauseStatusSuccess);
    }

    void setSessionInfo(String text) {
        sessionInfoText = text == null ? "" : text;
        menuOverlay.setSessionInfo(sessionInfoText);
    }

    void setSessionAlert(String text, boolean warning) {
        sessionAlertText = text == null ? "" : text;
        sessionAlertWarning = warning;
        menuOverlay.setSessionAlert(sessionAlertText, sessionAlertWarning);
    }

    void setVictoryStats(NetMessages.PlayerStats[] stats, int localPlayerId) {
        victoryStats = stats;
        victoryStatsLocalPlayerId = localPlayerId;
        menuOverlay.setVictoryStats(victoryStats, victoryStatsLocalPlayerId);
    }

    void renderOverlayState(float delta, boolean paused, boolean gameOver, boolean victory) {
        if (developerMenu.isVisible()) {
            Gdx.input.setInputProcessor(stage);
            stage.act(delta);
            stage.draw();
            return;
        }
        if (paused) {
            menuOverlay.renderPause(delta);
        } else if (gameOver) {
            menuOverlay.renderGameOver(delta);
        } else if (victory) {
            menuOverlay.renderVictory(delta);
        }
        renderToast(delta);
    }

    void refreshInputProcessor(boolean paused, boolean gameOver, boolean victory) {
        if (paused || developerMenu.isVisible() || gameOver || victory) {
            Gdx.input.setInputProcessor(stage);
        } else {
            Gdx.input.setInputProcessor(null);
        }
    }

    void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        rebuildResponsiveUi();
    }

    void show(boolean paused, boolean gameOver, boolean victory) {
        refreshInputProcessor(paused, gameOver, victory);
    }

    void dispose() {
        missionBrief.dispose();
        if (overlayFont != null) {
            overlayFont.dispose();
        }
        overlayRenderer.dispose();
        stage.dispose();
        if (skin != null) {
            skin.dispose();
        }
    }

    private MultiplayerMenuOverlay createMenuOverlay(Actions actions, String restoreCode, int lobbyId) {
        return new MultiplayerMenuOverlay(stage, skin, new MultiplayerMenuOverlay.Actions() {
            @Override
            public void onResume() {
                actions.onResume();
            }

            @Override
            public void onSettings() {
                actions.onSettings();
            }

            @Override
            public void onSave() {
                actions.onSave();
            }

            @Override
            public void onLoad() {
                actions.onLoad();
            }

            @Override
            public void onDeleteSave() {
                actions.onDeleteSave();
            }

            @Override
            public void onSwitchRole() {
                actions.onSwitchRole();
            }

            @Override
            public void onRespawn() {
                actions.onRespawn();
            }

            @Override
            public void onRestart() {
                actions.onRestart();
            }

            @Override
            public void onExitToMenu() {
                actions.onExitToMenu();
            }

            @Override
            public void onCopySecretCode() {
                actions.onCopySecretCode();
            }
        }, restoreCode, lobbyId);
    }

    private void showToast(String message) {
        if (message == null || message.trim().isEmpty()) {
            return;
        }
        toastMessage = message;
        toastTimer = 3.5f;
    }

    private void renderToast(float delta) {
        if (toastTimer <= 0f || toastMessage == null || overlayFont == null) {
            return;
        }
        toastTimer = Math.max(0f, toastTimer - delta);
        float viewportWidth = stage.getViewport().getWorldWidth();
        float viewportHeight = stage.getViewport().getWorldHeight();
        float toastWidth = 270f;
        float toastHeight = 36f;
        float toastX = viewportWidth - toastWidth - 20f;
        float toastY = viewportHeight - toastHeight - 52f;

        Gdx.gl.glEnable(GL20.GL_BLEND);
        overlayRenderer.setProjectionMatrix(stage.getViewport().getCamera().combined);
        overlayRenderer.begin(ShapeRenderer.ShapeType.Filled);
        overlayRenderer.setColor(0.04f, 0.05f, 0.07f, 0.84f);
        overlayRenderer.rect(toastX, toastY, toastWidth, toastHeight);
        overlayRenderer.end();
        Gdx.gl.glDisable(GL20.GL_BLEND);

        game.getBatch().setProjectionMatrix(stage.getViewport().getCamera().combined);
        game.getBatch().begin();
        overlayFont.setColor(Color.WHITE);
        overlayFont.draw(game.getBatch(), toastMessage, toastX + 14f, toastY + 23f);
        game.getBatch().end();
    }

    private void rebuildResponsiveUi() {
        int nextSkinFontPx = Math.max(34, Math.min(56, Math.round(Gdx.graphics.getHeight() / 24f)));
        int nextOverlayFontPx = Math.max(30, Math.min(48, Math.round(Gdx.graphics.getHeight() / 28f)));
        if (skin != null && overlayFont != null
            && nextSkinFontPx == lastSkinFontPx
            && nextOverlayFontPx == lastOverlayFontPx) {
            return;
        }

        boolean developerVisible = developerMenu != null && developerMenu.isVisible();
        stage.clear();
        if (overlayFont != null) {
            overlayFont.dispose();
        }
        if (skin != null) {
            skin.dispose();
        }

        skin = UiSkinFactory.createOverlaySkin(18, nextSkinFontPx, true);
        overlayFont = UiFontFactory.createUiFont(16, nextOverlayFontPx);
        interactionPromptOverlay = new InteractionPromptOverlay(stage, game.getBatch(), overlayFont, overlayRenderer);
        menuOverlay = createMenuOverlay(actions, restoreCode, lobbyId);
        developerMenu = new DeveloperMenuOverlay(stage, skin, actions::onDeveloperAction);
        developerMenu.setVisible(developerVisible);
        menuOverlay.setPersistenceStatus(pauseStatusText, pauseStatusSuccess);
        menuOverlay.setSessionInfo(sessionInfoText);
        menuOverlay.setSessionAlert(sessionAlertText, sessionAlertWarning);
        menuOverlay.setVictoryStats(victoryStats, victoryStatsLocalPlayerId);

        lastSkinFontPx = nextSkinFontPx;
        lastOverlayFontPx = nextOverlayFontPx;
    }
}
