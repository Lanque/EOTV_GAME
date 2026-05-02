package ee.eotv.echoes.screens.singleplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.net.NetMessages;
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
    private Table victoryStatsTable;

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

    public void setVictoryStats(NetMessages.PlayerStats stats) {
        if (victoryStatsTable == null || stats == null) {
            return;
        }
        populateStatsCard(victoryStatsTable, "RUN SUMMARY", stats);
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
        winLabel.setFontScale(0.78f);
        Label subtitle = createLabel("Facility cleared", new Color(0.72f, 0.86f, 0.82f, 0.95f));
        subtitle.setFontScale(0.36f);
        subtitle.setAlignment(Align.center);
        victoryStatsTable = new Table();
        victoryStatsTable.setBackground(skin.newDrawable("white", 0.05f, 0.07f, 0.08f, 0.88f));
        TextButton restartBtn = MenuButtonFactory.createButton("PLAY AGAIN", skin, actions::onRestartLevel);
        TextButton exitBtn = MenuButtonFactory.createButton("BACK TO MENU", skin, actions::onExitToMenu);
        Table buttonRow = new Table();
        buttonRow.add(restartBtn).width(200).height(50).padRight(14f);
        buttonRow.add(exitBtn).width(220).height(50);

        table.add(winLabel).padBottom(2).row();
        table.add(subtitle).padBottom(12).row();
        table.add(victoryStatsTable).width(680f).height(180f).padBottom(20).row();
        table.add(buttonRow);
        stage.addActor(table);
        return table;
    }

    private void populateStatsCard(Table card, String title, NetMessages.PlayerStats stats) {
        card.clearChildren();
        card.defaults().padLeft(12f).padRight(12f);
        Label titleLabel = createLabel(title, new Color(0.78f, 0.92f, 0.88f, 1f));
        titleLabel.setFontScale(0.36f);
        titleLabel.setAlignment(Align.center);
        card.add(titleLabel).colspan(5).growX().padTop(14f).padBottom(14f).row();
        Label flavorLabel = createLabel(flavorText(stats), new Color(0.82f, 0.88f, 0.9f, 0.96f));
        flavorLabel.setFontScale(0.32f);
        flavorLabel.setAlignment(Align.center);
        card.add(flavorLabel).colspan(5).growX().padBottom(10f).row();
        addStatColumn(card, "TIME", formatTime(stats.elapsedSeconds), new Color(0.88f, 1f, 0.94f, 1f));
        addStatColumn(card, "GENERATORS", String.valueOf(stats.generatorsRepaired), new Color(0.95f, 0.82f, 0.36f, 1f));
        addStatColumn(card, "ANTIDOTES", String.valueOf(stats.antidotesUsed), new Color(0.48f, 0.92f, 0.58f, 1f));
        addStatColumn(card, "STONES", String.valueOf(stats.stonesThrown), new Color(0.62f, 0.78f, 1f, 1f));
        addStatColumn(card, "DOWNS", String.valueOf(stats.timesDowned), new Color(1f, 0.48f, 0.48f, 1f));
    }

    private void addStatColumn(Table card, String name, String value, Color valueColor) {
        Table column = new Table();
        Label nameLabel = createLabel(name, new Color(0.62f, 0.68f, 0.72f, 0.95f));
        Label valueLabel = createLabel(value, valueColor);
        nameLabel.setFontScale(0.28f);
        valueLabel.setFontScale(value.length() > 4 ? 0.46f : 0.58f);
        nameLabel.setAlignment(Align.center);
        valueLabel.setAlignment(Align.center);
        column.add(nameLabel).height(34f).growX().row();
        column.add(valueLabel).height(58f).growX();
        card.add(column).growX().padBottom(16f);
    }

    private Label createLabel(String text, Color color) {
        Label label = new Label(text, new Label.LabelStyle(skin.getFont("default"), color));
        label.setWrap(false);
        return label;
    }

    private String formatTime(float elapsedSeconds) {
        int totalSeconds = Math.max(0, Math.round(elapsedSeconds));
        int minutes = totalSeconds / 60;
        int seconds = totalSeconds % 60;
        return String.format("%02d:%02d", minutes, seconds);
    }

    private String flavorText(NetMessages.PlayerStats stats) {
        if (stats.timesDowned == 0 && stats.elapsedSeconds <= 90f) {
            return "Clean extraction - no downs under 01:30";
        }
        if (stats.timesDowned == 0) {
            return "Untouched survivor - no downs";
        }
        if (stats.generatorsRepaired >= 2) {
            return "Circuit breaker - " + stats.generatorsRepaired + " generators repaired";
        }
        if (stats.antidotesUsed > 0) {
            return "Field medic - " + stats.antidotesUsed + " antidotes used";
        }
        if (stats.stonesThrown >= 6) {
            return "Echo bait specialist - " + stats.stonesThrown + " stones thrown";
        }
        if (stats.timesDowned >= 3) {
            return "Barely made it out - " + stats.timesDowned + " downs";
        }
        return "Facility cleared - balanced run";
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
