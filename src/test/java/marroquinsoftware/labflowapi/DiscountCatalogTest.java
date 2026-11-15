package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.controller.v1.DiscountController;
import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.model.Laboratory;
import marroquinsoftware.labflowapi.model.Quote;
import marroquinsoftware.labflowapi.model.QuoteItem;
import marroquinsoftware.labflowapi.payload.DiscountDTO;
import marroquinsoftware.labflowapi.repositories.LaboratoryRepository;
import marroquinsoftware.labflowapi.repositories.QuoteRepository;
import marroquinsoftware.labflowapi.repositories.TestRepository;
import marroquinsoftware.labflowapi.service.DiscountService;
import marroquinsoftware.labflowapi.service.DiscountServiceImp;
import marroquinsoftware.labflowapi.tenant.TenantContext;
import marroquinsoftware.labflowapi.tenant.TenantIdentifierResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.test.context.TestPropertySource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Catálogo de descuentos (spec discount-catalog): reglas de alta y edición,
 * vigencia, borrado de uno ya usado y quién puede consultar los vigentes.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({DiscountServiceImp.class, TenantIdentifierResolver.class})
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
class DiscountCatalogTest {

    @Autowired DiscountService discountService;
    @Autowired LaboratoryRepository laboratoryRepository;
    @Autowired TestRepository testRepository;
    @Autowired QuoteRepository quoteRepository;

    private marroquinsoftware.labflowapi.model.Test hemograma;

    @BeforeEach
    void setUp() {
        Laboratory laboratory = new Laboratory();
        laboratory.setName("Laboratorio de Prueba");
        TenantContext.setLaboratoryId(laboratoryRepository.save(laboratory).getId());
        hemograma = new marroquinsoftware.labflowapi.model.Test();
        hemograma.setName("Hemograma");
        hemograma.setPrice(new BigDecimal("200.00"));
        hemograma = testRepository.save(hemograma);
    }

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    private static DiscountDTO discount(String name, DiscountType type, String value, LocalDate from, LocalDate to) {
        DiscountDTO dto = new DiscountDTO();
        dto.setName(name);
        dto.setType(type);
        dto.setValue(new BigDecimal(value));
        dto.setValidFrom(from);
        dto.setValidTo(to);
        dto.setTestIds(new ArrayList<>());
        return dto;
    }

    private static final LocalDate DEC_1 = LocalDate.of(2026, 12, 1);
    private static final LocalDate DEC_25 = LocalDate.of(2026, 12, 25);

    @Test
    void createsADiscountWithValidity() {
        DiscountDTO dto = discount("Descuento especial", DiscountType.PERCENT, "25", DEC_1, DEC_25);
        dto.setTestIds(List.of(hemograma.getId()));

        DiscountDTO created = discountService.createDiscount(dto);

        assertTrue(created.getActive());
        assertEquals(DEC_1, created.getValidFrom());
        assertEquals(DEC_25, created.getValidTo());
        assertEquals(List.of(hemograma.getId()), created.getTestIds());
    }

    @Test
    void createsADiscountThatNeverExpires() {
        DiscountDTO created = discountService.createDiscount(
                discount("Convenio médico", DiscountType.AMOUNT, "50", null, null));

        assertTrue(created.getActive());
        assertNull(created.getValidFrom());
        assertEquals("VIGENTE", created.getStatus());
    }

    @Test
    void rejectsInvalidDiscounts() {
        APIException incomplete = assertThrows(APIException.class, () -> discountService.createDiscount(
                discount("A", DiscountType.PERCENT, "10", DEC_1, null)));
        assertTrue(incomplete.getMessage().contains("vigencia"), incomplete.getMessage());

        APIException inverted = assertThrows(APIException.class, () -> discountService.createDiscount(
                discount("B", DiscountType.PERCENT, "10", DEC_25, DEC_1)));
        assertTrue(inverted.getMessage().contains("anterior"), inverted.getMessage());

        APIException over = assertThrows(APIException.class, () -> discountService.createDiscount(
                discount("C", DiscountType.PERCENT, "120", null, null)));
        assertTrue(over.getMessage().contains("100"), over.getMessage());

        assertThrows(APIException.class, () -> discountService.createDiscount(
                discount("D", DiscountType.AMOUNT, "0", null, null)));
    }

