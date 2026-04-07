package ee.eotv.echoes.ui.theme;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;

/**
 * Small helper for consistent Scene2D menu button setup.
 */
public final class MenuButtonFactory {
    private MenuButtonFactory() {
    }

    public static TextButton createButton(String label, Skin skin, final Runnable action) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (action != null) {
                    action.run();
                }
            }
        });
        return button;
    }

    public static TextButton createDisabledButton(String label, Skin skin) {
        TextButton button = createButton(label, skin, null);
        button.setDisabled(true);
        button.setTouchable(Touchable.disabled);
        return button;
    }
}
