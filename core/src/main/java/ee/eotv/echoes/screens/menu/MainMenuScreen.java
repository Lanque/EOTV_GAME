package ee.eotv.echoes.screens.menu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.SaveManager;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.screens.gameplay.GameScreen;
import ee.eotv.echoes.ui.UiSkinFactory;

public class MainMenuScreen implements Screen {
    private final Main game;
    private final Stage stage;
    private Skin skin;
    private final SoundManager soundManager;

    public MainMenuScreen(Main game) {
        this(game, null);
    }

    public MainMenuScreen(Main game, SoundManager sharedSoundManager) {
        this.game = game;
        this.stage = new Stage(new FitViewport(1280, 720));
        Gdx.input.setInputProcessor(stage);

        this.soundManager = (sharedSoundManager != null) ? sharedSoundManager : new SoundManager();
        this.soundManager.playMenuMusic();

        createMenu();
    }

    private void createMenu() {
        skin = UiSkinFactory.createMenuSkin(20, false);
        UiSkinFactory.addTitleFont(skin, 72);
        Table table = new Table();
        table.setFillParent(true);

        Label.LabelStyle titleStyle = new Label.LabelStyle(skin.getFont("title"), Color.CYAN);
        Label titleLabel = new Label("E C H O E S", titleStyle);
        titleLabel.setFontScale(1f);

        TextButton newGameBtn = new TextButton("NEW GAME", skin);
        newGameBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                soundManager.stopMenuMusic();
                game.setScreen(new GameScreen(game, false));
            }
        });

        TextButton settingsBtn = new TextButton("SETTINGS", skin);
        settingsBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new SettingsScreen(game, soundManager));
            }
        });

        TextButton loadGameBtn = new TextButton("LOAD GAME", skin);
        Label.LabelStyle saveInfoStyle = new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f));
        final Label saveInfoLabel = new Label(SaveManager.getSaveSummary(), saveInfoStyle);
        loadGameBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (SaveManager.hasSave()) {
                    soundManager.playClick();
                    soundManager.stopMenuMusic();
                    game.setScreen(new GameScreen(game, true, SaveManager.getSavedLevelIndex()));
                }
            }
        });
        if (!SaveManager.hasSave()) {
            loadGameBtn.setDisabled(true);
            loadGameBtn.setTouchable(Touchable.disabled);
        }

        final TextButton clearSaveBtn = new TextButton("DELETE SAVE", skin);
        clearSaveBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!SaveManager.hasSave()) {
                    return;
                }
                soundManager.playClick();
                SaveManager.clearSave();
                saveInfoLabel.setText(SaveManager.getSaveSummary());
                loadGameBtn.setDisabled(true);
                loadGameBtn.setTouchable(Touchable.disabled);
                clearSaveBtn.setDisabled(true);
                clearSaveBtn.setTouchable(Touchable.disabled);
            }
        });
        if (!SaveManager.hasSave()) {
            clearSaveBtn.setDisabled(true);
            clearSaveBtn.setTouchable(Touchable.disabled);
        }

        TextButton levelSelectBtn = new TextButton("LEVEL SELECT", skin);
        levelSelectBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new LevelSelectScreen(game, soundManager));
            }
        });

        TextButton multiplayerBtn = new TextButton("MULTIPLAYER", skin);
        multiplayerBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                soundManager.stopMenuMusic();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });

        TextButton restoreMultiplayerBtn = new TextButton("RESTORE MP ROOM", skin);
        restoreMultiplayerBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                soundManager.stopMenuMusic();
                game.setScreen(new MultiplayerMenuScreen(game, true));
            }
        });

        TextButton exitBtn = new TextButton("EXIT", skin);
        exitBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                Gdx.app.exit();
            }
        });

        table.add(titleLabel).padBottom(50).row();
        table.add(newGameBtn).width(200).height(50).pad(10).row();
        table.add(loadGameBtn).width(200).height(50).pad(10).row();
        table.add(saveInfoLabel).padBottom(6).row();
        table.add(clearSaveBtn).width(200).height(50).pad(10).row();
        table.add(levelSelectBtn).width(200).height(50).pad(10).row();
        table.add(multiplayerBtn).width(200).height(50).pad(10).row();
        table.add(restoreMultiplayerBtn).width(220).height(50).pad(10).row();
        table.add(settingsBtn).width(200).height(50).pad(10).row();
        table.add(exitBtn).width(200).height(50).pad(10);
        stage.addActor(table);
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
        soundManager.dispose();
    }
}
