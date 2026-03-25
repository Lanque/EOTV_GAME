package ee.eotv.echoes.server.room;

import com.badlogic.gdx.graphics.Color;
import com.esotericsoftware.kryonet.Connection;
import ee.eotv.echoes.net.NetMessages;

final class GameRoomEventHub {
    private final Connection hostConnection;
    private final Connection guestConnection;

    GameRoomEventHub(Connection hostConnection, Connection guestConnection) {
        this.hostConnection = hostConnection;
        this.guestConnection = guestConnection;
    }

    void sendStoneImpact(float x, float y, float radius, Color color) {
        NetMessages.EchoEvent event = new NetMessages.EchoEvent();
        event.x = x;
        event.y = y;
        event.radius = radius;
        event.r = color.r;
        event.g = color.g;
        event.b = color.b;
        event.a = color.a;
        event.isStoneImpact = true;
        broadcastTCP(event);
        sendSound(NetMessages.SoundType.HIT, x, y);
    }

    void sendEcho(float x, float y, float radius, Color color) {
        NetMessages.EchoEvent event = new NetMessages.EchoEvent();
        event.x = x;
        event.y = y;
        event.radius = radius;
        event.r = color.r;
        event.g = color.g;
        event.b = color.b;
        event.a = color.a;
        broadcastTCP(event);
    }

    void sendSound(NetMessages.SoundType type, float x, float y) {
        NetMessages.SoundEvent event = new NetMessages.SoundEvent();
        event.type = type;
        event.x = x;
        event.y = y;
        broadcastTCP(event);
    }

    void sendStoneFlight(float x, float y, float vx, float vy) {
        NetMessages.StoneFlightEvent event = new NetMessages.StoneFlightEvent();
        event.x = x;
        event.y = y;
        event.vx = vx;
        event.vy = vy;
        broadcastUDP(event);
    }

    void broadcastTCP(Object obj) {
        if (hostConnection != null) {
            hostConnection.sendTCP(obj);
        }
        if (guestConnection != null) {
            guestConnection.sendTCP(obj);
        }
    }

    void broadcastUDP(Object obj) {
        if (hostConnection != null) {
            hostConnection.sendUDP(obj);
        }
        if (guestConnection != null) {
            guestConnection.sendUDP(obj);
        }
    }
}
