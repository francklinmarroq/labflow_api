package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.exceptions.ResourceNotFoundException;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.model.Test;
import marroquinsoftware.labflowapi.payload.TestDTO;
import marroquinsoftware.labflowapi.payload.TestResponse;
import marroquinsoftware.labflowapi.repositories.TestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;

@Service
public class TestServiceImp implements TestService {

    @Autowired
    private TestRepository testRepository;

    @Override
    public TestResponse getAllTests(Integer pageNumber, Integer pageSize, String sortBy, String sortDir) {
        Sort sort = sortDir.equalsIgnoreCase("asc") ? Sort.by(sortBy).ascending() : Sort.by(sortBy).descending();
        Pageable pageable = PageRequest.of(pageNumber, pageSize, sort);
        Page<Test> page = testRepository.findAll(pageable);

        List<TestDTO> dtos = page.getContent().stream()
                .map(this::toDTO)
                .toList();
        TestResponse response = new TestResponse();
        response.setContent(dtos);
        response.setPageNumber(page.getNumber());
        response.setPageSize(page.getSize());
        response.setTotalElements(page.getTotalElements());
        response.setTotalPages(page.getTotalPages());
        response.setLastPage(page.isLast());
        return response;
    }

    @Override
    public TestDTO createTest(TestDTO dto) {
        if (testRepository.findByName(dto.getName()) != null) {
            throw new APIException("Ya existe un examen con el nombre '" + dto.getName() + "'.");
        }
        Test test = new Test();
        apply(dto, test);
        return toDTO(testRepository.save(test));
    }

    @Override
    public TestDTO updateTest(TestDTO dto, Long id) {
        Test test = testRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Test", "id", id));

        Test existing = testRepository.findByName(dto.getName());
        if (existing != null && !existing.getId().equals(id)) {
            throw new APIException("Ya existe un examen con el nombre '" + dto.getName() + "'.");
        }

        apply(dto, test);
        return toDTO(testRepository.save(test));
    }

    @Override
    public TestDTO deleteTest(Long id) {
        Test test = testRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Test", "id", id));
        testRepository.delete(test);
        return toDTO(test);
    }

    // A mano y no con ModelMapper: su estrategia estándar confunde
    // "defaultPrice" con "defaultPriceList" (los tokens de uno contienen los del
    // otro) y terminaría intentando convertir el enum en un monto.
    private TestDTO toDTO(Test test) {
        TestDTO dto = new TestDTO();
        dto.setId(test.getId());
        dto.setName(test.getName());
        dto.setPrice(test.getPrice());
        dto.setPrice2(test.getPrice2());
        dto.setPrice3(test.getPrice3());
        dto.setDefaultPriceList(test.getDefaultPriceList());
        dto.setDefaultPrice(test.defaultPrice());
        dto.setCost(test.getCost());
        dto.setArea(test.getArea());
        return dto;
    }

    /**
     * Copia lo editable del DTO al examen y valida los precios (spec price-lists):
     * ninguno negativo y el de por defecto con valor. Una
     * lista por defecto ausente conserva la que ya tenía (Precio 1 si es nuevo),
     * para que un cliente que solo conoce {@code price} siga funcionando.
     */
    private void apply(TestDTO dto, Test test) {
        PriceList byDefault = dto.getDefaultPriceList() != null
                ? dto.getDefaultPriceList()
                : (test.getDefaultPriceList() != null ? test.getDefaultPriceList() : PriceList.PRICE_1);
        if (byDefault == PriceList.DEFAULT) {
            throw new APIException("El precio por defecto debe ser Precio 1, Precio 2 o Precio 3.");
        }
        requireNotNegative(dto.getPrice(), "Precio 1");
        requireNotNegative(dto.getPrice2(), "Precio 2");
        requireNotNegative(dto.getPrice3(), "Precio 3");

        test.setName(dto.getName());
        test.setPrice(dto.getPrice());
        test.setPrice2(dto.getPrice2());
        test.setPrice3(dto.getPrice3());
        test.setDefaultPriceList(byDefault);
        test.setCost(dto.getCost());
        test.setArea(dto.getArea());

        // Precio 1 puede quedar vacío, como siempre pudo el precio del examen (hay
        // exámenes sin precio todavía y no se debe bloquear su edición); el de por
        // defecto solo se exige cuando se eligió Precio 2 o 3.
        if (byDefault != PriceList.PRICE_1 && test.storedPrice(byDefault) == null) {
            throw new APIException("El precio por defecto (" + byDefault.getLabel() + ") debe tener un valor.");
        }
    }

    private void requireNotNegative(BigDecimal value, String label) {
        if (value != null && value.signum() < 0) {
            throw new APIException("El " + label + " no puede ser negativo.");
        }
    }
}
