package marroquinsoftware.labflowapi;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import marroquinsoftware.labflowapi.controller.v1.AnalyticsReportController;
import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.InvoiceStatus;
import marroquinsoftware.labflowapi.model.LabOrder;
import marroquinsoftware.labflowapi.model.Laboratory;
import marroquinsoftware.labflowapi.model.SaleCondition;
import marroquinsoftware.labflowapi.model.Test;
import marroquinsoftware.labflowapi.payload.SalesBookDTO;
import marroquinsoftware.labflowapi.repositories.LaboratoryRepository;
import marroquinsoftware.labflowapi.service.AnalyticsReportService;
import marroquinsoftware.labflowapi.service.AnalyticsReportServiceImp;
import marroquinsoftware.labflowapi.tenant.TenantContext;
import marroquinsoftware.labflowapi.tenant.TenantIdentifierResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.bind.annotation.GetMapping;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static marroquinsoftware.labflowapi.SalesBookFixtures.m;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Libro de ventas: una fila por documento en orden de correlativo, descuentos por
 * tipo que cuadran al centavo, desglose fiscal, anuladas en cero y documentos sin
 * CAI aparte (spec sales-book). Las facturas se arman ya emitidas con
 * {@link SalesBookFixtures} para fijar cada monto.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({AnalyticsReportServiceImp.class, TenantIdentifierResolver.class})
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
class SalesBookTest {

