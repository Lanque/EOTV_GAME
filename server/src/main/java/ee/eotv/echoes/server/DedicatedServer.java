package ee.eotv.echoes.server;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.backends.headless.HeadlessApplication;
import com.badlogic.gdx.backends.headless.HeadlessApplicationConfiguration;
import com.esotericsoftware.kryonet.Connection;
import com.esotericsoftware.kryonet.Listener;
import com.esotericsoftware.kryonet.Server;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.net.Network;
import ee.eotv.echoes.server.room.GameRoom;
import ee.eotv.echoes.util.GameLog;

import java.io.IOException;
import java.net.BindException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Headless dedicated game server entry point.
 */
public class DedicatedServer extends ApplicationAdapter {
    private Server server;
    private final Map<Integer, GameRoom> rooms = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> playerToRoomMap = new ConcurrentHashMap<>();
    private int nextRoomId = 1;

    public static void main(String[] args) {
        // LibGDX headless runtime is required for Box2D simulation on server.
        HeadlessApplicationConfiguration config = new HeadlessApplicationConfiguration();
        new HeadlessApplication(new DedicatedServer(), config);
    }

    @Override
    public void create() {
        server = new Server();
        Network.register(server.getKryo());
        try {
            server.bind(Network.TCP_PORT, Network.UDP_PORT);
            server.start();
            GameLog.info("DedicatedServer", "Dedicated server started on port " + Network.TCP_PORT + ".");
        } catch (BindException e) {
            GameLog.error("DedicatedServer", "Server start failed because port " + Network.TCP_PORT + " is already in use.", e);
            if (server != null) {
                server.stop();
            }
            Gdx.app.exit();
            return;
        } catch (IOException e) {
            GameLog.error("DedicatedServer", "Server start failed.", e);
            if (server != null) {
                server.stop();
            }
            Gdx.app.exit();
            return;
        }

        server.addListener(new Listener() {
            @Override
            public void received(Connection connection, Object object) {
                if (object instanceof NetMessages.CreateLobbyRequest) {
                    handleCreateLobby(connection, (NetMessages.CreateLobbyRequest) object);
                } else if (object instanceof NetMessages.JoinLobbyRequest) {
                    handleJoinLobby(connection, (NetMessages.JoinLobbyRequest) object);
                } else if (object instanceof NetMessages.InputState) {
                    handleInput(connection, (NetMessages.InputState) object);
                } else if (object instanceof NetMessages.ThrowStone) {
                    handleThrow(connection, (NetMessages.ThrowStone) object);
                } else if (object instanceof NetMessages.DebugCommand) {
                    handleDebugCommand(connection, (NetMessages.DebugCommand) object);
                } else if (object instanceof NetMessages.SaveRoomRequest) {
                    handleSaveRoom(connection);
                } else if (object instanceof NetMessages.LoadRoomRequest) {
                    handleLoadRoom(connection);
                }
            }

            @Override
            public void disconnected(Connection connection) {
                Integer roomId = playerToRoomMap.remove(connection.getID());
                if (roomId == null) {
                    return;
                }
                GameRoom room = rooms.get(roomId);
                if (room != null) {
                    room.handleDisconnect(connection.getID());
                    if (room.isEmpty()) {
                        rooms.remove(roomId);
                    }
                }
            }
        });
    }

    private void handleCreateLobby(Connection connection, NetMessages.CreateLobbyRequest req) {
        Player.Role preferredRole = req.preferredRole == null ? null : Player.fromNetRole(req.preferredRole);
        GameRoom room = new GameRoom(nextRoomId++, connection, preferredRole);
            rooms.put(room.getId(), room);
            playerToRoomMap.put(connection.getID(), room.getId());

        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.success = true;
            response.lobbyId = room.getId();
        response.isHost = true;
        // Send immediate success response so client does not timeout while waiting.
        connection.sendTCP(response);
    }

    private void handleJoinLobby(Connection connection, NetMessages.JoinLobbyRequest req) {
        GameRoom room = rooms.get(req.lobbyId);
        if (room == null) {
            NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
            response.success = false;
            response.lobbyId = req.lobbyId;
            response.isHost = false;
            response.message = "Lobby not found.";
            connection.sendTCP(response);
            return;
        }

        Player.Role joinRole = req.preferredRole == null ? null : Player.fromNetRole(req.preferredRole);
        boolean success = room.join(connection, joinRole);
        if (success) {
                        playerToRoomMap.put(connection.getID(), room.getId());
        }
    }

    private void handleInput(Connection connection, NetMessages.InputState input) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleInput(connection.getID(), input);
        }
    }

    private void handleThrow(Connection connection, NetMessages.ThrowStone throwStone) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleThrow(connection.getID(), throwStone);
        }
    }

    private void handleDebugCommand(Connection connection, NetMessages.DebugCommand debugCommand) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleDebugCommand(connection.getID(), debugCommand);
        }
    }

    private void handleSaveRoom(Connection connection) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleSaveRequest(connection.getID());
        }
    }

    private void handleLoadRoom(Connection connection) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleLoadRequest(connection.getID());
        }
    }

    @Override
    public void render() {
        // Fixed simulation step.
        float delta = 1f / 60f;
        for (GameRoom room : rooms.values()) {
            room.update(delta);
        }
    }
}
