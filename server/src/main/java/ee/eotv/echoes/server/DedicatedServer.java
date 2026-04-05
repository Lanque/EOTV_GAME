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
    private static final long EMPTY_ROOM_TTL_MS = 60_000L;
    private Server server;
    private final Map<Integer, GameRoom> rooms = new ConcurrentHashMap<>();
    private final Map<Integer, Integer> playerToRoomMap = new ConcurrentHashMap<>();
    private final Map<Integer, Long> emptyRoomSinceMs = new ConcurrentHashMap<>();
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
                } else if (object instanceof NetMessages.LeaveLobbyRequest) {
                    handleLeaveLobby(connection);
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
                } else if (object instanceof NetMessages.DeleteRoomSaveRequest) {
                    handleDeleteRoomSave(connection);
                }
            }

            @Override
            public void disconnected(Connection connection) {
                detachConnectionFromCurrentRoom(connection.getID());
            }
        });
    }

    private void handleCreateLobby(Connection connection, NetMessages.CreateLobbyRequest req) {
        Player.Role preferredRole = req.preferredRole == null ? null : Player.fromNetRole(req.preferredRole);
        int requestedRoomId = req == null ? 0 : req.requestedLobbyId;
        boolean restoreSavedRoom = req != null && req.restoreSavedRoom;
        int roomId = reserveRoomId(requestedRoomId);
        if (roomId <= 0) {
            NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
            response.success = false;
            response.lobbyId = requestedRoomId;
            response.isHost = false;
            response.message = requestedRoomId > 0 ? "Lobby ID already in use." : "Unable to create lobby.";
            connection.sendTCP(response);
            return;
        }

        GameRoom room = new GameRoom(roomId, connection, preferredRole);
        rooms.put(room.getId(), room);
        emptyRoomSinceMs.remove(room.getId());

        Integer previousRoomId = playerToRoomMap.put(connection.getID(), room.getId());
        if (previousRoomId != null && previousRoomId != room.getId()) {
            detachConnectionFromSpecificRoom(connection.getID(), previousRoomId, false);
        }

        NetMessages.LobbyJoinedResponse response = new NetMessages.LobbyJoinedResponse();
        response.lobbyId = room.getId();
        response.isHost = true;
        try {
            boolean shouldRestoreSavedRoom = restoreSavedRoom || (requestedRoomId > 0 && room.hasSavedRoom());
            if (shouldRestoreSavedRoom) {
                room.restoreSavedRoom();
                response.success = true;
                response.message = "Saved room restored. Waiting for player...";
            } else {
                response.success = true;
            }
        } catch (Exception e) {
            rooms.remove(room.getId());
            emptyRoomSinceMs.remove(room.getId());
            playerToRoomMap.remove(connection.getID(), room.getId());
            response.success = false;
            response.message = e.getMessage() == null || e.getMessage().trim().isEmpty()
                ? "Unable to restore saved room."
                : e.getMessage();
        }
        connection.sendTCP(response);
    }

    private void handleJoinLobby(Connection connection, NetMessages.JoinLobbyRequest req) {
        GameRoom room = rooms.get(req.lobbyId);
        if (room == null || room.isEmpty()) {
            if (room != null && room.isEmpty()) {
                rooms.remove(req.lobbyId);
                emptyRoomSinceMs.remove(req.lobbyId);
            }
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
            emptyRoomSinceMs.remove(room.getId());
            Integer previousRoomId = playerToRoomMap.put(connection.getID(), room.getId());
            if (previousRoomId != null && previousRoomId != room.getId()) {
                detachConnectionFromSpecificRoom(connection.getID(), previousRoomId, false);
            }
        }
    }

    private void handleLeaveLobby(Connection connection) {
        if (connection == null) {
            return;
        }
        detachConnectionFromCurrentRoom(connection.getID());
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

    private void handleDeleteRoomSave(Connection connection) {
        Integer roomId = playerToRoomMap.get(connection.getID());
        if (roomId == null) {
            return;
        }
        GameRoom room = rooms.get(roomId);
        if (room != null) {
            room.handleDeleteSaveRequest(connection.getID());
        }
    }

    @Override
    public void render() {
        // Fixed simulation step.
        float delta = 1f / 60f;
        long nowMs = System.currentTimeMillis();
        for (Map.Entry<Integer, GameRoom> entry : rooms.entrySet()) {
            Integer roomId = entry.getKey();
            GameRoom room = entry.getValue();
            if (room == null) {
                emptyRoomSinceMs.remove(roomId);
                continue;
            }
            if (room.isEmpty()) {
                long emptySince = emptyRoomSinceMs.getOrDefault(roomId, nowMs);
                emptyRoomSinceMs.putIfAbsent(roomId, emptySince);
                if (nowMs - emptySince >= EMPTY_ROOM_TTL_MS) {
                    rooms.remove(roomId);
                    emptyRoomSinceMs.remove(roomId);
                }
                continue;
            }

            emptyRoomSinceMs.remove(roomId);
            room.update(delta);
        }
    }

    private int reserveRoomId(int requestedRoomId) {
        if (requestedRoomId > 0) {
            GameRoom existing = rooms.get(requestedRoomId);
            if (existing != null && !existing.isEmpty()) {
                return -1;
            }
            if (existing != null) {
                rooms.remove(requestedRoomId);
                emptyRoomSinceMs.remove(requestedRoomId);
            }
            nextRoomId = Math.max(nextRoomId, requestedRoomId + 1);
            return requestedRoomId;
        }

        while (rooms.containsKey(nextRoomId)) {
            nextRoomId++;
        }
        return nextRoomId++;
    }

    private void detachConnectionFromCurrentRoom(int connectionId) {
        Integer roomId = playerToRoomMap.remove(connectionId);
        if (roomId != null) {
            detachConnectionFromSpecificRoom(connectionId, roomId, true);
        }
    }

    private void detachConnectionFromSpecificRoom(int connectionId, int roomId, boolean removeMapping) {
        if (removeMapping) {
            playerToRoomMap.remove(connectionId);
        }
        GameRoom room = rooms.get(roomId);
        if (room == null) {
            emptyRoomSinceMs.remove(roomId);
            return;
        }

        room.handleDisconnect(connectionId);
        if (room.isEmpty()) {
            emptyRoomSinceMs.putIfAbsent(roomId, System.currentTimeMillis());
        } else {
            emptyRoomSinceMs.remove(roomId);
        }
    }
}