    @Test
    void theNameIsUniqueIgnoringCaseAndAccents() {
        discountService.createDiscount(discount("Promoción Navidad", DiscountType.PERCENT, "10", null, null));

        APIException ex = assertThrows(APIException.class, () -> discountService.createDiscount(
                discount("  promocion   navidad ", DiscountType.PERCENT, "15", null, null)));
        assertTrue(ex.getMessage().contains("Promoción Navidad"), ex.getMessage());
    }

    @Test
    void validityIncludesItsLastDayAndExcludesTheNext() {
        discountService.createDiscount(discount("Descuento especial", DiscountType.PERCENT, "25", DEC_1, DEC_25));

        assertEquals(1, discountService.getValidDiscounts(DEC_25).size(), "el último día sigue vigente");
        assertEquals(0, discountService.getValidDiscounts(DEC_25.plusDays(1)).size());
        assertEquals(0, discountService.getValidDiscounts(DEC_1.minusDays(1)).size());
    }

    @Test
    void anInactiveDiscountIsNotValid() {
        DiscountDTO created = discountService.createDiscount(
                discount("Convenio médico", DiscountType.AMOUNT, "50", null, null));
        DiscountDTO edit = discount("Convenio médico", DiscountType.AMOUNT, "50", null, null);
        edit.setActive(false);

        DiscountDTO updated = discountService.updateDiscount(edit, created.getId());

        assertEquals("INACTIVO", updated.getStatus());
        assertTrue(discountService.getValidDiscounts(LocalDate.now()).isEmpty());
    }

    @Test
    void aUsedDiscountCannotBeDeletedButAnUnusedOneCan() {
        DiscountDTO used = discountService.createDiscount(
                discount("Descuento especial", DiscountType.PERCENT, "25", null, null));
        DiscountDTO unused = discountService.createDiscount(
                discount("Convenio médico", DiscountType.AMOUNT, "50", null, null));

        Quote quote = new Quote();
        quote.setPatientName("Ana López");
        quote.setDiscountKind(AgeDiscountKind.NONE);
        QuoteItem item = new QuoteItem();
        item.setQuote(quote);
        item.setTestId(hemograma.getId());
        item.setTestName("Hemograma");
        item.setPrice(new BigDecimal("150.00"));
        item.setDiscountId(used.getId());
        quote.setItems(new ArrayList<>(List.of(item)));
        quoteRepository.saveAndFlush(quote);

        APIException ex = assertThrows(APIException.class, () -> discountService.deleteDiscount(used.getId()));
        assertTrue(ex.getMessage().contains("desactivarlo"), ex.getMessage());

        discountService.deleteDiscount(unused.getId());
        assertEquals(1, discountService.getAllDiscounts().getContent().size());
        assertTrue(discountService.getAllDiscounts().getContent().get(0).isUsed());
    }

    // La suite no levanta la capa de seguridad: se lee la anotación, igual que
    // AgeDiscountPreviewPermissionTest.
    @Test
    void invoicingStaffCanReadValidDiscountsButNotAdministerThem() throws Exception {
        String active = DiscountController.class.getMethod("getValidDiscounts", LocalDate.class)
                .getAnnotation(PreAuthorize.class).value();
        assertTrue(active.contains("'INVOICES_CREATE'") && active.contains("'QUOTES_CREATE'"), active);

        String create = DiscountController.class.getMethod("createDiscount", DiscountDTO.class)
                .getAnnotation(PreAuthorize.class).value();
        String update = DiscountController.class.getMethod("updateDiscount", DiscountDTO.class, Long.class)
                .getAnnotation(PreAuthorize.class).value();
        String delete = DiscountController.class.getMethod("deleteDiscount", Long.class)
                .getAnnotation(PreAuthorize.class).value();
        assertEquals("hasAuthority('CATALOG_CREATE')", create);
        assertEquals("hasAuthority('CATALOG_EDIT')", update);
        assertEquals("hasAuthority('CATALOG_DELETE')", delete);
    }
}
