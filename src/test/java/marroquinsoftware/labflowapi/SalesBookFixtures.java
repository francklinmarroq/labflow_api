package marroquinsoftware.labflowapi;

import jakarta.persistence.EntityManager;
import marroquinsoftware.labflowapi.model.AgeDiscountKind;
import marroquinsoftware.labflowapi.model.Customer;
import marroquinsoftware.labflowapi.model.Invoice;
import marroquinsoftware.labflowapi.model.InvoiceItem;
import marroquinsoftware.labflowapi.model.InvoiceItemType;
import marroquinsoftware.labflowapi.model.InvoiceOrder;
import marroquinsoftware.labflowapi.model.InvoiceStatus;
import marroquinsoftware.labflowapi.model.LabOrder;
import marroquinsoftware.labflowapi.model.LabTest;
import marroquinsoftware.labflowapi.model.OrderStatus;
import marroquinsoftware.labflowapi.model.SaleCondition;
import marroquinsoftware.labflowapi.model.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Arma facturas ya emitidas directo en la base, con los montos congelados que se
 * quieran, para probar el libro de ventas y el registro sin pasar por la emisión:
 * así cada caso fija exactamente bruto, descuento por edad aplicado, rebaja, total
 * y el tramo de cada orden, incluidos datos viejos que la emisión actual ya no
 * produce (otra rebaja nula, sin tramo).
 */
final class SalesBookFixtures {

    private final EntityManager em;
    private final Customer customer;

    SalesBookFixtures(EntityManager em) {
        this.em = em;
        Customer c = new Customer();
        c.setName("Paciente de Prueba");
        c.setAgeInDays(70 * 365);
        em.persist(c);
        this.customer = c;
    }

    static BigDecimal m(String v) {
        return v == null ? null : new BigDecimal(v);
    }

    Test test(String name, String price) {
        Test t = new Test();
        t.setName(name);
        t.setPrice(m(price));
        em.persist(t);
        return t;
    }

    /** Una orden con una unidad de cada examen indicado. */
    LabOrder order(Test... tests) {
        LabOrder o = new LabOrder();
        o.setCustomer(customer);
        o.setStatus(OrderStatus.PENDING);
        List<LabTest> labTests = new ArrayList<>();
        for (Test t : tests) {
            LabTest lt = new LabTest();
            lt.setOrder(o);
            lt.setTest(t);
            labTests.add(lt);
        }
        o.setTests(labTests);
        em.persist(o);
        return o;
    }

    /** Una factura con sus montos congelados; líneas y órdenes se agregan después. */
    Builder invoice(String number, Instant issuedAt) {
        return new Builder(number, issuedAt);
    }

    final class Builder {
        private final Invoice inv = new Invoice();
        private final List<InvoiceItem> items = new ArrayList<>();
        private final List<InvoiceOrder> orders = new ArrayList<>();

        private Builder(String number, Instant issuedAt) {
            inv.setInvoiceNumber(number);
            inv.setIssuedAt(issuedAt);
            inv.setFiscal(true);
            inv.setCai("254F86-612421-9701AB-016921-3E7CD1-35");
            inv.setStatus(InvoiceStatus.PAGADA);
            inv.setSaleCondition(SaleCondition.CONTADO);
            inv.setCustomer(customer);
            inv.setCustomerName("Paciente de Prueba");
            inv.setOtherDiscountAmount(BigDecimal.ZERO);
            inv.setDiscountAmount(BigDecimal.ZERO);
        }

        Builder amounts(String gross, String ageApplied, String otherRebate, String total) {
            inv.setSubtotal(m(gross));
            inv.setDiscountAmount(m(ageApplied));
            inv.setOtherDiscountAmount(m(otherRebate));
            inv.setTotal(m(total));
            return this;
        }

        Builder kind(AgeDiscountKind kind) {
            inv.setDiscountKind(kind);
            return this;
        }

        Builder nonFiscal() {
            inv.setFiscal(false);
            inv.setCai(null);
            return this;
        }

        Builder status(InvoiceStatus status) {
            inv.setStatus(status);
            return this;
        }

        Builder credit() {
            inv.setSaleCondition(SaleCondition.CREDITO);
            return this;
        }

        Builder recipient(String name, String rtn) {
            inv.setCustomerName(name);
            inv.setCustomerRtn(rtn);
            return this;
        }

        Builder line(Test test, String listPrice, String price, String quantity) {
            InvoiceItem item = new InvoiceItem();
            item.setInvoice(inv);
            item.setItemType(InvoiceItemType.EXAMEN);
            item.setTestId(test != null ? test.getId() : null);
            item.setTestName(test != null ? test.getName() : "Concepto");
            item.setListPrice(m(listPrice));
            item.setPrice(m(price));
            item.setQuantity(m(quantity));
            items.add(item);
            return this;
        }

        Builder order(LabOrder order, AgeDiscountKind kind, String percent, String rule, boolean removed) {
            InvoiceOrder io = new InvoiceOrder();
            io.setInvoice(inv);
            io.setOrder(order);
            io.setCustomer(customer);
            io.setPatientName("Paciente de Prueba");
            io.setAgeDiscountKind(kind);
            io.setAgePercent(m(percent));
            io.setAgeDiscountAmount(m(rule));
            io.setAgeDiscountRemoved(removed);
            orders.add(io);
            return this;
        }

        Invoice save() {
            inv.setItems(items);
            inv.setInvoiceOrders(orders);
            em.persist(inv);
            em.flush();
            return inv;
        }
    }
}
