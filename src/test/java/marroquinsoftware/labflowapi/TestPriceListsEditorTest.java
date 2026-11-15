package marroquinsoftware.labflowapi;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import marroquinsoftware.labflowapi.config.AppConfig;
import marroquinsoftware.labflowapi.controller.v1.TestController;
import marroquinsoftware.labflowapi.exceptions.APIException;
import marroquinsoftware.labflowapi.model.Laboratory;
import marroquinsoftware.labflowapi.model.ParameterValueType;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.payload.TestDTO;
import marroquinsoftware.labflowapi.payload.TestFullDTO;
import marroquinsoftware.labflowapi.payload.TestFullParameterDTO;
import marroquinsoftware.labflowapi.repositories.LaboratoryRepository;
import marroquinsoftware.labflowapi.service.ParameterServiceImp;
import marroquinsoftware.labflowapi.service.ReferenceRangeServiceImp;
import marroquinsoftware.labflowapi.service.TestBuilderServiceImp;
import marroquinsoftware.labflowapi.service.TestConfigServiceImp;
import marroquinsoftware.labflowapi.service.TestMethodServiceImp;
import marroquinsoftware.labflowapi.service.TestServiceImp;
import marroquinsoftware.labflowapi.tenant.TenantContext;
import marroquinsoftware.labflowapi.tenant.TenantIdentifierResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Los tres precios del examen en el editor (spec price-lists, "Un examen tiene
 * hasta tres precios y uno por defecto"): lo que se guarda es lo que se relee,
 * el precio por defecto se valida, y un cliente que solo conoce {@code price}
 * sigue guardando Precio 1. Se recorre el controlador entero por la misma razón
 * que en {@link TestFullProfileSettingsTest}.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({TestController.class, TestBuilderServiceImp.class, TestServiceImp.class,
        TestConfigServiceImp.class, ParameterServiceImp.class, ReferenceRangeServiceImp.class,
        // TestConfigServiceImp y TestBuilderServiceImp lo necesitan para leer y
        // conciliar los métodos del perfil, aunque acá no se prueben.
        TestMethodServiceImp.class, TenantIdentifierResolver.class, AppConfig.class})
// El ObjectMapper de la aplicación, no uno crudo: Spring Boot le apaga
// FAIL_ON_NULL_FOR_PRIMITIVES, que Jackson 3 trae encendido. Con un mapper crudo,
// un cuerpo que omite un boolean primitivo (active, allowResultAttachments) se
// rechaza con 400 — algo que la aplicación real no hace. Sin esto la prueba de
// "cliente que no manda el campo" mediría el arnés, no la API.
@ImportAutoConfiguration(JacksonAutoConfiguration.class)
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
class TestPriceListsEditorTest {

    @Autowired TestController testController;
    @Autowired TestBuilderServiceImp testBuilderService;
    @Autowired LaboratoryRepository laboratoryRepository;
    @Autowired JsonMapper objectMapper;
    @PersistenceContext EntityManager entityManager;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        Laboratory laboratory = new Laboratory();
        laboratory.setName("Laboratorio de Prueba");
        TenantContext.setLaboratoryId(laboratoryRepository.save(laboratory).getId());

        // standaloneSetup levanta solo el controlador sobre el stack de Spring MVC:
        // alcanza para ejercitar el binding de JSON sin arrastrar el contexto
        // completo de la aplicación (que necesita DB_URL del .env).
        mockMvc = MockMvcBuilders.standaloneSetup(testController)
                .setMessageConverters(new JacksonJsonHttpMessageConverter(objectMapper))
                .build();
    }

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    // --- Helpers ---------------------------------------------------------------

    /** Examen mínimo válido: el examen, su perfil y un parámetro. */
    private TestFullDTO body(String name) {
        TestFullDTO dto = new TestFullDTO();
        dto.setName(name);
        dto.setProfileName(name);
        dto.setActive(true);
        TestFullParameterDTO parameter = new TestFullParameterDTO();
        parameter.setName("Glucosa");
        parameter.setValueType(ParameterValueType.QUANTITATIVE);
        dto.setParameters(List.of(parameter));
        return dto;
    }

    /** Reenvía como cuerpo de un PUT lo que devolvió el servidor, igual que la UI. */
    private TestFullDTO resend(TestFullDTO previous) {
        TestFullDTO dto = new TestFullDTO();
        dto.setName(previous.getName());
        dto.setProfileName(previous.getProfileName());
        dto.setActive(previous.isActive());
        dto.setArea(previous.getArea());
        dto.setChartType(previous.getChartType());
        dto.setChartXAxisLabel(previous.getChartXAxisLabel());
        dto.setResultLayout(previous.getResultLayout());
        dto.setAllowResultAttachments(previous.isAllowResultAttachments());
        dto.setParameters(previous.getParameters());
        return dto;
    }

    private TestFullDTO createFull(TestFullDTO dto) throws Exception {
        return createFull(objectMapper.writeValueAsString(dto));
    }

    private TestFullDTO createFull(String json) throws Exception {
        String response = mockMvc.perform(post("/api/v1/tests/full")
                        .contentType(MediaType.APPLICATION_JSON).content(json))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(response, TestFullDTO.class);
    }

    private TestFullDTO updateFull(Long testId, TestFullDTO dto) throws Exception {
        String response = mockMvc.perform(put("/api/v1/tests/{testId}/full", testId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(dto)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(response, TestFullDTO.class);
    }

    /** Lee el examen después de vaciar el contexto, para que el GET toque la base. */
    private TestFullDTO reread(Long testId) throws Exception {
        entityManager.flush();
        entityManager.clear();
        String response = mockMvc.perform(get("/api/v1/tests/{testId}/full", testId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readValue(response, TestFullDTO.class);
    }

    // --- Precios ----------------------------------------------------------------

    private static BigDecimal money(String value) {
        return new BigDecimal(value);
    }

    @Test
    void savesThreePricesAndTheDefaultOne() throws Exception {
        TestFullDTO dto = body("Hemograma");
        dto.setPrice(money("200.00"));
        dto.setPrice2(money("150.00"));
        dto.setPrice3(money("120.00"));
        dto.setDefaultPriceList(PriceList.PRICE_2);
        TestFullDTO created = createFull(dto);

        TestFullDTO read = reread(created.getId());
        assertEquals(0, money("200.00").compareTo(read.getPrice()));
        assertEquals(0, money("150.00").compareTo(read.getPrice2()));
        assertEquals(0, money("120.00").compareTo(read.getPrice3()));
        assertEquals(PriceList.PRICE_2, read.getDefaultPriceList());
        assertEquals(0, money("150.00").compareTo(read.getDefaultPrice()),
                "el precio por defecto resuelto es el Precio 2");
    }

    @Test
    void theListOfExamsExposesTheDefaultPrice() throws Exception {
        TestFullDTO dto = body("Hemograma");
        dto.setPrice(money("200.00"));
        dto.setPrice2(money("150.00"));
        dto.setDefaultPriceList(PriceList.PRICE_2);
        createFull(dto);
        entityManager.flush();
        entityManager.clear();

        String response = mockMvc.perform(get("/api/v1/tests"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        TestDTO listed = objectMapper.readTree(response).get("content").valueStream()
                .map(n -> objectMapper.convertValue(n, TestDTO.class))
                .findFirst().orElseThrow();
        assertEquals(0, money("150.00").compareTo(listed.getDefaultPrice()));
    }

    @Test
    void rejectsADefaultPriceWithoutValue() {
        TestFullDTO dto = body("Hemograma");
        dto.setPrice(money("200.00"));
        dto.setDefaultPriceList(PriceList.PRICE_3);
        APIException error = assertThrows(APIException.class, () -> testBuilderService.createFull(dto));
        assertTrue(error.getMessage().contains("Precio 3"), error.getMessage());
    }

    @Test
    void rejectsNegativePrices() {
        TestFullDTO dto = body("Hemograma");
        dto.setPrice(money("200.00"));
        dto.setPrice2(money("-1.00"));
        assertThrows(APIException.class, () -> testBuilderService.createFull(dto));
    }

    @Test
    void anExamWithoutPriceCanStillBeSaved() throws Exception {
        TestFullDTO created = createFull(body("Sin precio"));
        assertEquals(PriceList.PRICE_1, created.getDefaultPriceList());
        assertEquals(null, created.getPrice());
    }

    // Un cliente viejo (el frontend antes de las listas) solo manda price: guarda
    // Precio 1 y no le cambia al examen el precio por defecto que ya tenía.
    @Test
    void anOldClientSendingOnlyPriceKeepsTheDefaultList() throws Exception {
        TestFullDTO dto = body("Hemograma");
        dto.setPrice(money("200.00"));
        TestFullDTO created = createFull(dto);
        assertEquals(PriceList.PRICE_1, created.getDefaultPriceList(), "nace con Precio 1 por defecto");

        TestFullDTO edited = resend(created);
        edited.setPrice(money("250.00"));
        updateFull(created.getId(), edited);

        TestFullDTO read = reread(created.getId());
        assertEquals(0, money("250.00").compareTo(read.getPrice()));
        assertEquals(PriceList.PRICE_1, read.getDefaultPriceList());
    }
}
