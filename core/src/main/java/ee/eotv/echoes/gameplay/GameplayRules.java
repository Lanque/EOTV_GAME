package ee.eotv.echoes.gameplay;

import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;

/**
 * Shared gameplay helper rules used by singleplayer, multiplayer client and server.
 */
public final class GameplayRules {
    private GameplayRules() {
    }

    /**
     * Checks whether helper is actively reviving target.
     */
    public static boolean isAttemptingRevive(Player helper, Player target, boolean isHolding, float reviveRange) {
        return helper != null
            && target != null
            && isHolding
            && !helper.isDowned()
            && target.isDowned()
            && helper.getPosition().dst(target.getPosition()) <= reviveRange;
    }

    /**
     * Finds closest unrepaired generator inside interaction range.
     */
    public static Generator findRepairTarget(Player player, Iterable<Generator> generators, float repairRange) {
        if (player == null || generators == null) {
            return null;
        }
        Generator closest = null;
        float bestDist = repairRange;
        for (Generator generator : generators) {
            if (generator.isRepaired()) {
                continue;
            }
            float dist = player.getPosition().dst(generator.getPosition());
            if (dist <= bestDist) {
                bestDist = dist;
                closest = generator;
            }
        }
        return closest;
    }

    public static Lever findLeverTarget(Player player, Iterable<Lever> levers, float interactRange) {
        if (player == null || levers == null) {
            return null;
        }
        Lever closest = null;
        float bestDist = interactRange;
        for (Lever lever : levers) {
            if (lever.isActivated()) {
                continue;
            }
            float dist = player.getPosition().dst(lever.getPosition());
            if (dist <= bestDist) {
                bestDist = dist;
                closest = lever;
            }
        }
        return closest;
    }
}
