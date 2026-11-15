package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.Discount;
import marroquinsoftware.labflowapi.model.DiscountMode;
import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.payload.QuoteDTO;
import marroquinsoftware.labflowapi.payload.QuoteItemAdjustmentDTO;
import marroquinsoftware.labflowapi.payload.QuoteItemDTO;
import marroquinsoftware.labflowapi.payload.QuoteRequest;
import marroquinsoftware.labflowapi.repositories.DiscountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Descuentos del catálogo y descuento por edad quitado en las cotizaciones (spec
 * discount-catalog). Hemograma L 200 y Glucosa L 100; tercera edad desde los 60
 * con 25 % (ver QuoteTestSupport).
 */
class QuoteDiscountTest extends QuoteTestSupport {

    @Autowired DiscountRepository discountRepository;

    private Discount newDiscount(String name, DiscountType type, String value,
                                 marroquinsoftware.labflowapi.model.Test... tests) {
        Discount d = new Discount();
        d.setName(name);
        d.setNormalizedName(name.toLowerCase());
        d.setType(type);
        d.setValue(new BigDecimal(value));
        for (marroquinsoftware.labflowapi.model.Test t : tests) d.getTestIds().add(t.getId());
        return discountRepository.save(d);
    }

    private static QuoteItemDTO line(QuoteDTO quote, String name) {
        return quote.getItems().stream().filter(i -> i.getTestName().equals(name)).findFirst().orElseThrow();
    }

    @Test
    void anExamInAPromotionIsQuotedWithIt() {
        newDiscount("Descuento especial", DiscountType.PERCENT, "25", hemograma);

        QuoteDTO quote = quoteService.createQuote(registered(hemograma.getId(), glucosa.getId()));

        assertEquals(0, money("150.00").compareTo(line(quote, "Hemograma").getPrice()));
        assertEquals(0, money("200.00").compareTo(line(quote, "Hemograma").getListPrice()));
        assertEquals("Descuento especial", line(quote, "Hemograma").getDiscountName());
        assertEquals(0, money("300.00").compareTo(quote.getSubtotal()), "subtotal a precios de lista");
        assertEquals(0, money("50.00").compareTo(quote.getItemDiscountAmount()));
        assertEquals(0, money("250.00").compareTo(quote.getTotal()));
    }

    @Test
    void aDiscountCanBeChosenOrRemovedPerExam() {
        Discount convenio = newDiscount("Convenio médico", DiscountType.AMOUNT, "50");
        newDiscount("Descuento especial", DiscountType.PERCENT, "25", hemograma);
        QuoteRequest request = registered(hemograma.getId(), glucosa.getId());
        request.setItemAdjustments(List.of(
                new QuoteItemAdjustmentDTO(hemograma.getId(), DiscountMode.NONE, null),
                new QuoteItemAdjustmentDTO(glucosa.getId(), DiscountMode.MANUAL, convenio.getId())));

        QuoteDTO quote = quoteService.createQuote(request);

        assertNull(line(quote, "Hemograma").getDiscountName());
        assertEquals(0, money("200.00").compareTo(line(quote, "Hemograma").getPrice()));
        assertEquals("Convenio médico", line(quote, "Glucosa").getDiscountName());
        assertEquals(0, money("50.00").compareTo(line(quote, "Glucosa").getPrice()));
    }

    // Spec: al editar, las líneas que ya estaban conservan su descuento y precio
    // cotizados aunque la promoción ya no esté vigente.
    @Test
    void editingAfterThePromotionEndedKeepsTheQuotedDiscount() {
        Discount promo = newDiscount("Descuento especial", DiscountType.PERCENT, "25", hemograma);
        QuoteDTO quote = quoteService.createQuote(registered(hemograma.getId()));
        promo.setActive(false);
        discountRepository.save(promo);

        QuoteDTO edited = quoteService.updateQuote(quote.getId(), registered(hemograma.getId(), glucosa.getId()));

        assertEquals("Descuento especial", line(edited, "Hemograma").getDiscountName());
        assertEquals(0, money("150.00").compareTo(line(edited, "Hemograma").getPrice()));
        assertNull(line(edited, "Glucosa").getDiscountName());
    }

