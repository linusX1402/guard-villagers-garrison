package io.github.linusx1402.garrison.naming;

/** Which name lists a guard or settlement draws from. Derived from the biome, never saved. */
public enum NameStyle {
    /** Central European; today's style and the fallback. */
    CENTRAL("central", false),
    /** Scandinavian. */
    NORTHERN("northern", false),
    /** Arabic, for deserts. */
    ARABIC("arabic", true),
    /** West and East African, for savanna and jungle. */
    AFRICAN("african", true);

    private final String suffix;
    private final boolean simpleEpithetsOnly;

    NameStyle(String suffix, boolean simpleEpithetsOnly) {
        this.suffix = suffix;
        this.simpleEpithetsOnly = simpleEpithetsOnly;
    }

    /** Used in file names: {@code first_names_<suffix>.txt}. */
    public String fileSuffix() {
        return suffix;
    }

    /** True if epithets are limited to the "the X" form (no surnames like "Crowfoot"). */
    public boolean simpleEpithetsOnly() {
        return simpleEpithetsOnly;
    }
}
