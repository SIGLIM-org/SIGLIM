package mx.tecnm.morelia.siglim.portal;

/**
 * Resultado oficial vigente de un partido del calendario, de {@code v_publica_resultados} (RF-083). Los
 * penales son {@code null} si no hubo tanda; {@code porDefault} marca el resultado por no presentación.
 *
 * <p>Refs: B-26.1, RF-083, RF-085, DEC-276
 */
public record ResultadoCalendarioDto(int golesLocal, int golesVisitante, Integer penalesLocal,
                                     Integer penalesVisitante, boolean porDefault) {
}
