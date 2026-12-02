package mx.tecnm.morelia.siglim.portal;

import java.util.UUID;

/**
 * Partido o descanso del calendario con la jornada a la que pertenece; el servicio los agrupa.
 *
 * <p>Refs: B-26.1, RF-085, DEC-276
 */
record FilaCalendario(UUID jornadaId, PartidoCalendarioDto partido) {
}
