package io.github.linusx1402.garrison.rules;

/**
 * Where a released guard goes (spec Phase 3, "Village guards"): back to the village it was recruited from as an unowned
 * member if that village still exists and has room; a member of another settlement with no origin stays in it as an unowned member; otherwise it becomes a stray. Pure, for unit tests; used by both the
 * Release card and {@code /garrison release}.
 */
public final class ReleaseRule {
    private ReleaseRule() {}

    public enum Target {
        /** An unowned member of its origin: memberSince now (or kept, when it already is a member there). */
        ORIGIN,
        /** Already a member of its origin: it stays there as an unowned member and keeps its slot. */
        STAY_MEMBER,
        /** No owner, no membership (the origin is kept). */
        STRAY
    }

    /**
     * @param originExists     the guard has an origin and that settlement still exists
     * @param originSameLevel  the origin is in the guard's dimension (a guard cannot walk to another one, so another
     *                         dimension counts as no room)
     * @param originHasRoom    the origin is below its settlement cap
     * @param memberOfOrigin   the guard is a member of its origin right now
     */
    public static Target target(boolean originExists, boolean originSameLevel, boolean originHasRoom, boolean memberOfOrigin) {
        return target(originExists, originSameLevel, originHasRoom, memberOfOrigin, false);
    }

    /**
     * As above; {@code memberOfAny}: the guard is a member of some existing settlement. With no origin to go to it then
     * stays there as an unowned member instead of becoming a stray.
     */
    public static Target target(boolean originExists, boolean originSameLevel, boolean originHasRoom, boolean memberOfOrigin,
                                boolean memberOfAny) {
        if (!originExists) return memberOfAny ? Target.STAY_MEMBER : Target.STRAY;
        if (memberOfOrigin) return Target.STAY_MEMBER;
        if (!originSameLevel || !originHasRoom) return Target.STRAY;
        return Target.ORIGIN;
    }
}
