package marroquinsoftware.labflowapi.service;

import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.exceptions.ResourceNotFoundException;
import marroquinsoftware.labflowapi.model.Parameter;
import marroquinsoftware.labflowapi.model.ReferenceRange;
import marroquinsoftware.labflowapi.model.Test;
import marroquinsoftware.labflowapi.model.TestConfig;
import marroquinsoftware.labflowapi.model.TestConfigParameter;
import marroquinsoftware.labflowapi.payload.ParameterDTO;
import marroquinsoftware.labflowapi.payload.ReferenceRangeDTO;
import marroquinsoftware.labflowapi.payload.TestConfigDTO;
import marroquinsoftware.labflowapi.payload.TestDTO;
import marroquinsoftware.labflowapi.payload.TestFullDTO;
import marroquinsoftware.labflowapi.payload.TestFullParameterDTO;
import marroquinsoftware.labflowapi.payload.TestMethodDTO;
import marroquinsoftware.labflowapi.repositories.LabTestRepository;
import marroquinsoftware.labflowapi.repositories.ReferenceRangeRepository;
import marroquinsoftware.labflowapi.repositories.TestConfigParameterRepository;
import marroquinsoftware.labflowapi.repositories.TestConfigRepository;
import marroquinsoftware.labflowapi.repositories.TestRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Reúne el examen, su perfil y sus parámetros con rangos en una operación atómica.
 * No accede directo a las entidades para escribir: delega en los servicios de cada
 * pieza (que ya validan nombres, resuelven FKs y mapean DTOs) y los envuelve en una
 * sola transacción, de modo que si algo falla no queda un examen a medias.
 */
@Service
public class TestBuilderServiceImp implements TestBuilderService {

    @Autowired
    private TestService testService;

    @Autowired
    private ParameterService parameterService;

    @Autowired
    private ReferenceRangeService referenceRangeService;

    @Autowired
    private TestConfigService testConfigService;

    @Autowired
    private TestMethodService testMethodService;

    @Autowired
    private TestRepository testRepository;

    @Autowired
    private TestConfigRepository testConfigRepository;

    @Autowired
    private ReferenceRangeRepository referenceRangeRepository;

    @Autowired
    private LabTestRepository labTestRepository;

    @Autowired
    private TestConfigParameterRepository testConfigParameterRepository;

    @Override
    @Transactional(readOnly = true)
    public TestFullDTO getFull(Long testId) {
        Test test = testRepository.findById(testId)
                .orElseThrow(() -> new ResourceNotFoundException("Test", "id", testId));

        TestFullDTO dto = new TestFullDTO();
        dto.setId(test.getId());
        dto.setName(test.getName());
        dto.setPrice(test.getPrice());
        dto.setPrice2(test.getPrice2());
        dto.setPrice3(test.getPrice3());
        dto.setDefaultPriceList(test.getDefaultPriceList());
        dto.setDefaultPrice(test.defaultPrice());
        dto.setCost(test.getCost());
        dto.setArea(test.getArea());

        // La UI asume 1 perfil por examen: se toma el primero si existe.
        TestConfig config = testConfigRepository.findByTestId(testId, PageRequest.of(0, 1))
                .stream().findFirst().orElse(null);

        List<TestFullParameterDTO> paramDtos = new ArrayList<>();
        if (config != null) {
            dto.setTestConfigId(config.getId());
            dto.setProfileName(config.getName());
            dto.setActive(config.isActive());
            dto.setChartType(config.getChartType());
            dto.setResultLayout(config.getResultLayout());
            dto.setAllowResultAttachments(config.isAllowResultAttachments());
            dto.setChartXAxisLabel(config.getChartXAxisLabel());

            // configParameters ya viene ordenado por displayOrder (@OrderBy).
            for (TestConfigParameter cp : config.getConfigParameters()) {
                paramDtos.add(toFullParameterDTO(cp.getParameter(), cp.getChartXValue()));
            }

            // Los métodos del perfil, con cuál es el predeterminado.
            dto.setMethods(testMethodService.toDTOs(config));
        } else {
            // Examen sin perfil todavía: se ofrece el nombre del examen por defecto.
            dto.setProfileName(test.getName());
            dto.setActive(true);
        }
        dto.setParameters(paramDtos);
        return dto;
    }

    @Override
    @Transactional
    public TestFullDTO createFull(TestFullDTO dto) {
        TestDTO test = testService.createTest(toTestDTO(dto));
        return persistProfile(dto, test.getId(), null);
    }

    @Override
    @Transactional
    public TestFullDTO updateFull(TestFullDTO dto, Long testId) {
        testService.updateTest(toTestDTO(dto), testId);

        // El perfil a actualizar es el que ya cuelga del examen (1:1); si por algún
        // motivo no existe, se crea.
        Long existingConfigId = testConfigRepository.findByTestId(testId, PageRequest.of(0, 1))
                .stream().findFirst().map(TestConfig::getId).orElse(null);

        return persistProfile(dto, testId, existingConfigId);
    }

