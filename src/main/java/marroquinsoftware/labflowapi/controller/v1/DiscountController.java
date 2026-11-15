package marroquinsoftware.labflowapi.controller.v1;

import jakarta.validation.Valid;
import marroquinsoftware.labflowapi.payload.DiscountDTO;
import marroquinsoftware.labflowapi.payload.DiscountResponse;
import marroquinsoftware.labflowapi.service.DiscountService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Catálogo de descuentos (spec discount-catalog). */
@RestController
@RequestMapping("/api/v1/discounts")
public class DiscountController {

    @Autowired
    private DiscountService discountService;

    @GetMapping
    @PreAuthorize("hasAuthority('CATALOG_VIEW')")
    public ResponseEntity<DiscountResponse> getAllDiscounts() {
        return new ResponseEntity<>(discountService.getAllDiscounts(), HttpStatus.OK);
    }

    // Los vigentes a una fecha: los necesitan la factura y la cotización para
    // ofrecerlos a mano, así que alcanza con poder emitir una u otra.
    @GetMapping("/active")
    @PreAuthorize("hasAnyAuthority('CATALOG_VIEW','INVOICES_CREATE','QUOTES_CREATE')")
    public ResponseEntity<List<DiscountDTO>> getValidDiscounts(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return new ResponseEntity<>(discountService.getValidDiscounts(date), HttpStatus.OK);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('CATALOG_CREATE')")
    public ResponseEntity<DiscountDTO> createDiscount(@Valid @RequestBody DiscountDTO dto) {
        return new ResponseEntity<>(discountService.createDiscount(dto), HttpStatus.CREATED);
    }

    @PutMapping("/{discountId}")
    @PreAuthorize("hasAuthority('CATALOG_EDIT')")
    public ResponseEntity<DiscountDTO> updateDiscount(@Valid @RequestBody DiscountDTO dto,
                                                      @PathVariable Long discountId) {
        return new ResponseEntity<>(discountService.updateDiscount(dto, discountId), HttpStatus.OK);
    }

    @DeleteMapping("/{discountId}")
    @PreAuthorize("hasAuthority('CATALOG_DELETE')")
    public ResponseEntity<DiscountDTO> deleteDiscount(@PathVariable Long discountId) {
        return new ResponseEntity<>(discountService.deleteDiscount(discountId), HttpStatus.OK);
    }
}
