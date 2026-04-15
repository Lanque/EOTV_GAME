package ee.eotv.echoes.screens.multiplayer;

import com.badlogic.gdx.math.Vector2;
import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

public class EnemyStateSynchronizer {
    private static final float INTERPOLATION_CLEARANCE = 0.2f;

    public void apply(LevelManager levelManager,
                      NetMessages.WorldState currentState,
                      NetMessages.WorldState previousState,
                      float alpha) {
        if (currentState == null || currentState.enemies == null) {
            return;
        }

        for (int enemyArrayIndex = 0; enemyArrayIndex < currentState.enemies.length; enemyArrayIndex++) {
            NetMessages.EnemyState currentEnemyState = currentState.enemies[enemyArrayIndex];
            if (currentEnemyState == null || currentEnemyState.index < 0
                || currentEnemyState.index >= levelManager.getEnemies().size()) {
                continue;
            }

            NetMessages.EnemyState previousEnemyState = null;
            if (previousState != null && previousState.enemies != null && enemyArrayIndex < previousState.enemies.length) {
                previousEnemyState = previousState.enemies[enemyArrayIndex];
            }

            Enemy enemy = levelManager.getEnemies().get(currentEnemyState.index);
            float x = currentEnemyState.x;
            float y = currentEnemyState.y;
            float vx = currentEnemyState.vx;
            float vy = currentEnemyState.vy;
            if (canInterpolate(previousEnemyState, currentEnemyState, levelManager)) {
                x = lerp(previousEnemyState.x, currentEnemyState.x, alpha);
                y = lerp(previousEnemyState.y, currentEnemyState.y, alpha);
                vx = lerp(previousEnemyState.vx, currentEnemyState.vx, alpha);
                vy = lerp(previousEnemyState.vy, currentEnemyState.vy, alpha);
            }

            enemy.setNetworkState(x, y, vx, vy, currentEnemyState.facingRight, currentEnemyState.active);
            if (enemy instanceof LabEnemy && currentEnemyState.isLabEnemy) {
                ((LabEnemy) enemy).setNetworkStunned(currentEnemyState.stunned);
            } else {
                enemy.setNetworkStunned(currentEnemyState.stunned);
            }
        }
    }

    private boolean canInterpolate(NetMessages.EnemyState previousEnemyState,
                                   NetMessages.EnemyState currentEnemyState,
                                   LevelManager levelManager) {
        if (previousEnemyState == null) {
            return false;
        }
        Vector2 from = new Vector2(previousEnemyState.x, previousEnemyState.y);
        Vector2 to = new Vector2(currentEnemyState.x, currentEnemyState.y);
        return levelManager.isNavigationLineClear(from, to, INTERPOLATION_CLEARANCE);
    }

    private float lerp(float from, float to, float alpha) {
        return from + (to - from) * alpha;
    }
}
