package mx.tecnm.morelia.siglim.tesoreria;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * SQL del cobro de una multa (RF-133). El club y el equipo al que se carga se leen con consultas de solo
 * lectura, sin depender del repositorio de otro módulo (ADR-0006).
 *
 * <p>Refs: B-23.1, RF-133, ADR-0006
 */
@Repository
class CobroMultaRepository {

    private final JdbcClient jdbc;

    CobroMultaRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Equipo del jugador en la temporada y su club. [PROPUESTA] El registro {@code ACTIVO} o {@code SUSPENDIDO}
     * y, si ya no hay, el más reciente que no fue rechazado (como DEC-278).
     */
    Optional<Destino> destinoDeJugador(UUID ligaId, UUID temporadaId, UUID personaId) {
        return jdbc.sql("""
                        SELECT e.club_id, r.equipo_id
                          FROM registros_jugador r
                          JOIN equipos e ON e.id = r.equipo_id
                          JOIN clubes c ON c.id = e.club_id
                         WHERE r.persona_id = :personaId AND r.temporada_id = :temporadaId
                           AND c.liga_id = :ligaId AND r.estado <> 'RECHAZADO'
                         ORDER BY (r.estado IN ('ACTIVO', 'SUSPENDIDO')) DESC, r.alta_en DESC, r.creado_en DESC
                         LIMIT 1
                        """)
                .param("personaId", personaId)
                .param("temporadaId", temporadaId)
                .param("ligaId", ligaId)
                .query((fila, numero) -> new Destino(fila.getObject("club_id", UUID.class),
                        fila.getObject("equipo_id", UUID.class)))
                .optional();
    }

    /** Club del equipo sancionado; el cobro lleva también el equipo. */
    Optional<Destino> destinoDeEquipo(UUID ligaId, UUID equipoId) {
        return jdbc.sql("""
                        SELECT e.club_id, e.id AS equipo_id
                          FROM equipos e
                          JOIN clubes c ON c.id = e.club_id
                         WHERE e.id = :equipoId AND c.liga_id = :ligaId
                        """)
                .param("equipoId", equipoId)
                .param("ligaId", ligaId)
                .query((fila, numero) -> new Destino(fila.getObject("club_id", UUID.class),
                        fila.getObject("equipo_id", UUID.class)))
                .optional();
    }

    /** El club sancionado, sin equipo. */
    Optional<Destino> destinoDeClub(UUID ligaId, UUID clubId) {
        return jdbc.sql("SELECT id FROM clubes WHERE id = :clubId AND liga_id = :ligaId")
                .param("clubId", clubId)
                .param("ligaId", ligaId)
                .query((fila, numero) -> new Destino(fila.getObject("id", UUID.class), null))
                .optional();
    }

    /**
     * Inserta el cobro {@code MULTA} en {@code PENDIENTE}. {@code ux_cobros_sancion} impide un segundo cobro
     * de la misma sanción.
     */
    UUID insertar(UUID ligaId, CobroDeMulta cobro, UUID creadoPor) {
        return jdbc.sql("""
                        INSERT INTO cobros (liga_id, club_id, equipo_id, tipo, concepto, monto, periodo_inicio,
                                            fecha_limite, estado, sancion_id, creado_por)
                        VALUES (:ligaId, :clubId, :equipoId, 'MULTA', :concepto, :monto, :periodoInicio,
                                :fechaLimite, 'PENDIENTE', :sancionId, :creadoPor)
                        RETURNING id
                        """)
                .param("ligaId", ligaId)
                .param("clubId", cobro.destino().clubId())
                .param("equipoId", cobro.destino().equipoId())
                .param("concepto", cobro.concepto())
                .param("monto", cobro.monto())
                .param("periodoInicio", cobro.periodoInicio())
                .param("fechaLimite", cobro.fechaLimite())
                .param("sancionId", cobro.sancionId())
                .param("creadoPor", creadoPor)
                .query(UUID.class)
                .single();
    }

    /** Club al que se carga el cobro y, si aplica, el equipo. */
    record Destino(UUID clubId, UUID equipoId) {
    }

    /** Valores del cobro de una multa. */
    record CobroDeMulta(UUID sancionId, Destino destino, String concepto, BigDecimal monto, LocalDate periodoInicio,
                        LocalDate fechaLimite) {
    }
}
