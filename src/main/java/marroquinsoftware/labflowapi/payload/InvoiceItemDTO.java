package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.model.InvoiceItemType;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceItemDTO {
    private Long id;
    private Long testId;
    /** Id dentro de la orden; solo viene en la vista previa, para ajustar precios. */
    private Long labTestId;
    private String testName;
    /** Precio de catálogo, para que la factura muestre la rebaja de la línea. */
    private BigDecimal listPrice;
    /** Lo que se cobra por unidad; distinto de listPrice si hubo regalía. */
    private BigDecimal price;
    /** Unidades de la línea: los exámenes iguales se agrupan en una. */
    private BigDecimal quantity;
    private InvoiceItemType itemType;
    /** Importe cobrado de la línea: precio × cantidad. */
    private BigDecimal amount;

    /**
     * Descuento del catálogo aplicado a la línea (nulos si no lleva). En la vista
     * previa {@code discountAutomatic} dice si se aplicó solo; en una factura
     * emitida viene nulo.
     */
    private Long discountId;
    private String discountName;
    private DiscountType discountType;
    private BigDecimal discountValue;
    private Boolean discountAutomatic;

    /** Línea sin descuento del catálogo (concepto, o factura anterior a los descuentos). */
    public InvoiceItemDTO(Long id, Long testId, Long labTestId, String testName, BigDecimal listPrice,
                          BigDecimal price, BigDecimal quantity, InvoiceItemType itemType, BigDecimal amount) {
        this(id, testId, labTestId, testName, listPrice, price, quantity, itemType, amount,
                null, null, null, null, null);
    }
}
