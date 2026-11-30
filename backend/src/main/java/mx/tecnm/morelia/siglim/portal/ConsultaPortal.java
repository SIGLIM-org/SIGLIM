package mx.tecnm.morelia.siglim.portal;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Filtros de la programación y los resultados ya resueltos: el rango como instantes
 * ({@code desde} incluido, {@code hasta} excluido) y los identificadores opcionales.
 *
 * <p>Refs: H-19.1, RF-089, DEC-248, DEC-249
 */
record ConsultaPortal(OffsetDateTime desde, OffsetDateTime hasta, UUID categoriaId, UUID grupoId, UUID equipoId) {
}
