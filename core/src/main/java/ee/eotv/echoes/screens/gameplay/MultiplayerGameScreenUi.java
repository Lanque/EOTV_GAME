package ee.eotv.echoes.screens.gameplay;

import com.badlogic.gdx.Gdx;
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
        void onRestart();
        void onExitToMenu();
        void onCopySecretCode();
        void onDeveloperAction(DeveloperMenuOverlay.Action action);
    }

    private final Stage stage;
    private final Skin skin;
    private final ShapeRenderer overlayRenderer;
    private final BitmapFont overlayFont;
    private final MissionBriefOverlay missionBrief;
    private final InteractionPromptOverlay interactionPromptOverlay;
    private final MultiplayerMenuOverlay menuOverlay;
    private final DeveloperMenuOverlay developerMenu;

    MultiplayerGameScreenUi(
        Main game,
        SoundManager soundManager,
        Actions actions,
        int introPageCount,
        float introAutoHideSeconds,
        String restoreCode
    ) {
        this.stage = new Stage(new FitViewport(1280, 720));
        this.skin = UiSkinFactory.createOverlaySkin(18, true);
        this.overlayRenderer = new ShapeRenderer();
        this.overlayFont = UiFontFactory.createUiFont(16);
        this.interactionPromptOverlay = new InteractionPromptOverlay(stage, game.getBatch(), overlayFont, overlayRenderer);
        this.missionBrief = new MissionBriefOverlay(introPageCount, introAutoHideSeconds);
        this.menuOverlay = createMenuOverlay(actions, restoreCode);
        this.developerMenu = new DeveloperMenuOverlay(stage, skin, actions::onDeveloperAction);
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
        }
    }

    void setPauseStatus(String text, boolean success) {
        menuOverlay.setPersistenceStatus(text, success);
    }

    void renderOverlayState(float delta, boolean paused, boolean gameOver, boolean victory) {
        if (developerMenu.isVisible()) {
            Gdx.input.setInputProcessor(stage);
            Gdx.gl.glEnable(GL20.GL_BLEND);
            Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
            stage.act(delta);
            stage.draw();
            Gdx.gl.glDisable(GL20.GL_BLEND);
            return;
        }
        if (paused) {
            menuOverlay.renderPause(delta);
        } else if (gameOver) {
            menuOverlay.renderGameOver(delta);
        } else if (victory) {
            menuOverlay.renderVictory(delta);
        }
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
    }

    void show(boolean paused, boolean gameOver, boolean victory) {
        refreshInputProcessor(paused, gameOver, victory);
    }

    void dispose() {
        missionBrief.dispose();
        overlayFont.dispose();
        overlayRenderer.dispose();
        stage.dispose();
        skin.dispose();
    }

    private MultiplayerMenuOverlay createMenuOverlay(Actions actions, String restoreCode) {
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
        }, restoreCode);
    }
}
