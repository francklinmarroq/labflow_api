package marroquinsoftware.labflowapi;

import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.InvoiceItemType;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator.AgeOrder;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator.AgeSplit;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator.Allocation;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator.Line;
import marroquinsoftware.labflowapi.service.SalesRegisterAllocator.OrderUnits;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Cómo el registro de ventas reparte los descuentos de una factura entre sus
 * líneas. La invariante de todos los casos: la suma de los totales de las
 * líneas es el total de la factura, al centavo.
 */
class SalesRegisterAllocatorTest {

    private static final long HEMOGRAMA = 1L;
    private static final long GLUCOSA = 2L;

    private static BigDecimal m(String v) {
        return new BigDecimal(v);
    }

    private static Line exam(long testId, String list, String price, String qty) {
        return new Line(testId, InvoiceItemType.EXAMEN, m(list), m(price), m(qty));
    }

    private static Line concept(String price, String qty) {
        return new Line(null, InvoiceItemType.CONCEPTO, m(price), m(price), m(qty));
    }

    private static OrderUnits order(String percent, Map<Long, Long> units) {
        return new OrderUnits(m(percent), units);
    }

    private static void assertMoney(String expected, BigDecimal actual) {
        assertEquals(0, m(expected).compareTo(actual), "esperado " + expected + " y salió " + actual);
    }

