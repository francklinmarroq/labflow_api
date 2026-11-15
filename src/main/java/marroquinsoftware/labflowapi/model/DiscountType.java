package marroquinsoftware.labflowapi.model;

/** Cómo rebaja un descuento del catálogo el precio unitario de un examen. */
public enum DiscountType {

    /** Un porcentaje del precio de lista (0–100). */
    PERCENT("Porcentaje"),

    /** Un monto fijo por unidad, sin bajar el precio de cero. */
    AMOUNT("Monto fijo");

    private final String label;

    DiscountType(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
