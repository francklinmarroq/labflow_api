package marroquinsoftware.labflowapi.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.NoArgsConstructor;
import lombok.ToString;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Factura CAI (SAR Honduras) emitida desde una orden, o documento sin CAI
 * cuando el laboratorio factura sin CAI (ver {@link #fiscal}). Es un documento fiscal:
 * todo lo que se imprime queda congelado al emitir — el número con su CAI,
 * rango autorizado y fecha límite, los datos del emisor, el destinatario, y el
 * nombre y precio de cada examen con el descuento por edad vigente. Nunca se
 * borra: se anula, y la anulación genera el contra-asiento contable.
 *
 * <p>El destinatario es el paciente de la orden o un cliente de facturación
 * (empresa, aseguradora) cuando la factura va a nombre de un tercero; en ambos
 * casos queda congelado en {@code customerName}/{@code customerRtn}, y el
 * paciente aparte en {@code patientName}.
 *
 * <p>Los servicios de laboratorio están exentos de ISV, así que el importe
 * exento impreso es el total; no se guardan tasas por línea.
 */
@Entity
@Table(name = "invoices", uniqueConstraints = @UniqueConstraint(
        name = "uk_invoice_number_per_lab",
        columnNames = {"laboratory_id", "invoice_number"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Invoice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Número fiscal completo, ej. "000-001-01-00000042". */
    @Column(name = "invoice_number", nullable = false)
    private String invoiceNumber;

    @TenantId
    @Column(name = "laboratory_id", updatable = false)
    private Long laboratoryId;

    /**
     * ¿Documento fiscal? true = factura CAI; false = documento sin CAI ("factura
     * sin membrete"), emitido porque el laboratorio tenía encendido
     * {@code invoiceWithoutCai}. Se congela al emitir y nunca cambia: la
     * impresión, la contabilidad y los reportes lo leen de aquí, no del ajuste
     * actual del laboratorio. Las facturas anteriores a este campo son fiscales.
     */
    @Column(nullable = false)
    private boolean fiscal = true;

    // Snapshot del CAI con el que se emitió (para reimprimir aunque cambie la
    // configuración del laboratorio). Nulo solo en los documentos no fiscales.
    private String cai;
    private String caiRangeFrom;
    private String caiRangeTo;
    private LocalDate caiExpirationDate;

    // Snapshot del emisor (membrete fiscal).
    private String labName;
    private String labTaxName;     // Nombre/razón social fiscal (puede diferir del comercial)
    private String labRtn;
    private String labAddress;
    private String labTaxAddress;  // Dirección fiscal (puede diferir de la comercial)
    private String labPhone;
    private String labEmail;
    private String labHeadline;
    private String labFooterNote;
    private String labPacNumber;
    private String labRegExonerado;
    private String labRegSag;
    private String labOrdenCompraExenta;

    // La orden ya no vive en la factura: una factura puede cubrir varias órdenes
    // o ninguna, y esa relación está en InvoiceOrder (ver invoiceOrders abajo).
    // La columna invoices.order_id se conserva en la base, sin mapear, para que
    // la imagen anterior siga leyendo las facturas viejas si hubiera que volver.

    @ManyToOne
    @JoinColumn(name = "customer_id")
    private Customer customer;

    /**
     * Cliente de facturación al que se emitió, cuando la factura va a nombre de
     * una empresa o aseguradora; null = se emitió a nombre del paciente, que es
     * lo que ocurre en toda factura anterior a este campo.
     *
     * <p>EAGER, como las otras 28 asociaciones a-uno de este modelo. Nació LAZY
     * —el DTO solo reporta el id, así que el proxy ahorraba un LEFT JOIN por
     * listado— y eso tumbó la facturación en develop apenas se emitió la primera
     * factura a empresa: la app corre como imagen nativa de GraalVM, donde el
     * proxy de una asociación perezosa tiene que existir desde el build y no se
     * puede fabricar en caliente. Toda lectura de una factura con este campo NO
     * nulo respondía 500 (listado, detalle y la vista previa de la orden); las de
     * paciente vivían, porque un FK nulo no crea proxy. La suite no lo vio: corre
     * en H2 sobre la JVM, donde el proxy se genera sin problema.
     *
     * <p>El costo aceptado es ese LEFT JOIN de más, que el listado y cuentas por
     * cobrar ya hacen para {@code order} y {@code customer} (ver
     * BillingSpecifications.invoices y el {@code @EntityGraph} de findReceivables,
     * donde este campo va agregado por la misma razón). No volver a ponerlo LAZY
     * sin registrar antes su proxy en AppConfig.NativeRuntimeHints y probarlo en
     * la imagen nativa, no en la suite.
     */
    @ManyToOne
    @JoinColumn(name = "billing_client_id")
    private BillingClient billingClient;

    /**
     * Nombre del DESTINATARIO congelado al emitir: el paciente, o la razón social
     * del cliente de facturación cuando se emitió a nombre de una empresa. Es lo
     * que se imprime, lo que busca el listado y por lo que agrupa el reporte de
     * ventas.
     */
    @Column(nullable = false)
    private String customerName;

    /**
     * RTN del DESTINATARIO: el del cliente de facturación cuando hay uno, y si no
     * el que se pidió en mostrador; null = consumidor final. Nunca contradice al
     * nombre de arriba.
     */
    private String customerRtn;

    /**
     * Nombre del paciente de la orden, siempre, se haya facturado a su nombre o
     * al de una empresa: la factura tiene que decir de quién son los exámenes.
     *
     * <p>Nullable por las facturas anteriores a este campo; en ellas
     * {@code billingClient} es null y {@code customerName} ES el paciente, así
     * que la impresión cae de vuelta en ese.
     */
    @Column(name = "patient_name")
    private String patientName;

    private Instant issuedAt;
    private String issuedByUsername;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private InvoiceStatus status;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private SaleCondition saleCondition;

    /**
     * Lista de precios con que se cobraron sus exámenes. Null en las facturas
     * anteriores a las listas, que se cobraron con el precio de siempre: se lee
     * como "Por defecto".
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "price_list")
    private PriceList priceList;

    /**
     * Tramo de edad de la factura. Null cuando sus órdenes mezclan tramos o
     * porcentajes distintos: entonces la factura muestra solo el monto del
     * descuento por edad, y el detalle por orden está en {@link InvoiceOrder}.
     */
    @Enumerated(EnumType.STRING)
    private AgeDiscountKind discountKind;

    /** Porcentaje aplicado (0–100) según la configuración vigente al facturar. */
    @Column(precision = 5, scale = 2)
    private BigDecimal discountPercent;

    /** Bruto: suma de los precios de lista de las líneas, sin ningún descuento. */
    @Column(precision = 12, scale = 2)
    private BigDecimal subtotal;

    /**
     * Parte del descuento atribuible al tramo de edad. Si al final se rebajó
     * menos que lo que dictaba la regla (pasa: el paciente califica al 20% pero
     * se le dio 10%), acá queda lo que realmente se rebajó por ese concepto y no
     * el monto teórico — así las líneas impresas siempre suman el total.
     */
    @Column(precision = 12, scale = 2)
    private BigDecimal discountAmount;

    /**
     * Rebaja adicional a la de edad: promociones, cortesías o un precio de
     * cierre negociado en mostrador. Sale de la diferencia entre lo que daba el
     * cálculo automático y el total que el operador decidió cobrar.
     *
     * <p>Nullable por las facturas anteriores a este campo, que no tenían forma
     * de llevar otros descuentos; ahí equivale a cero.
     */
    @Column(precision = 12, scale = 2)
    private BigDecimal otherDiscountAmount;

    /** Lo que se le cobra al paciente, ya con todos los descuentos aplicados. */
    @Column(precision = 12, scale = 2)
    private BigDecimal total;

    /** Suma de los pagos activos; el saldo es total - paidAmount. */
    @Column(precision = 12, scale = 2)
    private BigDecimal paidAmount;

    private Instant annulledAt;
    private String annulledByUsername;
    private String annulmentReason;

    // El listado devuelve cada factura con sus líneas; sin el @BatchSize eso
    // sería una consulta por factura al recorrer la página.
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @BatchSize(size = 50)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<InvoiceItem> items;

    /** Órdenes que cubre la factura; vacía en una factura sin órdenes. */
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    @BatchSize(size = 50)
    @ToString.Exclude
    @EqualsAndHashCode.Exclude
    private List<InvoiceOrder> invoiceOrders;
}
