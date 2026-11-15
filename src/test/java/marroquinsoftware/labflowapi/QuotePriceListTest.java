package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.payload.QuoteDTO;
import marroquinsoftware.labflowapi.payload.QuoteItemDTO;
import marroquinsoftware.labflowapi.payload.QuoteRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * La cotización cobra con una lista de precios (spec price-lists, "La cotización
 * se cobra con una lista de precios", y los cambios a quote-lifecycle): la toma
 * del paciente registrado, se puede cambiar, se respeta al editar mientras no se
 * cambie y se conserva al recotizar.
 */
class QuotePriceListTest extends QuoteTestSupport {

    @BeforeEach
    void withSecondPrices() {
        // Hemograma: Precio 1 L 200 (por defecto), Precio 2 L 150.
        hemograma.setPrice2(new BigDecimal("150.00"));
        testRepository.save(hemograma);
    }

    private BigDecimal priceOf(QuoteDTO quote, String testName) {
        return quote.getItems().stream().filter(i -> i.getTestName().equals(testName))
                .map(QuoteItemDTO::getPrice).findFirst().orElseThrow();
    }

    private void assignToPatient(PriceList list) {
        customer.setPriceList(list);
        customerRepository.save(customer);
    }

    @Test
    void aRegisteredPatientWithAListGetsThosePrices() {
        assignToPatient(PriceList.PRICE_2);

        QuoteDTO quote = quoteService.createQuote(registered(hemograma.getId(), glucosa.getId()));

        assertEquals(PriceList.PRICE_2, quote.getPriceList());
        assertEquals(0, money("150.00").compareTo(priceOf(quote, "Hemograma")));
        // Glucosa no tiene Precio 2: se cobra su precio por defecto.
        assertEquals(0, money("100.00").compareTo(priceOf(quote, "Glucosa")));
        assertEquals(0, money("250.00").compareTo(quote.getSubtotal()));
    }

    @Test
    void anUnregisteredPatientGetsTheDefaultList() {
        QuoteDTO quote = quoteService.createQuote(unregistered("Don Pedro", 40, hemograma.getId()));

        assertEquals(PriceList.DEFAULT, quote.getPriceList());
        assertEquals(0, money("200.00").compareTo(priceOf(quote, "Hemograma")));
    }

    @Test
    void theListCanBeChosenOnTheQuote() {
        assignToPatient(PriceList.PRICE_2);
        QuoteRequest request = registered(hemograma.getId());
        request.setPriceList(PriceList.DEFAULT);

        QuoteDTO quote = quoteService.createQuote(request);

        assertEquals(PriceList.DEFAULT, quote.getPriceList());
        assertEquals(0, money("200.00").compareTo(priceOf(quote, "Hemograma")));
    }

    @Test
    void editingWithoutChangingTheListKeepsQuotedPrices() {
        QuoteDTO quote = quoteService.createQuote(registered(hemograma.getId()));
        changePrice(hemograma, "250.00");

        QuoteDTO edited = quoteService.updateQuote(quote.getId(), registered(hemograma.getId(), glucosa.getId()));

        assertEquals(PriceList.DEFAULT, edited.getPriceList());
        assertEquals(0, money("200.00").compareTo(priceOf(edited, "Hemograma")), "conserva lo cotizado");
        assertEquals(0, money("100.00").compareTo(priceOf(edited, "Glucosa")));
    }

    @Test
    void changingTheListWhenEditingRepricesEveryExam() {
        QuoteDTO quote = quoteService.createQuote(registered(hemograma.getId()));
        QuoteRequest edit = registered(hemograma.getId());
        edit.setPriceList(PriceList.PRICE_2);

        QuoteDTO edited = quoteService.updateQuote(quote.getId(), edit);

        assertEquals(PriceList.PRICE_2, edited.getPriceList());
        assertEquals(0, money("150.00").compareTo(priceOf(edited, "Hemograma")));
    }

    @Test
    void changingThePatientDoesNotChangeTheListByItself() {
        QuoteDTO quote = quoteService.createQuote(unregistered("Don Pedro", 40, hemograma.getId()));
        assignToPatient(PriceList.PRICE_2);

        QuoteDTO edited = quoteService.updateQuote(quote.getId(), registered(hemograma.getId()));

        assertEquals(PriceList.DEFAULT, edited.getPriceList());
        assertEquals(0, money("200.00").compareTo(priceOf(edited, "Hemograma")));
    }

    @Test
    void requotingKeepsTheListAtTodaysPrices() {
        QuoteRequest request = registered(hemograma.getId());
        request.setPriceList(PriceList.PRICE_2);
        QuoteDTO expired = expiredQuote(request);
        hemograma.setPrice2(new BigDecimal("160.00"));
        testRepository.save(hemograma);

        QuoteDTO replacement = quoteService.requoteQuote(expired.getId()).getQuote();

        assertEquals(PriceList.PRICE_2, replacement.getPriceList());
        assertEquals(0, money("160.00").compareTo(priceOf(replacement, "Hemograma")));
    }
}
