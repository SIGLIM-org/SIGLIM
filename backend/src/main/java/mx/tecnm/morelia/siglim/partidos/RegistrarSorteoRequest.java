package mx.tecnm.morelia.siglim.partidos;

import java.util.List;
import java.util.UUID;

/**
 * Resultado del sorteo de un empate persistente (DEC-27): los equipos empatados en el orden que
 * salió del sorteo (el primero queda arriba) y el motivo, que queda en la auditoría.
 *
 * <p>Refs: H-18.1, RF-050, VAL-011, DEC-27
 *
 * @param equipos todos los equipos del empate, del mejor al peor lugar
 * @param motivo  de 10 a 500 caracteres, por ejemplo cómo y ante quién se hizo el sorteo
 */
public record RegistrarSorteoRequest(List<UUID> equipos, String motivo) {
}
