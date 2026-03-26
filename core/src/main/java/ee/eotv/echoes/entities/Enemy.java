package ee.eotv.echoes.entities;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.SpriteBatch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.Body;
import com.badlogic.gdx.physics.box2d.BodyDef;
import com.badlogic.gdx.physics.box2d.CircleShape;
import com.badlogic.gdx.physics.box2d.World;
import com.badlogic.gdx.utils.Array;

public class Enemy {
    protected final Body body;
    private final Vector2 targetPos;
    private final Vector2 spawnPos;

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
    private final Vector2 navigationWaypoint = new Vector2();
    private boolean navigationWaypointActive = false;
    private float navigationRepathTimer = 0f;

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
    private float navigationRepathInterval = 0.18f;
    private float navigationWaypointReachDistance = 0.4f;
    private float navigationProbeRadius = 0.34f;
    private Player forcedChaseTarget = null;

    private Texture texture;
    private Animation<TextureRegion> walkAnimation;
    private TextureRegion idleFrame;
    private float stateTime;
    private boolean facingRight = true;

    private float width = 1.0f;
    private float height = 1.0f;
    private boolean active = true;

    private float drawOffsetX = 0f;
    private float drawOffsetY = 0.1f;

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

        if (Gdx.gl != null) {
            texture = new Texture(Gdx.files.internal("images/characters.png"));

            int frameWidth = 20;
            int frameHeight = 35;
            int startX = 9;
            int startY = 3;
            int padding = 12;

            TextureRegion[] walkFrames = new TextureRegion[4];
            for (int i = 0; i < 4; i++) {
                walkFrames[i] = new TextureRegion(
                    texture,
                    startX + (i * (frameWidth + padding)),
                    startY,
                    frameWidth,
                    frameHeight
                );
            }

            walkAnimation = new Animation<>(0.15f, walkFrames);
            idleFrame = new TextureRegion(texture, startX, startY, frameWidth, frameHeight);
        }

