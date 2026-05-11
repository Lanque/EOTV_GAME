package ee.eotv.echoes.entities;

import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.World;
import com.badlogic.gdx.utils.Array;
import ee.eotv.echoes.entities.enemy.EnemyPathNavigator;
import ee.eotv.echoes.entities.enemy.EnemyVisualController;

public class Enemy {
    protected final Body body;
    private final Vector2 targetPos;
    private final Vector2 spawnPos;
    private static final float DEFAULT_PATROL_CLEARANCE = 0.28f;
    private static final float DEFAULT_PATROL_MIN_RADIUS = 1.8f;
    private static final float DEFAULT_PATROL_MAX_RADIUS = 4.8f;
    private static final int DEFAULT_PATROL_TARGET_POINTS = 4;
    private static final int DEFAULT_PATROL_CANDIDATE_COUNT = 10;

    private enum State { PATROL, INVESTIGATE, CHASE }

    private State state = State.PATROL;
    private final Array<Vector2> patrolPoints = new Array<>();
    private int patrolIndex = 0;
    private float patrolWaitTimer = 0f;

    private final Vector2 investigateTarget = new Vector2();
    private final Vector2 investigateAnchor = new Vector2();
    private float investigateTimer = 0f;
    private float investigateRetargetTimer = 0f;
    private boolean investigateAnchorReached = false;

    private final Vector2 lastSeenPos = new Vector2();
    private float chaseMemoryTimer = 0f;

    private float patrolSpeed = 2.2f;
    private float investigateSpeed = 4.1f;
    private float chaseSpeed = 4.4f;
    private float viewRange = 11f;
    private float alertViewRange = 15.5f;
    private float contactChaseRange = 1.35f;
    private float investigateCaptureRadius = 3.4f;
    private float investigateSearchRadius = 4.6f;
    private float investigateRetargetMin = 0.22f;
    private float investigateRetargetMax = 0.55f;
    private float investigatePeakDuration = 2.8f;
    private float arriveDistance = 0.45f;
    private float patrolWaitDuration = 1.1f;
    private float investigateDuration = 8.0f;
    private float chaseMemoryDuration = 3.2f;
    private float forcedChaseTimer = 0f;
    private float alertTimer = 0f;
    private float alertDuration = 7.0f;
    private Player forcedChaseTarget = null;
    private int alertEventId = 0;
    private boolean customPatrolPointsAssigned = false;

    private float width = 1.0f;
    private float height = 1.0f;
    private boolean active = true;
    protected boolean stunned = false;
    protected float stunTimer = 0f;
    protected static final float STUN_DURATION = 4f;
    protected static final float STONE_HIT_RADIUS = 0.48f;

    private float drawOffsetX = 0f;
    private float drawOffsetY = 0.1f;
    private final EnemyPathNavigator pathNavigator =
        new EnemyPathNavigator(0.28f, 0.5f, 0.55f, 0.42f);
    private final EnemyVisualController visuals =
        new EnemyVisualController(width, height, drawOffsetX, drawOffsetY);

    public Enemy(World world, float x, float y) {
        BodyDef def = new BodyDef();
        def.type = BodyDef.BodyType.DynamicBody;
        def.position.set(x, y);
        def.fixedRotation = true;
        body = world.createBody(def);
        body.setUserData("ENEMY");

        CircleShape shape = new CircleShape();
        shape.setRadius(0.35f);
        body.createFixture(shape, 1.0f);
        shape.dispose();

        targetPos = new Vector2(x, y);
        spawnPos = new Vector2(x, y);
        if (patrolPoints.size > 0) {
            targetPos.set(patrolPoints.get(0));
        }
    }

    public interface NavigationSource {
        Array<Vector2> findPath(Vector2 start, Vector2 target, float clearance);
        boolean isLineClear(Vector2 from, Vector2 to, float clearance);
    }

    public void investigate(float x, float y) {
        investigateAnchor.set(x, y);
        investigateTarget.set(x, y);
        investigateTimer = Math.max(investigateTimer, investigateDuration);
        investigateRetargetTimer = 0f;
        investigateAnchorReached = false;
        alertTimer = Math.max(alertTimer, alertDuration);
        alertEventId++;
        if (state != State.CHASE) {
            state = State.INVESTIGATE;
        }
    }

    public void triggerAggro(float durationSeconds) {
        forcedChaseTimer = Math.max(forcedChaseTimer, durationSeconds);
        forcedChaseTarget = null;
        alertTimer = Math.max(alertTimer, alertDuration + durationSeconds);
        alertEventId++;
        if (state == State.PATROL) {
            state = State.INVESTIGATE;
        }
    }

