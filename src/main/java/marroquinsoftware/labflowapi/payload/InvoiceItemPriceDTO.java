package marroquinsoftware.labflowapi.payload;

import jakarta.validation.constraints.DecimalMin;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.DiscountMode;

import java.math.BigDecimal;

/**
 * Ajuste de un examen de la factura (o de la cotización): un precio especial
 * cuando difiere del de lista (regalías, precio negociado) y/o qué hacer con el
 * descuento del catálogo de su línea (spec discount-catalog). Solo hace falta
 * mandar los exámenes que cambian; los ausentes van a precio de lista con el
 * descuento automático.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceItemPriceDTO {

    /**
     * Forma vieja: id del examen dentro de la orden ({@code LabTest}). Se traduce
     * a su examen del catálogo, porque el precio especial vale por examen.
     */
    private Long labTestId;
    /** Examen del catálogo al que aplica el precio; vale para todas sus unidades. */
    private Long testId;

    /** Precio especial; null = sin precio especial. Si viene, la línea no lleva descuento del catálogo. */
    @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
    private BigDecimal price;

    /** Descuento del catálogo de la línea; null = AUTO. */
    private DiscountMode discountMode;

    /** Descuento elegido, con {@code discountMode = MANUAL}. */
    private Long discountId;

    /** Forma vieja, por examen de la orden. */
    public InvoiceItemPriceDTO(Long labTestId, BigDecimal price) {
        this.labTestId = labTestId;
        this.price = price;
    }

    /** Precio especial por examen del catálogo, sin tocar el descuento (forma anterior a los descuentos). */
    public InvoiceItemPriceDTO(Long labTestId, Long testId, BigDecimal price) {
        this(labTestId, testId, price, null, null);
    }
}
