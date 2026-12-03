package mx.tecnm.morelia.siglim.partidos;

import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Lecturas de la jornada y de la foto de la tabla, y escritura de la foto (RF-051).
 *
 * <p>{@code tabla_historial} guarda una sola foto por jornada ({@code UNIQUE (jornada_id)}); la
 * tabla vigente se sigue calculando con {@code calcular_tabla()} y no se guarda (RN-022). La jornada
 * se bloquea con {@code FOR UPDATE} para que dos aprobaciones simultáneas de los últimos partidos no
 * generen dos fotos ni se pierdan la una a la otra.
 *
 * <p>Solo las jornadas de la fase regular ({@code fase_id IS NULL}) tienen foto: la liguilla no cambia la
 * tabla de posiciones (DEC-300), así que cerrar una de sus jornadas no guarda nada y el historial no la
 * lista.
 *
 * <p>Refs: B-16.1, B-16.2, B-25.2, RF-051, RN-022, DEC-300, ADR-0006
 */
@Repository
class TablaHistorialRepository {

    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    private static final String JORNADA = """
            SELECT j.id AS jornada_id, j.numero AS jornada_numero, j.grupo_id
              FROM jornadas j
              JOIN grupos g ON g.id = j.grupo_id
              JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
              JOIN temporadas t ON t.id = ct.temporada_id
             WHERE j.id = :jornada AND t.liga_id = :liga
            """;

    private final JdbcClient jdbc;

    TablaHistorialRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Jornada de la fase regular del partido, bloqueada, para que el cierre de dos partidos simultáneos
     * se procese uno después del otro. Vacío si el partido no es de la liga o si su jornada es de una
     * fase final (DEC-300): la liguilla no genera foto.
     */
    Optional<JornadaEnLiga> bloquearJornadaDePartido(UUID ligaId, UUID partidoId) {
        return jdbc.sql("""
                        SELECT j.id AS jornada_id, j.numero AS jornada_numero, j.grupo_id
                          FROM partidos p
                          JOIN jornadas j ON j.id = p.jornada_id
                          JOIN grupos g ON g.id = j.grupo_id
                          JOIN categorias_temporada ct ON ct.id = g.categoria_temporada_id
                          JOIN temporadas t ON t.id = ct.temporada_id
                         WHERE p.id = :partido AND t.liga_id = :liga AND j.fase_id IS NULL
                         FOR UPDATE OF j
                        """)
                .param("partido", partidoId)
                .param("liga", ligaId)
                .query(TablaHistorialRepository::aJornada)
                .optional();
    }

    /** Jornada de la liga con su grupo, sin bloquearla. */
    Optional<JornadaEnLiga> buscarJornada(UUID ligaId, UUID jornadaId) {
        return jdbc.sql(JORNADA)
                .param("jornada", jornadaId)
                .param("liga", ligaId)
                .query(TablaHistorialRepository::aJornada)
                .optional();
    }

    /** Si la jornada ya tiene su foto; la foto no se reemplaza (RF-051). */
    boolean existe(UUID jornadaId) {
        return jdbc.sql("SELECT EXISTS (SELECT 1 FROM tabla_historial WHERE jornada_id = :jornada)")
                .param("jornada", jornadaId)
                .query(Boolean.class)
                .single();
    }

    /** Cuenta los partidos de la jornada por estado terminal. */
    Optional<EstadoCierre> estadoCierre(UUID jornadaId) {
        return jdbc.sql("""
                        SELECT count(p.id) AS partidos,
                               count(*) FILTER (WHERE p.estado = 'FINALIZADO') AS finalizados,
                               count(*) FILTER (WHERE p.estado NOT IN ('FINALIZADO', 'CANCELADO')) AS pendientes
                          FROM jornadas j
                          LEFT JOIN partidos p ON p.jornada_id = j.id
                         WHERE j.id = :jornada
                         GROUP BY j.id
                        """)
                .param("jornada", jornadaId)
                .query((fila, numero) -> new EstadoCierre(fila.getInt("partidos"), fila.getInt("finalizados"),
                        fila.getInt("pendientes")))
                .optional();
    }

