package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;

/**
 * Foto disponible de la tabla de un grupo, para elegir la jornada en F-29 (RF-051, B-16.2).
 *
 * <p>Es el resumen del listado: la tabla completa se consulta con
 * {@code GET /jornadas/{id}/tabla}. {@code generadaEn} es la fecha y hora en que se guardó la foto,
 * en la zona de la liga.
 *
 * <p>Refs: B-16.2, RF-051
 *
 * @param jornada    jornada cerrada a la que corresponde la foto
 * @param generadaEn fecha y hora de generación de la foto
 */
public record TablaHistorialResumenDto(TablaHistorialDto.JornadaDto jornada, OffsetDateTime generadaEn) {
}
