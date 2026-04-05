package ee.eotv.echoes.screens.singleplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import ee.eotv.echoes.ui.theme.MenuButtonFactory;

public final class SingleplayerMenuOverlay {
    public interface Actions {
        void onResume();
        void onSave();
        void onLoad();
        void onDeleteSave();
        void onSettings();
        void onExitToMenu();
        void onRestartLevel();
    }

    private final Stage stage;
    private final Skin skin;
    private final Actions actions;
    private final Table pauseTable;
    private final Table victoryTable;
    private final Table gameOverTable;

    public SingleplayerMenuOverlay(Stage stage, Skin skin, Actions actions) {
        this.stage = stage;
        this.skin = skin;
        this.actions = actions;
        this.pauseTable = createPauseMenu();
        this.victoryTable = createVictoryMenu();
        this.gameOverTable = createGameOverMenu();
    }

    public Table getPauseTable() {
        return pauseTable;
    }

    public Table getVictoryTable() {
        return victoryTable;
    }

    public Table getGameOverTable() {
        return gameOverTable;
    }

    public void renderBlockingMenu(float delta, boolean paused, boolean developerMenuVisible, boolean victory, boolean gameOver) {
        if (!(paused || developerMenuVisible || victory || gameOver)) {
            return;
        }
        Gdx.gl.glEnable(GL20.GL_BLEND);
        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        stage.act(delta);
        stage.draw();
    }

    private Table createPauseMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);

        TextButton resumeBtn = MenuButtonFactory.createButton("RESUME", skin, actions::onResume);
        TextButton saveBtn = MenuButtonFactory.createButton("SAVE GAME", skin, actions::onSave);
        TextButton loadBtn = MenuButtonFactory.createButton("LOAD GAME", skin, actions::onLoad);
        TextButton clearSaveBtn = MenuButtonFactory.createButton("DELETE SAVE", skin, actions::onDeleteSave);
        TextButton settingsBtn = MenuButtonFactory.createButton("SETTINGS", skin, actions::onSettings);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(resumeBtn).width(200).height(50).pad(10).row();
        table.add(saveBtn).width(200).height(50).pad(10).row();
        table.add(loadBtn).width(200).height(50).pad(10).row();
        table.add(clearSaveBtn).width(200).height(50).pad(10).row();
        table.add(settingsBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(table);
        return table;
    }

    private Table createVictoryMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);

        Label winLabel = new Label("VICTORY!", new Label.LabelStyle(skin.getFont("default"), Color.GREEN));
        winLabel.setFontScale(2.0f);
        TextButton restartBtn = MenuButtonFactory.createButton("PLAY AGAIN", skin, actions::onRestartLevel);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(winLabel).padBottom(50).row();
        table.add(restartBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(table);
        return table;
    }

    private Table createGameOverMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);

        Label loseLabel = new Label("GAME OVER", new Label.LabelStyle(skin.getFont("default"), Color.RED));
        loseLabel.setFontScale(2.0f);
        TextButton restartBtn = MenuButtonFactory.createButton("TRY AGAIN", skin, actions::onRestartLevel);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(loseLabel).padBottom(50).row();
        table.add(restartBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(table);
        return table;
    }
}
