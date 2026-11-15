package marroquinsoftware.labflowapi.repositories;

import marroquinsoftware.labflowapi.model.Discount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DiscountRepository extends JpaRepository<Discount, Long> {

    // El laboratorio lo filtra Hibernate por @TenantId.
    List<Discount> findAllByOrderByNameAsc();

    Optional<Discount> findByNormalizedName(String normalizedName);

    /**
     * Descuentos vigentes en una fecha: activos y, si tienen vigencia, con la
     * fecha dentro de ella (ambos días incluidos). Es la misma regla de
     * {@link Discount#isValidOn}; va en la consulta para no traer el catálogo
     * entero al armar cada factura.
     */
    @Query("select d from Discount d where d.active = true and ((d.validFrom is null or d.validTo is null)"
            + " or (d.validFrom <= :date and d.validTo >= :date)) order by d.name")
    List<Discount> findValidOn(@Param("date") LocalDate date);

    /** ¿Lo lleva alguna línea de factura (vigente o anulada)? */
    @Query("select count(i) > 0 from InvoiceItem i where i.discountId = :discountId")
    boolean isUsedInInvoices(@Param("discountId") Long discountId);

    /** ¿Lo lleva alguna línea de cotización? */
    @Query("select count(i) > 0 from QuoteItem i where i.discountId = :discountId")
    boolean isUsedInQuotes(@Param("discountId") Long discountId);
}
