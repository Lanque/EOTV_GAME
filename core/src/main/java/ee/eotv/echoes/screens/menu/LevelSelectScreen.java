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
import ee.eotv.echoes.screens.gameplay.GameScreen;
import ee.eotv.echoes.screens.gameplay.LabEnemyTestScreen;
import ee.eotv.echoes.ui.theme.UiSkinFactory;
import ee.eotv.echoes.world.level.GameLevelRegistry;

/**
 * Simple singleplayer floor picker for directly testing generated levels.
 */
public class LevelSelectScreen implements Screen {
    private static final int MAX_SELECTABLE_LEVEL = 3;
    private final Main game;
    private final SoundManager soundManager;
    private final Stage stage;
    private Skin skin;

    public LevelSelectScreen(Main game, SoundManager soundManager) {
        this.game = game;
        this.soundManager = soundManager;
        this.stage = new Stage(new FitViewport(1280, 720));
        Gdx.input.setInputProcessor(stage);
        createMenu();
    }

    private void createMenu() {
        skin = UiSkinFactory.createMenuSkin(20, false);
        UiSkinFactory.addTitleFont(skin, 52);

        Table table = new Table();
        table.setFillParent(true);

        Label title = new Label("SELECT FLOOR", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));
        Label subtitle = new Label(
            "Jump directly to a generated singleplayer floor.",
            new Label.LabelStyle(skin.getFont("default"), new Color(0.82f, 0.88f, 0.95f, 1f))
        );

        table.add(title).padBottom(16f).row();
        table.add(subtitle).padBottom(32f).row();

        int lastSelectableLevel = Math.min(GameLevelRegistry.getLevelCount(), MAX_SELECTABLE_LEVEL);
        for (int levelIndex = GameLevelRegistry.getFirstLevelIndex(); levelIndex <= lastSelectableLevel; levelIndex++) {
            final int selectedLevel = levelIndex;
            TextButton button = new TextButton("FLOOR " + selectedLevel, skin);
            button.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    soundManager.playClick();
                    soundManager.stopMenuMusic();
                    game.setScreen(new GameScreen(game, false, selectedLevel));
                }
            });
            table.add(button).width(260f).height(54f).pad(8f).row();
        }

        TextButton labEnemyTestButton = new TextButton("LAB ENEMY TEST", skin);
        labEnemyTestButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new LabEnemyTestScreen(game, soundManager));
            }
        });
        table.add(labEnemyTestButton).width(260f).height(54f).pad(8f).row();

        TextButton backButton = new TextButton("BACK", skin);
        backButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                soundManager.playClick();
                game.setScreen(new MainMenuScreen(game, soundManager));
            }
        });
        table.add(backButton).width(260f).height(50f).padTop(20f);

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
    }
}