    public void triggerAggroOn(Player target, float durationSeconds) {
        forcedChaseTarget = target;
        forcedChaseTimer = Math.max(forcedChaseTimer, durationSeconds);
        alertTimer = Math.max(alertTimer, alertDuration + durationSeconds);
        alertEventId++;
        if (state == State.PATROL) {
            state = State.INVESTIGATE;
        }
    }

    public void receivePropagatedAlert(float x, float y, float durationSeconds) {
        investigateAnchor.set(x, y);
        investigateTarget.set(x, y);
        investigateTimer = Math.max(investigateTimer, investigateDuration);
        investigateRetargetTimer = 0f;
        investigateAnchorReached = false;
        alertTimer = Math.max(alertTimer, alertDuration + Math.max(0f, durationSeconds));
        if (state != State.CHASE) {
            state = State.INVESTIGATE;
        }
    }

    public void redirectToSound(float x, float y, float durationSeconds) {
        investigateAnchor.set(x, y);
        investigateTarget.set(x, y);
        investigateTimer = Math.max(investigateTimer, investigateDuration);
        investigateRetargetTimer = 0f;
        investigateAnchorReached = false;
        alertTimer = Math.max(alertTimer, alertDuration + Math.max(0f, durationSeconds));
        forcedChaseTimer = 0f;
        forcedChaseTarget = null;
        chaseMemoryTimer = 0f;
        state = State.INVESTIGATE;
    }

    public void update(Player player, float delta) {
        update(player, null, delta);
    }

    public void stun() {
        stunned = true;
        body.setUserData("ENEMY_STUNNED");
        stunTimer = STUN_DURATION;
        forceReturnToPatrol();
        body.setLinearVelocity(0, 0);
    }

    public boolean isStunned() {
        return stunned;
    }

    public float getStoneHitRadius() {
        return STONE_HIT_RADIUS;
    }

    public void setNetworkStunned(boolean value) {
        stunned = value;
        stunTimer = value ? STUN_DURATION : 0f;
        body.setUserData(value ? "ENEMY_STUNNED" : "ENEMY");
        if (value) {
            body.setLinearVelocity(0, 0);
        }
    }

    public void update(Player primaryPlayer, Player secondaryPlayer, float delta) {
        if (!active) {
            return;
        }

        // Handle stun timer
        if (stunned) {
            stunTimer -= delta;
            if (stunTimer <= 0f) {
                stunned = false;
                stunTimer = 0f;
                body.setUserData("ENEMY");
            } else {
                body.setLinearVelocity(0, 0);
                return; // Skip all AI while stunned
            }
        }

        updateState(primaryPlayer, secondaryPlayer, delta);

        Vector2 myPos = body.getPosition();
        Vector2 moveTarget = resolveMovementTarget(myPos, delta);
        boolean movingAlongPath = pathNavigator.hasActivePath();
        float distToTarget = myPos.dst(moveTarget);
        if (distToTarget > arriveDistance) {
            Vector2 dir = new Vector2(moveTarget.x - myPos.x, moveTarget.y - myPos.y);
            float speed = getSpeedForState();
            body.setLinearVelocity(dir.nor().scl(speed));
            visuals.updateFacing(dir.x);
            return;
        }

        body.setLinearVelocity(0, 0);
        if (movingAlongPath) {
            pathNavigator.advancePath(myPos, this::hasLineOfSight);
            return;
        }
        if (myPos.dst(targetPos) <= arriveDistance) {
            onArrived(delta);
        }
    }

    public void render(SpriteBatch batch) {
        if (!active) {
            return;
        }
        visuals.render(batch, body.getPosition(), body.getLinearVelocity());
    }

    public Vector2 getPosition() {
        return body.getPosition();
    }

    public Vector2 getVelocity() {
        return body.getLinearVelocity();
    }

    public void dispose() {
        visuals.dispose();
    }

    public void forceReturnToPatrol() {
        state = State.PATROL;
        patrolWaitTimer = 0f;
        investigateAnchorReached = false;
        forcedChaseTimer = 0f;
        forcedChaseTarget = null;
        pathNavigator.clear();
        if (patrolPoints.size > 0) {
            targetPos.set(patrolPoints.get(patrolIndex));
        } else {
            targetPos.set(spawnPos);
        }
    }

    public void setNetworkState(float x, float y, float vx, float vy, boolean facingRightValue) {
        setNetworkState(x, y, vx, vy, facingRightValue, true);
    }

