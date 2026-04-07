package ee.eotv.echoes.screens.menu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.screens.gameplay.GameScreen;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

public class SingleplayerMenuScreen implements Screen {
    private final Main game;
    private final SoundManager soundManager;
    private final Stage stage;

    private Skin skin;

    public SingleplayerMenuScreen(Main game, SoundManager soundManager) {
        this.game = game;
        this.soundManager = soundManager;
        this.stage = new Stage(new FitViewport(1280, 720));

        Gdx.input.setInputProcessor(stage);
        createMenu();
    }

    private void createMenu() {
        skin = UiSkinFactory.createMenuSkin(20, true);
        UiSkinFactory.addTitleFont(skin, 48);

        Table root = new Table();
        root.setFillParent(true);

        Table card = new Table();
        card.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.9f));
        card.pad(24f, 24f, 24f, 24f);
        card.defaults().pad(7f);

        Label title = new Label("SINGLEPLAYER", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));
        final Label saveInfoLabel = new Label(
            SaveManager.getSaveSummary(),
            new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
        );

        final TextButton loadButton = createPlainButton("LOAD SAVE");
        loadButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (SaveManager.hasSave()) {
                    soundManager.playClick();
                    soundManager.stopMenuMusic();
                    game.setScreen(new GameScreen(game, true, SaveManager.getSavedLevelIndex()));
                }
            }
        });
        final TextButton deleteSaveButton = createPlainButton("DELETE SAVE");
        deleteSaveButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!SaveManager.hasSave()) {
                    return;
                }
                soundManager.playClick();
                SaveManager.clearSave();
                saveInfoLabel.setText(SaveManager.getSaveSummary());
                updateSaveButtons(loadButton, deleteSaveButton);
            }
        });

        card.add(title).padBottom(14f).row();
        card.add(createButton("NEW GAME", new Runnable() {
            @Override
            public void run() {
                soundManager.stopMenuMusic();
                game.setScreen(new GameScreen(game, false));
            }
        })).width(260f).height(52f).row();
        card.add(loadButton).width(260f).height(52f).row();
        card.add(saveInfoLabel).width(320f).padTop(2f).padBottom(8f).row();
        card.add(deleteSaveButton).width(260f).height(52f).row();
        card.add(createButton("LEVEL SELECT", new Runnable() {
            @Override
            public void run() {
                game.setScreen(new LevelSelectScreen(game, soundManager));
            }
        })).width(260f).height(52f).row();
        card.add(createButton("BACK", new Runnable() {
            @Override
            public void run() {
                game.setScreen(new MainMenuScreen(game, soundManager));
            }
        })).width(260f).height(52f).padTop(12f).row();

        updateSaveButtons(loadButton, deleteSaveButton);

        ScrollPane scrollPane = new ScrollPane(card, skin);
        scrollPane.setFadeScrollBars(false);
        scrollPane.setScrollingDisabled(true, false);
        scrollPane.setOverscroll(false, false);

        root.add(scrollPane).grow().pad(24f, 16f, 24f, 16f);
        stage.addActor(root);
        stage.setScrollFocus(scrollPane);
    }

    private TextButton createButton(String label, final Runnable action) {
        TextButton button = createPlainButton(label);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                action.run();
            }
        });
        return button;
    }

    private TextButton createPlainButton(String label) {
        TextButton button = new TextButton(label, skin);
        return button;
    }

    private void updateSaveButtons(TextButton loadButton, TextButton deleteSaveButton) {
        boolean hasSave = SaveManager.hasSave();
        loadButton.setDisabled(!hasSave);
        deleteSaveButton.setDisabled(!hasSave);
        loadButton.setTouchable(hasSave ? Touchable.enabled : Touchable.disabled);
        deleteSaveButton.setTouchable(hasSave ? Touchable.enabled : Touchable.disabled);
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
