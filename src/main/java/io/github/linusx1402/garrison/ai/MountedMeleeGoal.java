package io.github.linusx1402.garrison.ai;

import tallestegg.guardvillagers.common.entities.Guard;

/**
 * The base mod's melee chase, at full horse speed (modifier 1.0) while the guard rides: its constructor speed is fixed and
 * private, so the navigation's speed is set again after the base goal has issued its path. On foot it is the plain goal.
 */
public class MountedMeleeGoal extends Guard.GuardMeleeGoal {
    private static final double MOUNTED_SPEED = 1.0;

    private final Guard rider;

    public MountedMeleeGoal(Guard guard, double footSpeed, boolean followIfNotSeen) {
        super(guard, footSpeed, followIfNotSeen);
        this.rider = guard;
    }

    @Override
    public void start() {
        super.start();
        fixSpeed();
    }

    @Override
    public void tick() {
        super.tick();
        fixSpeed();
    }

    private void fixSpeed() {
        if (rider.isPassenger()) rider.getNavigation().setSpeedModifier(MOUNTED_SPEED);
    }
}
