package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;

/**
 * Cuerpo de {@code POST /api/v1/expedientes}: expediente manual de la Comisión Disciplinaria (RF-057). Nace
 * {@code ABIERTO} con origen {@code MANUAL} y el folio que asigna el sistema.
 *
 * <p>Refs: H-27.2, RF-057
 *
 * @param temporadaId temporada de la liga a la que pertenece
 * @param descripcion hechos que motivan el expediente, de 10 a 2000 caracteres
 */
public record CrearExpedienteRequest(UUID temporadaId, String descripcion) {
}