    public void setNetworkState(float x, float y, float vx, float vy, boolean facingRightValue, boolean isActive) {
        active = isActive;
        body.setActive(isActive);
        if (isActive) {
            body.setTransform(x, y, body.getAngle());
            body.setLinearVelocity(vx, vy);
            visuals.setFacingRight(facingRightValue);
        } else {
            body.setLinearVelocity(0, 0);
        }
    }

    public void restoreState(float x, float y, float vx, float vy, boolean facingRightValue, boolean isActive, boolean chasing) {
        active = isActive;
        body.setActive(isActive);
        visuals.setFacingRight(facingRightValue);
        if (!isActive) {
            body.setLinearVelocity(0, 0);
            forceReturnToPatrol();
            return;
        }

        body.setTransform(x, y, body.getAngle());
        body.setLinearVelocity(vx, vy);
        pathNavigator.clear();
        if (chasing) {
            state = State.CHASE;
            lastSeenPos.set(x, y);
            targetPos.set(x, y);
            chaseMemoryTimer = chaseMemoryDuration;
        } else {
            forceReturnToPatrol();
        }
    }

    public boolean isActive() {
        return active;
    }

    public boolean isChasing() {
        return state == State.CHASE;
    }

    public boolean isAlerted() {
        return isAlertedState();
    }

    public int getAlertEventId() {
        return alertEventId;
    }

    public boolean isFacingRight() {
        return visuals.isFacingRight();
    }

    public boolean hasLineOfSightTo(Vector2 target) {
        if (!active || target == null) {
            return false;
        }
        return hasLineOfSight(target);
    }

    public void setActive(boolean isActive) {
        active = isActive;
        body.setActive(isActive);
        if (!isActive) {
            body.setLinearVelocity(0, 0);
        }
    }

    public void setPatrolPoints(Array<Vector2> points) {
        patrolPoints.clear();
        if (points != null && points.size > 0) {
            customPatrolPointsAssigned = true;
            for (Vector2 point : points) {
                patrolPoints.add(new Vector2(point));
            }
            patrolIndex = 0;
            targetPos.set(patrolPoints.get(0));
            pathNavigator.clear();
            return;
        }

        customPatrolPointsAssigned = false;
        patrolPoints.add(new Vector2(spawnPos));
        patrolIndex = 0;
        targetPos.set(spawnPos);
        pathNavigator.clear();
    }

    public void setNavigationSource(NavigationSource navigationSource) {
        pathNavigator.setNavigationSource(navigationSource);
        if (!customPatrolPointsAssigned) {
            generateDefaultPatrolPoints(navigationSource);
        }
    }

    private void updateState(Player primaryPlayer, Player secondaryPlayer, float delta) {
        Vector2 myPos = body.getPosition();
        if (alertTimer > 0f) {
            alertTimer -= delta;
        }
        if (forcedChaseTimer > 0f) {
            forcedChaseTimer -= delta;
            if (forcedChaseTimer <= 0f) {
                forcedChaseTimer = 0f;
                forcedChaseTarget = null;
            }
        }

        Player chaseTarget = selectChaseTarget(primaryPlayer, secondaryPlayer, myPos);
        if (chaseTarget != null) {
            Vector2 chaseTargetPos = chaseTarget.getPosition();
            state = State.CHASE;
            lastSeenPos.set(chaseTargetPos);
            chaseMemoryTimer = chaseMemoryDuration;
            targetPos.set(chaseTargetPos);
            return;
        }

        if (state == State.CHASE) {
            chaseMemoryTimer -= delta;
            if (chaseMemoryTimer > 0f) {
                targetPos.set(lastSeenPos);
            } else if (investigateTimer > 0f || alertTimer > 0f) {
                state = State.INVESTIGATE;
                targetPos.set(investigateTarget);
            } else {
                forceReturnToPatrol();
            }
        } else if (state == State.INVESTIGATE) {
            investigateTimer -= delta;
            updateInvestigateSearch(myPos, delta);
            targetPos.set(investigateTarget);
            if (investigateTimer <= 0f && alertTimer <= 0f && myPos.dst(investigateTarget) <= arriveDistance) {
                forceReturnToPatrol();
            }
        } else if (patrolPoints.size > 0) {
            targetPos.set(patrolPoints.get(patrolIndex));
        } else {
            targetPos.set(spawnPos);
        }
    }

