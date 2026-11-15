package marroquinsoftware.labflowapi.payload;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.model.Sex;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CustomerDTO {
    private Long id;
    @NotBlank(message = "El nombre del paciente es obligatorio")
    private String name;
    private Integer ageInDays;
    private Sex sex;
    private String nationalIdNumber;
    private String taxNumber;
    private String phone;
    private String email;
    private List<Long> pathologyIds;

    /**
     * Lista de precios asignada (DEFAULT | PRICE_1 | PRICE_2 | PRICE_3). Al leer
     * nunca viene nula: sin lista es DEFAULT. Al guardar, ausente conserva la que
     * tenía, para que un cliente que no conoce el campo no la borre.
     */
    private PriceList priceList;
}
