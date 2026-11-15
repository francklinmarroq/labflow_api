package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.model.Discount;
import marroquinsoftware.labflowapi.model.DiscountMode;
import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.repositories.DiscountRepository;
import marroquinsoftware.labflowapi.service.LineDiscountResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Reglas del descuento de una línea (spec discount-catalog, "Cálculo del
 * descuento en la línea" y "Los exámenes de un descuento lo reciben solos").
 */
class LineDiscountResolverTest {

    private static final long HEMOGRAMA = 1L;
    private static final long GLUCOSA = 2L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    private final DiscountRepository repository = mock(DiscountRepository.class);
    private final LineDiscountResolver resolver = new LineDiscountResolver();
    private final List<Discount> valid = new ArrayList<>();

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(resolver, "discountRepository", repository);
        when(repository.findValidOn(any())).thenReturn(valid);
    }

    private Discount discount(long id, String name, DiscountType type, String value, Long... testIds) {
        Discount d = new Discount();
        d.setId(id);
        d.setName(name);
        d.setType(type);
        d.setValue(new BigDecimal(value));
        d.setTestIds(Set.of(testIds));
        valid.add(d);
        return d;
    }

    private static BigDecimal money(String v) {
        return new BigDecimal(v);
    }

    private LineDiscountResolver.Resolution resolve(long testId, String list, String special, DiscountMode mode,
                                                    Long discountId) {
        return resolver.load(TODAY).resolve(testId, money(list), special != null ? money(special) : null, mode,
                discountId);
    }

    @Test
    void anExamInAPromotionGetsItAutomatically() {
        discount(10, "Descuento especial", DiscountType.PERCENT, "25", HEMOGRAMA);

        var r = resolve(HEMOGRAMA, "200.00", null, DiscountMode.AUTO, null);

        assertEquals(money("150.00"), r.chargedUnit());
        assertEquals("Descuento especial", r.discount().name());
        assertTrue(r.discount().automatic());
    }

    @Test
    void anExamOutsideEveryDiscountKeepsItsListPrice() {
        discount(10, "Descuento especial", DiscountType.PERCENT, "25", HEMOGRAMA);

        var r = resolve(GLUCOSA, "100.00", null, null, null);

        assertEquals(money("100.00"), r.chargedUnit());
        assertNull(r.discount());
    }

    @Test
    void theAutomaticOneIsTheBiggestRebate() {
        discount(10, "Diez por ciento", DiscountType.PERCENT, "10", HEMOGRAMA);
        discount(11, "Treinta lempiras", DiscountType.AMOUNT, "30", HEMOGRAMA);

        var r = resolve(HEMOGRAMA, "200.00", null, DiscountMode.AUTO, null);

        assertEquals("Treinta lempiras", r.discount().name());
        assertEquals(money("170.00"), r.chargedUnit());
    }

    @Test
    void aTieIsBrokenByName() {
        discount(10, "Zeta", DiscountType.AMOUNT, "20", HEMOGRAMA);
        discount(11, "Alfa", DiscountType.PERCENT, "10", HEMOGRAMA);

        assertEquals("Alfa", resolve(HEMOGRAMA, "200.00", null, null, null).discount().name());
    }

    @Test
    void aManualDiscountAppliesToAnyExam() {
        discount(20, "Convenio médico", DiscountType.AMOUNT, "50");

        var r = resolve(GLUCOSA, "100.00", null, DiscountMode.MANUAL, 20L);

        assertEquals(money("50.00"), r.chargedUnit());
        assertFalse(r.discount().automatic());
    }

    @Test
    void noneRemovesTheAutomaticOne() {
        discount(10, "Descuento especial", DiscountType.PERCENT, "25", HEMOGRAMA);

        var r = resolve(HEMOGRAMA, "200.00", null, DiscountMode.NONE, null);

        assertEquals(money("200.00"), r.chargedUnit());
        assertNull(r.discount());
    }

    @Test
    void aSpecialPriceCancelsTheDiscount() {
        discount(10, "Descuento especial", DiscountType.PERCENT, "25", HEMOGRAMA);

        var r = resolve(HEMOGRAMA, "200.00", "180.00", DiscountMode.AUTO, null);

        assertEquals(money("180.00"), r.chargedUnit());
        assertNull(r.discount());
    }

    @Test
    void aFixedAmountNeverGoesBelowZero() {
        discount(20, "Convenio médico", DiscountType.AMOUNT, "50");

        assertEquals(money("0.00"), resolve(GLUCOSA, "40.00", null, DiscountMode.MANUAL, 20L).chargedUnit());
    }

    // Escenario de la spec: Precio 2 L 150, 25 %, cantidad 4 → L 112.50 por unidad.
    @Test
    void aPercentageIsRoundedToCentsOnTheListPrice() {
        discount(10, "Descuento especial", DiscountType.PERCENT, "25", HEMOGRAMA);

        var r = resolve(HEMOGRAMA, "150.00", null, null, null);

        assertEquals(money("112.50"), r.chargedUnit());
        assertEquals(money("450.00"), r.chargedUnit().multiply(BigDecimal.valueOf(4)).setScale(2));
        // 33.33 % de L 100 = 33.33 → L 66.67.
        valid.clear();
        discount(12, "Tercio", DiscountType.PERCENT, "33.33", GLUCOSA);
        assertEquals(money("66.67"), resolve(GLUCOSA, "100.00", null, null, null).chargedUnit());
    }

    @Test
    void aManualDiscountThatIsNotValidIsRejectedByName() {
        Discount expired = new Discount();
        expired.setId(30L);
        expired.setName("Navidad 2025");
        when(repository.findById(30L)).thenReturn(Optional.of(expired));

        APIException ex = assertThrows(APIException.class,
                () -> resolve(GLUCOSA, "100.00", null, DiscountMode.MANUAL, 30L));
        assertTrue(ex.getMessage().contains("Navidad 2025"), ex.getMessage());
    }
}
