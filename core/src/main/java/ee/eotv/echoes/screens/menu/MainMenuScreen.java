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
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

public class MainMenuScreen implements Screen {
    private final Main game;
    private final Stage stage;
    private final SoundManager soundManager;

    private Skin skin;

    public MainMenuScreen(Main game) {
        this(game, null);
    }

    public MainMenuScreen(Main game, SoundManager sharedSoundManager) {
        this.game = game;
        this.stage = new Stage(new FitViewport(1280, 720));
        this.soundManager = sharedSoundManager != null ? sharedSoundManager : new SoundManager();

        Gdx.input.setInputProcessor(stage);
        soundManager.playMenuMusic();
        createMenu();
    }

    private void createMenu() {
        skin = UiSkinFactory.createMenuSkin(20, true);
        UiSkinFactory.addTitleFont(skin, 56);

        Table root = new Table();
        root.setFillParent(true);

        Table shell = new Table();
        shell.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.88f));
        shell.pad(28f, 28f, 28f, 28f);
        shell.defaults().width(280f).height(54f).pad(8f);

        Label title = new Label("E C H O E S", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));
        Label subtitle = new Label(
            "Choose a mode first. Detailed options open on the next screen.",
            new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
        );
        subtitle.setWrap(true);
        subtitle.setAlignment(1);

        TextButton singleplayerButton = createButton("SINGLEPLAYER", new Runnable() {
            @Override
            public void run() {
                game.setScreen(new SingleplayerMenuScreen(game, soundManager));
            }
        });
        TextButton multiplayerButton = createButton("MULTIPLAYER", new Runnable() {
            @Override
            public void run() {
                soundManager.stopMenuMusic();
                game.setScreen(new MultiplayerMenuScreen(game));
            }
        });
        TextButton settingsButton = createButton("SETTINGS", new Runnable() {
            @Override
            public void run() {
                game.setScreen(new SettingsScreen(game, soundManager));
            }
        });
        TextButton replaysButton = createButton("REPLAYS", new Runnable() {
            @Override
            public void run() {
                soundManager.stopMenuMusic();
                game.setScreen(new ReplayMenuScreen(game));
            }
        });
        TextButton quitButton = createButton("QUIT", new Runnable() {
            @Override
            public void run() {
                Gdx.app.exit();
            }
        });

        shell.add(title).padBottom(8f).row();
        shell.add(subtitle).width(320f).height(52f).padBottom(18f).row();
        shell.add(singleplayerButton).row();
        shell.add(multiplayerButton).row();
        shell.add(settingsButton).row();
        shell.add(replaysButton).row();
        shell.add(quitButton).row();

        root.add(shell).pad(24f);
        stage.addActor(root);
    }

    private TextButton createButton(String label, final Runnable action) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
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
        soundManager.dispose();
    }
}
