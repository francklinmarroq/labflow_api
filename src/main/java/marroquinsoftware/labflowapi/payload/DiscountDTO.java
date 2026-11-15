package marroquinsoftware.labflowapi.payload;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.DiscountType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Descuento del catálogo (spec discount-catalog). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DiscountDTO {
    private Long id;

    @NotBlank(message = "Escriba el nombre del descuento")
    private String name;

    @NotNull(message = "Indique si el descuento es un porcentaje o un monto fijo")
    private DiscountType type;

    /** Porcentaje (0–100) o monto en lempiras por examen. */
    @NotNull(message = "Indique el valor del descuento")
    private BigDecimal value;

    /** Vigencia, ambos días incluidos; las dos vacías = no vence. */
    private LocalDate validFrom;
    private LocalDate validTo;

    /** Ausente al crear = activo. */
    private Boolean active;

    /** Exámenes que lo reciben solos mientras está vigente. */
    private List<Long> testIds = new ArrayList<>();

    /** Solo lectura: VIGENTE, PROGRAMADO, VENCIDO o INACTIVO, según la fecha de hoy. */
    private String status;
    private String statusLabel;

    /** Solo lectura: ya lo lleva alguna factura o cotización (no se puede borrar). */
    private boolean used;
}
