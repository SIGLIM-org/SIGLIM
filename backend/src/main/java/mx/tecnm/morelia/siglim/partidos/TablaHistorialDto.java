package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Foto de la tabla de posiciones guardada al cerrar una jornada (RF-051).
 *
 * <p>{@code tabla} es la misma respuesta de {@code GET /grupos/{id}/tabla} en el momento del cierre;
 * queda congelada aunque después se corrijan resultados o cambien los parámetros. {@code generadaEn}
 * es la fecha y hora en que se guardó, en la zona de la liga.
 *
 * <p>Refs: B-16.1, RF-051, RN-022
 *
 * @param jornada   jornada cerrada a la que corresponde la foto
 * @param generadaEn fecha y hora de generación de la foto
 * @param tabla     tabla de posiciones del grupo al cerrar la jornada
 */
public record TablaHistorialDto(JornadaDto jornada, OffsetDateTime generadaEn, TablaPosicionesDto tabla) {

    /** Referencia mínima de la jornada en la respuesta. */
    public record JornadaDto(UUID id, int numero) {
    }
}
