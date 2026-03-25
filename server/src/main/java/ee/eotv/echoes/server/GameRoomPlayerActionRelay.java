package ee.eotv.echoes.server;

import com.badlogic.gdx.graphics.Color;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.LevelManager;

final class GameRoomPlayerActionRelay {
    interface EventSink {
        void sendSound(NetMessages.SoundType type, float x, float y);
        void sendEcho(float x, float y, float radius, Color color);
    }

    private final LevelManager levelManager;
    private final EventSink eventSink;

    GameRoomPlayerActionRelay(LevelManager levelManager, EventSink eventSink) {
        this.levelManager = levelManager;
        this.eventSink = eventSink;
    }

    Player.ActionListener create() {
        return new Player.ActionListener() {
            @Override
            public void onStep(Player player) {
                eventSink.sendSound(NetMessages.SoundType.STEP, player.getPosition().x, player.getPosition().y);
                sendEchoForStep(player);
                if (player.isRunning()) {
                    for (Enemy enemy : levelManager.getEnemies()) {
                        if (enemy.isActive()) {
                            enemy.investigate(player.getPosition().x, player.getPosition().y);
                            enemy.triggerAggro(0.6f);
                        }
                    }
                }
            }

            @Override
            public void onLightToggle(Player player, boolean lightOn) {
                NetMessages.SoundType type = lightOn ? NetMessages.SoundType.LIGHT_ON : NetMessages.SoundType.LIGHT_OFF;
                eventSink.sendSound(type, player.getPosition().x, player.getPosition().y);
            }

            @Override
            public void onFlashlightCrank(Player player) {
                float x = player.getPosition().x;
                float y = player.getPosition().y;
                levelManager.registerSoundPlatePulse(x, y, 15f);
                eventSink.sendSound(NetMessages.SoundType.DYNAMO, x, y);
                eventSink.sendEcho(x, y, 15f, new Color(0.95f, 0.9f, 0.35f, 0.9f));
                for (Enemy enemy : levelManager.getEnemies()) {
                    if (enemy.isActive()) {
                        enemy.investigate(x, y);
                        enemy.triggerAggro(1.6f);
                    }
                }
            }
        };
    }

    private void sendEchoForStep(Player player) {
        float radius = player.isRunning() ? 16f : 11f;
        Color color = player.isRunning()
            ? new Color(0.55f, 0.75f, 1f, 0.95f)
            : new Color(0.45f, 0.58f, 0.9f, 0.85f);
        if (player.isLightOn() && player.canUseFlashlight()) {
            radius *= 0.6f;
            color.a *= 0.55f;
        }
        eventSink.sendEcho(player.getPosition().x, player.getPosition().y, radius, color);
    }
}
