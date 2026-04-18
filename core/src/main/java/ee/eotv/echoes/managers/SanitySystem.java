package ee.eotv.echoes.managers;

import com.badlogic.gdx.math.MathUtils;
import ee.eotv.echoes.entities.Player;

import java.util.IdentityHashMap;
import java.util.Map;

public class SanitySystem {
    private static final float SANITY_DARKNESS_DECAY = 1.35f;
    private static final float SANITY_ISOLATION_DECAY = 0.85f;
    private static final float SANITY_LIGHT_REGEN = 0.35f;
    private static final float SANITY_SAFEZONE_REGEN = 4.8f;
    private static final float SANITY_TEAM_REGEN = 1.4f;
    private static final float SANITY_TEAM_LIGHT_BONUS_REGEN = 1.6f;
    private static final float SANITY_THREAT_DECAY = 4.25f;

    public static final class Context {
        private boolean hasTeammate;
        private boolean inDarkness;
        private boolean nearTeammate;
        private boolean teammateLightOn;
        private boolean inSafeZone;
        private boolean underThreat;

        public boolean hasTeammate() {
            return hasTeammate;
        }

        public Context setHasTeammate(boolean hasTeammate) {
            this.hasTeammate = hasTeammate;
            return this;
        }

        public boolean isInDarkness() {
            return inDarkness;
        }

        public Context setInDarkness(boolean inDarkness) {
            this.inDarkness = inDarkness;
            return this;
        }

        public boolean isNearTeammate() {
            return nearTeammate;
        }

        public Context setNearTeammate(boolean nearTeammate) {
            this.nearTeammate = nearTeammate;
            return this;
        }

        public boolean isTeammateLightOn() {
            return teammateLightOn;
        }

        public Context setTeammateLightOn(boolean teammateLightOn) {
            this.teammateLightOn = teammateLightOn;
            return this;
        }

        public boolean isInSafeZone() {
            return inSafeZone;
        }

        public Context setInSafeZone(boolean inSafeZone) {
            this.inSafeZone = inSafeZone;
            return this;
        }

        public boolean isUnderThreat() {
            return underThreat;
        }

        public Context setUnderThreat(boolean underThreat) {
            this.underThreat = underThreat;
            return this;
        }
    }

    public static final class Outcome {
        private float overlayAlpha;
        private boolean playHallucinationStep;
        private boolean triggerScream;
        private float screamRadius;
        private boolean triggerPhantomRush;

        public float getOverlayAlpha() {
            return overlayAlpha;
        }

        public boolean shouldPlayHallucinationStep() {
            return playHallucinationStep;
        }

        public boolean shouldTriggerScream() {
            return triggerScream;
        }

        public float getScreamRadius() {
            return screamRadius;
        }

        public boolean shouldTriggerPhantomRush() {
            return triggerPhantomRush;
        }
    }

    private static final class RuntimeState {
        float hallucinationTimer = 0f;
        float screamCooldown = 6f;
        float phantomCooldown = 4.5f;
    }

    private final Map<Player, RuntimeState> states = new IdentityHashMap<>();

    public Outcome update(Player player, float delta, Context context) {
        RuntimeState rs = states.computeIfAbsent(player, p -> new RuntimeState());

        float sanityDelta = 0f;
        if (context.isInSafeZone()) {
            sanityDelta += SANITY_SAFEZONE_REGEN;
        } else if (context.hasTeammate() && context.isNearTeammate()) {
            // Near teammate: sanity should not decay, only recover.
            sanityDelta += SANITY_TEAM_REGEN;
            if (context.isTeammateLightOn() || (player.isLightOn() && player.canUseFlashlight())) {
                sanityDelta += SANITY_TEAM_LIGHT_BONUS_REGEN;
            }
        } else {
            if (context.isInDarkness()) sanityDelta -= SANITY_DARKNESS_DECAY;
            if (context.hasTeammate() && !context.isNearTeammate()) sanityDelta -= SANITY_ISOLATION_DECAY;
            if (player.isLightOn() && player.canUseFlashlight()) sanityDelta += SANITY_LIGHT_REGEN;
        }
        if (context.isUnderThreat()) {
            sanityDelta -= SANITY_THREAT_DECAY;
        }
        player.setSanity(player.getSanity() + sanityDelta * delta);
        return buildOutcome(player, rs, delta, true);
    }

    public Outcome updateEffectsOnly(Player player, float delta) {
        RuntimeState rs = states.computeIfAbsent(player, p -> new RuntimeState());
        return buildOutcome(player, rs, delta, false);
    }

    private Outcome buildOutcome(Player player, RuntimeState rs, float delta, boolean allowScream) {
        Outcome out = new Outcome();

        float sanity = player.getSanity();
        out.overlayAlpha = Math.max(0f, (45f - sanity) / 45f) * 0.18f;

        if (sanity <= 40f) {
            rs.hallucinationTimer += delta;
            float interval = sanity <= 20f ? 2.5f : 4.2f;
            if (rs.hallucinationTimer >= interval) {
                rs.hallucinationTimer = 0f;
                out.playHallucinationStep = MathUtils.randomBoolean(sanity <= 20f ? 0.75f : 0.4f);
            }
        } else {
            rs.hallucinationTimer = 0f;
        }

        rs.screamCooldown -= delta;
        if (allowScream && sanity <= 15f && rs.screamCooldown <= 0f) {
            out.triggerScream = true;
            out.screamRadius = sanity <= 5f ? 30f : 24f;
            rs.screamCooldown = sanity <= 5f ? 3.5f : 6.0f;
        }

        rs.phantomCooldown -= delta;
        if (sanity <= 35f && rs.phantomCooldown <= 0f) {
            float chance = sanity <= 15f ? 0.8f : 0.45f;
            if (MathUtils.randomBoolean(chance)) {
                out.triggerPhantomRush = true;
            }
            rs.phantomCooldown = sanity <= 15f ? 3.4f : 5.2f;
        }

        return out;
    }
}
