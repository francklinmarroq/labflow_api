package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.payload.DiscountDTO;
import marroquinsoftware.labflowapi.payload.DiscountResponse;

import java.time.LocalDate;
import java.util.List;

public interface DiscountService {
    DiscountResponse getAllDiscounts();
    /** Los vigentes en una fecha (activos y dentro de su vigencia, si tienen). */
    List<DiscountDTO> getValidDiscounts(LocalDate date);
    DiscountDTO createDiscount(DiscountDTO dto);
    DiscountDTO updateDiscount(DiscountDTO dto, Long id);
    DiscountDTO deleteDiscount(Long id);
}
