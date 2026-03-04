package ee.eotv.echoes.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * Shared helpers for lightweight scene2d skin setup.
 */
public final class UiSkinFactory {
    private UiSkinFactory() {
    }

    /**
     * Creates a simple skin with default font and default button style.
     */
    public static Skin createBasicSkin(
        int fontSize,
        float upGray,
        float downGray,
        float overGray,
        float alpha,
        boolean addDefaultLabelStyle
    ) {
        Skin skin = new Skin();
        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(1, 1, 1, 1);
        pixmap.fill();
        skin.add("white", new Texture(pixmap));
        pixmap.dispose();

        skin.add("default", UiFontFactory.createUiFont(fontSize));
        if (addDefaultLabelStyle) {
            skin.add("default", new Label.LabelStyle(skin.getFont("default"), Color.WHITE));
        }

        TextButton.TextButtonStyle buttonStyle = new TextButton.TextButtonStyle();
        buttonStyle.up = skin.newDrawable("white", upGray, upGray, upGray, alpha);
        buttonStyle.down = skin.newDrawable("white", downGray, downGray, downGray, alpha);
        buttonStyle.over = skin.newDrawable("white", overGray, overGray, overGray, alpha);
        buttonStyle.font = skin.getFont("default");
        skin.add("default", buttonStyle);
        return skin;
    }

    /**
     * Adds a default text field style with padding and visible cursor.
     */
    public static void addDefaultTextFieldStyle(Skin skin, float bgGray, float bgAlpha, float padX, float padY) {
        TextField.TextFieldStyle fieldStyle = new TextField.TextFieldStyle();
        fieldStyle.font = skin.getFont("default");
        fieldStyle.fontColor = Color.WHITE;

        Drawable fieldBg = skin.newDrawable("white", bgGray, bgGray, bgGray, bgAlpha);
        if (fieldBg instanceof BaseDrawable) {
            BaseDrawable pad = (BaseDrawable) fieldBg;
            pad.setLeftWidth(padX);
            pad.setRightWidth(padX);
            pad.setTopHeight(padY);
            pad.setBottomHeight(padY);
        }

        Drawable cursor = skin.newDrawable("white", 1f, 1f, 1f, 1f);
        if (cursor instanceof BaseDrawable) {
            ((BaseDrawable) cursor).setMinWidth(2f);
        }

        fieldStyle.background = fieldBg;
        fieldStyle.cursor = cursor;
        skin.add("default", fieldStyle);
    }
}