    private Player selectChaseTarget(Player primaryPlayer, Player secondaryPlayer, Vector2 myPos) {
        Player bestTarget = null;
        float bestDistanceSquared = Float.MAX_VALUE;

        bestTarget = chooseBetterChaseTarget(bestTarget, primaryPlayer, myPos, bestDistanceSquared);
        if (bestTarget != null) {
            bestDistanceSquared = myPos.dst2(bestTarget.getPosition());
        }

        Player secondaryTarget = chooseBetterChaseTarget(bestTarget, secondaryPlayer, myPos, bestDistanceSquared);
        return secondaryTarget != null ? secondaryTarget : bestTarget;
    }

    private Player chooseBetterChaseTarget(Player currentBest, Player candidate, Vector2 myPos, float currentBestDistanceSquared) {
        if (candidate == null || candidate.isDowned()) {
            return currentBest;
        }
        if (forcedChaseTarget != null && candidate != forcedChaseTarget) {
            return currentBest;
        }

        Vector2 playerPos = candidate.getPosition();
        float distToPlayer = myPos.dst(playerPos);
        if (distToPlayer > getCurrentViewRange() || !hasLineOfSight(playerPos)) {
            return currentBest;
        }

        boolean playerNearInvestigateTarget = playerPos.dst2(investigateTarget)
            <= investigateCaptureRadius * investigateCaptureRadius;
        if (!shouldStartChase(distToPlayer, playerNearInvestigateTarget)) {
            return currentBest;
        }

        float distanceSquared = distToPlayer * distToPlayer;
        if (currentBest == null || distanceSquared < currentBestDistanceSquared) {
            return candidate;
        }
        return currentBest;
    }

    private boolean isAlertedState() {
        return state != State.PATROL || alertTimer > 0f || forcedChaseTimer > 0f;
    }

    private Vector2 resolveMovementTarget(Vector2 myPos, float delta) {
        if (pathNavigator.canMoveDirectly(myPos, targetPos)) {
            pathNavigator.clear();
            return targetPos;
        }
        Vector2 moveTarget = pathNavigator.resolveMovementTarget(myPos, targetPos, delta, this::hasLineOfSight);
        if (moveTarget == myPos) {
            body.setLinearVelocity(0f, 0f);
        }
        return moveTarget;
    }

    private boolean hasLineOfSight(Vector2 from, Vector2 to) {
        if (!isFinitePoint(from) || !isFinitePoint(to) || from.dst2(to) <= 0.0001f) {
            return true;
        }
        final boolean[] blocked = {false};
        body.getWorld().rayCast((fixture, point, normal, fraction) -> {
            Body candidateBody = fixture.getBody();
            if (isIgnoredNavigationBody(candidateBody)) {
                return -1f;
            }
            blocked[0] = true;
            return 0f;
        }, from, to);
        return !blocked[0];
    }

    private boolean isIgnoredNavigationBody(Body candidateBody) {
        if (candidateBody == null || candidateBody == body) {
            return true;
        }
        Object userData = candidateBody.getUserData();
        return "PLAYER".equals(userData)
            || "ENEMY".equals(userData)
            || isLabEnemyBody(userData);
    }

    private boolean isFinitePoint(Vector2 point) {
        return point != null
            && Float.isFinite(point.x)
            && Float.isFinite(point.y);
    }

    private boolean shouldStartChase(float distToPlayer, boolean playerNearInvestigateTarget) {
        if (distToPlayer <= contactChaseRange) {
            return true;
        }
        if (forcedChaseTimer > 0f) {
            return true;
        }
        return isAlertedState() && playerNearInvestigateTarget;
    }

    private float getCurrentViewRange() {
        return alertTimer > 0f ? alertViewRange : viewRange;
    }

    private float getSpeedForState() {
        switch (state) {
            case CHASE:
                return chaseSpeed;
            case INVESTIGATE:
                return investigateSpeed;
            default:
                return patrolSpeed;
        }
    }

    private void onArrived(float delta) {
        switch (state) {
            case PATROL:
                updatePatrolWait(delta);
                break;
            case INVESTIGATE:
                retargetInvestigatePoint();
                if (investigateTimer <= 0f && alertTimer <= 0f) {
                    forceReturnToPatrol();
                }
                break;
            case CHASE:
                break;
        }
    }

    private void updatePatrolWait(float delta) {
        if (patrolPoints.size <= 1) {
            return;
        }
        patrolWaitTimer += delta;
        if (patrolWaitTimer < patrolWaitDuration) {
            return;
        }
        patrolWaitTimer = 0f;
        patrolIndex = (patrolIndex + 1) % patrolPoints.size;
        targetPos.set(patrolPoints.get(patrolIndex));
    }

