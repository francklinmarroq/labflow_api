package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.DiscountMode;

/**
 * Qué hacer con el descuento del catálogo de un examen de la cotización (spec
 * discount-catalog). Solo hace falta mandar los exámenes que cambian: los
 * ausentes llevan el automático, o al editar conservan el que se cotizó.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class QuoteItemAdjustmentDTO {
    private Long testId;
    /** Null = AUTO. */
    private DiscountMode discountMode;
    /** Descuento elegido, con {@code discountMode = MANUAL}. */
    private Long discountId;
}
