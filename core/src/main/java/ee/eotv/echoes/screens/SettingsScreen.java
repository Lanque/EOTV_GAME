package ee.eotv.echoes.screens;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.Texture.TextureFilter;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.freetype.FreeTypeFontGenerator;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SettingsManager;
import ee.eotv.echoes.managers.SoundManager;

import java.util.EnumMap;
import java.util.Map;

public class SettingsScreen implements Screen {
    private enum SettingsTab { GENERAL, KEYBINDS }

    private final Main game;
    private final Stage stage;
    private final SoundManager soundManager;
    private final Screen backScreen;
    private Skin skin;

    private float master;
    private float music;
    private float sfx;
    private boolean fullscreen;

    private Label masterValueLabel;
    private Label musicValueLabel;
    private Label sfxValueLabel;
    private Label fullscreenValueLabel;
    private final Map<KeybindManager.Action, Label> keybindValueLabels = new EnumMap<>(KeybindManager.Action.class);
    private KeybindManager.Action waitingRebindAction;

    private SettingsTab activeTab = SettingsTab.GENERAL;
    private Table contentTable;
    private TextButton generalTabBtn;
    private TextButton keybindsTabBtn;

    public SettingsScreen(Main game, SoundManager soundManager) {
        this(game, soundManager, null);
    }

    public SettingsScreen(Main game, SoundManager soundManager, Screen backScreen) {
        this.game = game;
        this.soundManager = soundManager;
        this.backScreen = backScreen;
        this.stage = new Stage(new FitViewport(1280, 720));
        Gdx.input.setInputProcessor(stage);

        master = SettingsManager.getMasterVolume();
        music = SettingsManager.getMusicVolume();
        sfx = SettingsManager.getSfxVolume();
        fullscreen = SettingsManager.isFullscreen();

        createUi();
    }

