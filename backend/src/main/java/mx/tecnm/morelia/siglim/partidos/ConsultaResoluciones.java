package mx.tecnm.morelia.siglim.partidos;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Resoluciones disciplinarias tal como las necesita la corrección de un resultado oficial (H-28.1,
 * RF-052, VAL-010). La implementa {@code disciplina}: está en un nivel superior y {@code partidos} no
 * consulta {@code resoluciones} ni {@code expedientes} directamente (ADR-0006, como
 * {@code partidos.ConsultaSanciones} en ese ADR).
 *
 * <p>La implementación corre con {@code JdbcClient} dentro de la transacción del servicio que llama:
 * con su contexto de usuario y sujeta a RLS (ADR-0014). Es de solo lectura.
 *
 * <p>Refs: H-28.1, RF-052, VAL-010, ADR-0006, ADR-0014
 */
public interface ConsultaResoluciones {

    /** La resolución de la liga con ese identificador, si existe y la sesión ve su expediente. */
    Optional<ResolucionDeCorreccion> buscar(UUID resolucionId);

    /** Folio del expediente de cada resolución visible para la sesión; las que no ve no aparecen. */
    Map<UUID, String> folios(Collection<UUID> resolucionIds);

    /**
     * Lo que la corrección valida de una resolución.
     *
     * @param id          la resolución
     * @param temporadaId temporada de su expediente
     * @param folio       folio del expediente ({@code EXP-<año>-<consecutivo>})
     * @param sinSancion  verdadero si se resolvió sin sanción: no puede corregir un resultado
     */
    record ResolucionDeCorreccion(UUID id, UUID temporadaId, String folio, boolean sinSancion) {
    }
}
