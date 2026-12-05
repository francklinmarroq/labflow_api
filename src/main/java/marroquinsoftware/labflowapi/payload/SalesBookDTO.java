package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.InvoiceStatus;
import marroquinsoftware.labflowapi.model.SaleCondition;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Libro de ventas de un periodo, el que pide el contador: una fila por documento
 * en orden de correlativo, con el desglose fiscal y los descuentos separados por
 * tipo (tercera edad, cuarta edad y otros). Las facturas con CAI van en
 * {@code fiscal}; los documentos sin CAI, aparte en {@code nonFiscal}, fuera del
 * libro fiscal y de sus totales. Las anuladas salen en cero para que el
 * correlativo quede completo.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SalesBookDTO {

    private LocalDate from;
    private LocalDate to;
    private Section fiscal;
    private Section nonFiscal;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Section {
        private List<Row> rows;
        private Totals totals;
    }

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Row {
        private Long invoiceId;
        private Instant issuedAt;
        /** Día de emisión en la zona del laboratorio, el que se usa para filtrar. */
        private LocalDate issueDate;
        private String invoiceNumber;
        /** Vacío en los documentos sin CAI. */
        private String cai;
        private InvoiceStatus status;
        /** RTN del destinatario congelado en el documento; vacío si no tiene. */
        private String customerRtn;
        private String customerName;
        /** Bruto: suma de los precios de lista, sin ningún descuento. */
        private BigDecimal gross;
        private BigDecimal ageDiscountThird;
        private BigDecimal ageDiscountFourth;
        /** Precio especial o descuento del catálogo de las líneas + la otra rebaja del documento. */
        private BigDecimal otherDiscount;
        /** gross − total; siempre ageDiscountThird + ageDiscountFourth + otherDiscount. */
        private BigDecimal totalDiscount;
        private BigDecimal exonerated;
        private BigDecimal exempt;
        private BigDecimal taxed15;
        private BigDecimal taxed18;
        private BigDecimal isv15;
        private BigDecimal isv18;
        private BigDecimal total;
        private SaleCondition saleCondition;
    }

    /** Sumas de las filas vigentes de la sección, y cuántas hay vigentes y anuladas. */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    public static class Totals {
        private BigDecimal gross;
        private BigDecimal ageDiscountThird;
        private BigDecimal ageDiscountFourth;
        private BigDecimal otherDiscount;
        private BigDecimal totalDiscount;
        private BigDecimal exonerated;
        private BigDecimal exempt;
        private BigDecimal taxed15;
        private BigDecimal taxed18;
        private BigDecimal isv15;
        private BigDecimal isv18;
        private BigDecimal total;
        private long validCount;
        private long annulledCount;
    }
}