    @Override
    @Transactional
    public TestDTO deleteFull(Long testId) {
        testRepository.findById(testId)
                .orElseThrow(() -> new ResourceNotFoundException("Test", "id", testId));

        // Bloqueo legítimo: un examen usado en una orden (aunque esté cancelada, la
        // fila de lab_tests persiste) no se puede borrar. Mensaje claro en vez del
        // genérico de integridad.
        if (labTestRepository.existsByTest_Id(testId)) {
            throw new APIException("No se puede eliminar el examen porque está usado en una o más "
                    + "órdenes o resultados. Cancele o quite primero esas órdenes.");
        }

        // Perfiles del examen (la UI asume 1, pero se contemplan varios por robustez).
        List<TestConfig> configs = testConfigRepository.findByTestId(testId, PageRequest.of(0, 1000))
                .getContent();

        // Parámetros que usaban esos perfiles (candidatos a borrarse si no los
        // comparte otro perfil). Se recolectan ANTES de borrar los perfiles.
        Set<Long> candidateParameterIds = new HashSet<>();
        for (TestConfig config : configs) {
            for (TestConfigParameter cp : config.getConfigParameters()) {
                candidateParameterIds.add(cp.getParameter().getId());
            }
        }

        // Borrar los perfiles: el cascade + orphanRemoval de configParameters elimina
        // las filas de test_config_parameters. flush() para que la comprobación de
        // exclusividad de abajo vea las uniones ya eliminadas.
        for (TestConfig config : configs) {
            testConfigRepository.delete(config);
        }
        testConfigRepository.flush();

        // Borrar solo los parámetros propios: los que ningún otro perfil reutiliza.
        // Sus rangos se borran primero porque reference_range tiene FK a parameter y
        // deleteParameter no los limpia (mismo criterio que TestBuilder.syncRanges).
        for (Long parameterId : candidateParameterIds) {
            if (!testConfigParameterRepository.existsByParameter_Id(parameterId)) {
                List<ReferenceRange> ranges = referenceRangeRepository
                        .findByParameterId(parameterId, PageRequest.of(0, 1000)).getContent();
                referenceRangeRepository.deleteAll(ranges);
                parameterService.deleteParameter(parameterId);
            }
        }

        // Ya sin perfiles que lo referencien, se borra el examen. Reutiliza el
        // servicio, que mapea y devuelve el DTO del examen eliminado.
        return testService.deleteTest(testId);
    }

    // Crea/actualiza los parámetros (con sus rangos) y luego el perfil que los une,
    // conservando el orden recibido. Devuelve el agregado ya guardado.
    private TestFullDTO persistProfile(TestFullDTO dto, Long testId, Long existingConfigId) {
        List<Long> parameterIds = new ArrayList<>();
        Map<Long, BigDecimal> chartXValues = new LinkedHashMap<>();

        for (TestFullParameterDTO row : dto.getParameters()) {
            Long parameterId = upsertParameter(row);
            syncRanges(parameterId, row.getReferenceRanges());
            parameterIds.add(parameterId);
            if (row.getChartXValue() != null) {
                chartXValues.put(parameterId, row.getChartXValue());
            }
        }

        TestConfigDTO configDTO = new TestConfigDTO();
        configDTO.setTestId(testId);
        String profileName = (dto.getProfileName() != null && !dto.getProfileName().isBlank())
                ? dto.getProfileName().trim() : dto.getName();
        configDTO.setName(profileName);
        configDTO.setParameterIds(parameterIds);
        configDTO.setActive(dto.isActive());
        configDTO.setChartType(dto.getChartType());
        configDTO.setResultLayout(dto.getResultLayout());
        configDTO.setAllowResultAttachments(dto.isAllowResultAttachments());
        configDTO.setChartXAxisLabel(dto.getChartXAxisLabel());
        configDTO.setChartXValues(chartXValues);

        Long configId = existingConfigId != null
                ? testConfigService.updateTestConfig(configDTO, existingConfigId).getId()
                : testConfigService.createTestConfig(configDTO).getId();

        // Los métodos del perfil se concilian DENTRO de esta misma transacción: si
        // quitar uno se rechaza porque alguna orden lo indica, se revierte el guardado
        // entero del examen en vez de dejarlo a medias (el perfil ya renombrado y los
        // parámetros ya sincronizados, pero los métodos como estaban).
        //
        // Si el cuerpo no menciona los métodos, no se tocan: es lo que manda un
        // cliente anterior a este cambio, y el API se despliega antes que el frontend.
        if (dto.getMethods() != null) {
            TestConfig config = testConfigRepository.findById(configId)
                    .orElseThrow(() -> new ResourceNotFoundException("TestConfig", "id", configId));
            testMethodService.reconcile(config, dedupeMethods(dto.getMethods()));
        }

        return getFull(testId);
    }

