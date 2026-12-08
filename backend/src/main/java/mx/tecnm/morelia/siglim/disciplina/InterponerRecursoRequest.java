package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;

/**
 * Cuerpo de {@code POST /api/v1/expedientes/{id}/recursos} (RF-067).
 *
 * <p>Refs: B-21.1, RF-067
 *
 * @param clubId club que interpone; puede omitirse si la sesión solo puede interponer por uno de los clubes
 *               que son parte del expediente [PROPUESTA]
 * @param motivo argumentos del club, de 10 a 2000 caracteres tras recortar
 */
public record InterponerRecursoRequest(UUID clubId, String motivo) {
}
