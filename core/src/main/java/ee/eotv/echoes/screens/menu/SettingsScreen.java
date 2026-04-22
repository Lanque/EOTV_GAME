package ee.eotv.echoes.screens.menu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.managers.DisplayModeManager;
import ee.eotv.echoes.managers.KeybindManager;
import ee.eotv.echoes.managers.SettingsManager;
import ee.eotv.echoes.managers.SoundManager;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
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
    private boolean autoRecordReplays;

    private Label masterValueLabel;
    private Label musicValueLabel;
    private Label sfxValueLabel;
    private Label fullscreenValueLabel;
    private Label autoRecordValueLabel;
    private Label keybindConflictLabel;
    private final Map<KeybindManager.Action, Label> keybindNameLabels = new EnumMap<>(KeybindManager.Action.class);
    private final Map<KeybindManager.Action, Label> keybindValueLabels = new EnumMap<>(KeybindManager.Action.class);
    private KeybindManager.Action waitingRebindAction;
    private String keybindStatusMessage;

    private SettingsTab activeTab = SettingsTab.GENERAL;
    private Table contentTable;
    private ScrollPane contentScrollPane;
    private Table actionBarTable;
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
        autoRecordReplays = SettingsManager.isAutoRecordReplays();

        createUi();
    }

    private void createUi() {
        skin = UiSkinFactory.createOverlaySkin(18, true);
        UiSkinFactory.addTitleFont(skin, 44);

        Table root = new Table();
        root.setFillParent(true);

        Label title = new Label("SETTINGS", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));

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
        contentTable.top();
        contentScrollPane = new ScrollPane(contentTable, skin);
        contentScrollPane.setFadeScrollBars(false);
        contentScrollPane.setScrollingDisabled(true, false);
        contentScrollPane.setOverscroll(false, false);
        actionBarTable = new Table();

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

        root.add(title).colspan(4).padBottom(12).row();
        root.add(generalTabBtn).width(170).height(42).pad(6);
        root.add(keybindsTabBtn).width(170).height(42).pad(6).colspan(3).row();
        root.add(contentScrollPane).colspan(4).width(760).height(360).padTop(10).row();
        root.add(actionBarTable).colspan(4).padTop(8).row();
        root.add(backBtn).colspan(4).width(220).height(50).padTop(12);

        stage.addActor(root);
        stage.setScrollFocus(contentScrollPane);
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
        actionBarTable.clearChildren();
        keybindNameLabels.clear();
        keybindValueLabels.clear();
        styleTabButtons();

        if (activeTab == SettingsTab.GENERAL) {
            buildGeneralTab();
        } else {
            buildKeybindsTab();
        }
        contentScrollPane.layout();
        contentScrollPane.setScrollPercentY(0f);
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
        autoRecordValueLabel = new Label(autoRecordReplays ? "ON" : "OFF", skin);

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
                DisplayModeManager.applyFullscreen(fullscreen);
            }
        });

        TextButton autoRecordBtn = new TextButton("TOGGLE AUTO-RECORD", skin);
        autoRecordBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                autoRecordReplays = !autoRecordReplays;
                SettingsManager.setAutoRecordReplays(autoRecordReplays);
                autoRecordValueLabel.setText(autoRecordReplays ? "ON" : "OFF");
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

        contentTable.add(new Label("AUTO-RECORD REPLAYS", skin)).pad(8);
        contentTable.add(autoRecordBtn).colspan(2).width(220).height(45).pad(8);
        contentTable.add(autoRecordValueLabel).pad(8).row();
    }

    private void buildKeybindsTab() {
        addKeybindRows(contentTable);
        keybindConflictLabel = new Label("", skin);
        keybindConflictLabel.setColor(0.96f, 0.48f, 0.42f, 1f);

        TextButton resetBindsBtn = new TextButton("RESET KEYBINDS", skin);
        resetBindsBtn.addListener(new ClickListener() {
            @Override public void clicked(InputEvent event, float x, float y) {
                KeybindManager.resetToDefaults();
                waitingRebindAction = null;
                keybindStatusMessage = null;
                refreshKeybindLabels();
            }
        });

        actionBarTable.add(keybindConflictLabel).width(500).padRight(12);
        actionBarTable.add(resetBindsBtn).width(220).height(45);
        refreshKeybindLabels();
    }

    private void addKeybindRows(Table table) {
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            Label nameLabel = new Label(action.getLabel(), skin);
            Label valueLabel = new Label("", skin);
            keybindNameLabels.put(action, nameLabel);
            keybindValueLabels.put(action, valueLabel);

            TextButton rebindBtn = new TextButton("REBIND", skin);
            rebindBtn.addListener(new ClickListener() {
                @Override public void clicked(InputEvent event, float x, float y) {
                    waitingRebindAction = action;
                    refreshKeybindLabels();
                }
            });

            table.add(nameLabel).pad(6);
            table.add(valueLabel).width(140).pad(6);
            table.add(rebindBtn).width(120).height(38).colspan(2).pad(6).row();
        }
    }

    private void refreshKeybindLabels() {
        Map<KeybindManager.Action, Boolean> conflicts = detectConflicts();
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            Label nameLabel = keybindNameLabels.get(action);
            Label label = keybindValueLabels.get(action);
            if (label == null) continue;
            if (action == waitingRebindAction) {
                label.setText("Press key...");
            } else {
                label.setText(KeybindManager.keyName(KeybindManager.getKey(action)));
            }
            boolean conflicted = conflicts.getOrDefault(action, false);
            if (nameLabel != null) {
                nameLabel.setColor(conflicted ? new Color(1f, 0.72f, 0.44f, 1f) : Color.WHITE);
            }
            label.setColor(conflicted ? new Color(1f, 0.72f, 0.44f, 1f) : Color.WHITE);
        }
        if (keybindConflictLabel != null) {
            String warning = keybindStatusMessage != null ? keybindStatusMessage : buildConflictWarning(conflicts);
            keybindConflictLabel.setText(warning == null ? "" : warning);
            keybindConflictLabel.setVisible(warning != null);
            keybindConflictLabel.setColor(keybindStatusMessage != null
                ? new Color(0.96f, 0.48f, 0.42f, 1f)
                : new Color(0.96f, 0.48f, 0.42f, 1f));
        }
    }

    private Map<KeybindManager.Action, Boolean> detectConflicts() {
        Map<Integer, List<KeybindManager.Action>> grouped = new LinkedHashMap<>();
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            int key = KeybindManager.getKey(action);
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(action);
        }
        Map<KeybindManager.Action, Boolean> conflicts = new EnumMap<>(KeybindManager.Action.class);
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            conflicts.put(action, false);
        }
        for (List<KeybindManager.Action> actions : grouped.values()) {
            if (actions.size() < 2) {
                continue;
            }
            for (KeybindManager.Action action : actions) {
                conflicts.put(action, true);
            }
        }
        return conflicts;
    }

    private String buildConflictWarning(Map<KeybindManager.Action, Boolean> conflicts) {
        List<String> conflictedNames = new ArrayList<>();
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            if (conflicts.getOrDefault(action, false)) {
                conflictedNames.add(action.getLabel());
            }
        }
        if (conflictedNames.isEmpty()) {
            return null;
        }
        return "Conflicting keybinds: " + String.join(", ", conflictedNames);
    }

    private int findJustPressedKey() {
        for (int key = 0; key <= Input.Keys.MAX_KEYCODE; key++) {
            if (Gdx.input.isKeyJustPressed(key)) return key;
        }
        return -1;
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
                KeybindManager.Action conflictAction = findConflictingAction(waitingRebindAction, pressed);
                if (conflictAction != null) {
                    keybindStatusMessage = KeybindManager.keyName(pressed) + " is already bound to " + conflictAction.getLabel();
                } else {
                    KeybindManager.setKey(waitingRebindAction, pressed);
                    keybindStatusMessage = null;
                    waitingRebindAction = null;
                }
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

    private KeybindManager.Action findConflictingAction(KeybindManager.Action targetAction, int keycode) {
        for (KeybindManager.Action action : KeybindManager.Action.values()) {
            if (action == targetAction) {
                continue;
            }
            if (KeybindManager.getKey(action) == keycode) {
                return action;
            }
        }
        return null;
    }
}
