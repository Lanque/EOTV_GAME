package ee.eotv.echoes.screens.singleplayer;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.utils.Align;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.ui.theme.MenuButtonFactory;

import java.util.ArrayList;

public final class SingleplayerMenuOverlay {
    public interface Actions {
        void onResume();
        void onSave();
        void onLoadSave(String saveId);
        void onDeleteSave();
        void onSettings();
        void onExitToMenu();
        void onRestartLevel();
        void onTryAgain();
    }

    private final Stage stage;
    private final Skin skin;
    private final Actions actions;
    private final Table pauseTable;
    private final Table victoryTable;
    private final Table gameOverTable;
    private final Table loadTable;
    private final Table loadEntriesTable;
    private final Table confirmTable;
    private final ScrollPane scrollPane;
    private Label confirmMsgLabel;
    private Table victoryStatsTable;
    private Runnable confirmAction;
    private Runnable onCancelAction;

    public SingleplayerMenuOverlay(Stage stage, Skin skin, Actions actions) {
        this.stage = stage;
        this.skin = skin;
        this.actions = actions;
        this.pauseTable = createPauseMenu();
        this.loadEntriesTable = new Table();
        this.scrollPane = createScrollPane();
        this.loadTable = createLoadMenu();
        this.victoryTable = createVictoryMenu();
        this.gameOverTable = createGameOverMenu();
        this.confirmTable = createConfirmMenu();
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

    public void refreshLoadMenu() {
        loadEntriesTable.clearChildren();
        loadEntriesTable.defaults().pad(10f).center();

        ArrayList<SaveManager.SaveSlotSummary> saveSlots = SaveManager.listSaveSlots();
        if (saveSlots.isEmpty()) {
            Label emptyLabel = createLabel("No saves available", new Color(0.82f, 0.88f, 0.95f, 1f));
            emptyLabel.setFontScale(0.34f);
            loadEntriesTable.add(emptyLabel).padTop(12f).row();
            return;
        }

        for (SaveManager.SaveSlotSummary saveSlot : saveSlots) {
            final String saveId = saveSlot.id;
            Table row = new Table();
            row.defaults().pad(4f);

            TextButton loadBtn = MenuButtonFactory.createButton(saveSlot.summary, skin, () -> actions.onLoadSave(saveId));
            loadBtn.getLabel().setFontScale(0.26f);
            loadBtn.getLabel().setWrap(true);
            loadBtn.getLabel().setAlignment(Align.center);
            loadBtn.getLabelCell().width(380f).padLeft(15f).padRight(15f).center();

            TextButton deleteBtn = MenuButtonFactory.createButton("X", skin, () -> 
                showConfirmation("Delete this save permanently?", () -> {
                    SaveManager.deleteSave(saveId);
                    refreshLoadMenu();
                    showLoadMenu();
                }, this::showLoadMenu)
            );
            deleteBtn.getLabel().setFontScale(0.32f);
            deleteBtn.getLabel().setColor(Color.RED);
            deleteBtn.getLabel().setAlignment(Align.center);

            row.add(loadBtn).width(410f).minHeight(58f);
            row.add(deleteBtn).width(58f).height(58f);
            
            loadEntriesTable.add(row).width(480f).center().row();
        }
    }

    public void showLoadMenu() {
        hidePauseMenus();
        refreshLoadMenu();
        loadTable.setVisible(true);
        stage.getViewport().apply(true); // Force viewport update
        stage.setScrollFocus(scrollPane);
    }

    public void showPauseMenu() {
        hidePauseMenus();
        pauseTable.setVisible(true);
        stage.getViewport().apply(true); // Force viewport update
        stage.setScrollFocus(null);
        onCancelAction = null;
    }

    public void hidePauseMenus() {
        loadTable.setVisible(false);
        pauseTable.setVisible(false);
        confirmTable.setVisible(false);
        if (victoryTable != null) victoryTable.setVisible(false);
        if (gameOverTable != null) gameOverTable.setVisible(false);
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
        
        stage.getViewport().apply(); // Ensure correct viewport before drawing
        stage.act(delta);
        stage.draw();
    }

    private Table createPauseMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);

