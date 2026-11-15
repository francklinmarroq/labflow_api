package marroquinsoftware.labflowapi.payload;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Listado del catálogo de descuentos, en la forma paginada del resto de los
 * catálogos aunque siempre venga en una sola página: son decenas, no miles.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DiscountResponse {
    private List<DiscountDTO> content;
    private Integer pageNumber;
    private Integer pageSize;
    private Long totalElements;
    private Integer totalPages;
    private boolean lastPage;
}
