package ee.eotv.echoes.screens.menu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.replay.ReplayData;
import ee.eotv.echoes.replay.ReplayStorage;
import ee.eotv.echoes.screens.replay.ReplayScreen;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

import java.util.List;
import java.util.Locale;

public class ReplayMenuScreen implements Screen {
    private final Main game;
    private final Stage stage;
    private Skin skin;
    private Table root;
    private Table card;
    private Table deleteDialog;
    private String pendingDeleteFileName;

    public ReplayMenuScreen(Main game) {
        this.game = game;
        this.stage = new Stage(new FitViewport(1280, 720));
        Gdx.input.setInputProcessor(stage);
        createMenu();
    }

    private void createMenu() {
        skin = UiSkinFactory.createMenuSkin(20, true);
        UiSkinFactory.addTitleFont(skin, 48);

        root = new Table();
        root.setFillParent(true);

        card = new Table();
        card.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.9f));
        card.pad(24f);
        card.defaults().pad(8f);

        rebuildReplayList();

        root.add(card).pad(24f);
        stage.addActor(root);
        buildDeleteDialog();
    }

    private void rebuildReplayList() {
        card.clearChildren();

        Label title = new Label("REPLAYS", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));
        Label subtitle = new Label(
            "Singleplayer level replays. Bind replay recording in Settings -> Keybinds.",
            new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
        );
        subtitle.setWrap(true);

        Table replayList = new Table();
        replayList.defaults().width(420f).pad(6f);
        List<ReplayStorage.ReplayFile> replayFiles = ReplayStorage.list();
        if (replayFiles.isEmpty()) {
            replayList.add(new Label(
                "No replay files found yet.",
                new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
            )).left().row();
        } else {
            for (ReplayStorage.ReplayFile replayFile : replayFiles) {
                ReplayData replayData = replayFile.getReplayData();
                String resultLabel = buildResultLabel(replayData);
                String label = String.format(
                    Locale.ROOT,
                    "%s  |  %.0fs  |  %s",
                    buildCompactLevelLabel(replayData),
                    Math.max(1f, replayData.duration),
                    formatRecordedAt(replayData, replayFile.getFileName())
                );
                Table row = new Table();
                row.defaults().pad(4f);
                Table badgeTable = new Table();
                badgeTable.setBackground(skin.newDrawable("white", 0.16f, 0.18f, 0.22f, 0.95f));
                Label badge = new Label(resultLabel, new Label.LabelStyle(skin.getFont("default"), getResultColor(replayData)));
                badgeTable.add(badge).pad(6f, 10f, 6f, 10f);
                row.add(badgeTable).width(112f).height(52f).left();
                row.add(createButton(label, new Runnable() {
                    @Override
                    public void run() {
                        hideDeleteDialog();
                        game.setScreen(new ReplayScreen(game, replayData));
                    }
                })).width(248f).height(52f).left();
                row.add(createButton("DELETE", new Runnable() {
                    @Override
                    public void run() {
                        showDeleteDialog(replayFile.getFileName());
                    }
                })).width(82f).height(52f);
                replayList.add(row).left().row();
            }
        }

        ScrollPane scrollPane = new ScrollPane(replayList, skin);
        scrollPane.setFadeScrollBars(false);
        scrollPane.setScrollingDisabled(true, false);
        scrollPane.setOverscroll(false, false);

        card.add(title).left().row();
        card.add(subtitle).width(460f).left().padBottom(12f).row();
        card.add(scrollPane).width(500f).height(360f).row();
        card.add(createButton("BACK", new Runnable() {
            @Override
            public void run() {
                hideDeleteDialog();
                game.setScreen(new MainMenuScreen(game));
            }
        })).width(240f).height(52f).padTop(10f).row();
        stage.setScrollFocus(scrollPane);
    }

    private void buildDeleteDialog() {
        deleteDialog = new Table();
        deleteDialog.setFillParent(true);
        deleteDialog.setVisible(false);

        Table panel = new Table();
        panel.setBackground(skin.newDrawable("white", 0.10f, 0.12f, 0.16f, 0.96f));
        panel.pad(20f);
        panel.defaults().pad(6f);

        Label title = new Label("Delete replay?", new Label.LabelStyle(skin.getFont("default"), Color.WHITE));
        title.setColor(1f, 0.78f, 0.52f, 1f);
        Label hint = new Label(
            "This removes the replay file from local storage.",
            new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
        );

        panel.add(title).padBottom(4f).row();
        panel.add(hint).width(320f).row();
        panel.add(createButton("CONFIRM DELETE", new Runnable() {
            @Override
            public void run() {
                if (pendingDeleteFileName != null) {
                    ReplayStorage.delete(pendingDeleteFileName);
                }
                hideDeleteDialog();
                rebuildReplayList();
            }
        })).width(220f).height(48f).padTop(12f).row();
        panel.add(createButton("CANCEL", new Runnable() {
            @Override
            public void run() {
                hideDeleteDialog();
            }
        })).width(220f).height(48f).row();

        deleteDialog.add(panel).center();
        stage.addActor(deleteDialog);
    }

    private void showDeleteDialog(String fileName) {
        pendingDeleteFileName = fileName;
        deleteDialog.setVisible(true);
    }

    private void hideDeleteDialog() {
        pendingDeleteFileName = null;
        deleteDialog.setVisible(false);
    }

    private String buildLevelLabel(ReplayData replayData) {
        int startLevel = replayData == null ? 1 : replayData.levelIndex;
        int endLevel = startLevel;
        if (replayData != null && replayData.frames != null) {
            for (ReplayData.Frame frame : replayData.frames) {
                if (frame != null && frame.levelIndex > 0) {
                    endLevel = Math.max(endLevel, frame.levelIndex);
                }
            }
        }
        if (endLevel <= startLevel) {
            return "LEVEL " + startLevel;
        }
        return "LEVEL " + startLevel + "-" + endLevel;
    }

    private String buildCompactLevelLabel(ReplayData replayData) {
        int startLevel = replayData == null ? 1 : replayData.levelIndex;
        int endLevel = startLevel;
        if (replayData != null && replayData.frames != null) {
            for (ReplayData.Frame frame : replayData.frames) {
                if (frame != null && frame.levelIndex > 0) {
                    endLevel = Math.max(endLevel, frame.levelIndex);
                }
            }
        }
        if (endLevel <= startLevel) {
            return "L" + startLevel;
        }
        return "L" + startLevel + "-" + endLevel;
    }

    private String buildResultLabel(ReplayData replayData) {
        if (replayData == null) {
            return "UNKNOWN";
        }
        if (replayData.victory) {
            return "VICTORY";
        }
        if (replayData.gameOver) {
            return "GAME OVER";
        }
        return "INCOMPLETE";
    }

    private Color getResultColor(ReplayData replayData) {
        if (replayData == null) {
            return new Color(0.82f, 0.88f, 0.95f, 1f);
        }
        if (replayData.victory) {
            return new Color(0.35f, 0.92f, 0.48f, 1f);
        }
        if (replayData.gameOver) {
            return new Color(0.95f, 0.34f, 0.34f, 1f);
        }
        return new Color(0.95f, 0.78f, 0.34f, 1f);
    }

    private String formatRecordedAt(ReplayData replayData, String fallbackName) {
        if (replayData == null || replayData.recordedAt == null || replayData.recordedAt.trim().isEmpty()) {
            return fallbackName;
        }
        String normalized = replayData.recordedAt.replace('T', ' ');
        if (normalized.length() >= 16) {
            return normalized.substring(5, 16);
        }
        int dotIndex = normalized.indexOf('.');
        if (dotIndex > 0) {
            return normalized.substring(0, dotIndex);
        }
        return normalized;
    }

    private TextButton createButton(String text, Runnable action) {
        TextButton button = new TextButton(text, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return button;
    }

    @Override
    public void render(float delta) {
        Gdx.gl.glClearColor(0.05f, 0.05f, 0.1f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        if (deleteDialog != null && deleteDialog.isVisible() && Gdx.input.isKeyJustPressed(com.badlogic.gdx.Input.Keys.ESCAPE)) {
            hideDeleteDialog();
        }
        stage.act(delta);
        stage.draw();
    }

    @Override public void resize(int width, int height) { stage.getViewport().update(width, height, true); }
    @Override public void show() { }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { }

    @Override
    public void dispose() {
        stage.dispose();
        skin.dispose();
    }
}
