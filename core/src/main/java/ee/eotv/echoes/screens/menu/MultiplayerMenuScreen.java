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
    private static final Color SUCCESS_TEXT = new Color(0.74f, 0.95f, 0.82f, 1f);
    private static final Color ERROR_TEXT = new Color(0.98f, 0.6f, 0.58f, 1f);
    private static final String DEFAULT_STATUS = "Create a lobby or join an existing one.";

    private final Main game;
    private final Stage stage;

    private Skin skin;
    private NetworkClient client;
    private Player.Role selectedRole = Player.Role.FLASHLIGHT;
    private Mode activeMode = Mode.HOST;
    private boolean isWaiting = false;
    private boolean lobbyReady = false;
    private int currentLobbyId = 0;
    private int currentPlayersConnected = 0;
    private boolean lobbyCanStartGame = false;
    private boolean connectedAsHost = false;
    private String statusMessage = DEFAULT_STATUS;
    private Color statusColor = new Color(SUBTLE_TEXT);
    private NetMessages.LobbyJoinedResponse lastProcessedLobbyResponse;

    private Label statusLabel;
    private Label lobbyMetaLabel;
    private Label occupancyLabel;
    private TextButton flashlightButton;
    private TextButton stonesButton;
    private TextButton hostModeButton;
    private TextButton joinModeButton;
    private TextButton createButton;
    private TextButton joinButton;
    private TextButton copyCodeButton;
    private TextButton startGameButton;
    private TextButton cancelButton;
    private TextButton backButton;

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
        startGameButton = createActionButton("START GAME", new Runnable() {
            @Override
            public void run() {
                if (client == null || !connectedAsHost || !lobbyCanStartGame) {
                    return;
                }
                client.sendStartGameRequest();
                setStatus("Start request sent. Launching match...", SUCCESS_TEXT);
                refreshInteractivity();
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

        statusLabel = new Label(DEFAULT_STATUS, new Label.LabelStyle(skin.getFont("default"), SUBTLE_TEXT));
        statusLabel.setWrap(true);
        statusLabel.setAlignment(Align.center);
        lobbyMetaLabel = new Label("", new Label.LabelStyle(skin.getFont("default"), Color.WHITE));
        lobbyMetaLabel.setWrap(true);
        lobbyMetaLabel.setAlignment(Align.center);
        occupancyLabel = new Label("", new Label.LabelStyle(skin.getFont("default"), SUBTLE_TEXT));
        occupancyLabel.setWrap(true);
        occupancyLabel.setAlignment(Align.center);

        Table lobbySummary = new Table();
        lobbySummary.setBackground(skin.newDrawable("white", 0.07f, 0.09f, 0.12f, 0.9f));
        lobbySummary.pad(10f, 12f, 10f, 12f);
        lobbySummary.defaults().pad(2f);
        lobbySummary.add(lobbyMetaLabel).width(SHELL_WIDTH - 24f).row();
        lobbySummary.add(occupancyLabel).width(SHELL_WIDTH - 24f).row();

        Table footer = new Table();
        footer.defaults().width(140f).height(46f).pad(4f);
        footer.add(cancelButton);
        backButton = createActionButton("BACK", new Runnable() {
            @Override
            public void run() {
                stopNetwork();
                game.setScreen(new MainMenuScreen(game));
            }
        });
        footer.add(backButton);

        content.add(title).padBottom(4f).row();
        content.add(subtitle).width(SHELL_WIDTH).padBottom(10f).row();
        content.add(roleRow).row();
        content.add(ipField).width(SHELL_WIDTH).height(44f).padTop(4f).row();
        content.add(modeRow).padTop(2f).row();
        content.add(modeContent).width(SHELL_WIDTH).padTop(4f).row();
        content.add(lobbySummary).width(SHELL_WIDTH).padTop(4f).row();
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
        applyStatusLabel();
        refreshLobbySummary();
        refreshInteractivity();
    }

    private Table buildHostSection() {
        Table host = new Table();
        host.defaults().pad(5f);

        host.add(hostLobbyField).width(SHELL_WIDTH).height(44f).row();
        host.add(restoreCodeInputField).width(SHELL_WIDTH).height(44f).row();
        host.add(createButton).width(SHELL_WIDTH).height(46f).row();
        host.add(startGameButton).width(SHELL_WIDTH).height(46f).row();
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
                refreshLobbySummary();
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
                refreshLobbySummary();
                refreshInteractivity();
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
        currentLobbyId = 0;
        currentPlayersConnected = 0;
        lobbyCanStartGame = false;
        connectedAsHost = false;
        lastProcessedLobbyResponse = null;
        setRestoreCode(null);
        setStatus("Creating lobby...", SUBTLE_TEXT);
        refreshLobbySummary();
        refreshInteractivity();

        client = new NetworkClient();
        try {
            int requestedLobbyId = parseOptionalLobbyId(hostLobbyField);
            String restoreCode = readField(restoreCodeInputField);
            boolean restoreSavedRoom = !restoreCode.isEmpty();
            setStatus(restoreSavedRoom ? "Restoring saved lobby..." : "Creating lobby...", SUBTLE_TEXT);
            refreshLobbySummary();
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
        currentLobbyId = 0;
        currentPlayersConnected = 0;
        lobbyCanStartGame = false;
        connectedAsHost = false;
        lastProcessedLobbyResponse = null;
        setRestoreCode(null);
        setStatus("Joining lobby...", SUBTLE_TEXT);
        refreshLobbySummary();
        refreshInteractivity();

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
        isWaiting = false;
        lobbyReady = false;
        currentLobbyId = 0;
        currentPlayersConnected = 0;
        lobbyCanStartGame = false;
        connectedAsHost = false;
        lastProcessedLobbyResponse = null;
        setStatus(message, ERROR_TEXT);
        refreshLobbySummary();
        refreshInteractivity();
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
        Color disabled = new Color(0.52f, 0.56f, 0.62f, 0.95f);
        Color active = Color.WHITE;
        Color inactive = Color.LIGHT_GRAY;
        flashlightButton.getLabel().setColor(flashlightButton.isDisabled()
            ? disabled
            : (selectedRole == Player.Role.FLASHLIGHT ? active : inactive));
        stonesButton.getLabel().setColor(stonesButton.isDisabled()
            ? disabled
            : (selectedRole == Player.Role.STONES ? active : inactive));
    }

    private void updateModeButtonColors() {
        Color disabled = new Color(0.52f, 0.56f, 0.62f, 0.95f);
        Color active = Color.WHITE;
        Color inactive = Color.LIGHT_GRAY;
        hostModeButton.getLabel().setColor(hostModeButton.isDisabled()
            ? disabled
            : (activeMode == Mode.HOST ? active : inactive));
        joinModeButton.getLabel().setColor(joinModeButton.isDisabled()
            ? disabled
            : (activeMode == Mode.JOIN ? active : inactive));
    }

    private void copyRestoreCode() {
        if (currentRestoreCode.isEmpty()) {
            return;
        }
        try {
            Gdx.app.getClipboard().setContents(currentRestoreCode);
            setStatus("Restore code copied to clipboard.", SUCCESS_TEXT);
        } catch (RuntimeException e) {
            setStatus("Failed to access clipboard.", ERROR_TEXT);
        }
    }

    private void setRestoreCode(String restoreCode) {
        currentRestoreCode = restoreCode == null ? "" : restoreCode;
        restoreCodeDisplayLabel.setText(currentRestoreCode.isEmpty() ? "Restore code appears here" : currentRestoreCode);
        updateCopyButtonState();
    }

    private void updateCopyButtonState() {
        boolean hasCode = !currentRestoreCode.isEmpty() && lobbyReady && connectedAsHost;
        setButtonEnabled(copyCodeButton, hasCode);
    }

    private void resetConnectionState(String message) {
        stopNetwork();
        isWaiting = false;
        lobbyReady = false;
        currentLobbyId = 0;
        currentPlayersConnected = 0;
        lobbyCanStartGame = false;
        connectedAsHost = false;
        lastProcessedLobbyResponse = null;
        setRestoreCode(null);
        setStatus(message, ERROR_TEXT);
        refreshLobbySummary();
        refreshInteractivity();
    }

    @Override
    public void render(float delta) {
        if (client != null) {
            NetworkClient currentClient = client;
            if (currentClient.isDisconnected()) {
                resetConnectionState("Disconnected from server.");
            } else {
                NetMessages.LobbyJoinedResponse response = currentClient.getLobbyResponse();
                if (response != null && response != lastProcessedLobbyResponse) {
                    lastProcessedLobbyResponse = response;
                    if (!response.success) {
                        resetConnectionState(response.message == null ? "Lobby request failed." : response.message);
                    } else {
                        lobbyReady = true;
                        isWaiting = false;
                        currentLobbyId = response.lobbyId;
                        currentPlayersConnected = response.playersConnected;
                        lobbyCanStartGame = response.canStartGame;
                        connectedAsHost = response.isHost;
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
                        setStatus(resolveLobbyStatus(response), response.canStartGame ? SUCCESS_TEXT : SUBTLE_TEXT);
                        refreshLobbySummary();
                        refreshInteractivity();
                    }
                }
            }

            if (client != null) {
                NetMessages.StartGame startGame = currentClient.getStartGame();
                if (startGame != null) {
                    int joinedLobbyId = currentLobbyId;
                    game.setScreen(
                        new MultiplayerGameScreen(game, currentClient, startGame, currentRestoreCode, joinedLobbyId)
                    );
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
        if (response.canStartGame && response.isHost) {
            return "Both players connected. Press START GAME when ready.";
        }
        if (response.playersConnected >= 2) {
            return response.isHost
                ? "Both players connected."
                : "Connected to host. Waiting for host to start...";
        }
        if (response.isHost) {
            return "Waiting for second player...";
        }
        return "Waiting for host...";
    }

    private void refreshLobbySummary() {
        if (!lobbyReady || currentLobbyId <= 0) {
            if (isWaiting) {
                if (activeMode == Mode.HOST) {
                    lobbyMetaLabel.setText("Creating lobby as " + formatRole(selectedRole));
                    occupancyLabel.setText("Connecting to server and reserving a lobby...");
                } else {
                    lobbyMetaLabel.setText("Joining as " + formatRole(selectedRole));
                    occupancyLabel.setText("Connecting to server and resolving lobby...");
                }
            } else {
                if (activeMode == Mode.HOST) {
                    lobbyMetaLabel.setText("You will host as " + formatRole(selectedRole));
                    occupancyLabel.setText("Create a lobby, then share the lobby ID with the second player.");
                } else {
                    lobbyMetaLabel.setText("You will join as " + formatRole(selectedRole));
                    occupancyLabel.setText("Enter a lobby ID or secret code from the host.");
                }
            }
            return;
        }

        lobbyMetaLabel.setText("Lobby ID: " + currentLobbyId + "  •  " + (connectedAsHost ? "HOST" : "GUEST"));
        if (connectedAsHost) {
            occupancyLabel.setText(currentPlayersConnected + "/2 connected  •  "
                + (lobbyCanStartGame ? "Press START GAME when ready." : "Waiting for second player..."));
        } else {
            occupancyLabel.setText(currentPlayersConnected + "/2 connected  •  Waiting for host to start...");
        }
    }

    private String formatRole(Player.Role role) {
        return role == Player.Role.STONES ? "STONES" : "FLASHLIGHT";
    }

    private void refreshInteractivity() {
        boolean lockInputs = isWaiting || lobbyReady;
        boolean hostModeActive = activeMode == Mode.HOST;
        boolean joinModeActive = activeMode == Mode.JOIN;

        setButtonEnabled(createButton, !lockInputs && hostModeActive);
        setButtonEnabled(joinButton, !lockInputs && joinModeActive);
        setButtonEnabled(startGameButton, connectedAsHost && lobbyReady && lobbyCanStartGame);
        setButtonEnabled(cancelButton, lockInputs);
        setButtonEnabled(backButton, !isWaiting);
        setButtonEnabled(hostModeButton, !lockInputs);
        setButtonEnabled(joinModeButton, !lockInputs);
        setButtonEnabled(flashlightButton, !lockInputs);
        setButtonEnabled(stonesButton, !lockInputs);
        updateModeButtonColors();
        updateRoleButtonColors();

        setFieldEnabled(ipField, !lockInputs);
        setFieldEnabled(hostLobbyField, !lockInputs && hostModeActive);
        setFieldEnabled(restoreCodeInputField, !lockInputs && hostModeActive);
        setFieldEnabled(joinLobbyField, !lockInputs && joinModeActive);
        updateCopyButtonState();
    }

    private void setButtonEnabled(TextButton button, boolean enabled) {
        if (button == null) {
            return;
        }
        button.setDisabled(!enabled);
        button.setTouchable(enabled ? Touchable.enabled : Touchable.disabled);
    }

    private void setFieldEnabled(TextField field, boolean enabled) {
        if (field == null) {
            return;
        }
        field.setDisabled(!enabled);
        field.setTouchable(enabled ? Touchable.enabled : Touchable.disabled);
    }

    private void setStatus(String message, Color color) {
        statusMessage = message == null || message.trim().isEmpty() ? DEFAULT_STATUS : message;
        statusColor = new Color(color == null ? SUBTLE_TEXT : color);
        applyStatusLabel();
    }

    private void applyStatusLabel() {
        if (statusLabel == null) {
            return;
        }
        statusLabel.setText(statusMessage);
        statusLabel.setColor(statusColor);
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
        String status = statusMessage;
        Player.Role role = selectedRole;
        Mode mode = activeMode;
        boolean waiting = isWaiting;
        boolean ready = lobbyReady;
        String restoreCode = currentRestoreCode;
        int lobbyId = currentLobbyId;
        int playersConnected = currentPlayersConnected;
        boolean canStartGame = lobbyCanStartGame;
        boolean host = connectedAsHost;
        Color savedStatusColor = new Color(statusColor);

        stage.clear();
        if (skin != null) {
            skin.dispose();
        }
        createMenu();

        selectedRole = role;
        activeMode = mode;
        isWaiting = waiting;
        lobbyReady = ready;
        currentLobbyId = lobbyId;
        currentPlayersConnected = playersConnected;
        lobbyCanStartGame = canStartGame;
        connectedAsHost = host;
        ipField.setText(ip);
        hostLobbyField.setText(hostLobby);
        restoreCodeInputField.setText(restoreInput);
        joinLobbyField.setText(joinLobby);
        setRestoreCode(restoreCode);
        statusMessage = status;
        statusColor = savedStatusColor;
        applyStatusLabel();
        updateRoleButtonColors();
        updateModeButtonColors();
        refreshModeVisibility();
        refreshLobbySummary();
        refreshInteractivity();
    }
}
