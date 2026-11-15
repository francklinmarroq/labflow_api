package marroquinsoftware.labflowapi.payload;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import marroquinsoftware.labflowapi.model.PriceList;

/** Cliente de facturación: empresa, aseguradora o titular de convenio. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class BillingClientDTO {
    private Long id;

    @NotBlank(message = "La razón social del cliente es obligatoria")
    private String name;

    @NotBlank(message = "El RTN del cliente es obligatorio")
    private String rtn;

    private String phone;
    private String email;
    private String address;

    /**
     * Lista de precios asignada (DEFAULT | PRICE_1 | PRICE_2 | PRICE_3). Al leer
     * nunca viene nula: sin lista es DEFAULT. Al guardar, ausente conserva la que
     * tenía, para que un cliente que no conoce el campo no la borre.
     */
    private PriceList priceList;

    /** Forma anterior a las listas de precios; la usan los tests existentes. */
    public BillingClientDTO(Long id, String name, String rtn, String phone, String email, String address) {
        this(id, name, rtn, phone, email, address, null);
    }
}