        TextButton resumeBtn = MenuButtonFactory.createButton("RESUME", skin, actions::onResume);
        TextButton saveBtn = MenuButtonFactory.createButton("SAVE GAME", skin, () -> {
            actions.onSave();
            refreshLoadMenu();
        });
        TextButton loadBtn = MenuButtonFactory.createButton("LOAD GAME", skin, this::showLoadMenu);
        TextButton restartLevelBtn = MenuButtonFactory.createButton("RESTART LEVEL", skin, () -> 
            showConfirmation("Restart level? Progress will be lost.", actions::onRestartLevel));
        TextButton settingsBtn = MenuButtonFactory.createButton("SETTINGS", skin, actions::onSettings);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, () -> 
            showConfirmation("Exit to menu? Progress will be lost.", actions::onExitToMenu));

        table.add(resumeBtn).width(240).height(50).pad(8).row();
        table.add(saveBtn).width(240).height(50).pad(8).row();
        table.add(loadBtn).width(240).height(50).pad(8).row();
        table.add(restartLevelBtn).width(240).height(50).pad(8).row();
        table.add(settingsBtn).width(240).height(50).pad(8).row();
        table.add(exitBtn).width(240).height(50).pad(8);
        stage.addActor(table);
        return table;
    }

    private void showConfirmation(String message, Runnable action) {
        showConfirmation(message, action, this::showPauseMenu);
    }

    private void showConfirmation(String message, Runnable action, Runnable onCancel) {
        hidePauseMenus();
        confirmAction = action;
        onCancelAction = onCancel;
        confirmMsgLabel.setText(message);
        confirmTable.setVisible(true);
    }

    private Table createConfirmMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);
        // Dim the background
        table.setBackground(skin.newDrawable("white", 0f, 0f, 0f, 0.6f));

        Table card = new Table();
        card.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.96f));
        card.pad(32f);

        confirmMsgLabel = createLabel("Are you sure?", Color.WHITE);
        confirmMsgLabel.setFontScale(0.42f);
        confirmMsgLabel.setWrap(true);
        confirmMsgLabel.setAlignment(Align.center);

        TextButton yesBtn = MenuButtonFactory.createButton("YES", skin, () -> {
            if (confirmAction != null) confirmAction.run();
        });
        TextButton noBtn = MenuButtonFactory.createButton("NO", skin, () -> {
            if (onCancelAction != null) onCancelAction.run();
            else showPauseMenu();
        });

        card.add(confirmMsgLabel).width(440f).padBottom(24f).row();
        Table buttons = new Table();
        buttons.add(yesBtn).width(160f).height(50f).padRight(20f);
        buttons.add(noBtn).width(160f).height(50f);
        card.add(buttons);

        table.add(card);
        stage.addActor(table);
        return table;
    }

    private ScrollPane createScrollPane() {
        ScrollPane scrollPane = new ScrollPane(loadEntriesTable, skin);
        scrollPane.setFadeScrollBars(false);
        scrollPane.setOverscroll(false, false);
        scrollPane.setScrollingDisabled(true, false);
        return scrollPane;
    }

    private Table createLoadMenu() {
        Table table = new Table();
        table.setFillParent(true);
        table.setVisible(false);

        Label title = createLabel("LOAD GAME", Color.WHITE);
        title.setFontScale(0.64f);
        title.setAlignment(Align.center);

        TextButton backButton = MenuButtonFactory.createButton("BACK", skin, this::showPauseMenu);

        Table content = new Table();
        content.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.94f));
        content.pad(18f);
        content.add(title).padBottom(14f).row();
        content.add(scrollPane).width(600f).height(360f).padBottom(14f).row();
        content.add(backButton).width(220f).height(50f);

        table.add(content);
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
        TextButton restartBtn = MenuButtonFactory.createButton("TRY AGAIN", skin, actions::onTryAgain);
        TextButton exitBtn = MenuButtonFactory.createButton("EXIT TO MENU", skin, actions::onExitToMenu);

        table.add(loseLabel).padBottom(50).row();
        table.add(restartBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(table);
        return table;
    }
}
