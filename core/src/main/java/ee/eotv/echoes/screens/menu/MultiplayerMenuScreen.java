package ee.eotv.echoes.screens.menu;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Screen;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.viewport.FitViewport;
import ee.eotv.echoes.Main;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import ee.eotv.echoes.screens.gameplay.MultiplayerGameScreen;
import ee.eotv.echoes.ui.theme.UiSkinFactory;

import java.io.IOException;

public class MultiplayerMenuScreen implements Screen {
    private enum Mode { HOST, JOIN }

    private static final float SHELL_WIDTH = 360f;
    private static final Color SUBTLE_TEXT = new Color(0.82f, 0.88f, 0.95f, 1f);

    private final Main game;
    private final Stage stage;

    private Skin skin;
    private NetworkClient client;
    private Player.Role selectedRole = Player.Role.FLASHLIGHT;
    private Mode activeMode = Mode.HOST;
    private boolean isWaiting = false;
    private boolean lobbyReady = false;

    private Label statusLabel;
    private TextButton flashlightButton;
    private TextButton stonesButton;
    private TextButton hostModeButton;
    private TextButton joinModeButton;
    private TextButton createButton;
    private TextButton joinButton;
    private TextButton copyCodeButton;
    private TextButton cancelButton;

    private TextField ipField;
    private TextField hostLobbyField;
    private TextField restoreCodeInputField;
    private TextField joinLobbyField;
    private Label restoreCodeDisplayLabel;

    private Table hostSection;
    private Table joinSection;
    private Table modeContent;
    private String currentRestoreCode = "";
    private int lastMenuFontPx = -1;
    private int lastTitleFontPx = -1;

    public MultiplayerMenuScreen(Main game) {
        this.game = game;
        this.stage = new Stage(new FitViewport(1280, 720));
        Gdx.input.setInputProcessor(stage);
        createMenu();
    }

    private void createMenu() {
        int menuRasterPx = Math.max(34, Math.min(56, Math.round(Gdx.graphics.getHeight() / 24f)));
        int titleRasterPx = Math.max(72, Math.min(112, Math.round(Gdx.graphics.getHeight() / 12f)));
        skin = UiSkinFactory.createMenuSkin(20, menuRasterPx, true);
        UiSkinFactory.addTitleFont(skin, 48, titleRasterPx);
        UiSkinFactory.addDefaultTextFieldStyle(skin, 0.1f, 1f, 10f, 8f);
        lastMenuFontPx = menuRasterPx;
        lastTitleFontPx = titleRasterPx;

        ipField = createField("127.0.0.1", "Server IP");
        hostLobbyField = createField("", "Optional lobby ID");
        restoreCodeInputField = createField("", "Secret code to restore (optional)");
        joinLobbyField = createField("", "Lobby ID or secret code");
        restoreCodeDisplayLabel = new Label("Restore code appears here", new Label.LabelStyle(skin.getFont("default"), Color.WHITE));
        restoreCodeDisplayLabel.setWrap(true);
        restoreCodeDisplayLabel.setAlignment(Align.center);

        flashlightButton = createRoleButton("FLASHLIGHT", Player.Role.FLASHLIGHT);
        stonesButton = createRoleButton("STONES", Player.Role.STONES);
        hostModeButton = createModeButton("HOST", Mode.HOST);
        joinModeButton = createModeButton("JOIN", Mode.JOIN);

        createButton = createActionButton("CREATE LOBBY", new Runnable() {
            @Override
            public void run() {
                startHosting();
            }
        });
        joinButton = createActionButton("JOIN LOBBY", new Runnable() {
            @Override
            public void run() {
                startJoining();
            }
        });
        copyCodeButton = createActionButton("COPY CODE", new Runnable() {
            @Override
            public void run() {
                copyRestoreCode();
            }
        });
        cancelButton = createActionButton("CANCEL", new Runnable() {
            @Override
            public void run() {
                resetConnectionState("Cancelled.");
            }
        });

        Table root = new Table();
        root.setFillParent(true);

        Table shell = new Table();
        shell.setBackground(skin.newDrawable("white", 0.08f, 0.1f, 0.14f, 0.88f));
        shell.pad(24f, 24f, 24f, 24f);
        shell.defaults().pad(6f);

        Table content = new Table();
        content.defaults().pad(6f);

        Label title = new Label("MULTIPLAYER", new Label.LabelStyle(skin.getFont("title"), Color.CYAN));
        Label subtitle = new Label("Host or join a lobby.", new Label.LabelStyle(skin.getFont("default"), SUBTLE_TEXT));
        subtitle.setWrap(true);
        subtitle.setAlignment(Align.center);

        Table roleRow = new Table();
        roleRow.defaults().width(210f).height(46f).pad(4f);
        roleRow.add(flashlightButton);
        roleRow.add(stonesButton);

        Table modeRow = new Table();
        modeRow.defaults().width(160f).height(44f).pad(4f);
        modeRow.add(hostModeButton);
        modeRow.add(joinModeButton);

        hostSection = buildHostSection();
        joinSection = buildJoinSection();
        modeContent = new Table();

        statusLabel = new Label("Create a lobby or join an existing one.", new Label.LabelStyle(skin.getFont("default"), SUBTLE_TEXT));
        statusLabel.setWrap(true);
        statusLabel.setAlignment(Align.center);

        Table footer = new Table();
        footer.defaults().width(140f).height(46f).pad(4f);
        footer.add(cancelButton);
        footer.add(createActionButton("BACK", new Runnable() {
            @Override
            public void run() {
                stopNetwork();
                game.setScreen(new MainMenuScreen(game));
            }
        }));

        content.add(title).padBottom(4f).row();
        content.add(subtitle).width(SHELL_WIDTH).padBottom(10f).row();
        content.add(roleRow).row();
        content.add(ipField).width(SHELL_WIDTH).height(44f).padTop(4f).row();
        content.add(modeRow).padTop(2f).row();
        content.add(modeContent).width(SHELL_WIDTH).padTop(4f).row();
        content.add(statusLabel).width(SHELL_WIDTH).padTop(6f).row();
        content.add(footer).padTop(2f).row();

        ScrollPane scrollPane = new ScrollPane(content, skin);
        scrollPane.setFadeScrollBars(false);
        scrollPane.setScrollingDisabled(true, false);
        scrollPane.setOverscroll(false, false);

        shell.add(scrollPane).width(SHELL_WIDTH + 40f).maxHeight(620f).growY();
        root.add(shell).pad(24f);
        stage.addActor(root);
        stage.setScrollFocus(scrollPane);
        stage.setKeyboardFocus(ipField);

        updateRoleButtonColors();
        updateModeButtonColors();
        refreshModeVisibility();
        updateCopyButtonState();
        setActionButtonsDisabled(false);
    }

