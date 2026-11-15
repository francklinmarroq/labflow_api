package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.config.AppConstants;
import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.exceptions.ResourceNotFoundException;
import marroquinsoftware.labflowapi.model.Discount;
import marroquinsoftware.labflowapi.model.DiscountType;
import marroquinsoftware.labflowapi.payload.DiscountDTO;
import marroquinsoftware.labflowapi.payload.DiscountResponse;
import marroquinsoftware.labflowapi.repositories.DiscountRepository;
import marroquinsoftware.labflowapi.repositories.TestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Catálogo de descuentos (spec discount-catalog): alta, edición, borrado y los
 * vigentes a una fecha. Cómo se aplican en una factura o cotización vive en
 * {@link LineDiscountResolver}.
 */
@Service
public class DiscountServiceImp implements DiscountService {

    private static final int MAX_NAME_LENGTH = 150;
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    @Autowired
    private DiscountRepository discountRepository;

    @Autowired
    private TestRepository testRepository;

    @Override
    @Transactional(readOnly = true)
    public DiscountResponse getAllDiscounts() {
        LocalDate today = LocalDate.now(AppConstants.LAB_ZONE);
        List<DiscountDTO> content = discountRepository.findAllByOrderByNameAsc().stream()
                .map(d -> toDTO(d, today, isUsed(d.getId())))
                .toList();
        return new DiscountResponse(content, 0, content.size(), (long) content.size(), 1, true);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DiscountDTO> getValidDiscounts(LocalDate date) {
        LocalDate on = date != null ? date : LocalDate.now(AppConstants.LAB_ZONE);
        // "used" no hace falta aquí: este listado es para aplicarlos, no para administrarlos.
        return discountRepository.findValidOn(on).stream().map(d -> toDTO(d, on, false)).toList();
    }

    @Override
    @Transactional
    public DiscountDTO createDiscount(DiscountDTO dto) {
        Discount discount = new Discount();
        apply(dto, discount, null);
        if (dto.getActive() != null) discount.setActive(dto.getActive());
        discount = discountRepository.save(discount);
        return toDTO(discount, LocalDate.now(AppConstants.LAB_ZONE), false);
    }

    @Override
    @Transactional
    public DiscountDTO updateDiscount(DiscountDTO dto, Long id) {
        Discount discount = findOrFail(id);
        apply(dto, discount, id);
        if (dto.getActive() != null) discount.setActive(dto.getActive());
        discount = discountRepository.save(discount);
        return toDTO(discount, LocalDate.now(AppConstants.LAB_ZONE), isUsed(id));
    }

    @Override
    @Transactional
    public DiscountDTO deleteDiscount(Long id) {
        Discount discount = findOrFail(id);
        // Las facturas y cotizaciones congelan nombre y valor, pero el id es lo que
        // dice que se usó: borrarlo dejaría esos documentos apuntando a la nada.
        if (isUsed(id)) {
            throw new APIException("El descuento «" + discount.getName() + "» ya se aplicó en facturas o "
                    + "cotizaciones y no se puede borrar. Puede desactivarlo para que no se vuelva a aplicar.");
        }
        DiscountDTO dto = toDTO(discount, LocalDate.now(AppConstants.LAB_ZONE), false);
        discountRepository.delete(discount);
        return dto;
    }

    // --- Helpers ---

    /** Valida y copia lo editable (spec "Un descuento tiene nombre, tipo, valor y vigencia opcional"). */
    private void apply(DiscountDTO dto, Discount discount, Long selfId) {
        String name = cleanName(dto.getName());
        String normalized = normalize(name);
        discountRepository.findByNormalizedName(normalized).ifPresent(existing -> {
            if (!existing.getId().equals(selfId)) {
                throw new APIException("Ya existe el descuento «" + existing.getName() + "».");
            }
        });
        if (dto.getType() == null) {
            throw new APIException("Indique si el descuento es un porcentaje o un monto fijo.");
        }
        if (dto.getValue() == null || dto.getValue().signum() <= 0) {
            throw new APIException("El valor del descuento debe ser mayor que cero.");
        }
        if (dto.getType() == DiscountType.PERCENT && dto.getValue().compareTo(HUNDRED) > 0) {
            throw new APIException("El porcentaje del descuento no puede superar 100.");
        }
        if ((dto.getValidFrom() == null) != (dto.getValidTo() == null)) {
            throw new APIException("La vigencia necesita fecha de inicio y fecha de fin, o ninguna si el "
                    + "descuento no vence.");
        }
        if (dto.getValidFrom() != null && dto.getValidTo().isBefore(dto.getValidFrom())) {
            throw new APIException("La fecha de fin de la vigencia no puede ser anterior a la de inicio.");
        }
        Set<Long> testIds = new HashSet<>(dto.getTestIds() != null ? dto.getTestIds() : List.of());
        testIds.remove(null);
        // Por id con @TenantId: uno de otro laboratorio cuenta como inexistente.
        if (testRepository.findAllById(testIds).size() != testIds.size()) {
            throw new APIException("Uno de los exámenes del descuento ya no está en el catálogo. Recargue la "
                    + "página e intente de nuevo.");
        }

        discount.setName(name);
        discount.setNormalizedName(normalized);
        discount.setType(dto.getType());
        discount.setValue(dto.getValue().setScale(2, RoundingMode.HALF_UP));
        discount.setValidFrom(dto.getValidFrom());
        discount.setValidTo(dto.getValidTo());
        // Se vacía y se rellena la misma colección, igual que los ítems de la cotización.
        discount.getTestIds().clear();
        discount.getTestIds().addAll(testIds);
    }

    private boolean isUsed(Long id) {
        return discountRepository.isUsedInInvoices(id) || discountRepository.isUsedInQuotes(id);
    }

    private Discount findOrFail(Long id) {
        return discountRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Discount", "discountId", id));
    }

    /** Recorta, colapsa espacios repetidos y corta al largo de la columna. */
    private String cleanName(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new APIException("Escriba el nombre del descuento.");
        }
        String name = raw.trim().replaceAll("\\s+", " ");
        return name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name;
    }

    /** Misma llave que médicos y métodos: NFD, sin diacríticos, minúsculas. */
    private String normalize(String name) {
        String decomposed = Normalizer.normalize(name, Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase();
    }

    private DiscountDTO toDTO(Discount discount, LocalDate today, boolean used) {
        String status;
        String label;
        if (!discount.isActive()) {
            status = "INACTIVO"; label = "Inactivo";
        } else if (discount.getValidFrom() != null && today.isBefore(discount.getValidFrom())) {
            status = "PROGRAMADO"; label = "Programado";
        } else if (discount.getValidTo() != null && today.isAfter(discount.getValidTo())) {
            status = "VENCIDO"; label = "Vencido";
        } else {
            status = "VIGENTE"; label = "Vigente";
        }
        return new DiscountDTO(discount.getId(), discount.getName(), discount.getType(), discount.getValue(),
                discount.getValidFrom(), discount.getValidTo(), discount.isActive(),
                new ArrayList<>(discount.getTestIds()), status, label, used);
    }
}
