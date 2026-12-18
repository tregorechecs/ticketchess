package com.github.gcolin.school;

/** Normalized school establishment types (aligned with SharlyChess). */
public enum SchoolType {
    ECOLE("Ecole"),
    COLLEGE("College"),
    LYCEE("Lycee");

    private final String storedValue;

    SchoolType(String storedValue) {
        this.storedValue = storedValue;
    }

    public String storedValue() {
        return storedValue;
    }

    public static SchoolType fromStored(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String normalized = value.trim().toLowerCase()
                .replace('é', 'e')
                .replace('è', 'e')
                .replace('ê', 'e');
        return switch (normalized) {
            case "ecole", "école", "primaire", "elementaire", "élémentaire" -> ECOLE;
            case "college", "collège" -> COLLEGE;
            case "lycee", "lycée" -> LYCEE;
            default -> null;
        };
    }

    public static String normalizeStored(String value) {
        SchoolType type = fromStored(value);
        return type == null ? value : type.storedValue();
    }
}