    /**
     * Quita de la lista entrante los nombres repetidos y los vacíos ANTES de
     * conciliar: escribir dos veces el mismo método en un mismo guardado ("ELISA" y
     * "elisa") deja UN método, no dos ni un error — es el mismo método nombrado otra
     * vez. Se conserva la primera escritura, y basta que una de las repetidas venga
     * marcada como predeterminada para que la que queda lo sea.
     *
     * <p>La comparación es la misma que usa el resto del cambio (sin tildes, sin
     * espacios de más, en minúsculas); una fila con id se conserva siempre, porque
     * identifica a un método concreto del perfil y renombrarlo sobre otro es cosa
     * que TestMethodService rechaza, no que se colapse acá en silencio.
     */
    private List<TestMethodDTO> dedupeMethods(List<TestMethodDTO> incoming) {
        if (incoming == null || incoming.isEmpty()) {
            return List.of();
        }
        List<TestMethodDTO> rows = new ArrayList<>();
        Map<String, TestMethodDTO> seen = new LinkedHashMap<>();
        for (TestMethodDTO row : incoming) {
            if (row == null || row.getName() == null || row.getName().isBlank()) continue;
            String key = normalizeMethodName(row.getName());
            TestMethodDTO previous = seen.get(key);
            if (previous == null) {
                TestMethodDTO copy = new TestMethodDTO(row.getId(), row.getName(), row.getIsDefault());
                seen.put(key, copy);
                rows.add(copy);
                continue;
            }
            if (row.getId() != null && previous.getId() == null) {
                // La escritura que identifica a un método existente manda sobre la que
                // solo trae el nombre: si no, se intentaría crear uno nuevo con el
                // nombre de uno que el perfil ya tiene.
                previous.setId(row.getId());
            }
            if (Boolean.TRUE.equals(row.getIsDefault())) {
                previous.setIsDefault(true);
            }
        }
        return rows;
    }

    /** Misma llave de comparación de nombres que TestMethodServiceImp. */
    private String normalizeMethodName(String name) {
        String decomposed = Normalizer.normalize(name.trim().replaceAll("\\s+", " "), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase();
    }

    // id == null → crea el parámetro; id != null → reutiliza y refresca sus campos.
    // Devuelve el id del parámetro ya persistido.
    private Long upsertParameter(TestFullParameterDTO row) {
        ParameterDTO paramDTO = new ParameterDTO();
        paramDTO.setName(row.getName());
        paramDTO.setUnitId(row.getUnitId());
        paramDTO.setSection(row.getSection());
        paramDTO.setValueType(row.getValueType());

        if (row.getId() == null) {
            return parameterService.createParameter(paramDTO).getId();
        }
        return parameterService.updateParameter(paramDTO, row.getId()).getId();
    }

    // Deja los rangos del parámetro exactamente como los envía el cliente: borra los
    // que ya no vengan, actualiza los que traen id y crea los que no. Como el
    // parámetro es compartido, esto afecta a cualquier perfil que lo reutilice.
    private void syncRanges(Long parameterId, List<ReferenceRangeDTO> incoming) {
        List<ReferenceRangeDTO> rows = incoming != null ? incoming : List.of();

        Set<Long> keepIds = new HashSet<>();
        for (ReferenceRangeDTO r : rows) {
            if (r.getId() != null) keepIds.add(r.getId());
        }

        // Borra los rangos existentes que ya no estén en la lista entrante.
        List<ReferenceRange> existing = referenceRangeRepository.findByParameterId(
                parameterId, PageRequest.of(0, 1000)).getContent();
        for (ReferenceRange r : existing) {
            if (!keepIds.contains(r.getId())) {
                referenceRangeService.deleteReferenceRange(parameterId, r.getId());
            }
        }

        // Crea o actualiza los entrantes.
        for (ReferenceRangeDTO r : rows) {
            r.setParameterId(parameterId);
            if (r.getId() == null) {
                referenceRangeService.createReferenceRange(parameterId, r);
            } else {
                referenceRangeService.updateReferenceRange(parameterId, r.getId(), r);
            }
        }
    }

    private TestDTO toTestDTO(TestFullDTO dto) {
        TestDTO test = new TestDTO();
        test.setName(dto.getName());
        test.setPrice(dto.getPrice());
        test.setPrice2(dto.getPrice2());
        test.setPrice3(dto.getPrice3());
        test.setDefaultPriceList(dto.getDefaultPriceList());
        test.setCost(dto.getCost());
        test.setArea(dto.getArea());
        return test;
    }

    private TestFullParameterDTO toFullParameterDTO(Parameter parameter, BigDecimal chartXValue) {
        TestFullParameterDTO row = new TestFullParameterDTO();
        row.setId(parameter.getId());
        row.setName(parameter.getName());
        row.setUnitId(parameter.getUnit() != null ? parameter.getUnit().getId() : null);
        row.setSection(parameter.getSection());
        row.setValueType(parameter.getValueType());
        row.setChartXValue(chartXValue);
        row.setReferenceRanges(loadRanges(parameter.getId()));
        return row;
    }

    private List<ReferenceRangeDTO> loadRanges(Long parameterId) {
        return referenceRangeService.getRangesByParameter(parameterId, 0, 1000, "id", "asc")
                .getContent();
    }
}
