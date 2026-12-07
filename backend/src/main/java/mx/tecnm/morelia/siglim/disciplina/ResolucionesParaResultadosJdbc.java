package mx.tecnm.morelia.siglim.disciplina;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.partidos.ConsultaResoluciones;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Le da a {@code partidos} las resoluciones con que se corrige un resultado oficial (H-28.1, RF-052,
 * VAL-010) sin que ese módulo, de un nivel inferior, dependa de este (ADR-0006).
 *
 * <p>SQL de solo lectura con {@code JdbcClient} que corre en la transacción del servicio que llama, con
 * su contexto de usuario y RLS (ADR-0014): el expediente se ve por {@code expediente_visible}. Solo
 * resoluciones de expedientes de la liga.
 *
 * <p>Refs: H-28.1, RF-052, VAL-010, ADR-0006, ADR-0014
 */
@Component
class ResolucionesParaResultadosJdbc implements ConsultaResoluciones {

    private final JdbcClient jdbc;
    private final UUID ligaId;

    ResolucionesParaResultadosJdbc(JdbcClient jdbc, SiglimPropiedades propiedades) {
        this.jdbc = jdbc;
        this.ligaId = propiedades.ligaId();
    }

    @Override
    public Optional<ResolucionDeCorreccion> buscar(UUID resolucionId) {
        return jdbc.sql("""
                        SELECT r.id, x.temporada_id, x.folio, r.sin_sancion
                          FROM resoluciones r
                          JOIN expedientes x ON x.id = r.expediente_id
                         WHERE r.id = :resolucion AND x.liga_id = :liga
                        """)
                .param("resolucion", resolucionId)
                .param("liga", ligaId)
                .query((fila, numero) -> new ResolucionDeCorreccion(fila.getObject("id", UUID.class),
                        fila.getObject("temporada_id", UUID.class), fila.getString("folio"),
                        fila.getBoolean("sin_sancion")))
                .optional();
    }

    @Override
    public Map<UUID, String> folios(Collection<UUID> resolucionIds) {
        Map<UUID, String> folios = new LinkedHashMap<>();
        if (resolucionIds.isEmpty()) {
            return folios;
        }
        jdbc.sql("""
                        SELECT r.id, x.folio
                          FROM resoluciones r
                          JOIN expedientes x ON x.id = r.expediente_id
                         WHERE r.id IN (:resoluciones) AND x.liga_id = :liga
                        """)
                .param("resoluciones", List.copyOf(resolucionIds))
                .param("liga", ligaId)
                .query((fila, numero) -> Map.entry(fila.getObject("id", UUID.class), fila.getString("folio")))
                .list()
                .forEach(par -> folios.put(par.getKey(), par.getValue()));
        return folios;
    }
}