    private void createUi() {
        skin = createBasicSkin();

        Table root = new Table();
        root.setFillParent(true);

        Label title = new Label("SETTINGS", new Label.LabelStyle(skin.getFont("default"), Color.CYAN));
        title.setFontScale(2.0f);

        generalTabBtn = new TextButton("GENERAL", skin);
        generalTabBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                switchTab(SettingsTab.GENERAL);
            }
        });

        keybindsTabBtn = new TextButton("KEYBINDS", skin);
        keybindsTabBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                switchTab(SettingsTab.KEYBINDS);
            }
        });

        contentTable = new Table();

        TextButton backBtn = new TextButton("BACK", skin);
        backBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                waitingRebindAction = null;
                if (backScreen != null) {
                    game.setScreen(backScreen);
                } else {
                    game.setScreen(new MainMenuScreen(game, soundManager));
                }
            }
        });

        root.add(title).colspan(4).padBottom(20).row();
        root.add(generalTabBtn).width(170).height(42).pad(6);
        root.add(keybindsTabBtn).width(170).height(42).pad(6).colspan(3).row();
        root.add(contentTable).colspan(4).padTop(12).row();
        root.add(backBtn).colspan(4).width(220).height(50).padTop(16);

        stage.addActor(root);
        rebuildContent();
    }

    private void switchTab(SettingsTab newTab) {
        if (activeTab == newTab) return;
        activeTab = newTab;
        waitingRebindAction = null;
        rebuildContent();
    }

    private void rebuildContent() {
        contentTable.clearChildren();
        keybindValueLabels.clear();
        styleTabButtons();

        if (activeTab == SettingsTab.GENERAL) {
            buildGeneralTab();
        } else {
            buildKeybindsTab();
        }
    }

    private void styleTabButtons() {
        Color active = Color.WHITE;
        Color inactive = Color.LIGHT_GRAY;
        generalTabBtn.getLabel().setColor(activeTab == SettingsTab.GENERAL ? active : inactive);
        keybindsTabBtn.getLabel().setColor(activeTab == SettingsTab.KEYBINDS ? active : inactive);
    }

    private void buildGeneralTab() {
        masterValueLabel = new Label(percent(master), skin);
        musicValueLabel = new Label(percent(music), skin);
        sfxValueLabel = new Label(percent(sfx), skin);
        fullscreenValueLabel = new Label(fullscreen ? "ON" : "OFF", skin);

        TextButton masterMinus = new TextButton("-", skin);
        TextButton masterPlus = new TextButton("+", skin);
        masterMinus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                master = clamp01(master - 0.1f);
                SettingsManager.setMasterVolume(master);
                masterValueLabel.setText(percent(master));
                soundManager.refreshVolumes();
            }
        });
        masterPlus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                master = clamp01(master + 0.1f);
                SettingsManager.setMasterVolume(master);
                masterValueLabel.setText(percent(master));
                soundManager.refreshVolumes();
            }
        });

        TextButton musicMinus = new TextButton("-", skin);
        TextButton musicPlus = new TextButton("+", skin);
        musicMinus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                music = clamp01(music - 0.1f);
                SettingsManager.setMusicVolume(music);
                musicValueLabel.setText(percent(music));
                soundManager.refreshVolumes();
            }
        });
        musicPlus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                music = clamp01(music + 0.1f);
                SettingsManager.setMusicVolume(music);
                musicValueLabel.setText(percent(music));
                soundManager.refreshVolumes();
            }
        });

        TextButton sfxMinus = new TextButton("-", skin);
        TextButton sfxPlus = new TextButton("+", skin);
        sfxMinus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                sfx = clamp01(sfx - 0.1f);
                SettingsManager.setSfxVolume(sfx);
                sfxValueLabel.setText(percent(sfx));
                soundManager.refreshVolumes();
            }
        });
        sfxPlus.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                sfx = clamp01(sfx + 0.1f);
                SettingsManager.setSfxVolume(sfx);
                sfxValueLabel.setText(percent(sfx));
                soundManager.refreshVolumes();
            }
        });

        TextButton fullscreenBtn = new TextButton("TOGGLE FULLSCREEN", skin);
        fullscreenBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                fullscreen = !fullscreen;
                SettingsManager.setFullscreen(fullscreen);
                fullscreenValueLabel.setText(fullscreen ? "ON" : "OFF");

                if (fullscreen) {
                    Gdx.graphics.setFullscreenMode(Gdx.graphics.getDisplayMode());
                } else {
                    Gdx.graphics.setWindowedMode(1280, 720);
                }
            }
        });

        contentTable.add(new Label("MASTER", skin)).pad(8);
        contentTable.add(masterMinus).width(50).height(40).pad(8);
        contentTable.add(masterValueLabel).width(80).pad(8);
        contentTable.add(masterPlus).width(50).height(40).pad(8).row();

        contentTable.add(new Label("MUSIC", skin)).pad(8);
        contentTable.add(musicMinus).width(50).height(40).pad(8);
        contentTable.add(musicValueLabel).width(80).pad(8);
        contentTable.add(musicPlus).width(50).height(40).pad(8).row();

        contentTable.add(new Label("SFX", skin)).pad(8);
        contentTable.add(sfxMinus).width(50).height(40).pad(8);
        contentTable.add(sfxValueLabel).width(80).pad(8);
        contentTable.add(sfxPlus).width(50).height(40).pad(8).row();

        contentTable.add(new Label("FULLSCREEN", skin)).padTop(20).pad(8);
        contentTable.add(fullscreenBtn).colspan(2).width(220).height(45).padTop(20).pad(8);
        contentTable.add(fullscreenValueLabel).padTop(20).pad(8).row();
    }

    private void buildKeybindsTab() {
        addKeybindRows(contentTable);

        TextButton resetBindsBtn = new TextButton("RESET KEYBINDS", skin);
        resetBindsBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                KeybindManager.resetToDefaults();
                waitingRebindAction = null;
                refreshKeybindLabels();
            }
        });

        contentTable.add(resetBindsBtn).colspan(4).width(220).height(45).padTop(12).row();
    }

    private void addKeybindRows(Table table) {
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            Label valueLabel = new Label("", skin);
            keybindValueLabels.put(action, valueLabel);

            TextButton rebindBtn = new TextButton("REBIND", skin);
            rebindBtn.addListener(new ClickListener() {
                @Override public void clicked(InputEvent event, float x, float y) {
                    waitingRebindAction = action;
                    refreshKeybindLabels();
                }
            });

            table.add(new Label(action.getLabel(), skin)).pad(6);
            table.add(valueLabel).width(140).pad(6);
            table.add(rebindBtn).width(120).height(38).colspan(2).pad(6).row();
        }

        refreshKeybindLabels();
    }

    private void refreshKeybindLabels() {
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            Label label = keybindValueLabels.get(action);
            if (label == null) continue;
            if (action == waitingRebindAction) {
                label.setText("Press key...");
            } else {
                label.setText(KeybindManager.keyName(KeybindManager.getKey(action)));
            }
        }
    }

    private int findJustPressedKey() {
        for (int key = 0; key <= Input.Keys.MAX_KEYCODE; key++) {
            if (Gdx.input.isKeyJustPressed(key)) return key;
        }
        return -1;
    }

    private Skin createBasicSkin() {
        Skin s = new Skin();

        Pixmap pixmap = new Pixmap(1, 1, Pixmap.Format.RGBA8888);
        pixmap.setColor(1, 1, 1, 1);
        pixmap.fill();
        s.add("white", new Texture(pixmap));
        pixmap.dispose();

        s.add("default", createUiFont(18));

        Label.LabelStyle labelStyle = new Label.LabelStyle(s.getFont("default"), Color.WHITE);
        s.add("default", labelStyle);

        TextButton.TextButtonStyle buttonStyle = new TextButton.TextButtonStyle();
        buttonStyle.up = s.newDrawable("white", 0.2f, 0.2f, 0.2f, 1f);
        buttonStyle.down = s.newDrawable("white", 0.4f, 0.4f, 0.4f, 1f);
        buttonStyle.over = s.newDrawable("white", 0.3f, 0.3f, 0.3f, 1f);
        buttonStyle.font = s.getFont("default");
        s.add("default", buttonStyle);

        return s;
    }

    private BitmapFont createUiFont(int size) {
        int oversample = 2;
        int rasterSize = size * oversample;

        String[] assetCandidates = { "fonts/Inter-Regular.ttf", "fonts/Roboto-Regular.ttf", "fonts/NotoSans-Regular.ttf" };
        for (String path : assetCandidates) {
            if (Gdx.files.internal(path).exists()) return generateFont(Gdx.files.internal(path), rasterSize, size);
        }
        if (Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf").exists()) {
            return generateFont(Gdx.files.absolute("C:/Windows/Fonts/segoeui.ttf"), rasterSize, size);
        }
        BitmapFont fallback = new BitmapFont();
        fallback.getRegion().getTexture().setFilter(TextureFilter.Linear, TextureFilter.Linear);
        fallback.setUseIntegerPositions(false);
        return fallback;
    }

    private BitmapFont generateFont(com.badlogic.gdx.files.FileHandle file, int rasterSize, int visualSize) {
        FreeTypeFontGenerator gen = new FreeTypeFontGenerator(file);
        FreeTypeFontGenerator.FreeTypeFontParameter p = new FreeTypeFontGenerator.FreeTypeFontParameter();
        p.size = rasterSize;
        p.hinting = FreeTypeFontGenerator.Hinting.AutoMedium;
        p.minFilter = TextureFilter.Linear;
        p.magFilter = TextureFilter.Linear;
        p.genMipMaps = false;
        p.characters = FreeTypeFontGenerator.DEFAULT_CHARS;
        BitmapFont font = gen.generateFont(p);
        font.getData().setScale((float) visualSize / rasterSize);
        font.setUseIntegerPositions(false);
        gen.dispose();
        return font;
    }

    private String percent(float v) {
        return Math.round(v * 100f) + "%";
    }

    private float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }

    @Override
    public void render(float delta) {
        if (activeTab == SettingsTab.KEYBINDS && waitingRebindAction != null) {
            int pressed = findJustPressedKey();
            if (pressed >= 0) {
                KeybindManager.setKey(waitingRebindAction, pressed);
                waitingRebindAction = null;
                refreshKeybindLabels();
            }
        }

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.12f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }

    @Override public void resize(int width, int height) { stage.getViewport().update(width, height, true); }
    @Override public void show() {}
    @Override public void pause() {}
    @Override public void resume() {}
    @Override public void hide() {}

    @Override
    public void dispose() {
        stage.dispose();
        skin.dispose();
    }
}