    private void updateInvestigateSearch(Vector2 myPos, float delta) {
        if (!investigateAnchorReached) {
            investigateTarget.set(investigateAnchor);
            if (myPos.dst2(investigateAnchor) <= (arriveDistance * arriveDistance)) {
                investigateAnchorReached = true;
                investigateRetargetTimer = 0f;
            }
            return;
        }

        investigateRetargetTimer -= delta;
        boolean reachedSearchPoint = myPos.dst2(investigateTarget) <= (arriveDistance * arriveDistance);
        if (investigateRetargetTimer <= 0f || reachedSearchPoint) {
            retargetInvestigatePoint();
        }
    }

    private void retargetInvestigatePoint() {
        float searchProgress = 1f - MathUtils.clamp(investigateTimer / investigateDuration, 0f, 1f);
        float frenzyWeight = MathUtils.clamp(
            1f - Math.max(0f, searchProgress - (investigatePeakDuration / investigateDuration)),
            0.25f,
            1f
        );
        float angle = MathUtils.random(0f, MathUtils.PI2);
        float maxRadius = MathUtils.lerp(investigateSearchRadius, investigateSearchRadius * 0.45f, searchProgress);
        float minRadius = Math.max(0.6f, maxRadius * 0.25f);
        float distance = MathUtils.random(minRadius, maxRadius);
        investigateTarget.set(
            investigateAnchor.x + MathUtils.cos(angle) * distance,
            investigateAnchor.y + MathUtils.sin(angle) * distance
        );
        float minRetarget = MathUtils.lerp(investigateRetargetMin, investigateRetargetMin * 2.2f, searchProgress);
        float maxRetarget = MathUtils.lerp(investigateRetargetMax, investigateRetargetMax * 2.4f, searchProgress);
        investigateRetargetTimer = MathUtils.random(minRetarget, maxRetarget) / frenzyWeight;
    }

    private boolean hasLineOfSight(Vector2 target) {
        return hasLineOfSight(body.getPosition(), target);
    }

    private boolean isLabEnemyBody(Object userData) {
        return userData instanceof String && ((String) userData).startsWith("LAB_ENEMY");
    }

    private void generateDefaultPatrolPoints(NavigationSource navigationSource) {
        patrolPoints.clear();
        patrolPoints.add(new Vector2(spawnPos));
        if (navigationSource == null) {
            patrolIndex = 0;
            targetPos.set(spawnPos);
            return;
        }

        float baseAngle = MathUtils.random(0f, MathUtils.PI2);
        for (int i = 0; i < DEFAULT_PATROL_CANDIDATE_COUNT && patrolPoints.size < DEFAULT_PATROL_TARGET_POINTS; i++) {
            float angle = baseAngle + (MathUtils.PI2 / DEFAULT_PATROL_CANDIDATE_COUNT) * i;
            float radius = MathUtils.random(DEFAULT_PATROL_MIN_RADIUS, DEFAULT_PATROL_MAX_RADIUS);
            Vector2 candidate = new Vector2(
                spawnPos.x + MathUtils.cos(angle) * radius,
                spawnPos.y + MathUtils.sin(angle) * radius
            );
            if (!isPatrolCandidateReachable(navigationSource, candidate)) {
                continue;
            }
            patrolPoints.add(candidate);
        }

        if (patrolPoints.size <= 1) {
            for (int i = 0; i < DEFAULT_PATROL_CANDIDATE_COUNT && patrolPoints.size < 2; i++) {
                float angle = MathUtils.random(0f, MathUtils.PI2);
                float radius = MathUtils.random(DEFAULT_PATROL_MIN_RADIUS * 0.6f, DEFAULT_PATROL_MAX_RADIUS * 0.75f);
                Vector2 candidate = new Vector2(
                    spawnPos.x + MathUtils.cos(angle) * radius,
                    spawnPos.y + MathUtils.sin(angle) * radius
                );
                if (isPatrolCandidateReachable(navigationSource, candidate)) {
                    patrolPoints.add(candidate);
                }
            }
        }

        patrolIndex = 0;
        targetPos.set(patrolPoints.get(0));
        pathNavigator.clear();
    }

    private boolean isPatrolCandidateReachable(NavigationSource navigationSource, Vector2 candidate) {
        if (candidate == null || candidate.dst2(spawnPos) < 1.0f) {
            return false;
        }
        if (navigationSource.isLineClear(spawnPos, candidate, DEFAULT_PATROL_CLEARANCE)) {
            return true;
        }
        Array<Vector2> path = navigationSource.findPath(spawnPos, candidate, DEFAULT_PATROL_CLEARANCE);
        return path != null && path.size > 0;
    }
}
