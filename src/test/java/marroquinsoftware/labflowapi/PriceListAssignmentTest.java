package marroquinsoftware.labflowapi;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import marroquinsoftware.labflowapi.model.Laboratory;
import marroquinsoftware.labflowapi.model.PriceList;
import marroquinsoftware.labflowapi.payload.BillingClientDTO;
import marroquinsoftware.labflowapi.payload.CustomerDTO;
import marroquinsoftware.labflowapi.repositories.LaboratoryRepository;
import marroquinsoftware.labflowapi.service.BillingClientService;
import marroquinsoftware.labflowapi.service.BillingClientServiceImp;
import marroquinsoftware.labflowapi.service.CustomerService;
import marroquinsoftware.labflowapi.service.CustomerServiceImp;
import marroquinsoftware.labflowapi.tenant.TenantContext;
import marroquinsoftware.labflowapi.tenant.TenantIdentifierResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Lista de precios asignada a clientes de facturación y pacientes (spec
 * price-lists, "Clientes y pacientes tienen una lista de precios asignada"): se
 * guarda y se relee, sin lista es "Por defecto", y un guardado que no manda el
 * campo no la borra.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.ANY)
@Import({BillingClientServiceImp.class, CustomerServiceImp.class, TenantIdentifierResolver.class,
        PriceListAssignmentTest.TestBeans.class})
@TestPropertySource(properties = {
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.jpa.database-platform=org.hibernate.dialect.H2Dialect",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.sql.init.mode=never"
})
class PriceListAssignmentTest {

    static class TestBeans {
        @Bean org.modelmapper.ModelMapper modelMapper() { return new org.modelmapper.ModelMapper(); }
    }

    @PersistenceContext EntityManager entityManager;

    @Autowired BillingClientService billingClientService;
    @Autowired CustomerService customerService;
    @Autowired LaboratoryRepository laboratoryRepository;

    @BeforeEach
    void setUp() {
        Laboratory laboratory = new Laboratory();
        laboratory.setName("Laboratorio de Prueba");
        TenantContext.setLaboratoryId(laboratoryRepository.save(laboratory).getId());
    }

    @AfterEach
    void clearTenant() { TenantContext.clear(); }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    void aNewBillingClientWithoutListIsDefault() {
        BillingClientDTO created = billingClientService.createBillingClient(
                new BillingClientDTO(null, "Maquilas del Norte", "08019000000001", null, null, null));
        flushAndClear();
        assertEquals(PriceList.DEFAULT, billingClientService.getBillingClient(created.getId()).getPriceList());
    }

    @Test
    void assigningAListToABillingClientPersists() {
        BillingClientDTO created = billingClientService.createBillingClient(
                new BillingClientDTO(null, "Maquilas del Norte", "08019000000001", null, null, null));
        BillingClientDTO edit = new BillingClientDTO(null, created.getName(), created.getRtn(), null, null, null,
                PriceList.PRICE_2);
        billingClientService.updateBillingClient(edit, created.getId());
        flushAndClear();
        assertEquals(PriceList.PRICE_2, billingClientService.getBillingClient(created.getId()).getPriceList());

        // Un guardado sin el campo (cliente viejo) no la borra.
        billingClientService.updateBillingClient(
                new BillingClientDTO(null, created.getName(), created.getRtn(), "2222-0000", null, null),
                created.getId());
        flushAndClear();
        assertEquals(PriceList.PRICE_2, billingClientService.getBillingClient(created.getId()).getPriceList());

        // Volver a "Por defecto" sí se guarda.
        billingClientService.updateBillingClient(new BillingClientDTO(null, created.getName(), created.getRtn(),
                null, null, null, PriceList.DEFAULT), created.getId());
        flushAndClear();
        assertEquals(PriceList.DEFAULT, billingClientService.getBillingClient(created.getId()).getPriceList());
    }

    @Test
    void aPatientCanHaveAList() {
        CustomerDTO dto = new CustomerDTO();
        dto.setName("Ana López");
        CustomerDTO created = customerService.createCustomer(dto);
        assertEquals(PriceList.DEFAULT, created.getPriceList(), "nace en Por defecto");

        CustomerDTO edit = new CustomerDTO();
        edit.setName("Ana López");
        edit.setPriceList(PriceList.PRICE_3);
        customerService.updateCustomer(edit, created.getId());
        flushAndClear();
        assertEquals(PriceList.PRICE_3, customerService.getCustomerById(created.getId()).getPriceList());
    }
}
