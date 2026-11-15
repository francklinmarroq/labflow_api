package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.model.Discount;
import marroquinsoftware.labflowapi.model.DiscountMode;
import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.repositories.DiscountRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Resuelve el descuento del catálogo de cada línea de examen (spec
 * discount-catalog). Lo comparten la factura y la cotización, antes de calcular
 * totales: el descuento solo baja el precio cobrado de la línea, igual que un
 * precio especial, y {@link InvoiceTotalsCalculator} no se entera.
 *
 * <p>Reglas:
 * <ul>
 *   <li>un precio especial anula el descuento de su línea;</li>
 *   <li>el automático es el descuento vigente que cubre el examen y más rebaja su
 *       precio unitario; si empatan, el de nombre que va primero;</li>
 *   <li>a mano se puede elegir cualquier vigente; uno que no existe o no está
 *       vigente se rechaza nombrándolo;</li>
 *   <li>el porcentaje se redondea a centavos y el monto fijo no baja de cero.</li>
 * </ul>
 */
@Component
public class LineDiscountResolver {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Autowired
    private DiscountRepository discountRepository;

    /** Descuento aplicado a una línea, tal como se congela en el documento. */
    public record Applied(Long discountId, String name, DiscountType type, BigDecimal value, boolean automatic) {
    }

    /** Precio unitario que se cobra y el descuento que lo produjo (null si ninguno). */
    public record Resolution(BigDecimal chargedUnit, Applied discount) {
    }

    /** Los descuentos vigentes en una fecha, cargados una vez por factura o cotización. */
    public Catalog load(LocalDate date) {
        return new Catalog(discountRepository.findValidOn(date), date);
    }

    public class Catalog {
        private final List<Discount> valid;
        private final LocalDate date;

        Catalog(List<Discount> valid, LocalDate date) {
            this.valid = valid;
            this.date = date;
        }

        /**
         * @param testId       examen de la línea
         * @param listUnit     precio de lista unitario (ya con la lista de precios)
         * @param specialPrice precio especial pedido para el examen, o null
         * @param mode         qué pidió el usuario (null = AUTO)
         * @param discountId   descuento elegido, con MANUAL
         */
        public Resolution resolve(Long testId, BigDecimal listUnit, BigDecimal specialPrice,
                                  DiscountMode mode, Long discountId) {
            if (specialPrice != null) {
                return new Resolution(specialPrice, null);
            }
            DiscountMode requested = mode != null ? mode : DiscountMode.AUTO;
            return switch (requested) {
                case NONE -> new Resolution(listUnit, null);
                case MANUAL -> {
                    Discount chosen = valid.stream().filter(d -> d.getId().equals(discountId)).findFirst()
                            .orElseThrow(() -> notValid(discountId));
                    yield apply(chosen, listUnit, false);
                }
                case AUTO -> valid.stream()
                        .filter(d -> d.getTestIds().contains(testId))
                        // Mayor rebaja = menor precio cobrado; empate por nombre.
                        .min(Comparator.comparing((Discount d) -> discountedUnit(d, listUnit))
                                .thenComparing(Discount::getName, String.CASE_INSENSITIVE_ORDER))
                        .map(d -> apply(d, listUnit, true))
                        .orElseGet(() -> new Resolution(listUnit, null));
            };
        }

        private APIException notValid(Long discountId) {
            if (discountId == null) {
                return new APIException("Indique qué descuento aplicar a la línea.");
            }
            Optional<Discount> found = discountRepository.findById(discountId);
            return found.map(d -> new APIException("El descuento «" + d.getName() + "» no está vigente para el "
                            + String.format("%td/%<tm/%<tY", date) + "."))
                    .orElseGet(() -> new APIException("Uno de los descuentos elegidos ya no existe. Recargue la "
                            + "página e intente de nuevo."));
        }
    }

    private Resolution apply(Discount discount, BigDecimal listUnit, boolean automatic) {
        return new Resolution(discountedUnit(discount, listUnit), new Applied(discount.getId(), discount.getName(),
                discount.getType(), discount.getValue(), automatic));
    }

    /** Precio unitario con el descuento: porcentaje redondeado a centavos, monto sin bajar de cero. */
    static BigDecimal discountedUnit(Discount discount, BigDecimal listUnit) {
        BigDecimal list = listUnit != null ? listUnit : BigDecimal.ZERO;
        BigDecimal off = discount.getType() == DiscountType.PERCENT
                ? list.multiply(discount.getValue()).divide(HUNDRED, 2, RoundingMode.HALF_UP)
                : discount.getValue();
        BigDecimal charged = list.subtract(off);
        return (charged.signum() < 0 ? BigDecimal.ZERO : charged).setScale(2, RoundingMode.HALF_UP);
    }
}
