package ee.eotv.echoes.ui.overlay;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;

public class DeveloperMenuOverlay {
    public enum Action {
        SANITY_MINUS_25,
        SANITY_PLUS_25,
        SANITY_ZERO,
        SANITY_FULL,
        TELEPORT_GENERATOR,
        TELEPORT_LEVER,
        TELEPORT_EXIT,
        ADD_STONES,
        TOGGLE_KEYCARD,
        TOGGLE_GOD_MODE,
        REFILL_FLASHLIGHT,
        TOGGLE_INFINITE_DYNAMO,
        REVIVE_SELF,
        REPAIR_ALL_GENERATORS,
        ACTIVATE_ALL_LEVERS,
        ACTIVATE_ALL_SOUND_PLATES,
        UNLOCK_EXIT,
        TOGGLE_ANTIDOTE
    }

    public interface Handler {
        void onDeveloperAction(Action action);
    }

    private final Table root;

    public DeveloperMenuOverlay(Stage stage, Skin skin, Handler handler) {
        root = new Table();
        root.setFillParent(true);
        root.setVisible(false);

        Table panel = new Table(skin);
        panel.setBackground(skin.get(TextButtonStyle.class).up);
        panel.defaults().pad(4f).width(180f).height(42f);

        LabelStyle labelStyle = new LabelStyle(skin.getFont("default"), Color.WHITE);
        Label title = new Label("DEVELOPER MENU", labelStyle);
        Label hint = new Label("F10 to close", labelStyle);

        panel.add(title).colspan(4).padTop(8f).row();
        panel.add(hint).colspan(4).padBottom(10f).row();

        addButton(panel, skin, "-25 SANITY", handler, Action.SANITY_MINUS_25);
        addButton(panel, skin, "+25 SANITY", handler, Action.SANITY_PLUS_25);
        addButton(panel, skin, "SET 0 SANITY", handler, Action.SANITY_ZERO);
        addButton(panel, skin, "SET 100 SANITY", handler, Action.SANITY_FULL);
        panel.row();

        addButton(panel, skin, "TP GENERATOR", handler, Action.TELEPORT_GENERATOR);
        addButton(panel, skin, "TP LEVER", handler, Action.TELEPORT_LEVER);
        addButton(panel, skin, "TP EXIT", handler, Action.TELEPORT_EXIT);
        addButton(panel, skin, "REVIVE SELF", handler, Action.REVIVE_SELF);
        panel.row();

        addButton(panel, skin, "+3 STONES", handler, Action.ADD_STONES);
        addButton(panel, skin, "TOGGLE KEYCARD", handler, Action.TOGGLE_KEYCARD);
        addButton(panel, skin, "GOD MODE", handler, Action.TOGGLE_GOD_MODE);
        addButton(panel, skin, "REFILL DYNAMO", handler, Action.REFILL_FLASHLIGHT);
        panel.row();

        addButton(panel, skin, "INF DYNAMO", handler, Action.TOGGLE_INFINITE_DYNAMO);
        addButton(panel, skin, "UNLOCK EXIT", handler, Action.UNLOCK_EXIT);
        addButton(panel, skin, "ANTIDOTE", handler, Action.TOGGLE_ANTIDOTE);
        addButton(panel, skin, "REPAIR GENS", handler, Action.REPAIR_ALL_GENERATORS);
        addButton(panel, skin, "ACTIVATE LEVERS", handler, Action.ACTIVATE_ALL_LEVERS);
        addButton(panel, skin, "ACTIVATE PLATES", handler, Action.ACTIVATE_ALL_SOUND_PLATES);

        root.add(panel).pad(24f);
        stage.addActor(root);
    }

    private void addButton(Table table, Skin skin, String label, Handler handler, Action action) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                handler.onDeveloperAction(action);
            }
        });
        table.add(button);
    }

    public boolean isVisible() {
        return root.isVisible();
    }

    public void setVisible(boolean visible) {
        root.setVisible(visible);
    }
}
