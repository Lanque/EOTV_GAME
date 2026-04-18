package ee.eotv.echoes.ui.theme;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/**
 * Shared helpers for lightweight scene2d skin setup.
 */
public final class UiSkinFactory {
    private static final float MENU_UP_GRAY = 0.2f;
    private static final float MENU_DOWN_GRAY = 0.4f;
    private static final float MENU_OVER_GRAY = 0.3f;
    private static final float MENU_ALPHA = 1f;
    private static final float OVERLAY_UP_GRAY = 0.3f;
    private static final float OVERLAY_DOWN_GRAY = 0.5f;
    private static final float OVERLAY_OVER_GRAY = 0.4f;
    private static final float OVERLAY_ALPHA = 0.9f;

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
        return createBasicSkin(fontSize, fontSize * 2, upGray, downGray, overGray, alpha, addDefaultLabelStyle);
    }

    public static Skin createBasicSkin(
        int visualFontSize,
        int rasterFontSize,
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

        skin.add("default", UiFontFactory.createUiFont(visualFontSize, rasterFontSize));
        if (addDefaultLabelStyle) {
            skin.add("default", new Label.LabelStyle(skin.getFont("default"), Color.WHITE));
        }

        TextButton.TextButtonStyle buttonStyle = new TextButton.TextButtonStyle();
        buttonStyle.up = skin.newDrawable("white", upGray, upGray, upGray, alpha);
        buttonStyle.down = skin.newDrawable("white", downGray, downGray, downGray, alpha);
        buttonStyle.over = skin.newDrawable("white", overGray, overGray, overGray, alpha);
        buttonStyle.font = skin.getFont("default");
        skin.add("default", buttonStyle);

        ScrollPane.ScrollPaneStyle scrollPaneStyle = new ScrollPane.ScrollPaneStyle();
        scrollPaneStyle.background = skin.newDrawable("white", 0f, 0f, 0f, 0f);
        scrollPaneStyle.vScrollKnob = skin.newDrawable("white", 0.65f, 0.75f, 0.85f, 0.85f);
        scrollPaneStyle.vScroll = skin.newDrawable("white", 0.12f, 0.14f, 0.18f, 0.65f);
        scrollPaneStyle.hScrollKnob = scrollPaneStyle.vScrollKnob;
        scrollPaneStyle.hScroll = scrollPaneStyle.vScroll;
        scrollPaneStyle.vScrollKnob.setMinWidth(16f);
        scrollPaneStyle.vScroll.setMinWidth(16f);
        scrollPaneStyle.hScrollKnob.setMinHeight(16f);
        scrollPaneStyle.hScroll.setMinHeight(16f);
        skin.add("default", scrollPaneStyle);
        return skin;
    }

    /**
     * Creates the default skin used by menus and settings screens.
     */
    public static Skin createMenuSkin(int fontSize, boolean addDefaultLabelStyle) {
        return createBasicSkin(fontSize, MENU_UP_GRAY, MENU_DOWN_GRAY, MENU_OVER_GRAY, MENU_ALPHA, addDefaultLabelStyle);
    }

    public static Skin createMenuSkin(int visualFontSize, int rasterFontSize, boolean addDefaultLabelStyle) {
        return createBasicSkin(
            visualFontSize,
            rasterFontSize,
            MENU_UP_GRAY,
            MENU_DOWN_GRAY,
            MENU_OVER_GRAY,
            MENU_ALPHA,
            addDefaultLabelStyle
        );
    }

    /**
     * Creates the default skin used by in-game overlays and pause menus.
     */
    public static Skin createOverlaySkin(int fontSize, boolean addDefaultLabelStyle) {
        return createBasicSkin(fontSize, OVERLAY_UP_GRAY, OVERLAY_DOWN_GRAY, OVERLAY_OVER_GRAY, OVERLAY_ALPHA, addDefaultLabelStyle);
    }

    public static Skin createOverlaySkin(int visualFontSize, int rasterFontSize, boolean addDefaultLabelStyle) {
        return createBasicSkin(
            visualFontSize,
            rasterFontSize,
            OVERLAY_UP_GRAY,
            OVERLAY_DOWN_GRAY,
            OVERLAY_OVER_GRAY,
            OVERLAY_ALPHA,
            addDefaultLabelStyle
        );
    }

    /**
     * Adds a named title font to an existing skin.
     */
    public static void addTitleFont(Skin skin, int fontSize) {
        skin.add("title", UiFontFactory.createUiFont(fontSize));
    }

    public static void addTitleFont(Skin skin, int visualFontSize, int rasterFontSize) {
        skin.add("title", UiFontFactory.createUiFont(visualFontSize, rasterFontSize));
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
