package ee.eotv.echoes.server;

import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.NetworkClient;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class DedicatedServerIntegrationTest {
    private static final int ROOM_ID = 777;
    private static final Path LEGACY_SAVE_FILE = Paths.get("server-saves", "room-" + ROOM_ID + ".json");

    private HeadlessApplication application;

    @Before
    public void setUp() throws Exception {
        deleteTestSaveFiles();
        HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        config.updatesPerSecond = 60;
        application = new HeadlessApplication(new DedicatedServer(), config);
        Thread.sleep(500L);
    }

    @After
    public void tearDown() throws Exception {
        if (application != null) {
            application.exit();
            application = null;
            Thread.sleep(300L);
        }
        deleteTestSaveFiles();
    }

    @Test
    public void protectedSaveRequiresRestoreCode() throws Exception {
        NetworkClient host = new NetworkClient();
        NetworkClient wrongRestore = new NetworkClient();
        NetworkClient correctRestore = new NetworkClient();
        NetworkClient freshCreate = new NetworkClient();
        try {
            host.connect("127.0.0.1");
            host.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);

            NetMessages.LobbyJoinedResponse created = waitForLobbyResponse(host);
            assertTrue(created.success);
            assertNotNull(created.restoreCode);
            assertFalse(created.restoreCode.trim().isEmpty());

            host.sendSaveRoomRequest();
            NetMessages.RoomPersistenceResponse saveResponse = waitForPersistenceResponse(host);
            assertTrue(saveResponse.success);
            Path savePath = getHashSavePath(created.restoreCode);
            assertTrue(Files.exists(savePath));

            host.stop();
            Thread.sleep(300L);

            freshCreate.connect("127.0.0.1");
            freshCreate.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);
            NetMessages.LobbyJoinedResponse freshCreateResponse = waitForLobbyResponse(freshCreate);
            assertTrue(freshCreateResponse.success);
            assertNotNull(freshCreateResponse.restoreCode);
            assertFalse(created.restoreCode.trim().equals(freshCreateResponse.restoreCode.trim()));
            freshCreate.stop();
            Thread.sleep(300L);

            wrongRestore.connect("127.0.0.1");
            wrongRestore.createLobby(Player.Role.FLASHLIGHT, 0, true, "WRNG-CODE");
            NetMessages.LobbyJoinedResponse wrongRestoreResponse = waitForLobbyResponse(wrongRestore);
            assertFalse(wrongRestoreResponse.success);

            correctRestore.connect("127.0.0.1");
            correctRestore.createLobby(Player.Role.FLASHLIGHT, 0, true, created.restoreCode);
            NetMessages.LobbyJoinedResponse restored = waitForLobbyResponse(correctRestore);
            assertTrue(restored.success);
            assertEqualsTrimmed(created.restoreCode, restored.restoreCode);
        } finally {
            host.stop();
            wrongRestore.stop();
            correctRestore.stop();
            freshCreate.stop();
        }
    }

    @Test
    public void activeLobbyCanBeJoinedBySecretCode() throws Exception {
        NetworkClient host = new NetworkClient();
        NetworkClient guest = new NetworkClient();
        try {
            host.connect("127.0.0.1");
            host.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);

            NetMessages.LobbyJoinedResponse created = waitForLobbyResponse(host);
            assertTrue(created.success);
            assertNotNull(created.restoreCode);

            guest.connect("127.0.0.1");
            guest.joinLobby(0, created.restoreCode, Player.Role.STONES);

            NetMessages.LobbyJoinedResponse joined = waitForLobbyResponse(guest);
            assertTrue(joined.success);
            assertEquals(ROOM_ID, joined.lobbyId);
        } finally {
            host.stop();
            guest.stop();
        }
    }

    @Test
    public void remainingGuestCanManageSaveAfterHostDisconnects() throws Exception {
        NetworkClient host = new NetworkClient();
        NetworkClient guest = new NetworkClient();
        try {
            host.connect("127.0.0.1");
            host.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);

            NetMessages.LobbyJoinedResponse created = waitForLobbyResponse(host);
            assertTrue(created.success);
            assertNotNull(created.restoreCode);

            guest.connect("127.0.0.1");
            guest.joinLobby(ROOM_ID, Player.Role.STONES);
            NetMessages.LobbyJoinedResponse joined = waitForLobbyResponse(guest);
            assertTrue(joined.success);

            host.stop();
            Thread.sleep(300L);

            guest.sendSaveRoomRequest();
            NetMessages.RoomPersistenceResponse saveResponse = waitForPersistenceResponse(guest);
            assertTrue(saveResponse.success);
            assertTrue(Files.exists(getHashSavePath(created.restoreCode)));

            guest.sendLoadRoomRequest();
            NetMessages.RoomPersistenceResponse loadResponse = waitForPersistenceResponse(guest);
            assertTrue(loadResponse.success);

            guest.sendDeleteRoomSaveRequest();
            NetMessages.RoomPersistenceResponse deleteResponse = waitForPersistenceResponse(guest);
            assertTrue(deleteResponse.success);
        } finally {
            host.stop();
            guest.stop();
        }
    }

    @Test
    public void rejoiningFlashlightDoesNotCreateTwoFlashlights() throws Exception {
        NetworkClient host = new NetworkClient();
        NetworkClient guest = new NetworkClient();
        NetworkClient rejoinedHost = new NetworkClient();
        try {
            host.connect("127.0.0.1");
            host.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);
            NetMessages.LobbyJoinedResponse created = waitForLobbyResponse(host);
            assertTrue(created.success);

            guest.connect("127.0.0.1");
            guest.joinLobby(ROOM_ID, Player.Role.STONES);
            NetMessages.LobbyJoinedResponse joined = waitForLobbyResponse(guest);
            assertTrue(joined.success);
            host.sendStartGameRequest();
            waitForStartGame(host);
            waitForStartGame(guest);

            host.stop();
            Thread.sleep(300L);

            NetMessages.WorldState soloState = waitForWorldState(guest, state -> {
                NetMessages.PlayerState hostState = findPlayerState(state, 1);
                NetMessages.PlayerState guestState = findPlayerState(state, 2);
                return hostState == null && guestState != null && guestState.role == NetMessages.Role.STONES;
            });
            assertNotNull(soloState);

            rejoinedHost.connect("127.0.0.1");
            rejoinedHost.joinLobby(ROOM_ID, Player.Role.FLASHLIGHT);
            NetMessages.LobbyJoinedResponse rejoined = waitForLobbyResponse(rejoinedHost);
            assertTrue(rejoined.success);
            NetMessages.StartGame restarted = waitForStartGame(rejoinedHost);
            assertEquals(1, restarted.playerId);
            assertEquals(NetMessages.Role.FLASHLIGHT, restarted.role);

            NetMessages.WorldState reunitedState = waitForWorldState(guest, state -> {
                NetMessages.PlayerState hostState = findPlayerState(state, 1);
                NetMessages.PlayerState guestState = findPlayerState(state, 2);
                return hostState != null
                    && guestState != null
                    && hostState.role == NetMessages.Role.FLASHLIGHT
                    && guestState.role == NetMessages.Role.STONES;
            });
            assertNotNull(reunitedState);
        } finally {
            host.stop();
            guest.stop();
            rejoinedHost.stop();
        }
    }

    @Test
    public void soloPlayerCanSwitchRoleWithoutCreatingNewLobby() throws Exception {
        NetworkClient host = new NetworkClient();
        NetworkClient guest = new NetworkClient();
        try {
            host.connect("127.0.0.1");
            host.createLobby(Player.Role.FLASHLIGHT, ROOM_ID, false, null);
            NetMessages.LobbyJoinedResponse created = waitForLobbyResponse(host);
            assertTrue(created.success);

            guest.connect("127.0.0.1");
            guest.joinLobby(ROOM_ID, Player.Role.STONES);
            NetMessages.LobbyJoinedResponse joined = waitForLobbyResponse(guest);
            assertTrue(joined.success);
            host.sendStartGameRequest();
            waitForStartGame(host);
            waitForStartGame(guest);

            host.stop();
            Thread.sleep(300L);

            waitForWorldState(guest, state -> {
                NetMessages.PlayerState guestState = findPlayerState(state, 2);
                return findPlayerState(state, 1) == null
                    && guestState != null
                    && guestState.role == NetMessages.Role.STONES;
            });

            guest.sendSwitchRoleRequest(Player.Role.FLASHLIGHT);
            NetMessages.WorldState switchedState = waitForWorldState(guest, state -> {
                NetMessages.PlayerState guestState = findPlayerState(state, 2);
                return guestState != null && guestState.role == NetMessages.Role.FLASHLIGHT;
            });
            assertNotNull(switchedState);
        } finally {
            host.stop();
            guest.stop();
        }
    }

    private static NetMessages.LobbyJoinedResponse waitForLobbyResponse(NetworkClient client) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            NetMessages.LobbyJoinedResponse response = client.getLobbyResponse();
            if (response != null) {
                return response;
            }
            if (client.isDisconnected()) {
                throw new IOException("Client disconnected before lobby response.");
            }
            Thread.sleep(50L);
        }
        throw new IOException("Timed out waiting for lobby response.");
    }

    private static NetMessages.RoomPersistenceResponse waitForPersistenceResponse(NetworkClient client) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            NetMessages.RoomPersistenceResponse response = client.getPersistenceResponses().poll();
            if (response != null) {
                return response;
            }
            if (client.isDisconnected()) {
                throw new IOException("Client disconnected before persistence response.");
            }
            Thread.sleep(50L);
        }
        throw new IOException("Timed out waiting for persistence response.");
    }

    private static NetMessages.StartGame waitForStartGame(NetworkClient client) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            NetMessages.StartGame startGame = client.getStartGame();
            if (startGame != null) {
                return startGame;
            }
            if (client.isDisconnected()) {
                throw new IOException("Client disconnected before start game.");
            }
            Thread.sleep(50L);
        }
        throw new IOException("Timed out waiting for start game.");
    }

    private static NetMessages.WorldState waitForWorldState(NetworkClient client,
                                                            Predicate<NetMessages.WorldState> predicate) throws Exception {
        long deadline = System.currentTimeMillis() + 5000L;
        while (System.currentTimeMillis() < deadline) {
            NetMessages.WorldState state = client.getLatestWorldState();
            if (state != null && predicate.test(state)) {
                return state;
            }
            if (client.isDisconnected()) {
                throw new IOException("Client disconnected before world state.");
            }
            Thread.sleep(50L);
        }
        throw new IOException("Timed out waiting for world state.");
    }

    private static NetMessages.PlayerState findPlayerState(NetMessages.WorldState state, int playerId) {
        if (state == null || state.players == null) {
            return null;
        }
        for (NetMessages.PlayerState playerState : state.players) {
            if (playerState != null && playerState.id == playerId) {
                return playerState;
            }
        }
        return null;
    }

    private static void assertEqualsTrimmed(String expected, String actual) {
        assertNotNull(actual);
        assertTrue(expected.trim().equals(actual.trim()));
    }

    private static Path getHashSavePath(String restoreCode) {
        return Paths.get("server-saves", "save-" + hashRestoreCode(restoreCode) + ".json");
    }

    private static String hashRestoreCode(String restoreCode) {
        String normalized = restoreCode == null ? "" : restoreCode.replaceAll("[^A-Za-z0-9]", "").toUpperCase(Locale.ROOT);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(normalized.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte value : hash) {
                hex.append(String.format(Locale.ROOT, "%02x", value));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void deleteTestSaveFiles() throws IOException {
        Files.deleteIfExists(LEGACY_SAVE_FILE);
        Path saveDirectory = Paths.get("server-saves");
        if (!Files.isDirectory(saveDirectory)) {
            return;
        }
        try (Stream<Path> paths = Files.list(saveDirectory)) {
            paths
                .filter(path -> path.getFileName().toString().startsWith("save-"))
                .forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException e) {
                        throw new RuntimeException(e);
                    }
                });
        } catch (RuntimeException e) {
            if (e.getCause() instanceof IOException) {
                throw (IOException) e.getCause();
            }
            throw e;
        }
    }
}
