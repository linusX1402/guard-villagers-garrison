package io.github.linusx1402.garrison.network;

import io.netty.buffer.ByteBuf;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * Where exactly a guard serves, shared by every view that lists guards (loaded or from the roster).
 *
 * @param post   the territory or camp post it holds
 * @param route  the patrol route it was assigned; empty with role PATROL means the territory's first one
 * @param number its fixed number among guards with the same shown name, 0 when it has none (shown as "Ulf #2")
 * @param home   its stored home
 * @param place  the shown name of the place it serves (post, route or area), empty when it has none
 * @param mode   how it roams while idle at home
 * @param mayRoam it is a settlement member with a home of its own, so "Roam settlement" is offered
 */
public record GuardAssignment(Optional<UUID> post, Optional<UUID> route, int number, Optional<GlobalPos> home, String place,
                              HomeMode mode, boolean mayRoam) {
    public static final GuardAssignment NONE = new GuardAssignment(Optional.empty(), Optional.empty(), 0, Optional.empty());

    public GuardAssignment {
        if (place == null) place = "";
        if (mode == null) mode = HomeMode.NONE;
        if (place.length() > NetLimits.TEXT) place = place.substring(0, NetLimits.TEXT);
    }

    public GuardAssignment(Optional<UUID> post, Optional<UUID> route, int number, Optional<GlobalPos> home, String place) {
        this(post, route, number, home, place, HomeMode.NONE, false);
    }

    public GuardAssignment(Optional<UUID> post, Optional<UUID> route, int number, Optional<GlobalPos> home) {
        this(post, route, number, home, "");
    }

    /** With the roaming mode worked out from the role, the home and the member settlement's centre ({@code centre} empty: no settlement). */
    public static GuardAssignment of(Optional<UUID> post, Optional<UUID> route, int number, Optional<GlobalPos> home, String place,
                                     io.github.linusx1402.garrison.model.GuardRole role, Optional<GlobalPos> centre) {
        return new GuardAssignment(post, route, number, home, place, HomeMode.of(role, home, centre), HomeMode.mayRoam(role, home, centre));
    }

    public static final StreamCodec<ByteBuf, GuardAssignment> STREAM_CODEC = StreamCodec.composite(
            ActionCodecs.OPTIONAL_UUID, GuardAssignment::post,
            ActionCodecs.OPTIONAL_UUID, GuardAssignment::route,
            ByteBufCodecs.VAR_INT, GuardAssignment::number,
            ByteBufCodecs.optional(GlobalPos.STREAM_CODEC), GuardAssignment::home,
            ByteBufCodecs.stringUtf8(NetLimits.TEXT), GuardAssignment::place,
            HomeMode.STREAM_CODEC, GuardAssignment::mode,
            ByteBufCodecs.BOOL, GuardAssignment::mayRoam,
            GuardAssignment::new);
}