    /**
     * Fotos guardadas del grupo, por número de jornada, para que F-29 ofrezca las jornadas cerradas
     * (B-16.2). Solo devuelve las que ya tienen foto y son de la fase regular (DEC-300): el número de una
     * jornada de liguilla se repetiría con el de la fase regular.
     */
    List<Resumen> listar(UUID grupoId) {
        return jdbc.sql("""
                        SELECT j.id AS jornada_id, j.numero AS jornada_numero, h.generada_en
                          FROM tabla_historial h
                          JOIN jornadas j ON j.id = h.jornada_id
                         WHERE h.grupo_id = :grupo AND j.fase_id IS NULL
                         ORDER BY j.numero
                        """)
                .param("grupo", grupoId)
                .query((fila, numero) -> new Resumen(fila.getObject("jornada_id", UUID.class),
                        fila.getInt("jornada_numero"),
                        aZona(fila.getObject("generada_en", OffsetDateTime.class))))
                .list();
    }

    /** Foto guardada de la jornada, con su fecha de generación. */
    Optional<Registro> buscar(UUID jornadaId) {
        return jdbc.sql("""
                        SELECT datos::text AS datos, generada_en
                          FROM tabla_historial
                         WHERE jornada_id = :jornada
                        """)
                .param("jornada", jornadaId)
                .query((fila, numero) -> new Registro(fila.getString("datos"),
                        aZona(fila.getObject("generada_en", OffsetDateTime.class))))
                .optional();
    }

    /**
     * Guarda la foto si la jornada todavía no tiene una. Devuelve su fecha de generación, o vacío si
     * otra transacción la guardó primero ({@code ON CONFLICT ... DO NOTHING}).
     */
    Optional<OffsetDateTime> insertar(UUID grupoId, UUID jornadaId, String datos) {
        return jdbc.sql("""
                        INSERT INTO tabla_historial (grupo_id, jornada_id, datos)
                        VALUES (:grupo, :jornada, CAST(:datos AS jsonb))
                        ON CONFLICT (jornada_id) DO NOTHING
                        RETURNING generada_en
                        """)
                .param("grupo", grupoId)
                .param("jornada", jornadaId)
                .param("datos", datos)
                .query((fila, numero) -> aZona(fila.getObject("generada_en", OffsetDateTime.class)))
                .optional();
    }

    private static JornadaEnLiga aJornada(java.sql.ResultSet fila, int numero) throws java.sql.SQLException {
        return new JornadaEnLiga(fila.getObject("jornada_id", UUID.class), fila.getInt("jornada_numero"),
                fila.getObject("grupo_id", UUID.class));
    }

    private static OffsetDateTime aZona(OffsetDateTime valor) {
        return valor == null ? null : valor.atZoneSameInstant(ZONA_DE_NEGOCIO).toOffsetDateTime();
    }

    /** Jornada de la liga con el grupo al que pertenece. */
    record JornadaEnLiga(UUID id, int numero, UUID grupoId) {
    }

    /** Partidos de la jornada: total, finalizados y todavía no terminales. */
    record EstadoCierre(int partidos, int finalizados, int pendientes) {

        /** Cierra con al menos un partido finalizado y ninguno pendiente **[PROPUESTA]**. */
        boolean cerrada() {
            return partidos > 0 && finalizados > 0 && pendientes == 0;
        }
    }

    /** Foto tal como está guardada: JSON y fecha de generación. */
    record Registro(String datos, OffsetDateTime generadaEn) {
    }

    /** Foto disponible de una jornada del grupo: su número y cuándo se guardó. */
    record Resumen(UUID jornadaId, int numero, OffsetDateTime generadaEn) {
    }
}