    @Test
    void theAgeDiscountCanBeRemovedAndStaysRemovedWhenEditing() {
        QuoteRequest request = unregistered("Don Pedro", 70, hemograma.getId());
        request.setRemoveAgeDiscount(true);

        QuoteDTO quote = quoteService.createQuote(request);

        assertTrue(quote.isAgeDiscountRemoved());
        assertEquals(AgeDiscountKind.NONE, quote.getDiscountKind(), "no se muestra descuento por edad");
        assertEquals(0, BigDecimal.ZERO.compareTo(quote.getDiscountAmount()));
        assertEquals(0, money("200.00").compareTo(quote.getTotal()));

        QuoteDTO edited = quoteService.updateQuote(quote.getId(),
                unregistered("Don Pedro", 70, hemograma.getId(), glucosa.getId()));
        assertTrue(edited.isAgeDiscountRemoved(), "sigue quitado si no se vuelve a poner");
        assertEquals(0, money("300.00").compareTo(edited.getTotal()));

        QuoteRequest restore = unregistered("Don Pedro", 70, hemograma.getId(), glucosa.getId());
        restore.setRemoveAgeDiscount(false);
        QuoteDTO restored = quoteService.updateQuote(quote.getId(), restore);
        assertFalse(restored.isAgeDiscountRemoved());
        assertEquals(0, money("75.00").compareTo(restored.getDiscountAmount()));
    }

    @Test
    void theAgeDiscountStacksOnTheDiscountedLines() {
        newDiscount("Descuento especial", DiscountType.PERCENT, "25", hemograma);

        QuoteDTO quote = quoteService.createQuote(unregistered("Don Pedro", 70, hemograma.getId()));

        assertEquals(0, money("37.50").compareTo(quote.getDiscountAmount()), "25 % de L 150");
        assertEquals(0, money("112.50").compareTo(quote.getTotal()));
    }

    @Test
    void requotingRecalculatesEveryDiscount() {
        Discount convenio = newDiscount("Convenio médico", DiscountType.AMOUNT, "50");
        QuoteRequest request = unregistered("Don Pedro", 70, glucosa.getId());
        request.setItemAdjustments(List.of(new QuoteItemAdjustmentDTO(glucosa.getId(), DiscountMode.MANUAL,
                convenio.getId())));
        request.setRemoveAgeDiscount(true);
        QuoteDTO expired = expiredQuote(request);

        QuoteDTO replacement = quoteService.requoteQuote(expired.getId()).getQuote();

        assertNull(line(replacement, "Glucosa").getDiscountName(), "el elegido a mano no pasa");
        assertFalse(replacement.isAgeDiscountRemoved(), "la edad vuelve a calcularse");
        assertEquals(0, money("25.00").compareTo(replacement.getDiscountAmount()));
    }

    @Test
    void thePreviewMatchesWhatIsSaved() {
        newDiscount("Descuento especial", DiscountType.PERCENT, "25", hemograma);
        QuoteRequest request = unregistered("Don Pedro", 70, hemograma.getId(), glucosa.getId());
        long before = quoteRepository.count();

        QuoteDTO preview = quoteService.previewQuote(null, request);
        assertEquals(before, quoteRepository.count(), "la vista previa no guarda nada");
        QuoteDTO saved = quoteService.createQuote(request);

        assertEquals(0, preview.getSubtotal().compareTo(saved.getSubtotal()));
        assertEquals(0, preview.getItemDiscountAmount().compareTo(saved.getItemDiscountAmount()));
        assertEquals(0, preview.getDiscountAmount().compareTo(saved.getDiscountAmount()));
        assertEquals(0, preview.getTotal().compareTo(saved.getTotal()));

        // Editando: la vista previa respeta lo cotizado igual que el guardado.
        changePrice(hemograma, "260.00");
        QuoteDTO editPreview = quoteService.previewQuote(saved.getId(),
                unregistered("Don Pedro", 70, hemograma.getId()));
        assertEquals(0, money("150.00").compareTo(line(editPreview, "Hemograma").getPrice()));
    }
}
