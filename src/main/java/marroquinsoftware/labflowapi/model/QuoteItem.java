package marroquinsoftware.labflowapi.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;

/**
 * Examen cotizado dentro de una {@link Quote}. Guarda nombre y precio como
 * snapshot para que la cotización impresa siga cuadrando aunque el catálogo
 * cambie; {@code testId} es una referencia simple (sin FK) al examen de origen.
 */
@Entity
@Table(name = "quote_item")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuoteItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "laboratory_id", updatable = false)
    private Long laboratoryId;

    @ManyToOne
    @JoinColumn(name = "quote_id", nullable = false)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private Quote quote;

    @Column(name = "test_id")
    private Long testId;

    @Column(nullable = false)
    private String testName;

    @Column(precision = 12, scale = 2)
    private BigDecimal price;

    /**
     * Precio de lista con que se cotizó, antes del descuento del catálogo. Null en
     * las cotizaciones anteriores a los descuentos: ahí vale lo mismo que
     * {@code price}.
     */
    @Column(name = "list_price", precision = 12, scale = 2)
    private BigDecimal listPrice;

    /**
     * Descuento del catálogo aplicado a la línea, congelado al emitir: el id para
     * saber si un descuento ya se usó, y nombre, tipo y valor tal como estaban
     * (editar el descuento después no cambia el documento). Nulos si la línea no
     * lleva descuento del catálogo, y en las líneas anteriores a este campo.
     */
    @Column(name = "discount_id")
    private Long discountId;

    @Column(name = "discount_name", length = 150)
    private String discountName;

    @Enumerated(EnumType.STRING)
    @Column(name = "discount_type", length = 16)
    private DiscountType discountType;

    @Column(name = "discount_value", precision = 12, scale = 2)
    private BigDecimal discountValue;

    /** Precio de lista con respaldo para las cotizaciones viejas. */
    public BigDecimal listPriceOrPrice() {
        return listPrice != null ? listPrice : price;
    }
}
