package ee.eotv.echoes.world.level;

import box2dLight.PointLight;
import box2dLight.RayHandler;
import com.badlogic.gdx.graphics.Color;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.Player;

import java.util.List;

final class LevelEchoSystem {
    private static final float FOOTSTEP_ECHO_HOLD_TIME = 0.10f;
    private static final float FOOTSTEP_ECHO_FADE_TIME = 0.55f;
    private static final float STONE_ECHO_HOLD_TIME = 0.80f;
    private static final float STONE_ECHO_FADE_TIME = 0.45f;

    void update(float delta,
                List<PointLight> activeEchoes, List<Float> activeEchoTimers, List<Float> activeEchoBaseAlphas,
                List<PointLight> stoneEchoes, List<Float> stoneEchoTimers, List<Float> stoneEchoBaseAlphas) {
        updateEchoGroup(activeEchoes, activeEchoTimers, activeEchoBaseAlphas, FOOTSTEP_ECHO_FADE_TIME, delta);
        updateEchoGroup(stoneEchoes, stoneEchoTimers, stoneEchoBaseAlphas, STONE_ECHO_FADE_TIME, delta);
    }

    void dispose(List<PointLight> activeEchoes, List<Float> activeEchoTimers, List<Float> activeEchoBaseAlphas,
                 List<PointLight> stoneEchoes, List<Float> stoneEchoTimers, List<Float> stoneEchoBaseAlphas,
                 List<Enemy> enemies) {
        clearEchoGroup(activeEchoes, activeEchoTimers, activeEchoBaseAlphas);
        clearEchoGroup(stoneEchoes, stoneEchoTimers, stoneEchoBaseAlphas);
        for (Enemy enemy : enemies) {
            enemy.dispose();
        }
        enemies.clear();
    }

    void addFootstepEcho(RayHandler rayHandler, boolean lightingEnabled, float x, float y, float radius, Color color,
                         List<PointLight> activeEchoes, List<Float> activeEchoTimers, List<Float> activeEchoBaseAlphas) {
        if (rayHandler == null || !lightingEnabled) {
            return;
        }
        Color adjusted = new Color(color);
        adjusted.a = Math.max(0.55f, adjusted.a);
        PointLight echo = new PointLight(rayHandler, 48, adjusted, radius, x, y);
        echo.setContactFilter((short) 0x0001, (short) 0, (short) ~Player.CATEGORY_PLAYER);
        echo.setSoft(true);
        echo.setXray(false);
        activeEchoes.add(echo);
        activeEchoTimers.add(FOOTSTEP_ECHO_HOLD_TIME + FOOTSTEP_ECHO_FADE_TIME);
        activeEchoBaseAlphas.add(adjusted.a);
    }

    void addStoneEcho(RayHandler rayHandler, boolean lightingEnabled, float x, float y, float radius, Color color,
                      List<PointLight> stoneEchoes, List<Float> stoneEchoTimers, List<Float> stoneEchoBaseAlphas) {
        if (rayHandler == null || !lightingEnabled) {
            return;
        }
        Color adjusted = new Color(color);
        adjusted.a = 0.85f;
        PointLight echo = new PointLight(rayHandler, 64, adjusted, radius, x, y);
        echo.setContactFilter((short) 0x0001, (short) 0, (short) ~Player.CATEGORY_PLAYER);
        echo.setSoft(true);
        echo.setXray(false);
        stoneEchoes.add(echo);
        stoneEchoTimers.add(STONE_ECHO_HOLD_TIME + STONE_ECHO_FADE_TIME);
        stoneEchoBaseAlphas.add(adjusted.a);
    }

    private void updateEchoGroup(List<PointLight> echoes, List<Float> timers, List<Float> alphas, float fadeTime, float delta) {
        for (int i = echoes.size() - 1; i >= 0; i--) {
            float timer = timers.get(i) - delta;
            timers.set(i, timer);
            if (timer <= 0f) {
                echoes.get(i).remove();
                echoes.remove(i);
                timers.remove(i);
                alphas.remove(i);
                continue;
            }

            if (timer <= fadeTime) {
                PointLight echo = echoes.get(i);
                float alpha = Math.max(0f, alphas.get(i) * (timer / fadeTime));
                Color color = echo.getColor();
                echo.setColor(color.r, color.g, color.b, alpha);
            }
        }
    }

    private void clearEchoGroup(List<PointLight> echoes, List<Float> timers, List<Float> alphas) {
        for (PointLight echo : echoes) {
            echo.remove();
        }
        echoes.clear();
        timers.clear();
        alphas.clear();
    }
}
