package marroquinsoftware.labflowapi.payload;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.model.TestArea;

import java.math.BigDecimal;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class TestDTO {
    private Long id;

    @NotBlank(message = "El nombre del examen es obligatorio")
    private String name;

    /** Precio 1: la columna de precio de siempre. */
    private BigDecimal price;

    /** Precio 2 y Precio 3, opcionales. */
    private BigDecimal price2;
    private BigDecimal price3;

    /**
     * Cuál de los tres es el precio por defecto (PRICE_1 | PRICE_2 | PRICE_3).
     * Ausente = Precio 1 al crear, y el que ya tenía al editar.
     */
    private PriceList defaultPriceList;

    /**
     * Solo lectura: el precio por defecto ya resuelto, que es el que muestran y
     * suman las órdenes y los selectores de exámenes. Se ignora al guardar.
     */
    private BigDecimal defaultPrice;

    private BigDecimal cost;

    private TestArea area;
}