    private static void assertSumsTo(String total, List<Allocation> rows) {
        BigDecimal sum = rows.stream().map(Allocation::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertMoney(total, sum);
        // En toda línea el descuento es la suma de sus partes.
        rows.forEach(r -> assertMoney(r.discount().toPlainString(), r.ageThird().add(r.ageFourth()).add(r.other())));
    }

    private static OrderUnits tierOrder(AgeDiscountKind kind, String percent, String rule, Map<Long, Long> units) {
        return new OrderUnits(m(percent), units, kind, m(rule), false);
    }

    private static AgeOrder age(AgeDiscountKind kind, String rule) {
        return new AgeOrder(kind, m(rule), false);
    }

    @Test
    void descuentoPorEdadDeUnaSolaOrden() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "1"), exam(GLUCOSA, "150", "150", "1")),
                List.of(order("10", Map.of(HEMOGRAMA, 1L, GLUCOSA, 1L))),
                m("65"), null, m("585"));

        assertMoney("50", rows.get(0).discount());
        assertMoney("450", rows.get(0).total());
        assertMoney("15", rows.get(1).discount());
        assertMoney("135", rows.get(1).total());
    }

    @Test
    void lineaAgrupadaDeDosOrdenesConDistintoDescuento() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "2")),
                List.of(order("0", Map.of(HEMOGRAMA, 1L)), order("10", Map.of(HEMOGRAMA, 1L))),
                m("50"), null, m("950"));

        assertMoney("1000", rows.get(0).subtotal());
        assertMoney("50", rows.get(0).discount());
        assertMoney("950", rows.get(0).total());
    }

    @Test
    void lasUnidadesSueltasDeUnaLineaNoLlevanDescuentoPorEdad() {
        // "3 — Hemograma": dos de una orden al 10% y uno suelto.
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "3"), concept("200", "1")),
                List.of(order("10", Map.of(HEMOGRAMA, 2L))),
                m("100"), null, m("1600"));

        assertMoney("100", rows.get(0).discount());
        assertMoney("0", rows.get(1).discount());
        assertSumsTo("1600", rows);
    }

    @Test
    void rebajaDelTotalProporcionalAloCobrado() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(concept("300", "1"), concept("100", "1")),
                List.of(), null, m("40"), m("360"));

        assertMoney("270", rows.get(0).total());
        assertMoney("90", rows.get(1).total());
    }

    @Test
    void elRedondeoCuadraAlCentavo() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(concept("100", "1"), concept("100", "1"), concept("100", "1")),
                List.of(), null, m("10"), m("290"));

        BigDecimal discounts = rows.stream().map(Allocation::discount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertMoney("10", discounts);
        assertSumsTo("290", rows);
        rows.forEach(r -> assertEquals(2, r.total().scale()));
    }

    @Test
    void edadRecortadaPorElTotalPedidoSeEscala() {
        // La regla daba 20% (L 130), pero se cobró L 585: solo se rebajaron L 65 por edad.
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "1"), exam(GLUCOSA, "150", "150", "1")),
                List.of(order("20", Map.of(HEMOGRAMA, 1L, GLUCOSA, 1L))),
                m("65"), m("0"), m("585"));

        assertMoney("50", rows.get(0).discount());
        assertMoney("15", rows.get(1).discount());
        assertSumsTo("585", rows);
    }

    @Test
    void precioEspecialVaASuLinea() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "450", "2"), exam(GLUCOSA, "150", "150", "1")),
                List.of(), null, null, m("1050"));

        assertMoney("1000", rows.get(0).subtotal());
        assertMoney("100", rows.get(0).discount());
        assertMoney("900", rows.get(0).total());
        assertMoney("0", rows.get(1).discount());
    }

    @Test
    void sinUnidadesQueExpliquenLaEdadSeRepartePorExamenes() {
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "1"), concept("100", "1")),
                List.of(order("10", Map.of())),
                m("30"), null, m("570"));

        assertMoney("30", rows.get(0).discount());
        assertMoney("0", rows.get(1).discount());
        assertSumsTo("570", rows);
    }

    @Test
    void siLosDatosNoCuadranLaDiferenciaVaALaLineaMayor() {
        // Total guardado distinto de lo que dan las líneas (dato viejo): la fila
        // mayor absorbe la diferencia para que el registro no mienta.
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "500", "500", "1"), exam(GLUCOSA, "150", "150", "1")),
                List.of(), null, null, m("640"));

        assertMoney("10", rows.get(0).discount());
        assertSumsTo("640", rows);
    }

    // --- Reparto por tramo de edad -----------------------------------------------

    @Test
    void unSoloTramoSeLlevaTodoElDescuento() {
        AgeSplit split = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.THIRD_AGE, "100")), m("100"), AgeDiscountKind.THIRD_AGE);
        assertMoney("100", split.third());
        assertMoney("0", split.fourth());
    }

    @Test
    void tramosMezcladosSegunLaRegla() {
        AgeSplit split = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.THIRD_AGE, "60"), age(AgeDiscountKind.FOURTH_AGE, "40")), m("100"), null);
        assertMoney("60", split.third());
        assertMoney("40", split.fourth());
    }

    @Test
    void rebajadoMenosQueLaReglaSeEscalaPorTramo() {
        AgeSplit split = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.THIRD_AGE, "60"), age(AgeDiscountKind.FOURTH_AGE, "40")), m("50"), null);
        assertMoney("30", split.third());
        assertMoney("20", split.fourth());
    }

    @Test
    void laOrdenConDescuentoQuitadoNoPesa() {
        AgeSplit split = SalesRegisterAllocator.splitAgeByTier(
                List.of(new AgeOrder(AgeDiscountKind.FOURTH_AGE, m("80"), true), age(AgeDiscountKind.THIRD_AGE, "20")),
                m("20"), null);
        assertMoney("20", split.third());
        assertMoney("0", split.fourth());
    }

    @Test
    void sinPesosVaAlTramoDeLaFacturaOATerceraEdad() {
        AgeSplit withKind = SalesRegisterAllocator.splitAgeByTier(List.of(), m("45"), AgeDiscountKind.FOURTH_AGE);
        assertMoney("0", withKind.third());
        assertMoney("45", withKind.fourth());

        AgeSplit withoutKind = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.NONE, "0")), m("45"), null);
        assertMoney("45", withoutKind.third());
        assertMoney("0", withoutKind.fourth());
    }

    @Test
    void elCentavoDelRepartoVaAlTramoDeMasPeso() {
        // Un centavo entre pesos 20 y 10 queda en el tramo de más peso; y 10 entre
        // 2/3 y 1/3 se redondea a centavos sin perder ni sumar nada.
        AgeSplit split = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.THIRD_AGE, "20"), age(AgeDiscountKind.FOURTH_AGE, "10")), m("0.01"), null);
        assertMoney("0.01", split.third());
        assertMoney("0", split.fourth());

        AgeSplit thirds = SalesRegisterAllocator.splitAgeByTier(
                List.of(age(AgeDiscountKind.THIRD_AGE, "20"), age(AgeDiscountKind.FOURTH_AGE, "10")), m("10"), null);
        assertMoney("10", thirds.third().add(thirds.fourth()));
        assertEquals(2, thirds.third().scale());
    }

    @Test
    void cadaTramoSeRepartePorLasLineasDeSusOrdenes() {
        // Orden A (tercera edad 20%) con hemograma; orden B (cuarta edad 40%) con
        // glucosa. Rebaja adicional de 25 sobre lo cobrado.
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "300", "300", "1"), exam(GLUCOSA, "100", "100", "1")),
                List.of(tierOrder(AgeDiscountKind.THIRD_AGE, "20", "60", Map.of(HEMOGRAMA, 1L)),
                        tierOrder(AgeDiscountKind.FOURTH_AGE, "40", "40", Map.of(GLUCOSA, 1L))),
                m("100"), m("20"), m("280"), null);

        assertMoney("60", rows.get(0).ageThird());
        assertMoney("0", rows.get(0).ageFourth());
        assertMoney("0", rows.get(1).ageThird());
        assertMoney("40", rows.get(1).ageFourth());
        assertMoney("15", rows.get(0).other());
        assertMoney("5", rows.get(1).other());
        assertSumsTo("280", rows);
    }

    @Test
    void precioEspecialYDiferenciaVanAOtros() {
        // Precio especial 50 en la primera línea y un total guardado que no cuadra
        // por 10: ambos son "otro" descuento, nunca edad.
        List<Allocation> rows = SalesRegisterAllocator.allocate(
                List.of(exam(HEMOGRAMA, "300", "250", "1"), exam(GLUCOSA, "100", "100", "1")),
                List.of(tierOrder(AgeDiscountKind.THIRD_AGE, "10", "35", Map.of(HEMOGRAMA, 1L, GLUCOSA, 1L))),
                m("35"), null, m("305"), AgeDiscountKind.THIRD_AGE);

        BigDecimal third = rows.stream().map(Allocation::ageThird).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal other = rows.stream().map(Allocation::other).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertMoney("35", third);
        assertMoney("60", other);
        assertSumsTo("305", rows);
    }
}
