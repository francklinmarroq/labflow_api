package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.DiscountType;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuoteItemDTO {
    private Long id;
    private Long testId;
    private String testName;
    private BigDecimal price;
    /** Precio de lista antes del descuento del catálogo (igual a price en las cotizaciones viejas). */
    private BigDecimal listPrice;
    /** Descuento del catálogo de la línea; nulos si no lleva. */
    private Long discountId;
    private String discountName;
    private DiscountType discountType;
    private BigDecimal discountValue;

    /** Línea sin descuento del catálogo. */
    public QuoteItemDTO(Long id, Long testId, String testName, BigDecimal price) {
        this(id, testId, testName, price, price, null, null, null, null);
    }
}
