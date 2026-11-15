package marroquinsoftware.labflowapi.model;

import jakarta.persistence.*;
import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;

@Entity
@Table(name = "tests", uniqueConstraints = @UniqueConstraint(
        name = "uk_test_name_per_lab", columnNames = {"laboratory_id", "name"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Test {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "laboratory_id", updatable = false)
    private Long laboratoryId;

    @NotBlank
    private String name;

    /** Precio 1: la columna de precio de siempre. Obligatorio. */
    private BigDecimal price;

    /** Precio 2 (opcional). */
    @Column(name = "price_2")
    private BigDecimal price2;

    /** Precio 3 (opcional). */
    @Column(name = "price_3")
    private BigDecimal price3;

    /**
     * Cuál de los tres precios es el del examen por defecto: el que suman las
     * órdenes y el que se cobra con la lista "Por defecto". Nunca {@code DEFAULT}.
     * Los exámenes anteriores a las listas quedan en Precio 1 (default de columna).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "default_price_list", nullable = false)
    private PriceList defaultPriceList = PriceList.PRICE_1;

    private BigDecimal cost;

    @Enumerated(EnumType.STRING)
    private TestArea area;

    /** Precio guardado en una de las tres columnas; null si está vacío o la lista es DEFAULT. */
    public BigDecimal storedPrice(PriceList list) {
        if (list == null) return null;
        return switch (list) {
            case PRICE_1 -> price;
            case PRICE_2 -> price2;
            case PRICE_3 -> price3;
            case DEFAULT -> null;
        };
    }

    /** Precio por defecto del examen: el de {@code defaultPriceList}, o Precio 1 si ese está vacío. */
    public BigDecimal defaultPrice() {
        BigDecimal value = storedPrice(defaultPriceList != null ? defaultPriceList : PriceList.PRICE_1);
        return value != null ? value : price;
    }

    /**
     * Precio del examen en una lista: el de esa columna si lo tiene, y si no (o si
     * la lista es "Por defecto") su precio por defecto. Único lugar donde se
     * resuelve esta regla; órdenes, cotizaciones y facturas pasan por aquí.
     */
    public BigDecimal priceIn(PriceList list) {
        BigDecimal value = storedPrice(list);
        return value != null ? value : defaultPrice();
    }
}
