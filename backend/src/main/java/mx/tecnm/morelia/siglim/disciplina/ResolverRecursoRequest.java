package mx.tecnm.morelia.siglim.disciplina;

/**
 * Cuerpo de {@code POST /api/v1/recursos/{id}/resolucion}: la resolución del Presidente en segunda instancia
 * (RF-067, DEC-31).
 *
 * <p>Refs: B-21.1, RF-067
 *
 * @param fundamentos motivo de la resolución del recurso, de 10 a 4000 caracteres tras recortar
 */
public record ResolverRecursoRequest(String fundamentos) {
}