        stateTime = 0f;
        if (patrolPoints.size > 0) {
            targetPos.set(patrolPoints.get(0));
        }
    }

    public void investigate(float x, float y) {
        investigateAnchor.set(x, y);
        investigateTarget.set(x, y);
        investigateTimer = Math.max(investigateTimer, investigateDuration);
        investigateRetargetTimer = 0f;
        investigateAnchorReached = false;
        alertTimer = Math.max(alertTimer, alertDuration);
        if (state != State.CHASE) {
            state = State.INVESTIGATE;
        }
    }

    public void triggerAggro(float durationSeconds) {
        forcedChaseTimer = Math.max(forcedChaseTimer, durationSeconds);
        forcedChaseTarget = null;
        alertTimer = Math.max(alertTimer, alertDuration + durationSeconds);
        if (state == State.PATROL) {
            state = State.INVESTIGATE;
        }
    }

    public void triggerAggroOn(Player target, float durationSeconds) {
        forcedChaseTarget = target;
        forcedChaseTimer = Math.max(forcedChaseTimer, durationSeconds);
        alertTimer = Math.max(alertTimer, alertDuration + durationSeconds);
        if (state == State.PATROL) {
            state = State.INVESTIGATE;
        }
    }

    public void update(Player player, float delta) {
        update(player, null, delta);
    }

    public void update(Player primaryPlayer, Player secondaryPlayer, float delta) {
        if (!active) {
            return;
        }

        updateState(primaryPlayer, secondaryPlayer, delta);

        Vector2 myPos = body.getPosition();
        Vector2 moveTarget = resolveMovementTarget(myPos, delta);
        boolean movingToWaypoint = navigationWaypointActive && moveTarget == navigationWaypoint;
        float distToTarget = myPos.dst(moveTarget);
        if (distToTarget > arriveDistance) {
            Vector2 dir = new Vector2(moveTarget.x - myPos.x, moveTarget.y - myPos.y);
            float speed = getSpeedForState();
            body.setLinearVelocity(dir.nor().scl(speed));

            if (dir.x > 0) {
                facingRight = true;
            }
            if (dir.x < 0) {
                facingRight = false;
            }
            return;
        }

        body.setLinearVelocity(0, 0);
        if (movingToWaypoint) {
            clearNavigationWaypoint();
            return;
        }
        if (myPos.dst(targetPos) <= arriveDistance) {
            onArrived(delta);
        }
    }

    public void render(SpriteBatch batch) {
        if (!active || texture == null || walkAnimation == null || idleFrame == null) {
            return;
        }

        stateTime += Gdx.graphics.getDeltaTime();
        TextureRegion currentFrame = body.getLinearVelocity().len() > 0.1f
            ? walkAnimation.getKeyFrame(stateTime, true)
            : idleFrame;

        if (!facingRight && !currentFrame.isFlipX()) {
            currentFrame.flip(true, false);
        } else if (facingRight && currentFrame.isFlipX()) {
            currentFrame.flip(true, false);
        }

        float drawX = body.getPosition().x - (width / 2f) + drawOffsetX;
        float drawY = body.getPosition().y - (height / 2f) + drawOffsetY;
        batch.draw(currentFrame, drawX, drawY, width, height);
    }

    public Vector2 getPosition() {
        return body.getPosition();
    }

    public Vector2 getVelocity() {
        return body.getLinearVelocity();
    }

    public void dispose() {
        if (texture != null) {
            texture.dispose();
        }
    }

    public void forceReturnToPatrol() {
        state = State.PATROL;
        patrolWaitTimer = 0f;
        investigateAnchorReached = false;
        forcedChaseTimer = 0f;
        forcedChaseTarget = null;
        clearNavigationWaypoint();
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
            facingRight = facingRightValue;
        } else {
            body.setLinearVelocity(0, 0);
        }
    }

    public void restoreState(float x, float y, float vx, float vy, boolean facingRightValue, boolean isActive, boolean chasing) {
        active = isActive;
        body.setActive(isActive);
        facingRight = facingRightValue;
        if (!isActive) {
            body.setLinearVelocity(0, 0);
            forceReturnToPatrol();
            return;
        }

        body.setTransform(x, y, body.getAngle());
        body.setLinearVelocity(vx, vy);
        clearNavigationWaypoint();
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
            for (Vector2 point : points) {
                patrolPoints.add(new Vector2(point));
            }
            patrolIndex = 0;
            targetPos.set(patrolPoints.get(0));
            return;
        }

        patrolPoints.add(new Vector2(spawnPos));
        patrolIndex = 0;
        targetPos.set(spawnPos);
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

    private boolean isAlerted() {
        return state != State.PATROL || alertTimer > 0f || forcedChaseTimer > 0f;
    }

    private Vector2 resolveMovementTarget(Vector2 myPos, float delta) {
        if (hasLineOfSight(targetPos)) {
            clearNavigationWaypoint();
            return targetPos;
        }

        if (navigationWaypointActive) {
            navigationRepathTimer -= delta;
            if (myPos.dst2(navigationWaypoint) <= navigationWaypointReachDistance * navigationWaypointReachDistance) {
                clearNavigationWaypoint();
            } else if (hasLineOfSight(navigationWaypoint) && navigationRepathTimer > 0f) {
                return navigationWaypoint;
            }
        }

        if (chooseNavigationWaypoint(myPos, targetPos)) {
            return navigationWaypoint;
        }

        body.setLinearVelocity(0f, 0f);
        return myPos;
    }

    private boolean chooseNavigationWaypoint(Vector2 myPos, Vector2 desiredTarget) {
        Vector2 baseDirection = new Vector2(desiredTarget).sub(myPos);
        if (baseDirection.isZero(0.001f)) {
            clearNavigationWaypoint();
            return false;
        }
        baseDirection.nor();

        float[] angleOffsets = {35f, -35f, 60f, -60f, 85f, -85f, 110f, -110f, 145f, -145f};
        float[] distances = {0.9f, 1.4f, 1.9f, 2.5f};
        Vector2 candidate = new Vector2();
        Vector2 bestCandidate = null;
        float bestScore = Float.MAX_VALUE;

        for (float distance : distances) {
            for (float angleOffset : angleOffsets) {
                candidate.set(baseDirection).rotateDeg(angleOffset).scl(distance).add(myPos);
                if (!isNavigablePoint(candidate) || !hasLineOfSight(candidate)) {
                    continue;
                }

                float score = candidate.dst2(desiredTarget) + (distance * 0.08f);
                if (hasLineOfSight(candidate, desiredTarget)) {
                    score -= 0.75f;
                }

                if (score < bestScore) {
                    bestScore = score;
                    if (bestCandidate == null) {
                        bestCandidate = new Vector2(candidate);
                    } else {
                        bestCandidate.set(candidate);
                    }
                }
            }
        }

        if (bestCandidate == null) {
            clearNavigationWaypoint();
            return false;
        }

        navigationWaypoint.set(bestCandidate);
        navigationWaypointActive = true;
        navigationRepathTimer = navigationRepathInterval;
        return true;
    }

    private boolean isNavigablePoint(Vector2 point) {
        final boolean[] blocked = {false};
        float minX = point.x - navigationProbeRadius;
        float minY = point.y - navigationProbeRadius;
        float maxX = point.x + navigationProbeRadius;
        float maxY = point.y + navigationProbeRadius;
        body.getWorld().QueryAABB(fixture -> {
            if (fixture == null || fixture.isSensor()) {
                return true;
            }
            Body candidateBody = fixture.getBody();
            if (isIgnoredNavigationBody(candidateBody)) {
                return true;
            }
            blocked[0] = true;
            return false;
        }, minX, minY, maxX, maxY);
        return !blocked[0];
    }

    private boolean hasLineOfSight(Vector2 from, Vector2 to) {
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

    private void clearNavigationWaypoint() {
        navigationWaypointActive = false;
        navigationRepathTimer = 0f;
    }

    private boolean shouldStartChase(float distToPlayer, boolean playerNearInvestigateTarget) {
        if (distToPlayer <= contactChaseRange) {
            return true;
        }
        if (forcedChaseTimer > 0f) {
            return true;
        }
        return isAlerted() && playerNearInvestigateTarget;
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
        final boolean[] blocked = {false};
        body.getWorld().rayCast((fixture, point, normal, fraction) -> {
            Object userData = fixture.getBody().getUserData();
            if (fixture.getBody() == body
                || "PLAYER".equals(userData)
                || "ENEMY".equals(userData)
                || isLabEnemyBody(userData)) {
                return -1f;
            }
            blocked[0] = true;
            return 0f;
        }, body.getPosition(), target);
        return !blocked[0];
    }

    private boolean isLabEnemyBody(Object userData) {
        return userData instanceof String && ((String) userData).startsWith("LAB_ENEMY");
    }
}
