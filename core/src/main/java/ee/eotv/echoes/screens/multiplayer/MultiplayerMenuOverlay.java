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
import ee.eotv.echoes.net.NetMessages;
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
    private Table victoryStatsTable;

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

    public void setVictoryStats(NetMessages.PlayerStats[] stats, int localPlayerId) {
        if (victoryStatsTable == null) {
            return;
        }
        populateVictoryStats(stats, localPlayerId);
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
        table.top().padTop(36f);
        Label label = new Label("VICTORY", skin);
        label.setFontScale(0.72f);
        Label subtitle = createLabel("Co-op extraction complete", new Color(0.72f, 0.86f, 0.82f, 0.95f));
        subtitle.setFontScale(0.36f);
        subtitle.setAlignment(Align.center);
        victoryStatsTable = new Table();
        TextButton restartBtn = MenuButtonFactory.createButton("RESTART", skin, actions::onRestart);
        TextButton exitBtn = MenuButtonFactory.createButton("BACK TO MENU", skin, actions::onExitToMenu);
        Table buttonRow = new Table();
        buttonRow.add(restartBtn).width(200).height(50).padRight(14f);
        buttonRow.add(exitBtn).width(220).height(50);

        table.add(label).padBottom(2).row();
        table.add(subtitle).padBottom(8).row();
        table.add(victoryStatsTable).width(720f).height(248f).padBottom(14).row();
        table.add(buttonRow);
        table.setVisible(false);
        stage.addActor(table);
        return table;
    }

    private void populateVictoryStats(NetMessages.PlayerStats[] stats, int localPlayerId) {
        victoryStatsTable.clearChildren();
        NetMessages.PlayerStats first = findStats(stats, localPlayerId);
        NetMessages.PlayerStats second = findStats(stats, localPlayerId == 1 ? 2 : 1);
        if (first != null) {
            victoryStatsTable.add(createPlayerCard("YOU", first, new Color(0.48f, 0.78f, 1f, 1f)))
                .width(360f)
                .padRight(second == null ? 0f : 20f);
        }
        if (second != null) {
            victoryStatsTable.add(createPlayerCard("PARTNER", second, new Color(0.58f, 0.95f, 0.66f, 1f)))
                .width(360f);
        }
    }

    private Table createPlayerCard(String title, NetMessages.PlayerStats stats, Color titleColor) {
        Table card = new Table();
        card.setBackground(skin.newDrawable("white", 0.05f, 0.07f, 0.08f, 0.88f));
        card.defaults().padLeft(18f).padRight(18f);
        Label titleLabel = createLabel(title, titleColor);
        titleLabel.setAlignment(Align.center);
        titleLabel.setFontScale(0.46f);
        card.add(titleLabel).colspan(2).growX().padTop(10f).padBottom(6f).row();
        Label flavorLabel = createLabel(flavorText(stats), new Color(0.82f, 0.88f, 0.9f, 0.96f));
        flavorLabel.setAlignment(Align.center);
        flavorLabel.setFontScale(0.24f);
        card.add(flavorLabel).colspan(2).growX().padBottom(6f).row();
        addStatRow(card, "TIME", formatTime(stats.elapsedSeconds), new Color(0.88f, 1f, 0.94f, 1f));
        addStatRow(card, "GENERATORS", String.valueOf(stats.generatorsRepaired), new Color(0.95f, 0.82f, 0.36f, 1f));
        addStatRow(card, "ANTIDOTES", String.valueOf(stats.antidotesUsed), new Color(0.48f, 0.92f, 0.58f, 1f));
        addStatRow(card, "STONES", String.valueOf(stats.stonesThrown), new Color(0.62f, 0.78f, 1f, 1f));
        addStatRow(card, "DOWNS", String.valueOf(stats.timesDowned), new Color(1f, 0.48f, 0.48f, 1f));
        card.add().height(8f).row();
        return card;
    }

    private void addStatRow(Table card, String name, String value, Color valueColor) {
        Label nameLabel = createLabel(name, new Color(0.62f, 0.68f, 0.72f, 0.95f));
        Label valueLabel = createLabel(value, valueColor);
        nameLabel.setFontScale(0.36f);
        valueLabel.setFontScale(0.50f);
        nameLabel.setAlignment(Align.left);
        valueLabel.setAlignment(Align.right);
        card.add(nameLabel).left().growX().padTop(1f).padBottom(1f);
        card.add(valueLabel).right().width(112f).padTop(1f).padBottom(1f).row();
    }

    private NetMessages.PlayerStats findStats(NetMessages.PlayerStats[] stats, int playerId) {
        if (stats == null) {
            return null;
        }
        for (NetMessages.PlayerStats stat : stats) {
            if (stat != null && stat.playerId == playerId) {
                return stat;
            }
        }
        return null;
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
        return "Held the line - balanced run";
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
