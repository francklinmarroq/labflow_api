package marroquinsoftware.labflowapi.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.Set;

/**
 * Descuento del catálogo (spec discount-catalog): un porcentaje o un monto fijo
 * por examen, con una vigencia opcional. Mientras está vigente se aplica solo a
 * los exámenes de {@code testIds} en facturas y cotizaciones, y además se puede
 * elegir a mano para cualquier examen.
 *
 * <p>Como los médicos y los métodos, guarda el nombre tal como se escribió y una
 * llave normalizada (sin tildes, sin espacios de más y en minúsculas) para que
 * el nombre sea único por laboratorio sin distinguir mayúsculas ni tildes.
 *
 * <p>Los exámenes van como ids planos en una colección de valores y no como
 * asociación a {@link Test}: no hace falta cargar el examen para saber si un
 * descuento lo cubre, y así no hay proxies LAZY (ver NativeImageLazyAssociationTest).
 */
@Entity
@Table(name = "discounts", uniqueConstraints = @UniqueConstraint(
        name = "uk_discount_name_per_lab", columnNames = {"laboratory_id", "normalized_name"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Discount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @TenantId
    @Column(name = "laboratory_id", updatable = false)
    private Long laboratoryId;

    /** Nombre visible, el que se imprime en la línea de la factura. */
    @Column(nullable = false, length = 150)
    private String name;

    /** Llave de comparación: {@code name} sin tildes, sin espacios de más y en minúsculas. */
    @Column(name = "normalized_name", nullable = false, length = 150)
    private String normalizedName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DiscountType type;

    /**
     * Porcentaje (0–100) o monto en lempiras por unidad, según {@code type}. La
     * columna no se llama "value" porque es palabra reservada en H2 (las pruebas).
     */
    @Column(name = "discount_value", nullable = false, precision = 12, scale = 2)
    private BigDecimal value;

    /** Vigencia, ambos días incluidos. Las dos nulas = no vence. */
    @Column(name = "valid_from")
    private LocalDate validFrom;

    @Column(name = "valid_to")
    private LocalDate validTo;

    @Column(nullable = false)
    private boolean active = true;

    /** Exámenes que reciben el descuento solos mientras está vigente. */
    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "discount_tests", joinColumns = @JoinColumn(name = "discount_id"))
    @Column(name = "test_id", nullable = false)
    private Set<Long> testIds = new HashSet<>();

    /** ¿Se puede aplicar en esta fecha? Activo y, si tiene vigencia, dentro de ella. */
    public boolean isValidOn(LocalDate date) {
        if (!active) return false;
        if (validFrom == null || validTo == null) return true;
        return !date.isBefore(validFrom) && !date.isAfter(validTo);
    }
}
