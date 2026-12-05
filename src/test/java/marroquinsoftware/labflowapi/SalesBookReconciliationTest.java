package marroquinsoftware.labflowapi;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.InvoiceStatus;
import marroquinsoftware.labflowapi.model.LabOrder;
import marroquinsoftware.labflowapi.model.Laboratory;
import marroquinsoftware.labflowapi.model.Test;
import marroquinsoftware.labflowapi.payload.SalesBookDTO;
import marroquinsoftware.labflowapi.payload.SalesRegisterDTO;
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
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static marroquinsoftware.labflowapi.SalesBookFixtures.m;
import static org.junit.jupiter.api.Assertions.*;

/**
 * El registro por línea y el libro de ventas cuentan lo mismo: para cada factura
 * vigente, sus líneas suman la tercera edad, la cuarta edad y los otros descuentos
 * de su fila del libro. Y el registro conserva lo que ya daba: el descuento de la
 * línea es la suma de sus partes y las líneas suman el total de la factura.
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
class SalesBookReconciliationTest {

    private static final Instant NOV_10 = Instant.parse("2026-11-10T16:00:00Z");
    private static final LocalDate NOV_1 = LocalDate.of(2026, 11, 1);
    private static final LocalDate NOV_30 = LocalDate.of(2026, 11, 30);

    @Autowired AnalyticsReportService analyticsReportService;
    @Autowired LaboratoryRepository laboratoryRepository;
    @PersistenceContext EntityManager entityManager;

    @BeforeEach
    void setUp() {
        Laboratory laboratory = new Laboratory();
        laboratory.setName("Laboratorio de Prueba");
        TenantContext.setLaboratoryId(laboratoryRepository.save(laboratory).getId());

        SalesBookFixtures fx = new SalesBookFixtures(entityManager);
        Test hemograma = fx.test("Hemograma", "300");
        Test glucosa = fx.test("Glucosa", "100");
        Test orina = fx.test("Orina", "200");

        // Tramos mezclados, precio especial en orina y edad rebajada por debajo de
        // la regla: la regla daba 60 (tercera) + 100 (cuarta), se rebajaron 80.
        // Bruto 600, cobrado 550, menos 80 de edad y 10 de rebaja = 460.
        LabOrder a = fx.order(hemograma);
        LabOrder b = fx.order(glucosa, orina);
        fx.invoice("000-001-01-00000001", NOV_10).amounts("600", "80", "10", "460")
                .line(hemograma, "300", "300", "1").line(glucosa, "100", "100", "1").line(orina, "200", "150", "1")
                .order(a, AgeDiscountKind.THIRD_AGE, "20", "60", false)
                .order(b, AgeDiscountKind.FOURTH_AGE, "40", "100", false).save();

        // Factura vieja: sin otra rebaja guardada (null), un solo tramo.
        LabOrder c = fx.order(hemograma);
        fx.invoice("000-001-01-00000002", NOV_10.plusSeconds(60)).amounts("300", "30", null, "270")
                .kind(AgeDiscountKind.THIRD_AGE)
                .line(hemograma, "300", "300", "1")
                .order(c, AgeDiscountKind.THIRD_AGE, "10", "30", false).save();

        // Anulada: en cero en los dos reportes.
        LabOrder d = fx.order(glucosa);
        fx.invoice("000-001-01-00000003", NOV_10.plusSeconds(120)).amounts("100", "0", "0", "100")
                .status(InvoiceStatus.ANULADA)
                .line(glucosa, "100", "100", "1")
                .order(d, AgeDiscountKind.NONE, "0", "0", false).save();
    }

    @AfterEach
    void clearTenant() {
        TenantContext.clear();
    }

    private static void assertMoney(BigDecimal expected, BigDecimal actual, String what) {
        assertEquals(0, expected.compareTo(actual), what + ": esperado " + expected + " y salió " + actual);
    }

    private static BigDecimal sum(List<SalesRegisterDTO.Row> rows,
                                  java.util.function.Function<SalesRegisterDTO.Row, BigDecimal> field) {
        return rows.stream().map(field).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    @org.junit.jupiter.api.Test
    void registerLinesAddUpToTheBookRow() {
        SalesBookDTO book = analyticsReportService.getSalesBook(NOV_1, NOV_30);
        SalesRegisterDTO register = analyticsReportService.getSalesDetail(NOV_1, NOV_30);

        assertEquals(3, book.getFiscal().getRows().size());
        for (SalesBookDTO.Row row : book.getFiscal().getRows()) {
            List<SalesRegisterDTO.Row> lines = register.getRows().stream()
                    .filter(l -> l.getInvoiceId().equals(row.getInvoiceId())).toList();
            assertFalse(lines.isEmpty());
            String n = row.getInvoiceNumber();
            assertMoney(row.getAgeDiscountThird(), sum(lines, SalesRegisterDTO.Row::getAgeDiscountThird), n + " 3ra");
            assertMoney(row.getAgeDiscountFourth(), sum(lines, SalesRegisterDTO.Row::getAgeDiscountFourth), n + " 4ta");
            assertMoney(row.getOtherDiscount(), sum(lines, SalesRegisterDTO.Row::getOtherDiscount), n + " otros");
            assertMoney(row.getTotal(), sum(lines, SalesRegisterDTO.Row::getTotal), n + " total");
        }

        SalesBookDTO.Row mixed = book.getFiscal().getRows().get(0);
        // 80 entre reglas 60 y 100: 30 y 50; otros = 50 de precio especial + 10 de rebaja.
        assertMoney(m("30"), mixed.getAgeDiscountThird(), "3ra");
        assertMoney(m("50"), mixed.getAgeDiscountFourth(), "4ta");
        assertMoney(m("60"), mixed.getOtherDiscount(), "otros");

        SalesBookDTO.Row old = book.getFiscal().getRows().get(1);
        assertMoney(m("30"), old.getAgeDiscountThird(), "vieja 3ra");
        assertMoney(m("0"), old.getOtherDiscount(), "vieja otros");
    }

    @org.junit.jupiter.api.Test
    void theRegisterKeepsItsFieldsAndBreaksTheDiscountDown() {
        SalesRegisterDTO register = analyticsReportService.getSalesDetail(NOV_1, NOV_30);

        for (SalesRegisterDTO.Row r : register.getRows()) {
            assertNotNull(r.getSubtotal());
            assertNotNull(r.getExempt());
            assertMoney(r.getAgeDiscountThird().add(r.getAgeDiscountFourth()).add(r.getOtherDiscount()),
                    r.getDiscount(), "descuento de " + r.getDescription());
            assertMoney(r.getSubtotal().subtract(r.getDiscount()), r.getTotal(), "total de " + r.getDescription());
        }
        SalesRegisterDTO.Totals t = register.getTotals();
        assertMoney(t.getAgeDiscountThird().add(t.getAgeDiscountFourth()).add(t.getOtherDiscount()),
                t.getDiscount(), "descuento total");
        assertMoney(m("730"), t.getTotal(), "total de vigentes");
    }
}
