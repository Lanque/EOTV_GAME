package ee.eotv.echoes.server.room.support;

import ee.eotv.echoes.entities.Generator;
import ee.eotv.echoes.entities.Lever;
import ee.eotv.echoes.entities.Player;
import ee.eotv.echoes.gameplay.GameplayRules;
import ee.eotv.echoes.net.NetMessages;
import ee.eotv.echoes.world.level.LevelManager;

public final class GameRoomInteractionResolver {
    public static final class Targets {
        private final Generator hostGenerator;
        private final Generator guestGenerator;
        private final Lever hostLever;
        private final Lever guestLever;

        public Targets(Generator hostGenerator, Generator guestGenerator, Lever hostLever, Lever guestLever) {
            this.hostGenerator = hostGenerator;
            this.guestGenerator = guestGenerator;
            this.hostLever = hostLever;
            this.guestLever = guestLever;
        }

        public Generator getHostGenerator() {
            return hostGenerator;
        }

        public Generator getGuestGenerator() {
            return guestGenerator;
        }

        public Lever getHostLever() {
            return hostLever;
        }

        public Lever getGuestLever() {
            return guestLever;
        }
    }

    private final float reviveRange;
    private final float generatorRepairRange;
    private final float leverInteractRange;

    public GameRoomInteractionResolver(float reviveRange, float generatorRepairRange, float leverInteractRange) {
        this.reviveRange = reviveRange;
        this.generatorRepairRange = generatorRepairRange;
        this.leverInteractRange = leverInteractRange;
    }

    public Targets resolve(Player hostPlayer, Player guestPlayer,
                           NetMessages.InputState hostInput, NetMessages.InputState guestInput,
                           LevelManager levelManager) {
        boolean hasGuest = guestPlayer != null;
        boolean hostHoldRepair = hostInput != null && hostInput.revive;
        boolean guestHoldRepair = guestInput != null && guestInput.revive;

        boolean hostAttemptRevive = hasGuest
            && GameplayRules.isAttemptingRevive(hostPlayer, guestPlayer, hostHoldRepair, reviveRange);
        boolean guestAttemptRevive = hasGuest
            && GameplayRules.isAttemptingRevive(guestPlayer, hostPlayer, guestHoldRepair, reviveRange);

        Generator hostTarget = (!hostPlayer.isDowned() && hostHoldRepair && !hostAttemptRevive)
            ? GameplayRules.findRepairTarget(hostPlayer, levelManager.getInteractiveRepairTargets(), generatorRepairRange) : null;
        Generator guestTarget = (hasGuest && !guestPlayer.isDowned() && guestHoldRepair && !guestAttemptRevive)
            ? GameplayRules.findRepairTarget(guestPlayer, levelManager.getInteractiveRepairTargets(), generatorRepairRange) : null;
        Lever hostLeverTarget = (!hostPlayer.isDowned() && hostHoldRepair && !hostAttemptRevive)
            ? GameplayRules.findLeverTarget(hostPlayer, levelManager.getLevers(), leverInteractRange) : null;
        Lever guestLeverTarget = (hasGuest && !guestPlayer.isDowned() && guestHoldRepair && !guestAttemptRevive)
            ? GameplayRules.findLeverTarget(guestPlayer, levelManager.getLevers(), leverInteractRange) : null;

        if (hostLeverTarget != null) {
            hostTarget = null;
        }
        if (guestLeverTarget != null) {
            guestTarget = null;
        }

        hostPlayer.setFrozen(hostTarget != null || hostLeverTarget != null);
        if (hasGuest) {
            guestPlayer.setFrozen(guestTarget != null || guestLeverTarget != null);
        }

        return new Targets(hostTarget, guestTarget, hostLeverTarget, guestLeverTarget);
    }

    public Targets resolveSolo(Player player, NetMessages.InputState input, LevelManager levelManager) {
        boolean holdRepair = input != null && input.revive;
        Generator generatorTarget = (!player.isDowned() && holdRepair)
            ? GameplayRules.findRepairTarget(player, levelManager.getInteractiveRepairTargets(), generatorRepairRange) : null;
        Lever leverTarget = (!player.isDowned() && holdRepair)
            ? GameplayRules.findLeverTarget(player, levelManager.getLevers(), leverInteractRange) : null;
        if (leverTarget != null) {
            generatorTarget = null;
        }

        player.setFrozen(generatorTarget != null || leverTarget != null);
        return new Targets(null, generatorTarget, null, leverTarget);
    }
}
