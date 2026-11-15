package marroquinsoftware.labflowapi.model;

/**
 * Lista de precios con la que se cobra un examen. Cada examen tiene hasta tres
 * precios ({@link Test#getPrice()}, {@code price2}, {@code price3}) y uno de ellos
 * es su precio por defecto; un cliente, una factura o una cotización eligen una
 * de estas listas. Ver {@link Test#priceIn(PriceList)}.
 *
 * <p>En clientes, facturas y cotizaciones la columna es nullable: null se lee
 * como {@link #DEFAULT}, que es como quedó todo lo que existía antes de las
 * listas.
 */
public enum PriceList {

    /** El precio por defecto de cada examen. */
    DEFAULT("Por defecto"),

    /** Precio 1: la columna de precio de siempre. */
    PRICE_1("Precio 1"),

    PRICE_2("Precio 2"),

    PRICE_3("Precio 3");

    private final String label;

    PriceList(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** Null (filas anteriores a las listas, o sin lista elegida) equivale a {@link #DEFAULT}. */
    public static PriceList orDefault(PriceList list) {
        return list != null ? list : DEFAULT;
    }

    /**
     * Valor a guardar en la ficha de un cliente o paciente cuando llega
     * {@code requested}: ausente conserva {@code current}, DEFAULT se guarda como
     * null (una sola forma de decir "Por defecto") y el resto tal cual.
     */
    public static PriceList toStore(PriceList requested, PriceList current) {
        if (requested == null) return current;
        return requested == DEFAULT ? null : requested;
    }
}
