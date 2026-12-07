package mx.tecnm.morelia.siglim.partidos;

/**
 * De dónde viene una versión del resultado oficial ({@code siglim.origen_resultado}): la cédula
 * aprobada (RF-048) o una resolución disciplinaria que lo corrige (RF-052).
 *
 * <p>Refs: RF-048, RF-052
 */
public enum OrigenResultado {
    CEDULA,
    RESOLUCION
}
