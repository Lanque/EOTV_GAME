package ee.eotv.echoes.net;

import com.esotericsoftware.kryo.Kryo;

public class Network {
    public static final int TCP_PORT = 8081;
    public static final int UDP_PORT = 8089;

    public static void register(Kryo kryo) {
        // Stable registration IDs keep client/server packet mappings aligned
        // even when new message types are added later. Keep these IDs well
        // above Kryo/KryoNet built-in registrations used for connection setup.
        kryo.register(NetMessages.JoinRequest.class, 100);
        kryo.register(NetMessages.JoinResponse.class, 101);
        kryo.register(NetMessages.CreateLobbyRequest.class, 102);
        kryo.register(NetMessages.JoinLobbyRequest.class, 103);
        kryo.register(NetMessages.LeaveLobbyRequest.class, 104);
        kryo.register(NetMessages.SwitchRoleRequest.class, 105);
        kryo.register(NetMessages.RestartLevelRequest.class, 106);
        kryo.register(NetMessages.StartGameRequest.class, 107);
        kryo.register(NetMessages.LobbyJoinedResponse.class, 108);
        kryo.register(NetMessages.StartGame.class, 109);
        kryo.register(NetMessages.InputState.class, 110);
        kryo.register(NetMessages.ThrowStone.class, 111);
        kryo.register(NetMessages.DebugCommand.class, 112);
        kryo.register(NetMessages.SaveRoomRequest.class, 113);
        kryo.register(NetMessages.LoadRoomRequest.class, 114);
        kryo.register(NetMessages.DeleteRoomSaveRequest.class, 115);
        kryo.register(NetMessages.RoomPersistenceResponse.class, 116);
        kryo.register(NetMessages.WorldState.class, 117);
        kryo.register(NetMessages.PlayerState.class, 118);
        kryo.register(NetMessages.PlayerState[].class, 119);
        kryo.register(NetMessages.PlayerStats.class, 120);
        kryo.register(NetMessages.PlayerStats[].class, 121);
        kryo.register(NetMessages.EnemyState.class, 122);
        kryo.register(NetMessages.EnemyState[].class, 123);
        kryo.register(NetMessages.ItemState.class, 124);
        kryo.register(NetMessages.ItemState[].class, 125);
        kryo.register(NetMessages.ItemDelta.class, 126);
        kryo.register(NetMessages.ItemDelta[].class, 127);
        kryo.register(NetMessages.DoorState.class, 128);
        kryo.register(NetMessages.DoorState[].class, 129);
        kryo.register(NetMessages.GeneratorState.class, 130);
        kryo.register(NetMessages.GeneratorState[].class, 131);
        kryo.register(NetMessages.LeverState.class, 132);
        kryo.register(NetMessages.LeverState[].class, 133);
        kryo.register(NetMessages.SoundPlateState.class, 134);
        kryo.register(NetMessages.SoundPlateState[].class, 135);
        kryo.register(NetMessages.PressurePlateState.class, 136);
        kryo.register(NetMessages.PressurePlateState[].class, 137);
        kryo.register(NetMessages.AntidoteStationState.class, 138);
        kryo.register(NetMessages.AntidoteStationState[].class, 139);
        kryo.register(NetMessages.EchoEvent.class, 140);
        kryo.register(NetMessages.StoneFlightEvent.class, 141);
        kryo.register(NetMessages.SoundEvent.class, 142);
        kryo.register(NetMessages.SoundType.class, 143);
        kryo.register(NetMessages.Role.class, 144);
        kryo.register(NetMessages.ItemType.class, 145);
        kryo.register(NetMessages.DebugAction.class, 146);
        kryo.register(NetMessages.PersistenceAction.class, 147);
    }
}
