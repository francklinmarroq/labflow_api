package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.InvoiceItemType;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reparte los descuentos de una factura entre sus líneas para el registro de
 * ventas detallado. La factura solo guarda montos a nivel factura (descuento
 * por edad aplicado y otra rebaja); el precio especial sale de cada línea.
 *
 * <p>Por línea: precio especial propio + la parte del descuento por edad que
 * le toca según las órdenes de donde salen sus unidades (cada una con el
 * porcentaje de su paciente, escalado a lo que de verdad se rebajó) + la parte
 * de la otra rebaja en proporción a lo cobrado. Se redondea a centavos y la
 * diferencia se asigna a una línea, de modo que la suma de los totales de las
 * líneas es exactamente el total de la factura.
 *
 * <p>El descuento por edad se separa además por tramo (tercera y cuarta edad):
 * primero se reparte lo rebajado de la factura entre los tramos
 * ({@link #splitAgeByTier}), y luego cada tramo entre las líneas de sus propias
 * órdenes. El libro de ventas usa el mismo reparto por tramo a nivel factura, así
 * que la suma de las líneas de una factura da su fila del libro.
 *
 * <p>Clase pura, sin repositorios, para probar el reparto sin base de datos.
 */
public final class SalesRegisterAllocator {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);
    private static final int WORK_SCALE = 10;

    private SalesRegisterAllocator() {
    }

    /** Una línea de la factura: precios unitarios congelados y cantidad. */
    public record Line(Long testId, InvoiceItemType itemType, BigDecimal listPrice,
                       BigDecimal price, BigDecimal quantity) {

        BigDecimal subtotal() {
            return money(nz(listPrice).multiply(nz(quantity)));
        }

        BigDecimal charged() {
            return nz(price).multiply(nz(quantity));
        }
    }

    /**
     * Una orden de la factura: el porcentaje de edad de su paciente, sus unidades
     * por examen, su tramo, el descuento que le daba la regla (lo congelado en la
     * orden de la factura) y si se le quitó a mano.
     */
    public record OrderUnits(BigDecimal agePercent, Map<Long, Long> unitsByTestId, AgeDiscountKind kind,
                             BigDecimal ruleAmount, boolean removed) {

        /** Orden sin tramo ni monto de regla (datos anteriores al tramo por orden). */
        public OrderUnits(BigDecimal agePercent, Map<Long, Long> unitsByTestId) {
            this(agePercent, unitsByTestId, null, null, false);
        }

        AgeOrder ageOrder() {
            return new AgeOrder(kind, ruleAmount, removed);
        }
    }

    /** Lo que pesa una orden en el reparto del descuento por edad entre tramos. */
    public record AgeOrder(AgeDiscountKind kind, BigDecimal ruleAmount, boolean removed) {
    }

    /** Descuento por edad de una factura separado por tramo; la suma es lo rebajado. */
    public record AgeSplit(BigDecimal third, BigDecimal fourth) {
    }

    /**
     * Resultado por línea, en el mismo orden que las líneas recibidas.
     * {@code discount} es siempre {@code ageThird + ageFourth + other}; {@code other}
     * junta el precio especial o descuento del catálogo de la línea, su parte de
     * la otra rebaja y, si los datos no cuadraban, la diferencia de la red de
     * seguridad.
     */
    public record Allocation(BigDecimal subtotal, BigDecimal discount, BigDecimal total,
                             BigDecimal ageThird, BigDecimal ageFourth, BigDecimal other) {
    }

    /**
     * Reparte el descuento por edad realmente rebajado en la factura entre la
     * tercera y la cuarta edad, en proporción a lo que la regla daba a las órdenes
     * de cada tramo (las órdenes a las que se les quitó a mano no pesan). Se
     * redondea a centavos y la diferencia va al tramo de más peso.
     *
     * <p>Si ninguna orden explica el descuento (datos viejos o inconsistentes),
     * va entero al tramo de la factura ({@code fallbackKind}) y, si tampoco lo
     * hay, a la tercera edad: es el tramo común, y dejarlo como descuento por
     * edad se acerca más a la verdad que llamarlo "otro".
     */
    public static AgeSplit splitAgeByTier(List<AgeOrder> orders, BigDecimal applied, AgeDiscountKind fallbackKind) {
        BigDecimal amount = money(nz(applied));
        if (amount.signum() == 0) return new AgeSplit(zero(), zero());

        BigDecimal[] weights = {BigDecimal.ZERO, BigDecimal.ZERO};
        for (AgeOrder o : orders) {
            if (o.removed() || o.ruleAmount() == null || o.ruleAmount().signum() <= 0) continue;
            int tier = tierIndex(o.kind());
            if (tier < 0) continue;
            weights[tier] = weights[tier].add(o.ruleAmount());
        }
        if (weights[0].signum() == 0 && weights[1].signum() == 0) {
            return fallbackKind == AgeDiscountKind.FOURTH_AGE
                    ? new AgeSplit(zero(), amount)
                    : new AgeSplit(amount, zero());
        }
        BigDecimal[] split = distribute(amount, weights, indexesWithWeight(weights));
        return new AgeSplit(split[0], split[1]);
    }

    /** Como {@link #allocate(List, List, BigDecimal, BigDecimal, BigDecimal, AgeDiscountKind)} sin tramo de factura. */
    public static List<Allocation> allocate(List<Line> lines, List<OrderUnits> orders,
                                            BigDecimal ageDiscountApplied, BigDecimal otherDiscount,
                                            BigDecimal invoiceTotal) {
        return allocate(lines, orders, ageDiscountApplied, otherDiscount, invoiceTotal, null);
    }

    public static List<Allocation> allocate(List<Line> lines, List<OrderUnits> orders,
                                            BigDecimal ageDiscountApplied, BigDecimal otherDiscount,
                                            BigDecimal invoiceTotal, AgeDiscountKind invoiceKind) {
        int n = lines.size();
        List<Allocation> result = new ArrayList<>(n);
        if (n == 0) return result;

        BigDecimal[] subtotal = new BigDecimal[n];
        BigDecimal[] special = new BigDecimal[n];
        BigDecimal[] charged = new BigDecimal[n];
        for (int i = 0; i < n; i++) {
            Line l = lines.get(i);
            subtotal[i] = l.subtotal();
            charged[i] = l.charged();
            special[i] = money(subtotal[i].subtract(charged[i]));
        }

        List<AgeOrder> ageOrders = new ArrayList<>(orders.size());
        for (OrderUnits o : orders) ageOrders.add(o.ageOrder());
        AgeSplit split = splitAgeByTier(ageOrders, ageDiscountApplied, invoiceKind);
        BigDecimal[] ageThird = distributeAge(lines, orders, charged, split.third(), AgeDiscountKind.THIRD_AGE);
        BigDecimal[] ageFourth = distributeAge(lines, orders, charged, split.fourth(), AgeDiscountKind.FOURTH_AGE);
        BigDecimal[] rebate = distribute(nz(otherDiscount), charged, allIndexes(n));

        BigDecimal[] other = new BigDecimal[n];
        BigDecimal sumTotal = BigDecimal.ZERO;
        for (int i = 0; i < n; i++) {
            other[i] = special[i].add(rebate[i]);
            BigDecimal discount = ageThird[i].add(ageFourth[i]).add(other[i]);
            sumTotal = sumTotal.add(subtotal[i].subtract(discount));
        }

        // Red de seguridad: si por datos viejos o redondeos el detalle no da el
        // total de la factura, la diferencia va a la línea de mayor cobro, como
        // "otro" descuento: las columnas por edad nunca absorben inconsistencias.
        // No es el camino normal: con el reparto de arriba ya cuadra.
        if (invoiceTotal != null) {
            BigDecimal gap = sumTotal.subtract(money(invoiceTotal));
            if (gap.signum() != 0) {
                int target = largest(charged, allIndexes(n));
                other[target] = other[target].add(gap);
            }
        }

        for (int i = 0; i < n; i++) {
            BigDecimal discount = ageThird[i].add(ageFourth[i]).add(other[i]);
            result.add(new Allocation(subtotal[i], discount, subtotal[i].subtract(discount),
                    ageThird[i], ageFourth[i], other[i]));
        }
        return result;
    }

    /**
     * Descuento por edad de un tramo por línea: la regla de cada orden de ese
     * tramo (unidades de esa orden × precio cobrado × su porcentaje), escalada a
     * lo que le tocó al tramo. Si ninguna orden del tramo lo explica (órdenes sin
     * tramo, de datos viejos), se usa la regla de todas las órdenes; y si las
     * unidades tampoco lo explican (datos inconsistentes), se reparte entre las
     * líneas de examen en proporción a lo cobrado.
     */
    private static BigDecimal[] distributeAge(List<Line> lines, List<OrderUnits> orders,
                                              BigDecimal[] charged, BigDecimal applied, AgeDiscountKind tier) {
        int n = lines.size();
        if (applied.signum() == 0) return zeros(n);

        BigDecimal[] rule = ruleWeights(lines, orders, tier);
        if (sum(rule).signum() == 0) rule = ruleWeights(lines, orders, null);
        if (sum(rule).signum() > 0) {
            return distribute(applied, rule, indexesWithWeight(rule));
        }
        List<Integer> exams = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (lines.get(i).itemType() != InvoiceItemType.CONCEPTO) exams.add(i);
        }
        return distribute(applied, charged, exams.isEmpty() ? allIndexes(n) : exams);
    }

    /** Regla por línea de las órdenes del tramo dado ({@code null} = de todas). */
    private static BigDecimal[] ruleWeights(List<Line> lines, List<OrderUnits> orders, AgeDiscountKind tier) {
        int n = lines.size();
        BigDecimal[] rule = zeros(n);
        for (int i = 0; i < n; i++) {
            Line l = lines.get(i);
            if (l.itemType() == InvoiceItemType.CONCEPTO || l.testId() == null) continue;
            for (OrderUnits o : orders) {
                if (tier != null && o.kind() != tier) continue;
                BigDecimal pct = nz(o.agePercent());
                if (pct.signum() <= 0 || o.unitsByTestId() == null) continue;
                Long units = o.unitsByTestId().get(l.testId());
                if (units == null || units == 0) continue;
                rule[i] = rule[i].add(nz(l.price()).multiply(BigDecimal.valueOf(units)).multiply(pct)
                        .divide(HUNDRED, WORK_SCALE, RoundingMode.HALF_UP));
            }
        }
        return rule;
    }

    private static int tierIndex(AgeDiscountKind kind) {
        if (kind == AgeDiscountKind.THIRD_AGE) return 0;
        if (kind == AgeDiscountKind.FOURTH_AGE) return 1;
        return -1;
    }

    private static BigDecimal sum(BigDecimal[] values) {
        BigDecimal total = BigDecimal.ZERO;
        for (BigDecimal v : values) total = total.add(v);
        return total;
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(2);
    }

    /**
     * Reparte {@code amount} entre {@code targets} en proporción a {@code weights},
     * redondeando a centavos; la diferencia de redondeo va al de mayor peso.
     */
    private static BigDecimal[] distribute(BigDecimal amount, BigDecimal[] weights, List<Integer> targets) {
        BigDecimal[] out = zeros(weights.length);
        if (amount.signum() == 0 || targets.isEmpty()) return out;
        BigDecimal weightSum = BigDecimal.ZERO;
        for (int i : targets) weightSum = weightSum.add(weights[i]);
        if (weightSum.signum() == 0) {
            // Sin pesos (todo cobrado en cero): va entero a la primera línea.
            out[targets.get(0)] = money(amount);
            return out;
        }
        BigDecimal assigned = BigDecimal.ZERO;
        for (int i : targets) {
            out[i] = money(amount.multiply(weights[i]).divide(weightSum, WORK_SCALE, RoundingMode.HALF_UP));
            assigned = assigned.add(out[i]);
        }
        BigDecimal remainder = money(amount).subtract(assigned);
        if (remainder.signum() != 0) {
            int target = largest(weights, targets);
            out[target] = out[target].add(remainder);
        }
        return out;
    }

    private static int largest(BigDecimal[] values, List<Integer> among) {
        int best = among.get(0);
        for (int i : among) {
            if (values[i].compareTo(values[best]) > 0) best = i;
        }
        return best;
    }

    private static List<Integer> indexesWithWeight(BigDecimal[] weights) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < weights.length; i++) {
            if (weights[i].signum() > 0) out.add(i);
        }
        return out;
    }

    private static List<Integer> allIndexes(int n) {
        List<Integer> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(i);
        return out;
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] out = new BigDecimal[n];
        for (int i = 0; i < n; i++) out[i] = BigDecimal.ZERO.setScale(2);
        return out;
    }

    private static BigDecimal money(BigDecimal v) {
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    private static BigDecimal nz(BigDecimal v) {
        return v != null ? v : BigDecimal.ZERO;
    }
}
