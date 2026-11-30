package mx.tecnm.morelia.siglim.portal;

/**
 * Fila de la tabla de posiciones en el orden de {@code calcular_tabla()}; empates totales comparten
 * {@code posicion}. Sin expulsiones: solo son un criterio de desempate interno (DEC-250).
 *
 * <p>Refs: H-19.1, RF-084, DEC-250
 */
public record FilaTablaPublicaDto(int posicion, ReferenciaPublicaDto equipo, int pj, int pg, int pe, int pp, int gf,
                                  int gc, int dg, int puntos) {
}
