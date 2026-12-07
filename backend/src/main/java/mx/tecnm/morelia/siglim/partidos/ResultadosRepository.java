package mx.tecnm.morelia.siglim.partidos;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.ResultadoVersionDto.ResolucionDto;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Versiones del resultado oficial ({@code siglim.resultados}). El trigger {@code tg_resultados_version}
 * numera la versión nueva, la deja vigente y quita la marca a la anterior; {@code tg_resultados_inmutable}
 * impide cambiar o borrar una versión (RN-024).
 *
 * <p>Refs: H-28.1, RF-052, RN-024
 */
@Repository
class ResultadosRepository {

    private final JdbcClient jdbc;

    ResultadosRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Versiones del partido, de la más reciente a la más antigua; el folio lo completa el servicio. */
    List<ResultadoVersionDto> versiones(UUID partidoId) {
        return jdbc.sql("""
                        SELECT r.id, r.version, r.vigente, r.goles_local, r.goles_visitante, r.penales_local,
                               r.penales_visitante, r.por_default, r.origen, r.cedula_id, r.resolucion_id, r.motivo,
                               r.registrado_en, r.registrado_por, pf.nombre_mostrado
                          FROM resultados r
                          LEFT JOIN perfiles pf ON pf.id = r.registrado_por
                         WHERE r.partido_id = :partido
                         ORDER BY r.version DESC
                        """)
                .param("partido", partidoId)
                .query(ResultadosRepository::aVersion)
                .list();
    }

    /**
     * Versión nueva y vigente ordenada por una resolución (RF-052).
     *
     * @return el identificador de la versión creada
     */
    UUID insertarDeResolucion(UUID partidoId, UUID resolucionId, int golesLocal, int golesVisitante,
            Integer penalesLocal, Integer penalesVisitante, boolean porDefault, String motivo, UUID perfilId) {
        return jdbc.sql("""
                        INSERT INTO resultados (partido_id, goles_local, goles_visitante, penales_local, penales_visitante,
                                                origen, resolucion_id, por_default, motivo, registrado_por)
                        VALUES (:partido, :golesLocal, :golesVisitante, :penalesLocal, :penalesVisitante,
                                'RESOLUCION', :resolucion, :porDefault, :motivo, :perfil)
                        RETURNING id
                        """)
                .param("partido", partidoId)
                .param("golesLocal", golesLocal)
                .param("golesVisitante", golesVisitante)
                .param("penalesLocal", penalesLocal)
                .param("penalesVisitante", penalesVisitante)
                .param("resolucion", resolucionId)
                .param("porDefault", porDefault)
                .param("motivo", motivo)
                .param("perfil", perfilId)
                .query(UUID.class)
                .single();
    }

    private static ResultadoVersionDto aVersion(ResultSet fila, int numero) throws SQLException {
        UUID resolucionId = fila.getObject("resolucion_id", UUID.class);
        UUID registradoPor = fila.getObject("registrado_por", UUID.class);
        return new ResultadoVersionDto(
                fila.getObject("id", UUID.class),
                fila.getInt("version"),
                fila.getBoolean("vigente"),
                fila.getInt("goles_local"),
                fila.getInt("goles_visitante"),
                fila.getObject("penales_local", Integer.class),
                fila.getObject("penales_visitante", Integer.class),
                fila.getBoolean("por_default"),
                OrigenResultado.valueOf(fila.getString("origen")),
                fila.getObject("cedula_id", UUID.class),
                resolucionId == null ? null : new ResolucionDto(resolucionId, null),
                fila.getString("motivo"),
                fila.getObject("registrado_en", OffsetDateTime.class),
                registradoPor == null ? null : new ReferenciaDto(registradoPor, fila.getString("nombre_mostrado")));
    }
}
