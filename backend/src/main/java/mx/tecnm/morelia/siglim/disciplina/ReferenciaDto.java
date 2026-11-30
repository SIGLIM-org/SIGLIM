package mx.tecnm.morelia.siglim.disciplina;

import java.util.UUID;

/**
 * Referencia a otra entidad con su nombre para mostrar (temporada, equipo, club o persona). El nombre de
 * una persona es {@code null} si RLS no la muestra a la sesión (RNF-012).
 *
 * <p>Refs: H-27.2
 */
public record ReferenciaDto(UUID id, String nombre) {
}
