package io.github.linusx1402.garrison.naming;

/** The grammatical gender of a guard's name, derived from the marked first-name lists. Never saved or sent. */
public enum GuardGender {
    MALE("male"),
    FEMALE("female"),
    NEUTRAL("");

    private final String suffix;

    GuardGender(String suffix) {
        this.suffix = suffix;
    }

    /** "male", "female" or "" (the neutral text). */
    public String suffix() {
        return suffix;
    }
}
