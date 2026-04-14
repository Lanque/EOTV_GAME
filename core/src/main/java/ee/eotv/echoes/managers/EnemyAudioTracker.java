package ee.eotv.echoes.managers;

import ee.eotv.echoes.entities.Enemy;
import ee.eotv.echoes.entities.LabEnemy;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public final class EnemyAudioTracker {
    public interface Sink {
        void onGrowl(Enemy enemy);
        void onReact(Enemy enemy);
    }

    private static final float IDLE_GROWL_MIN = 10f;
    private static final float IDLE_GROWL_MAX = 18f;

    private static final class State {
        boolean alerted;
        float growlTimer;
        int lastAlertEventId;
    }

    private final Map<Enemy, State> states = new IdentityHashMap<>();

    public void update(Iterable<Enemy> enemies, float delta, Sink sink) {
        if (enemies == null || sink == null) {
            return;
        }

        IdentityHashMap<Enemy, Boolean> activeEnemies = new IdentityHashMap<>();
        for (Enemy enemy : enemies) {
            if (enemy == null) {
                continue;
            }
            activeEnemies.put(enemy, Boolean.TRUE);

            if (!isEligible(enemy)) {
                states.remove(enemy);
                continue;
            }

            State state = states.computeIfAbsent(enemy, key -> {
                State created = new State();
                created.alerted = enemy.isAlerted();
                created.growlTimer = randomGrowlDelay();
                created.lastAlertEventId = enemy.getAlertEventId();
                return created;
            });

            boolean alerted = enemy.isAlerted();
            int alertEventId = enemy.getAlertEventId();
            if (alerted && alertEventId != state.lastAlertEventId) {
                sink.onReact(enemy);
            }
            state.lastAlertEventId = alertEventId;

            if (alerted) {
                state.alerted = true;
                state.growlTimer = randomGrowlDelay();
                continue;
            }

            if (state.alerted) {
                state.alerted = false;
                state.growlTimer = randomGrowlDelay();
                continue;
            }

            state.growlTimer -= Math.max(0f, delta);
            if (state.growlTimer <= 0f) {
                sink.onGrowl(enemy);
                state.growlTimer = randomGrowlDelay();
            }
        }

        Iterator<Map.Entry<Enemy, State>> iterator = states.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Enemy, State> entry = iterator.next();
            if (!activeEnemies.containsKey(entry.getKey())) {
                iterator.remove();
            }
        }
    }

    private boolean isEligible(Enemy enemy) {
        if (enemy == null || !enemy.isActive()) {
            return false;
        }
        return !(enemy instanceof LabEnemy) || !((LabEnemy) enemy).isStunned();
    }

    private float randomGrowlDelay() {
        return IDLE_GROWL_MIN + (float) Math.random() * (IDLE_GROWL_MAX - IDLE_GROWL_MIN);
    }
}
