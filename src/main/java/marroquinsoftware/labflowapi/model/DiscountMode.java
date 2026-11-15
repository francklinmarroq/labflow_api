package marroquinsoftware.labflowapi.model;

/** Qué pidió el usuario para el descuento del catálogo de una línea de examen. */
public enum DiscountMode {

    /** El automático: el descuento vigente que cubre el examen y más rebaja, si hay. */
    AUTO,

    /** Sin descuento del catálogo, aunque haya uno automático. */
    NONE,

    /** El descuento vigente que eligió el usuario ({@code discountId}), cubra o no el examen. */
    MANUAL
}
