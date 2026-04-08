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
                String label = String.format(
                    Locale.ROOT,
                    "LEVEL %d  |  %.1fs  |  %s",
                    replayData.levelIndex,
                    replayData.duration,
                    replayData.recordedAt == null ? replayFile.getFileName() : replayData.recordedAt.replace('T', ' ')
                );
                Table row = new Table();
                row.defaults().pad(4f);
                row.add(createButton(label, new Runnable() {
                    @Override
                    public void run() {
                        game.setScreen(new ReplayScreen(game, replayData));
                    }
                })).width(330f).height(52f).left();
                row.add(createButton("DELETE", new Runnable() {
                    @Override
                    public void run() {
                        ReplayStorage.delete(replayFile.getFileName());
                        rebuildReplayList();
                    }
                })).width(120f).height(52f);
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
                game.setScreen(new MainMenuScreen(game));
            }
        })).width(240f).height(52f).padTop(10f).row();
        stage.setScrollFocus(scrollPane);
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
