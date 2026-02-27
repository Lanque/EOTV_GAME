package ee.eotv.echoes;

import com.badlogic.gdx.Game;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.managers.DisplayModeManager;
import ee.eotv.echoes.screens.MainMenuScreen;

public class Main extends Game {
    public SpriteBatch batch;
    public static Enemy zombiInstance;

    @Override
    public void create() {
        batch = new SpriteBatch();
        DisplayModeManager.applySavedMode();
        this.setScreen(new MainMenuScreen(this));
    }

    @Override
    public void render() {
        super.render();
    }

    @Override
    public void dispose() {
        batch.dispose();
    }
}
