package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.model.PriceList;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Regla única del precio de un examen en una lista (spec price-lists, "Precio de
 * un examen en una lista"): la columna de esa lista si tiene valor, y si no el
 * precio por defecto del examen.
 */
class PriceListResolutionTest {

    private static marroquinsoftware.labflowapi.model.Test exam(String p1, String p2, String p3, PriceList byDefault) {
        var test = new marroquinsoftware.labflowapi.model.Test();
        test.setName("Hemograma");
        test.setPrice(p1 != null ? new BigDecimal(p1) : null);
        test.setPrice2(p2 != null ? new BigDecimal(p2) : null);
        test.setPrice3(p3 != null ? new BigDecimal(p3) : null);
        test.setDefaultPriceList(byDefault);
        return test;
    }

    @Test
    void precio1PorDefectoSeComportaComoAntes() {
        var test = exam("200.00", null, null, PriceList.PRICE_1);
        assertEquals(new BigDecimal("200.00"), test.defaultPrice());
        assertEquals(new BigDecimal("200.00"), test.priceIn(PriceList.DEFAULT));
        assertEquals(new BigDecimal("200.00"), test.priceIn(PriceList.PRICE_1));
    }

    @Test
    void listaSinPrecioCaeAlPrecioPorDefecto() {
        var test = exam("100.00", null, null, PriceList.PRICE_1);
        assertEquals(new BigDecimal("100.00"), test.priceIn(PriceList.PRICE_3));
    }

    @Test
    void listaConPrecioUsaEseMismo() {
        var test = exam("200.00", "150.00", "120.00", PriceList.PRICE_1);
        assertEquals(new BigDecimal("150.00"), test.priceIn(PriceList.PRICE_2));
        assertEquals(new BigDecimal("120.00"), test.priceIn(PriceList.PRICE_3));
    }

    @Test
    void porDefectoEnPrecio2() {
        var test = exam("200.00", "150.00", null, PriceList.PRICE_2);
        assertEquals(new BigDecimal("150.00"), test.defaultPrice());
        assertEquals(new BigDecimal("150.00"), test.priceIn(PriceList.DEFAULT));
        // Precio 3 vacío: cae al de por defecto, que es Precio 2.
        assertEquals(new BigDecimal("150.00"), test.priceIn(PriceList.PRICE_3));
        // Precio 1 tiene valor propio y se respeta aunque no sea el de por defecto.
        assertEquals(new BigDecimal("200.00"), test.priceIn(PriceList.PRICE_1));
    }

    @Test
    void listaNulaEsPorDefecto() {
        var test = exam("200.00", "150.00", null, PriceList.PRICE_2);
        assertEquals(new BigDecimal("150.00"), test.priceIn(PriceList.orDefault(null)));
    }
}