    // 10 de noviembre de 2026, 10:00 en Honduras (UTC-6).
    private static final Instant NOV_10 = Instant.parse("2026-11-10T16:00:00Z");
    private static final LocalDate NOV_1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);

    @Autowired AnalyticsReportService analyticsReportService;
    @Autowired LaboratoryRepository laboratoryRepository;
    @PersistenceContext EntityManager entityManager;

    private SalesBookFixtures fx;

    @BeforeEach
    void setUp() {
        Laboratory laboratory = new Laboratory();
        laboratory.setName("Laboratorio de Prueba");
        TenantContext.setLaboratoryId(laboratoryRepository.save(laboratory).getId());
        fx = new SalesBookFixtures(entityManager);
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private SalesBookDTO november() {
        return analyticsReportService.getSalesBook(NOV_1, NOV_30);
    }

    private static Instant at(int minutes) {
        return NOV_10.plusSeconds(minutes * 60L);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, m(expected).compareTo(actual), "esperado " + expected + " y salió " + actual);
    }

    private static SalesBookDTO.Row only(SalesBookDTO.Section section) {
        assertEquals(1, section.getRows().size());
        return section.getRows().get(0);
    }

    private static void assertReconciles(SalesBookDTO.Row r) {
        assertMoney(r.getGross().subtract(r.getTotal()).toPlainString(), r.getTotalDiscount());
        assertMoney(r.getTotalDiscount().toPlainString(),
                r.getAgeDiscountThird().add(r.getAgeDiscountFourth()).add(r.getOtherDiscount()));
    }

    // --- Endpoint ----------------------------------------------------------------

    @org.junit.jupiter.api.Test
    void theBookNeedsReportsView() throws NoSuchMethodException {
        Method book = AnalyticsReportController.class.getMethod("getSalesBook", LocalDate.class, LocalDate.class);

        assertEquals("hasAuthority('REPORTS_VIEW')", book.getAnnotation(PreAuthorize.class).value());
        assertArrayEquals(new String[]{"/sales-book"}, book.getAnnotation(GetMapping.class).value());
    }

    @org.junit.jupiter.api.Test
    void anInvalidRangeIsRejected() {
        assertThrows(APIException.class, () -> analyticsReportService.getSalesBook(NOV_30, NOV_1));
        assertThrows(APIException.class, () -> analyticsReportService.getSalesBook(null, NOV_30));
    }

    @org.junit.jupiter.api.Test
    void bothSectionsComeInOneResponse() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("100", "0", "0", "100").save();
        fx.invoice("000-001-01-00000002", at(1)).amounts("200", "0", "0", "200").save();
        fx.invoice("SC-00000001", at(2)).nonFiscal().amounts("50", "0", "0", "50").save();

        SalesBookDTO book = november();

        assertEquals(2, book.getFiscal().getRows().size());
        assertEquals(1, book.getNonFiscal().getRows().size());
    }

    @org.junit.jupiter.api.Test
    void theJsonCarriesTheSpecFieldNames() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("100", "0", "0", "100").save();

        JsonNode json = JsonMapper.builder().build().valueToTree(november());
        JsonNode row = json.get("fiscal").get("rows").get(0);
        for (String field : List.of("invoiceId", "issueDate", "invoiceNumber", "cai", "status", "customerRtn",
                "customerName", "gross", "ageDiscountThird", "ageDiscountFourth", "otherDiscount", "totalDiscount",
                "exonerated", "exempt", "taxed15", "taxed18", "isv15", "isv18", "total", "saleCondition")) {
            assertTrue(row.has(field), "falta " + field);
        }
        JsonNode totals = json.get("fiscal").get("totals");
        for (String field : List.of("gross", "totalDiscount", "total", "validCount", "annulledCount")) {
            assertTrue(totals.has(field), "falta " + field + " en totales");
        }
        assertTrue(json.get("nonFiscal").has("rows"));
    }

    // --- Una fila por documento --------------------------------------------------

    @org.junit.jupiter.api.Test
    void anInvoiceWithSeveralLinesIsOneRow() {
        Test a = fx.test("Hemograma", "300");
        Test b = fx.test("Glucosa", "300");
        Test c = fx.test("Orina", "300");
        fx.invoice("000-001-01-00000001", at(0)).amounts("900", "0", "0", "900")
                .line(a, "300", "300", "1").line(b, "300", "300", "1").line(c, "300", "300", "1").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("900", row.getTotal());
    }

    @org.junit.jupiter.api.Test
    void theRecipientIsTheFrozenOne() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("100", "0", "0", "100").credit()
                .recipient("Empresa X", "08011999123456").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertEquals("Empresa X", row.getCustomerName());
        assertEquals("08011999123456", row.getCustomerRtn());
        assertEquals(SaleCondition.CREDITO, row.getSaleCondition());
        assertFalse(row.getCai().isBlank());
    }

    // --- Descuentos por tipo ----------------------------------------------------

    @org.junit.jupiter.api.Test
    void singleTierInvoice() {
        LabOrder order = fx.order();
        fx.invoice("000-001-01-00000001", at(0)).amounts("500", "100", "20", "380")
                .kind(AgeDiscountKind.THIRD_AGE)
                .order(order, AgeDiscountKind.THIRD_AGE, "20", "100", false).save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("100", row.getAgeDiscountThird());
        assertMoney("0", row.getAgeDiscountFourth());
        assertMoney("20", row.getOtherDiscount());
        assertMoney("120", row.getTotalDiscount());
        assertReconciles(row);
    }

    @org.junit.jupiter.api.Test
    void mixedTierInvoice() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("500", "100", "0", "400")
                .order(fx.order(), AgeDiscountKind.THIRD_AGE, "20", "60", false)
                .order(fx.order(), AgeDiscountKind.FOURTH_AGE, "40", "40", false).save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("60", row.getAgeDiscountThird());
        assertMoney("40", row.getAgeDiscountFourth());
        assertReconciles(row);
    }

    @org.junit.jupiter.api.Test
    void anAgeDiscountBelowTheRuleIsSplitProportionally() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("500", "50", "0", "450")
                .order(fx.order(), AgeDiscountKind.THIRD_AGE, "20", "60", false)
                .order(fx.order(), AgeDiscountKind.FOURTH_AGE, "40", "40", false).save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("30", row.getAgeDiscountThird());
        assertMoney("20", row.getAgeDiscountFourth());
        assertReconciles(row);
    }

    @org.junit.jupiter.api.Test
    void theSpecialPriceGoesToOtherDiscounts() {
        Test a = fx.test("Hemograma", "300");
        fx.invoice("000-001-01-00000001", at(0)).amounts("300", "0", "0", "250")
                .line(a, "300", "250", "1").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("300", row.getGross());
        assertMoney("50", row.getOtherDiscount());
        assertMoney("50", row.getTotalDiscount());
        assertMoney("250", row.getTotal());
    }

    @org.junit.jupiter.api.Test
    void aRemovedAgeDiscountIsNotCountedAsAge() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("300", "0", "30", "270")
                .order(fx.order(), AgeDiscountKind.THIRD_AGE, "0", "0", true).save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("0", row.getAgeDiscountThird());
        assertMoney("0", row.getAgeDiscountFourth());
        assertMoney("30", row.getOtherDiscount());
    }

    @org.junit.jupiter.api.Test
    void oldInvoiceWithoutSubtotalOrRebateHasNoDiscount() {
        fx.invoice("000-001-01-00000001", at(0)).amounts(null, null, null, "150").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("150", row.getGross());
        assertMoney("0", row.getTotalDiscount());
        assertReconciles(row);
    }

    // --- Columnas fiscales --------------------------------------------------------

    @org.junit.jupiter.api.Test
    void anExemptInvoice() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("380", "0", "0", "380").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertMoney("380", row.getExempt());
        for (BigDecimal v : List.of(row.getExonerated(), row.getTaxed15(), row.getTaxed18(), row.getIsv15(),
                row.getIsv18())) {
            assertMoney("0", v);
        }
    }

    // --- Anuladas y documentos sin CAI ------------------------------------------

    @org.junit.jupiter.api.Test
    void anAnnulledInvoiceKeepsTheCorrelativeComplete() {
        fx.invoice("000-001-01-00000010", at(0)).amounts("100", "0", "0", "100").save();
        fx.invoice("000-001-01-00000011", at(1)).amounts("200", "0", "0", "200")
                .status(InvoiceStatus.ANULADA).save();
        fx.invoice("000-001-01-00000012", at(2)).amounts("300", "0", "0", "300").save();

        SalesBookDTO.Section fiscal = november().getFiscal();
        assertEquals(List.of("000-001-01-00000010", "000-001-01-00000011", "000-001-01-00000012"),
                fiscal.getRows().stream().map(SalesBookDTO.Row::getInvoiceNumber).toList());
        SalesBookDTO.Row annulled = fiscal.getRows().get(1);
        assertEquals(InvoiceStatus.ANULADA, annulled.getStatus());
        for (BigDecimal v : List.of(annulled.getGross(), annulled.getAgeDiscountThird(),
                annulled.getAgeDiscountFourth(), annulled.getOtherDiscount(), annulled.getTotalDiscount(),
                annulled.getExempt(), annulled.getTotal())) {
            assertMoney("0", v);
        }
        assertMoney("400", fiscal.getTotals().getTotal());
        assertEquals(2, fiscal.getTotals().getValidCount());
        assertEquals(1, fiscal.getTotals().getAnnulledCount());
    }

    @org.junit.jupiter.api.Test
    void documentsWithoutCaiStayOutOfTheFiscalBook() {
        fx.invoice("000-001-01-00000001", at(0)).amounts("5000", "0", "0", "5000").save();
        fx.invoice("SC-00000001", at(1)).nonFiscal().amounts("800", "0", "0", "800").save();
        fx.invoice("SC-00000002", at(2)).nonFiscal().amounts("100", "0", "0", "100")
                .status(InvoiceStatus.ANULADA).save();

        SalesBookDTO book = november();
        assertMoney("5000", book.getFiscal().getTotals().getTotal());
        assertMoney("800", book.getNonFiscal().getTotals().getTotal());
        assertEquals(1, book.getNonFiscal().getTotals().getAnnulledCount());
        assertTrue(book.getNonFiscal().getRows().stream().allMatch(r -> r.getCai().isEmpty()));
        assertTrue(book.getFiscal().getRows().stream().noneMatch(r -> r.getInvoiceNumber().startsWith("SC")));
    }

    // --- Fechas y totales --------------------------------------------------------

    @org.junit.jupiter.api.Test
    void theIssueDateUsesTheLaboratoryZone() {
        // 2026-12-01 01:00 UTC es 2026-11-30 19:00 en Honduras.
        fx.invoice("000-001-01-00000001", Instant.parse("2026-12-01T01:00:00Z"))
                .amounts("100", "0", "0", "100").save();

        SalesBookDTO.Row row = only(november().getFiscal());
        assertEquals(NOV_30, row.getIssueDate());
        assertTrue(analyticsReportService.getSalesBook(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31))
                .getFiscal().getRows().isEmpty());
    }

    @org.junit.jupiter.api.Test
    void anEmptyPeriodHasZeroTotals() {
        SalesBookDTO book = november();

        for (SalesBookDTO.Section section : List.of(book.getFiscal(), book.getNonFiscal())) {
            assertTrue(section.getRows().isEmpty());
            assertMoney("0", section.getTotals().getTotal());
            assertMoney("0", section.getTotals().getGross());
            assertEquals(0, section.getTotals().getValidCount());
            assertEquals(0, section.getTotals().getAnnulledCount());
        }
    }
}
