package ee.eotv.echoes.net;

import com.esotericsoftware.kryo.Kryo;

public class Network {
    public static final int TCP_PORT = 8081;
    public static final int UDP_PORT = 8089;

    public static void register(Kryo kryo) {
        kryo.register(NetMessages.JoinRequest.class);
        kryo.register(NetMessages.JoinResponse.class);
        kryo.register(NetMessages.CreateLobbyRequest.class);
        kryo.register(NetMessages.JoinLobbyRequest.class);
        kryo.register(NetMessages.LeaveLobbyRequest.class);
        kryo.register(NetMessages.SwitchRoleRequest.class);
        kryo.register(NetMessages.RestartLevelRequest.class);
        kryo.register(NetMessages.StartGameRequest.class);
        kryo.register(NetMessages.LobbyJoinedResponse.class);
        kryo.register(NetMessages.StartGame.class);
        kryo.register(NetMessages.InputState.class);
        kryo.register(NetMessages.ThrowStone.class);
        kryo.register(NetMessages.DebugCommand.class);
        kryo.register(NetMessages.SaveRoomRequest.class);
        kryo.register(NetMessages.LoadRoomRequest.class);
        kryo.register(NetMessages.DeleteRoomSaveRequest.class);
        kryo.register(NetMessages.RoomPersistenceResponse.class);
        kryo.register(NetMessages.WorldState.class);
        kryo.register(NetMessages.PlayerState.class);
        kryo.register(NetMessages.PlayerState[].class);
        kryo.register(NetMessages.PlayerStats.class);
        kryo.register(NetMessages.PlayerStats[].class);
        kryo.register(NetMessages.EnemyState.class);
        kryo.register(NetMessages.EnemyState[].class);
        kryo.register(NetMessages.ItemState.class);
        kryo.register(NetMessages.ItemState[].class);
        kryo.register(NetMessages.ItemDelta.class);
        kryo.register(NetMessages.ItemDelta[].class);
        kryo.register(NetMessages.DoorState.class);
        kryo.register(NetMessages.DoorState[].class);
        kryo.register(NetMessages.GeneratorState.class);
        kryo.register(NetMessages.GeneratorState[].class);
        kryo.register(NetMessages.LeverState.class);
        kryo.register(NetMessages.LeverState[].class);
        kryo.register(NetMessages.SoundPlateState.class);
        kryo.register(NetMessages.SoundPlateState[].class);
        kryo.register(NetMessages.PressurePlateState.class);
        kryo.register(NetMessages.PressurePlateState[].class);
        kryo.register(NetMessages.AntidoteStationState.class);
        kryo.register(NetMessages.AntidoteStationState[].class);
        kryo.register(NetMessages.EchoEvent.class);
        kryo.register(NetMessages.StoneFlightEvent.class);
        kryo.register(NetMessages.SoundEvent.class);
        kryo.register(NetMessages.SoundType.class);
        kryo.register(NetMessages.Role.class);
        kryo.register(NetMessages.ItemType.class);
        kryo.register(NetMessages.DebugAction.class);
        kryo.register(NetMessages.PersistenceAction.class);
        kryo.register(String.class);
    }
}
