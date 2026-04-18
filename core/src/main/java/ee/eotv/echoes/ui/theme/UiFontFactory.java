package ee.eotv.echoes.ui.theme;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;

/**
 * Shared font factory for UI fonts.
 */
public final class UiFontFactory {
    private UiFontFactory() {
    }

    /**
     * Creates a UI font with oversampling and sane fallback behavior.
     */
    public static BitmapFont createUiFont(int size) {
        return createUiFont(size, size * 2);
    }

    /**
     * Creates a UI font with fixed visual size and caller-controlled raster size.
     * This keeps layout stable while allowing sharper text on larger displays.
     */
    public static BitmapFont createUiFont(int visualSize, int rasterSize) {
        int oversample = 2;
        int resolvedRasterSize = Math.max(visualSize, rasterSize) * oversample;

        String[] assetCandidates = {"fonts/Inter-Regular.ttf", "fonts/Roboto-Regular.ttf", "fonts/NotoSans-Regular.ttf"};
        for (String path : assetCandidates) {
            FileHandle file = Gdx.files.internal(path);
            if (file.exists()) {
                return generateFont(file, resolvedRasterSize, visualSize);
            }
        }
        FileHandle windowsSegoe = Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf");
        if (windowsSegoe.exists()) {
            return generateFont(windowsSegoe, resolvedRasterSize, visualSize);
        }

        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        fallback.setUseIntegerPositions(false);
        return fallback;
    }

    private static BitmapFont generateFont(FileHandle file, int rasterSize, int visualSize) {
        FreeTypeFontGenerator generator = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter parameter = new FreeTypeFontGenerator.FreeTypeFontParameter();
        parameter.size = rasterSize;
        parameter.hinting = FreeTypeFontGenerator.Hinting.AutoMedium;
        parameter.minFilter = TextureFilter.Linear;
        parameter.magFilter = TextureFilter.Linear;
        parameter.genMipMaps = false;
        parameter.characters = FreeTypeFontGenerator.DEFAULT_CHARS;

        BitmapFont font = generator.generateFont(parameter);
        font.getData().setScale((float) visualSize / rasterSize);
        font.setUseIntegerPositions(false);
        generator.dispose();
        return font;
    }
}
