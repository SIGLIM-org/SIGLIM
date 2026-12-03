package mx.tecnm.morelia.siglim.partidos;

import java.util.UUID;

/**
 * Corrección del resultado oficial ordenada por una resolución disciplinaria (POST). Crea una versión
 * nueva y vigente; la anterior se conserva (RF-052, RN-024). Las reglas las valida el servicio
 * (convenciones de API §6.8).
 *
 * <p>Refs: H-28.1, RF-052, RN-024, VAL-010
 *
 * @param resolucionId resolución que ordena la corrección; sin ella, {@code 403 VAL-010}
 * @param penalesLocal solo si el marcador corregido es un empate; con el del visitante o sin ninguno
 * @param porDefault   verdadero si la resolución da el partido por perdido por default; por omisión, falso
 * @param motivo       de 10 a 500 caracteres; queda en la versión y en la auditoría
 */
public record CorregirResultadoRequest(UUID resolucionId, Integer golesLocal, Integer golesVisitante,
                                       Integer penalesLocal, Integer penalesVisitante, Boolean porDefault,
                                       String motivo) {
}
