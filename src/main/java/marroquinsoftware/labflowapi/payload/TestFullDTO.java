package marroquinsoftware.labflowapi.payload;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.ChartType;
import marroquinsoftware.labflowapi.model.ResultLayout;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.model.TestArea;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Agregado del "editor unificado de examen": un examen (Test), su único perfil
 * (TestConfig) y sus parámetros con rangos, todo en un mismo payload para crearlo
 * o editarlo en una sola pantalla y de forma atómica.
 *
 * En el dominio un examen podría tener varios perfiles, pero la UI unificada
 * asume 1 examen = 1 perfil (ningún dato actual lo viola).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TestFullDTO {
    // --- Examen ---
    private Long id;

    @NotNull(message = "El nombre del examen es obligatorio")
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

    // --- Perfil (TestConfig) ---
    private Long testConfigId;

    // Nombre del perfil; si viene vacío se usa el nombre del examen.
    private String profileName;

    private boolean active;
    private ChartType chartType;
    private ResultLayout resultLayout;
    // Independiente de resultLayout: permite ademas adjuntar foto(s)/escaneo del
    // reporte que ya imprime el equipo (p. ej. un hemograma automatizado).
    private boolean allowResultAttachments;
    private String chartXAxisLabel;

    // --- Parámetros del perfil, en el orden del reporte ---
    // Puede ir vacío: un examen sin parámetros es válido (p. ej. para vaciarlo antes
    // de borrarlo). El perfil se guarda con la lista de parámetros que venga.
    @Valid
    private List<TestFullParameterDTO> parameters = new ArrayList<>();

    // --- Métodos del perfil ---
    // Las técnicas con las que el laboratorio corre este examen (ELISA,
    // quimioluminiscencia…). Son del PERFIL, no del examen ni de la orden: acá viajan
    // porque el editor unificado guarda el perfil entero de una sola vez.
    //
    // Al LEER siempre viene la lista (vacía si el perfil no tiene métodos). Al
    // ESCRIBIR se distingue ausente de vacía, y la diferencia importa:
    //   - ausente (null) → los métodos del perfil quedan como están. Es lo que manda
    //     un cliente que todavía no conoce el campo, y el API se despliega ANTES que
    //     el frontend (ver AGENTS.md): sin esto, el editor viejo borraría los métodos
    //     de cada examen que guardara — o no podría guardarlo, porque quitar uno que
    //     alguna orden indica se rechaza.
    //   - presente → la lista REEMPLAZA a la del perfil: lo que no venga se quita, y
    //     quitar uno que algún examen de alguna orden indique se rechaza (está impreso
    //     en reportes ya entregados). Vacía es válida: deja el perfil sin métodos.
    private List<TestMethodDTO> methods;
}
