package ee.eotv.echoes.server.room.system;

import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.managers.SanitySystem;
import ee.eotv.echoes.util.GameLog;
import ee.eotv.echoes.world.level.LevelManager;

public final class GameRoomSanitySystemSupport {
    public interface ScreamHandler {
        void onScream(Player source, float radius);
    }

    private static final String LOG_SOURCE = "GameRoom";
    private static final float TEAM_SANITY_RANGE = 8f;

    private final int roomId;
    private final SanitySystem sanitySystem;
    private final LevelManager levelManager;

    private float sanityTelemetryTimer = 0f;
    private float sanityAccum = 0f;
    private int sanitySamples = 0;
    private int screamEvents = 0;

    public GameRoomSanitySystemSupport(int roomId, SanitySystem sanitySystem, LevelManager levelManager) {
        this.roomId = roomId;
        this.sanitySystem = sanitySystem;
        this.levelManager = levelManager;
    }

    public void updateSanityForPlayers(float delta, Player primaryPlayer, Player secondaryPlayer, ScreamHandler screamHandler) {
        if (primaryPlayer == null) {
            return;
        }
        boolean hasTeammate = secondaryPlayer != null;
        boolean teamLightOn = hasTeammate && (primaryPlayer.isLightOn() || secondaryPlayer.isLightOn());
        updatePlayerSanity(delta, primaryPlayer, secondaryPlayer, hasTeammate, teamLightOn, screamHandler);
        if (hasTeammate) {
            updatePlayerSanity(delta, secondaryPlayer, primaryPlayer, true, teamLightOn, screamHandler);
        }
    }

    public void sampleTelemetry(float delta, Player hostPlayer, Player guestPlayer) {
        sanityTelemetryTimer += delta;
        if (hostPlayer != null) {
            sanityAccum += hostPlayer.getSanity();
            sanitySamples++;
        }
        if (guestPlayer != null) {
            sanityAccum += guestPlayer.getSanity();
            sanitySamples++;
        }
        if (sanityTelemetryTimer < 10f) {
            return;
        }

        float avgSanity = sanitySamples > 0 ? (sanityAccum / sanitySamples) : 0f;
        GameLog.debug(LOG_SOURCE, "Room " + roomId + " sanity telemetry: avg=" + String.format("%.1f", avgSanity)
            + ", screams=" + screamEvents + ", players=" + (guestPlayer != null ? 2 : 1));
        sanityTelemetryTimer = 0f;
        sanityAccum = 0f;
        sanitySamples = 0;
        screamEvents = 0;
    }

    private void updatePlayerSanity(float delta, Player player, Player teammate, boolean hasTeammate,
                                    boolean teamLightOn, ScreamHandler screamHandler) {
        boolean inSafeZone = levelManager.isInSafeZone(player.getPosition().x, player.getPosition().y);
        boolean nearTeammate = teammate == null || player.getPosition().dst(teammate.getPosition()) <= TEAM_SANITY_RANGE;
        SanitySystem.Context context = new SanitySystem.Context()
            .setHasTeammate(hasTeammate)
            .setInDarkness(!player.isLightOn() && !inSafeZone)
            .setNearTeammate(nearTeammate)
            .setTeammateLightOn(teamLightOn)
            .setInSafeZone(inSafeZone)
            .setUnderThreat(levelManager.isPlayerUnderThreat(player));
        SanitySystem.Outcome outcome = sanitySystem.update(player, delta, context);
        if (outcome.shouldTriggerScream()) {
            screamEvents++;
            screamHandler.onScream(player, outcome.getScreamRadius());
        }
    }
}
