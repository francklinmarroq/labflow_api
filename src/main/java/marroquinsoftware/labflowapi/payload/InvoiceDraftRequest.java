package marroquinsoftware.labflowapi.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.PriceList;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Lo que va a contener una factura, para su vista previa: órdenes pendientes,
 * exámenes sueltos, conceptos libres, destinatario, precios especiales por
 * examen y el total que se quiere cobrar. Es lo mismo que la emisión recibe,
 * sin condición de venta, fecha ni pago.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceDraftRequest {
    private List<Long> orderIds;
    @Valid
    private List<InvoiceTestLineRequest> tests;
    private List<InvoiceConceptRequest> concepts;
    private InvoiceRecipientDTO recipient;
    @Valid
    private List<InvoiceItemPriceDTO> itemPrices;
    @DecimalMin(value = "0.00", message = "El total a cobrar no puede ser negativo")
    private BigDecimal total;

    /**
     * Lista de precios con que se cobran los exámenes. Nula = la del destinatario:
     * la del cliente de facturación o del paciente, y "Por defecto" para
     * consumidor final.
     */
    private PriceList priceList;

    /** Órdenes a las que se les quita a mano el descuento por edad (spec discount-catalog). */
    private List<Long> removeAgeDiscountOrderIds;

    /**
     * Fecha con que se va a emitir; null = hoy. Solo decide qué descuentos están
     * vigentes, para que la vista previa de una factura antedatada coincida con la
     * emisión.
     */
    private LocalDate issueDate;

    /** Forma con lista de precios, anterior a los descuentos. */
    public InvoiceDraftRequest(List<Long> orderIds, List<InvoiceTestLineRequest> tests,
                               List<InvoiceConceptRequest> concepts, InvoiceRecipientDTO recipient,
                               List<InvoiceItemPriceDTO> itemPrices, BigDecimal total, PriceList priceList) {
        this(orderIds, tests, concepts, recipient, itemPrices, total, priceList, null, null);
    }

    /** Forma anterior a las listas de precios (la del destinatario); la usan los tests existentes. */
    public InvoiceDraftRequest(List<Long> orderIds, List<InvoiceTestLineRequest> tests,
                               List<InvoiceConceptRequest> concepts, InvoiceRecipientDTO recipient,
                               List<InvoiceItemPriceDTO> itemPrices, BigDecimal total) {
        this(orderIds, tests, concepts, recipient, itemPrices, total, null, null, null);
    }
}
