package io.github.linusx1402.garrison.model;

import org.jetbrains.annotations.Nullable;

/** The shown name of a camp route: "Camp route n" when it has none. */
public final class CampRoutes {
    public static final String PREFIX = "Camp route";

    private CampRoutes() {}

    /** {@code name}, or "Camp route n" (n = {@code index + 1}) when it is blank or the legacy default "Camp route". */
    public static String shown(@Nullable String name, int index) {
        return name == null || name.isBlank() || name.equals(PREFIX) ? PREFIX + " " + (index + 1) : name;
    }
}
