package fr.flowershop.orderservice.models;

final class ModelChecks {
    private ModelChecks() {
    }

    static String text(String value, int max) {
        if (value == null || value.isBlank() || value.length() > max) {
            throw new IllegalArgumentException("Texte requis ou longueur invalide.");
        }
        return value;
    }
}
