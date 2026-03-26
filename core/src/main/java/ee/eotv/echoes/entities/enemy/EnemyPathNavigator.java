package ee.eotv.echoes.entities.enemy;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import ee.eotv.echoes.entities.Enemy;

public class EnemyPathNavigator {
    private static final float STUCK_DISTANCE_EPSILON = 0.035f;
    private static final float STUCK_REPATH_TIME = 0.35f;
    private static final float MAX_CLEARANCE_MULTIPLIER = 1.6f;

    private final Array<Vector2> navigationPath = new Array<>();
    private final Vector2 navigationPathGoal = new Vector2();
    private final float waypointReachDistance;
    private final float repathInterval;
    private final float targetRefreshDistance;
    private final float clearance;

    private int navigationPathIndex = 0;
    private float navigationRepathTimer = 0f;
    private float stuckTimer = 0f;
    private float clearanceMultiplier = 1f;
    private Enemy.NavigationSource navigationSource;
    private final Vector2 lastPosition = new Vector2();
    private boolean hasLastPosition = false;

    public EnemyPathNavigator(float waypointReachDistance,
                              float repathInterval,
                              float targetRefreshDistance,
                              float clearance) {
        this.waypointReachDistance = waypointReachDistance;
        this.repathInterval = repathInterval;
        this.targetRefreshDistance = targetRefreshDistance;
        this.clearance = clearance;
    }

    public void setNavigationSource(Enemy.NavigationSource navigationSource) {
        this.navigationSource = navigationSource;
        clear();
    }

    public Vector2 resolveMovementTarget(Vector2 myPos,
                                         Vector2 targetPos,
                                         float delta,
                                         NavigationFallback fallbackLineOfSightTester) {
        if (canMoveDirectly(myPos, targetPos)) {
            clear();
            return targetPos;
        }
        if (navigationSource == null) {
            return myPos;
        }

        navigationRepathTimer -= delta;
        updateStuckState(myPos, delta);
        if (shouldRebuildPath(myPos, targetPos, fallbackLineOfSightTester)) {
            rebuildNavigationPath(myPos, targetPos);
        }
        advancePath(myPos, fallbackLineOfSightTester);
        return hasActivePath() ? navigationPath.get(navigationPathIndex) : myPos;
    }

    public boolean canMoveDirectly(Vector2 from, Vector2 to) {
        return navigationSource != null
            && navigationSource.isLineClear(from, to, clearance * clearanceMultiplier);
    }

    public void advancePath(Vector2 myPos, NavigationFallback fallbackLineOfSightTester) {
        while (hasActivePath()
            && myPos.dst2(navigationPath.get(navigationPathIndex))
            <= waypointReachDistance * waypointReachDistance) {
            navigationPathIndex++;
        }
        while (navigationPathIndex + 1 < navigationPath.size
            && isPathSegmentClear(myPos, navigationPath.get(navigationPathIndex + 1), fallbackLineOfSightTester)) {
            navigationPathIndex++;
        }
        if (!hasActivePath()) {
            clear();
        }
    }

    public boolean hasActivePath() {
        return navigationPathIndex >= 0 && navigationPathIndex < navigationPath.size;
    }

    public void clear() {
        navigationPath.clear();
        navigationPathIndex = 0;
        navigationRepathTimer = 0f;
        stuckTimer = 0f;
        hasLastPosition = false;
        clearanceMultiplier = 1f;
    }

    private boolean shouldRebuildPath(Vector2 myPos,
                                      Vector2 targetPos,
                                      NavigationFallback fallbackLineOfSightTester) {
        if (navigationRepathTimer <= 0f || !hasActivePath()) {
            return true;
        }
        if (stuckTimer >= STUCK_REPATH_TIME) {
            return true;
        }
        if (!navigationPathGoal.epsilonEquals(targetPos, targetRefreshDistance)) {
            return true;
        }
        Vector2 currentWaypoint = navigationPath.get(navigationPathIndex);
        return !isPathSegmentClear(myPos, currentWaypoint, fallbackLineOfSightTester);
    }

    private void rebuildNavigationPath(Vector2 myPos, Vector2 targetPos) {
        navigationPath.clear();
        navigationPathIndex = 0;
        navigationRepathTimer = repathInterval;
        navigationPathGoal.set(targetPos);
        Array<Vector2> computedPath = navigationSource.findPath(myPos, targetPos, clearance * clearanceMultiplier);
        if (computedPath == null || computedPath.size == 0) {
            return;
        }
        for (Vector2 waypoint : computedPath) {
            navigationPath.add(new Vector2(waypoint));
        }
        navigationPathIndex = 0;
        stuckTimer = 0f;
        hasLastPosition = false;
    }

    private void updateStuckState(Vector2 myPos, float delta) {
        if (!hasActivePath()) {
            stuckTimer = 0f;
            lastPosition.set(myPos);
            hasLastPosition = true;
            return;
        }

        if (!hasLastPosition) {
            lastPosition.set(myPos);
            hasLastPosition = true;
            return;
        }

        float movedDistance = myPos.dst(lastPosition);
        Vector2 currentWaypoint = navigationPath.get(navigationPathIndex);
        boolean shouldBeMoving = myPos.dst2(currentWaypoint) > 0.18f * 0.18f;
        if (shouldBeMoving && movedDistance < STUCK_DISTANCE_EPSILON) {
            stuckTimer += delta;
            if (stuckTimer >= STUCK_REPATH_TIME) {
                clearanceMultiplier = Math.min(MAX_CLEARANCE_MULTIPLIER, clearanceMultiplier + 0.15f);
                navigationRepathTimer = 0f;
            }
        } else {
            stuckTimer = 0f;
            clearanceMultiplier = 1f;
        }
        lastPosition.set(myPos);
    }

    private boolean isPathSegmentClear(Vector2 from, Vector2 to, NavigationFallback fallbackLineOfSightTester) {
        if (navigationSource != null) {
            return navigationSource.isLineClear(from, to, clearance * clearanceMultiplier);
        }
        return fallbackLineOfSightTester.hasLineOfSight(from, to);
    }

    public interface NavigationFallback {
        boolean hasLineOfSight(Vector2 from, Vector2 to);
    }
}