    private Table buildHostSection() {
        Table host = new Table();
        host.defaults().pad(5f);

        host.add(hostLobbyField).width(SHELL_WIDTH).height(44f).row();
        host.add(restoreCodeInputField).width(SHELL_WIDTH).height(44f).row();
        host.add(createButton).width(SHELL_WIDTH).height(46f).row();
        host.add(new Label("Current secret code", new Label.LabelStyle(skin.getFont("default"), SUBTLE_TEXT))).padTop(6f).row();
        host.add(buildRestoreCodeBox()).width(SHELL_WIDTH).minHeight(44f).row();
        host.add(copyCodeButton).width(SHELL_WIDTH).height(46f).row();
        return host;
    }

    private Table buildJoinSection() {
        Table join = new Table();
        join.defaults().pad(5f);

        join.add(joinLobbyField).width(SHELL_WIDTH).height(44f).row();
        join.add(joinButton).width(SHELL_WIDTH).height(46f).row();
        return join;
    }

    private TextField createField(String text, String placeholder) {
        TextField field = new TextField(text, skin);
        field.setMessageText(placeholder);
        return field;
    }

    private TextButton createRoleButton(String label, final Player.Role role) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                selectedRole = role;
                updateRoleButtonColors();
            }
        });
        return button;
    }

    private TextButton createModeButton(String label, final Mode mode) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                activeMode = mode;
                updateModeButtonColors();
                refreshModeVisibility();
                setActionButtonsDisabled(isWaiting);
            }
        });
        return button;
    }

    private TextButton createActionButton(String label, final Runnable action) {
        TextButton button = new TextButton(label, skin);
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return button;
    }

    private Table buildRestoreCodeBox() {
        Table box = new Table();
        box.setBackground(skin.newDrawable("white", 0.1f, 0.1f, 0.1f, 1f));
        box.pad(10f, 12f, 10f, 12f);
        box.add(restoreCodeDisplayLabel).width(SHELL_WIDTH - 24f);
        return box;
    }

    private void refreshModeVisibility() {
        modeContent.clearChildren();
        Table activeSection = activeMode == Mode.HOST ? hostSection : joinSection;
        modeContent.add(activeSection).width(SHELL_WIDTH);
    }

    private void startHosting() {
        stopNetwork();
        isWaiting = true;
        lobbyReady = false;
        setRestoreCode(null);
        setActionButtonsDisabled(true);

        client = new NetworkClient();
        try {
            int requestedLobbyId = parseOptionalLobbyId(hostLobbyField);
            String restoreCode = readField(restoreCodeInputField);
            boolean restoreSavedRoom = !restoreCode.isEmpty();

            statusLabel.setText(restoreSavedRoom ? "Restoring saved lobby..." : "Creating lobby...");
            client.connect(ipField.getText().trim());
            client.createLobby(selectedRole, requestedLobbyId, restoreSavedRoom, restoreSavedRoom ? restoreCode : null);
        } catch (IllegalArgumentException e) {
            handleImmediateFailure(e.getMessage());
        } catch (IOException e) {
            handleImmediateFailure("Failed to create lobby: " + e.getMessage());
        }
    }

    private void startJoining() {
        stopNetwork();
        isWaiting = true;
        lobbyReady = false;
        setRestoreCode(null);
        statusLabel.setText("Joining lobby...");
        setActionButtonsDisabled(true);

        client = new NetworkClient();
        try {
            String joinValue = readField(joinLobbyField);
            if (joinValue.isEmpty()) {
                throw new IllegalArgumentException("Lobby ID or secret code is required.");
            }
            Integer lobbyId = tryParsePositiveInt(joinValue);
            client.connect(ipField.getText().trim());
            if (lobbyId != null) {
                client.joinLobby(lobbyId, selectedRole);
            } else {
                client.joinLobby(0, joinValue, selectedRole);
            }
        } catch (IllegalArgumentException e) {
            handleImmediateFailure(e.getMessage());
        } catch (IOException e) {
            handleImmediateFailure("Failed to connect: " + e.getMessage());
        }
    }

    private void handleImmediateFailure(String message) {
        setRestoreCode(null);
        statusLabel.setText(message);
        isWaiting = false;
        setActionButtonsDisabled(false);
    }

    private int parseOptionalLobbyId(TextField field) {
        String raw = readField(field);
        if (raw.isEmpty()) {
            return 0;
        }
        return parsePositiveInt(raw, "Lobby ID must be positive.");
    }

    private int parseRequiredLobbyId(TextField field, String invalidMessage) {
        String raw = readField(field);
        if (raw.isEmpty()) {
            throw new IllegalArgumentException("Lobby ID is required.");
        }
        try {
            return parsePositiveInt(raw, invalidMessage);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(invalidMessage);
        }
    }

    private String readField(TextField field) {
        return field.getText() == null ? "" : field.getText().trim();
    }

    private int parsePositiveInt(String raw, String message) {
        try {
            int value = Integer.parseInt(raw);
            if (value <= 0) {
                throw new IllegalArgumentException(message);
            }
            return value;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(message);
        }
    }

    private Integer tryParsePositiveInt(String raw) {
        try {
            int value = Integer.parseInt(raw);
            return value > 0 ? value : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private void updateRoleButtonColors() {
        Color active = Color.WHITE;
        Color inactive = Color.LIGHT_GRAY;
        flashlightButton.getLabel().setColor(selectedRole == Player.Role.FLASHLIGHT ? active : inactive);
        stonesButton.getLabel().setColor(selectedRole == Player.Role.STONES ? active : inactive);
    }

    private void updateModeButtonColors() {
        Color active = Color.WHITE;
        Color inactive = Color.LIGHT_GRAY;
        hostModeButton.getLabel().setColor(activeMode == Mode.HOST ? active : inactive);
        joinModeButton.getLabel().setColor(activeMode == Mode.JOIN ? active : inactive);
    }

    private void copyRestoreCode() {
        if (currentRestoreCode.isEmpty()) {
            return;
        }
        try {
            Gdx.app.getClipboard().setContents(currentRestoreCode);
            statusLabel.setText("Restore code copied to clipboard.");
        } catch (RuntimeException e) {
            statusLabel.setText("Failed to access clipboard.");
        }
    }

    private void setRestoreCode(String restoreCode) {
        currentRestoreCode = restoreCode == null ? "" : restoreCode;
        restoreCodeDisplayLabel.setText(currentRestoreCode.isEmpty() ? "Restore code appears here" : currentRestoreCode);
        updateCopyButtonState();
    }

    private void updateCopyButtonState() {
        boolean hasCode = !currentRestoreCode.isEmpty();
        copyCodeButton.setDisabled(!hasCode);
        copyCodeButton.setTouchable(hasCode ? Touchable.enabled : Touchable.disabled);
    }

    private void setActionButtonsDisabled(boolean disabled) {
        createButton.setDisabled(disabled);
        joinButton.setDisabled(disabled);
        cancelButton.setDisabled(!disabled);
        cancelButton.setTouchable(disabled ? Touchable.enabled : Touchable.disabled);
    }

    private void resetConnectionState(String message) {
        stopNetwork();
        isWaiting = false;
        lobbyReady = false;
        if (activeMode != Mode.HOST) {
            setRestoreCode(null);
        }
        statusLabel.setText(message);
        setActionButtonsDisabled(false);
    }

    @Override
    public void render(float delta) {
        if (isWaiting && client != null) {
            NetworkClient currentClient = client;
            if (currentClient.isDisconnected()) {
                resetConnectionState("Disconnected from server.");
            } else {
                NetMessages.LobbyJoinedResponse response = currentClient.getLobbyResponse();
                if (response != null && !response.success) {
                    resetConnectionState(response.message == null ? "Lobby request failed." : response.message);
                } else if (response != null && response.success && !lobbyReady) {
                    lobbyReady = true;
                    setActionButtonsDisabled(false);
                    if (response.isHost) {
                        activeMode = Mode.HOST;
                        updateModeButtonColors();
                        refreshModeVisibility();
                        if (response.lobbyId > 0) {
                            hostLobbyField.setText(String.valueOf(response.lobbyId));
                        }
                        if (response.restoreCode != null && !response.restoreCode.trim().isEmpty()) {
                            setRestoreCode(response.restoreCode.trim());
                        }
                    }
                    statusLabel.setText(resolveLobbyStatus(response));
                }

                if (client != null) {
                    NetMessages.StartGame startGame = currentClient.getStartGame();
                    if (startGame != null) {
                        int joinedLobbyId = response == null ? 0 : response.lobbyId;
                        game.setScreen(
                            new MultiplayerGameScreen(game, currentClient, startGame, currentRestoreCode, joinedLobbyId)
                        );
                    }
                }
            }
        }

        Gdx.gl.glClearColor(0.05f, 0.05f, 0.12f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.act(delta);
        stage.draw();
    }

    private String resolveLobbyStatus(NetMessages.LobbyJoinedResponse response) {
        if (response.message != null && !response.message.trim().isEmpty()) {
            return response.message;
        }
        if (response.isHost) {
            return "Lobby " + response.lobbyId + " ready. Share lobby ID, keep secret code private.";
        }
        return "Joined lobby " + response.lobbyId + ". Waiting for host to start...";
    }

    private void stopNetwork() {
        if (client != null) {
            client.stop();
            client = null;
        }
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
        rebuildMenuForResolution();
    }
    @Override public void show() { }
    @Override public void pause() { }
    @Override public void resume() { }
    @Override public void hide() { }

    @Override
    public void dispose() {
        stopNetwork();
        stage.dispose();
        skin.dispose();
    }

    private void rebuildMenuForResolution() {
        int menuRasterPx = Math.max(34, Math.min(56, Math.round(Gdx.graphics.getHeight() / 24f)));
        int titleRasterPx = Math.max(72, Math.min(112, Math.round(Gdx.graphics.getHeight() / 12f)));
        if (menuRasterPx == lastMenuFontPx && titleRasterPx == lastTitleFontPx) {
            return;
        }

        String ip = ipField == null ? "127.0.0.1" : ipField.getText();
        String hostLobby = hostLobbyField == null ? "" : hostLobbyField.getText();
        String restoreInput = restoreCodeInputField == null ? "" : restoreCodeInputField.getText();
        String joinLobby = joinLobbyField == null ? "" : joinLobbyField.getText();
        String status = statusLabel == null ? "Create a lobby or join an existing one." : statusLabel.getText().toString();
        Player.Role role = selectedRole;
        Mode mode = activeMode;
        boolean waiting = isWaiting;
        boolean ready = lobbyReady;
        String restoreCode = currentRestoreCode;

        stage.clear();
        if (skin != null) {
            skin.dispose();
        }
        createMenu();

        selectedRole = role;
        activeMode = mode;
        isWaiting = waiting;
        lobbyReady = ready;
        ipField.setText(ip);
        hostLobbyField.setText(hostLobby);
        restoreCodeInputField.setText(restoreInput);
        joinLobbyField.setText(joinLobby);
        setRestoreCode(restoreCode);
        statusLabel.setText(status);
        updateRoleButtonColors();
        updateModeButtonColors();
        refreshModeVisibility();
        setActionButtonsDisabled(isWaiting);
    }
}
