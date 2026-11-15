package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.InvoiceStatus;
import marroquinsoftware.labflowapi.model.SaleCondition;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceDTO {
    private Long id;
    private String invoiceNumber;

    // Snapshot fiscal para la impresión (CAI, rango autorizado y emisor).
    private String cai;
    private String caiRangeFrom;
    private String caiRangeTo;
    private LocalDate caiExpirationDate;
    private String labName;
    private String labTaxName;
    private String labRtn;
    private String labAddress;
    private String labTaxAddress;
    private String labPhone;
    private String labEmail;
    private String labHeadline;
    private String labFooterNote;
    private String labPacNumber;
    private String labRegExonerado;
    private String labRegSag;
    private String labOrdenCompraExenta;

    private Long orderId;
    private Long orderNumber;
    private Long customerId;
    /** Cliente de facturación al que se emitió; null = se emitió a nombre del paciente. */
    private Long billingClientId;
    /** Destinatario congelado al emitir: el paciente o la razón social de la empresa. */
    private String customerName;
    /** Null = consumidor final. */
    private String customerRtn;
    /**
     * Paciente de la orden, congelado al emitir. Null en las facturas anteriores a
     * este campo, todas emitidas a nombre del paciente: ahí el paciente es
     * {@code customerName}.
     */
    private String patientName;

    private Instant issuedAt;
    private String issuedByUsername;
    /** Nombre de quien emitió (o el correo si no tiene nombre). */
    private String issuedByName;
    private InvoiceStatus status;
    private String statusLabel;
    private SaleCondition saleCondition;
    private String saleConditionLabel;

    private AgeDiscountKind discountKind;
    private String discountLabel;
    private BigDecimal discountPercent;
    /** Bruto, antes de cualquier descuento. */
    private BigDecimal subtotal;
    /** Rebaja acumulada en las líneas (regalías, precios especiales). */
    private BigDecimal itemDiscountAmount;
    /** Rebaja atribuida al tramo de edad. */
    private BigDecimal discountAmount;
    /** Rebaja adicional: promociones o precio de cierre. */
    private BigDecimal otherDiscountAmount;
    private BigDecimal total;
    private BigDecimal paidAmount;
    /** Saldo pendiente (total - pagado); 0 en facturas anuladas. */
    private BigDecimal balance;
    /** Total en letras para la impresión, generado por la API. */
    private String totalInWords;

    private Instant annulledAt;
    private String annulledByUsername;
    private String annulmentReason;

    private List<InvoiceItemDTO> items;
    /** Solo viene en el detalle; null en los listados. */
    private List<PaymentDTO> payments;

    /**
     * Etiquetas de la ORDEN de la que salió la factura (convenio, campaña…). Se
     * leen en vivo de la orden, no se congelan con el documento: no son un dato
     * fiscal sino una clasificación del laboratorio, así que renombrar una etiqueta
     * se refleja en todo lo ya facturado. Solo lectura.
     */
    private List<OrderTagDTO> tags;

    /**
     * Órdenes que cubre la factura, con su paciente. {@code orderId} y
     * {@code orderNumber} de arriba siguen llenándose cuando hay exactamente una.
     */
    private List<InvoiceOrderDTO> orders;

    /**
     * true = factura CAI; false = documento sin CAI (sin datos fiscales, que no
     * entra a la contabilidad). Congelado al emitir; solo lectura.
     */
    private boolean fiscal;

    /** Lista de precios con que se calcularon (o cobraron) los exámenes. */
    private PriceList priceList;
    private String priceListLabel;
}
