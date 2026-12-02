package mx.tecnm.morelia.siglim.portal;

import java.time.LocalDate;
import java.util.UUID;
import mx.tecnm.morelia.siglim.disciplina.SujetoSancion;
import mx.tecnm.morelia.siglim.disciplina.TipoSancion;

/**
 * Sanción vigente y publicable del portal, de {@code v_publica_sanciones} (RF-087, DEC-278).
 *
 * <p>{@code sancionado}: de un jugador, su nombre y primer apellido solo si consintió la difusión
 * («Jugador (dato reservado)» si no, RF-145); de un equipo o un club, su nombre. {@code equipo} y
 * {@code categoria} son los del equipo sancionado o los del registro del jugador en la temporada;
 * {@code null} para un club. {@code partidos} y {@code partidosCumplidos} solo en una suspensión por
 * partidos. Nunca CURP, folio del expediente ni monto de la multa (RNF-012).
 *
 * <p>Refs: B-26.1, RF-087, RF-145, RNF-012, DEC-278
 */
public record SancionPublicaDto(UUID id, TipoSancion tipo, SujetoSancion sujeto, String sancionado,
                                ReferenciaPublicaDto equipo, ReferenciaPublicaDto categoria, Integer partidos,
                                Integer partidosCumplidos, LocalDate vigenteDesde, LocalDate vigenteHasta,
                                ArticuloPublicoDto articulo) {
}
