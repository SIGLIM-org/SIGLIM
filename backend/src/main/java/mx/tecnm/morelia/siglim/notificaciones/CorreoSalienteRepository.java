package mx.tecnm.morelia.siglim.notificaciones;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.support.SqlArrayValue;
import org.springframework.stereotype.Repository;

/**
 * Acceso a la bandeja de salida {@code siglim.correos_salientes} (B-32.1, ADR-0010 puntos 1 y 2).
 *
 * <ul>
 *   <li><b>Encolar.</b> Con la función {@code SECURITY DEFINER} {@code encolar_correos_aviso}: lee el correo
 *       de los perfiles aunque RLS no los muestre a la sesión que publica el evento y nunca lo devuelve
 *       (DEC-267, RNF-012).</li>
 *   <li><b>Despachar.</b> Toma un correo pendiente y vencido con {@code FOR UPDATE SKIP LOCKED}: dos
 *       instancias del backend nunca envían el mismo. Corre como el perfil Sistema (RLS
 *       {@code correos_leer}/{@code correos_editar} exigen ámbito LIGA).</li>
 * </ul>
 *
 * <p>Refs: B-32.1, RF-143, RNF-012, DEC-267, DEC-268, ADR-0010, ADR-0014
 */
@Repository
class CorreoSalienteRepository {

    /** Correo pendiente que toma la tarea; el destinatario nunca va a la bitácora. */
    record CorreoPendiente(UUID id, String destinatario, String asunto, String cuerpo, int intentos) {

        @Override
        public String toString() {
            return "CorreoPendiente[id=" + id + ", intentos=" + intentos + "]";
        }
    }

    private final JdbcClient jdbc;

    CorreoSalienteRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** @return cuántos correos se encolaron para esos avisos de la transacción en curso */
    int encolar(Collection<UUID> notificaciones, String asunto, String cuerpo) {
        if (notificaciones.isEmpty()) {
            return 0;
        }
        return jdbc.sql("SELECT siglim.encolar_correos_aviso(:notificaciones, :asunto, :cuerpo)")
                .param("notificaciones", new SqlArrayValue("uuid", notificaciones.toArray()))
                .param("asunto", asunto)
                .param("cuerpo", cuerpo)
                .query(Integer.class)
                .single();
    }

    /** El siguiente correo pendiente cuyo intento ya toca, bloqueado hasta el fin de la transacción. */
    Optional<CorreoPendiente> tomarSiguiente(OffsetDateTime ahora) {
        return jdbc.sql("""
                        SELECT id, destinatario, asunto, cuerpo, intentos
                          FROM correos_salientes
                         WHERE estado = 'PENDIENTE' AND proximo_intento_en <= :ahora
                         ORDER BY proximo_intento_en, creado_en, id
                         LIMIT 1
                           FOR UPDATE SKIP LOCKED
                        """)
                .param("ahora", ahora)
                .query((fila, numero) -> new CorreoPendiente(fila.getObject("id", UUID.class),
                        fila.getString("destinatario"), fila.getString("asunto"), fila.getString("cuerpo"),
                        fila.getInt("intentos")))
                .optional();
    }

    void marcarEnviado(UUID id, OffsetDateTime ahora) {
        jdbc.sql("""
                        UPDATE correos_salientes
                           SET estado = 'ENVIADO', intentos = intentos + 1, enviado_en = :ahora, ultimo_error = NULL
                         WHERE id = :id
                        """)
                .param("id", id)
                .param("ahora", ahora)
                .update();
    }

    /**
     * Registra un intento fallido: vuelve a {@code PENDIENTE} con su siguiente intento o, si ya no quedan,
     * queda {@code FALLIDO} para revisión.
     */
    void registrarFallo(UUID id, int intentos, OffsetDateTime proximoIntento, boolean fallido, String error) {
        jdbc.sql("""
                        UPDATE correos_salientes
                           SET intentos = :intentos,
                               estado = CAST(:estado AS estado_correo),
                               proximo_intento_en = coalesce(CAST(:proximo AS timestamptz), proximo_intento_en),
                               ultimo_error = :error
                         WHERE id = :id
                        """)
                .param("id", id)
                .param("intentos", intentos)
                .param("estado", fallido ? "FALLIDO" : "PENDIENTE")
                .param("proximo", proximoIntento)
                .param("error", error)
                .update();
    }
}
