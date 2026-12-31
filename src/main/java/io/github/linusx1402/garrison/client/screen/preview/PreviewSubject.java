package io.github.linusx1402.garrison.client.screen.preview;

import io.github.linusx1402.garrison.naming.GuardGender;
import io.github.linusx1402.garrison.network.GuardEquipment;
import io.github.linusx1402.garrison.network.GuardVitals;
import io.github.linusx1402.garrison.network.RideInfo;
import java.util.Optional;

/**
 * What the 3D preview needs to draw one guard, whatever list it came from (a desk entry or a Personal Guards row).
 * {@code label} is the shown name (with its number), used for the seat tags and the narration.
 */
public record PreviewSubject(int entityId, String label, GuardGender gender, GuardEquipment equipment,
                             Optional<GuardVitals> vitals, Optional<RideInfo> ride) {
    public PreviewSubject {
        if (label == null) label = "";
        if (gender == null) gender = GuardGender.NEUTRAL;
        if (equipment == null) equipment = GuardEquipment.EMPTY;
        if (vitals == null) vitals = Optional.empty();
        if (ride == null) ride = Optional.empty();
    }
}
