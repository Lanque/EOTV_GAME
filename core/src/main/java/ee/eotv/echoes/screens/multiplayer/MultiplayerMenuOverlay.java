package ee.eotv.echoes.screens.multiplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.ui.theme.MenuButtonFactory;

public final class MultiplayerMenuOverlay {
    public interface Actions {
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
    }

    private final Stage stage;
    private final Skin skin;
    private final Actions actions;
    private final String restoreCode;
    private final int lobbyId;
    private final Table pauseTable;
    private final Table gameOverTable;
    private final Table victoryTable;
    private final Label persistenceStatusLabel;
    private final Label sessionInfoLabel;
    private final Label sessionAlertLabel;

    public MultiplayerMenuOverlay(Stage stage, Skin skin, Actions actions, String restoreCode, int lobbyId) {
        this.stage = stage;
        this.skin = skin;
        this.actions = actions;
        this.restoreCode = restoreCode == null ? "" : restoreCode.trim();
        this.lobbyId = lobbyId;
        this.persistenceStatusLabel = createPersistenceStatusLabel();
        this.sessionInfoLabel = new Label("", skin);
        this.sessionAlertLabel = new Label("", skin);
        this.pauseTable = createPauseMenu();
        this.gameOverTable = createGameOverMenu();
        this.victoryTable = createVictoryMenu();
    }

    public Table getPauseTable() { return pauseTable; }
    public Table getGameOverTable() { return gameOverTable; }
    public Table getVictoryTable() { return victoryTable; }

    public void setPersistenceStatus(String text, boolean success) {
        persistenceStatusLabel.setText(text == null ? "" : text);
        persistenceStatusLabel.setColor(success ? Color.GREEN : Color.SALMON);
    }

    public void setSessionInfo(String text) {
        sessionInfoLabel.setText(text == null ? "" : text);
    }

    public void setSessionAlert(String text, boolean warning) {
        sessionAlertLabel.setText(text == null ? "" : text);
        sessionAlertLabel.setColor(warning ? Color.SALMON : Color.LIGHT_GRAY);
    }

    public void renderPause(float delta) {
        renderTable(delta, pauseTable, gameOverTable, victoryTable);
    }

    public void renderGameOver(float delta) {
        renderTable(delta, gameOverTable, pauseTable, victoryTable);
    }

    public void renderVictory(float delta) {
        renderTable(delta, victoryTable, pauseTable, gameOverTable);
    }

    private Table createPauseMenu() {
        Table table = new Table();
        table.setFillParent(true);

        TextButton resumeBtn = MenuButtonFactory.createButton("RESUME", skin, actions::onResume);
        TextButton settingsBtn = MenuButtonFactory.createButton("SETTINGS", skin, actions::onSettings);
        TextButton saveBtn = MenuButtonFactory.createButton("SAVE ROOM", skin, actions::onSave);
        TextButton loadBtn = MenuButtonFactory.createButton("LOAD ROOM", skin, actions::onLoad);
        TextButton deleteSaveBtn = MenuButtonFactory.createButton("DELETE ROOM SAVE", skin, actions::onDeleteSave);
        TextButton switchRoleBtn = MenuButtonFactory.createButton("SWITCH ROLE (SOLO)", skin, actions::onSwitchRole);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);
        Label secretCodeLabel = createSecretCodeLabel();

        table.defaults().center();
        table.add(resumeBtn).width(240).height(48).pad(8).row();
        table.add(settingsBtn).width(240).height(48).pad(8).row();
        table.add(saveBtn).width(240).height(48).pad(8).row();
        table.add(loadBtn).width(240).height(48).pad(8).row();
        table.add(deleteSaveBtn).width(240).height(48).pad(8).row();
        table.add(switchRoleBtn).width(240).height(48).pad(8).row();
        table.add(sessionInfoLabel).width(360f).padTop(8).row();
        if (!restoreCode.isEmpty()) {
            table.add(secretCodeLabel).width(360f).padTop(4).row();
        }
        table.add(sessionAlertLabel).width(360f).padTop(8).row();
        table.add(persistenceStatusLabel).width(360f).padTop(6).padBottom(2).row();
        table.add(exitBtn).width(240).height(48).padTop(14);
        table.setVisible(false);
        stage.addActor(table);
        return table;
    }

    private Label createPersistenceStatusLabel() {
        Label label = new Label("", skin);
        label.setColor(Color.LIGHT_GRAY);
        label.setAlignment(Align.center);
        label.setWrap(true);
        return label;
    }

    private Label createSecretCodeLabel() {
        Label label = new Label(restoreCode.isEmpty() ? "" : "Secret code: " + restoreCode + "  [click to copy]", skin);
        label.setAlignment(Align.center);
        label.setWrap(true);
        label.setColor(restoreCode.isEmpty() ? Color.GRAY : new Color(0.82f, 0.90f, 1f, 0.96f));
        if (!restoreCode.isEmpty()) {
            label.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    actions.onCopySecretCode();
                }
            });
        }
        return label;
    }

    private Table createGameOverMenu() {
        Table table = new Table();
        table.setFillParent(true);
        Label label = new Label("GAME OVER", skin);
        TextButton restartBtn = MenuButtonFactory.createButton("RESPAWN", skin, actions::onRespawn);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(label).padBottom(30).row();
        table.add(restartBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        table.setVisible(false);
        stage.addActor(table);
        return table;
    }

    private Table createVictoryMenu() {
        Table table = new Table();
        table.setFillParent(true);
        Label label = new Label("VICTORY", skin);
        TextButton restartBtn = MenuButtonFactory.createButton("RESTART", skin, actions::onRestart);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(label).padBottom(30).row();
        table.add(restartBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        table.setVisible(false);
        stage.addActor(table);
        return table;
    }

    private void renderTable(float delta, Table visible, Table hiddenA, Table hiddenB) {
        visible.setVisible(true);
        hiddenA.setVisible(false);
        hiddenB.setVisible(false);
        sessionInfoLabel.setAlignment(Align.center);
        sessionInfoLabel.setWrap(true);
        sessionAlertLabel.setAlignment(Align.center);
        sessionAlertLabel.setWrap(true);
        renderStage(delta, true);
    }

    private void renderStage(float delta, boolean updateInputProcessor) {
        if (updateInputProcessor) {
            Gdx.input.setInputProcessor(stage);
        }
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        stage.act(delta);
        stage.draw();
        Gdx.gl.glDisable(GL20.GL_BLEND);
    }
}
