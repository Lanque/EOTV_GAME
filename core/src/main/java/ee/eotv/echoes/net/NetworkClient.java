package ee.eotv.echoes.net;

import com.esotericsoftware.kryonet.Client;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import ee.eotv.echoes.entities.Player;

import java.io.IOException;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

public class NetworkClient {
    private final Client client = new Client();
    private volatile NetMessages.JoinResponse joinResponse;
    private volatile NetMessages.LobbyJoinedResponse lobbyResponse;
    private volatile NetMessages.StartGame startGame;
    private volatile NetMessages.WorldState latestWorldState;
    private final Queue<NetMessages.RoomPersistenceResponse> persistenceResponses = new ConcurrentLinkedQueue<>();
    private final Queue<NetMessages.EchoEvent> echoEvents = new ConcurrentLinkedQueue<>();
    private final Queue<NetMessages.StoneFlightEvent> stoneFlightEvents = new ConcurrentLinkedQueue<>();
    private final Queue<NetMessages.SoundEvent> soundEvents = new ConcurrentLinkedQueue<>();
    private volatile boolean disconnected = false;

    public void connect(String host) throws IOException {
        disconnected = false;
        joinResponse = null;
        lobbyResponse = null;
        startGame = null;
        latestWorldState = null;
        persistenceResponses.clear();
        echoEvents.clear();
        stoneFlightEvents.clear();
        soundEvents.clear();
        Network.register(client.getKryo());
        client.start();
        client.addListener(new Listener() {
            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof NetMessages.JoinResponse) {
                    joinResponse = (NetMessages.JoinResponse) object;
                } else if (object instanceof NetMessages.LobbyJoinedResponse) {
                    lobbyResponse = (NetMessages.LobbyJoinedResponse) object;
                } else if (object instanceof NetMessages.StartGame) {
                    startGame = (NetMessages.StartGame) object;
                } else if (object instanceof NetMessages.WorldState) {
                    latestWorldState = (NetMessages.WorldState) object;
                } else if (object instanceof NetMessages.RoomPersistenceResponse) {
                    persistenceResponses.add((NetMessages.RoomPersistenceResponse) object);
                } else if (object instanceof NetMessages.EchoEvent) {
                    echoEvents.add((NetMessages.EchoEvent) object);
                } else if (object instanceof NetMessages.StoneFlightEvent) {
                    stoneFlightEvents.add((NetMessages.StoneFlightEvent) object);
                } else if (object instanceof NetMessages.SoundEvent) {
                    soundEvents.add((NetMessages.SoundEvent) object);
                }
            }
            @Override
            public void disconnected(Connection connection) {
                disconnected = true;
            }
        });
        client.connect(5000, host, Network.TCP_PORT, Network.UDP_PORT);
    }

    public NetMessages.JoinResponse getJoinResponse() {
        return joinResponse;
    }

    public NetMessages.LobbyJoinedResponse getLobbyResponse() {
        return lobbyResponse;
    }

    public NetMessages.StartGame getStartGame() {
        return startGame;
    }

    public NetMessages.WorldState getLatestWorldState() {
        return latestWorldState;
    }

    public Queue<NetMessages.EchoEvent> getEchoEvents() {
        return echoEvents;
    }

    public Queue<NetMessages.StoneFlightEvent> getStoneFlightEvents() {
        return stoneFlightEvents;
    }

    public Queue<NetMessages.SoundEvent> getSoundEvents() {
        return soundEvents;
    }

    public Queue<NetMessages.RoomPersistenceResponse> getPersistenceResponses() {
        return persistenceResponses;
    }

    public boolean isDisconnected() {
        return disconnected;
    }

    public void createLobby(Player.Role preferredRole) {
        createLobby(preferredRole, 0, false, null);
    }

    public void createLobby(Player.Role preferredRole, int requestedLobbyId) {
        createLobby(preferredRole, requestedLobbyId, false, null);
    }

    public void createLobby(Player.Role preferredRole, int requestedLobbyId, boolean restoreSavedRoom) {
        createLobby(preferredRole, requestedLobbyId, restoreSavedRoom, null);
    }

    public void createLobby(Player.Role preferredRole, int requestedLobbyId,
                            boolean restoreSavedRoom, String restoreCode) {
        NetMessages.CreateLobbyRequest req = new NetMessages.CreateLobbyRequest();
        req.preferredRole = Player.toNetRole(preferredRole);
        req.requestedLobbyId = Math.max(0, requestedLobbyId);
        req.restoreSavedRoom = restoreSavedRoom;
        req.restoreCode = restoreCode;
        client.sendTCP(req);
    }

    public void joinLobby(int lobbyId, Player.Role preferredRole) {
        joinLobby(lobbyId, null, preferredRole);
    }

    public void joinLobby(int lobbyId, String restoreCode, Player.Role preferredRole) {
        NetMessages.JoinLobbyRequest req = new NetMessages.JoinLobbyRequest();
        req.lobbyId = lobbyId;
        req.restoreCode = restoreCode;
        req.preferredRole = Player.toNetRole(preferredRole);
        client.sendTCP(req);
    }

    public void sendInput(NetMessages.InputState input) {
        client.sendUDP(input);
    }

    public void sendThrow(NetMessages.ThrowStone throwStone) {
        client.sendTCP(throwStone);
    }

    public void sendDebugCommand(NetMessages.DebugCommand debugCommand) {
        client.sendTCP(debugCommand);
    }

    public void sendSaveRoomRequest() {
        client.sendTCP(new NetMessages.SaveRoomRequest());
    }

    public void sendLoadRoomRequest() {
        client.sendTCP(new NetMessages.LoadRoomRequest());
    }

    public void sendDeleteRoomSaveRequest() {
        client.sendTCP(new NetMessages.DeleteRoomSaveRequest());
    }

    public void sendSwitchRoleRequest(Player.Role desiredRole) {
        NetMessages.SwitchRoleRequest request = new NetMessages.SwitchRoleRequest();
        request.desiredRole = Player.toNetRole(desiredRole);
        client.sendTCP(request);
    }

    public void sendRestartLevelRequest() {
        client.sendTCP(new NetMessages.RestartLevelRequest());
    }

    public void sendStartGameRequest() {
        client.sendTCP(new NetMessages.StartGameRequest());
    }

    public void stop() {
        if (client.isConnected()) {
            client.sendTCP(new NetMessages.LeaveLobbyRequest());
        }
        client.stop();
    }
}
