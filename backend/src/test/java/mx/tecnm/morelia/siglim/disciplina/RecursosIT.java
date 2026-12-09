package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Recursos de inconformidad contra PostgreSQL real (B-21.1, B-21.2): el ámbito del listado ({@code LIGA},
 * {@code CLUB} y {@code PROPIO}) en la página y en el total, el plazo de un expediente con los parámetros de la
 * temporada, y el flujo completo interponer → resolver con el trigger {@code tg_recursos_expediente}, el
 * historial y la auditoría.
 *
 * <p>Escenario: una temporada con parámetros (plazo de 3 días hábiles, [DEMO]), dos clubes y, por cada uno, un
 * expediente {@code RESUELTO} cuya resolución de primera instancia sanciona al club. Los recursos del listado
 * se siembran sin triggers; el flujo usa los servicios con la sesión de la Directiva y del Presidente.
 *
 * <p>Refs: B-21.1, B-21.2, RF-067, UI-017, VAL-024, ADR-0007, PEN-041
 */
class RecursosIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String MOTIVO = "La sanción no corresponde a los hechos de la cédula.";
    private static final String FUNDAMENTOS = "Se confirma la resolución de primera instancia.";

    @Autowired
    private RecursosService servicio;

    @Test
    @DisplayName("ADR-0007: la liga ve los recursos de todos los clubes; un club, solo los suyos; PROPIO, ninguno")
    void ambitoDelListado() {
        Mundo m = sembrar(0);
        UUID recursoA = sembrarRecurso(m.expedienteA(), m.resolucionA(), m.clubA(), "INTERPUESTO");
        UUID recursoB = sembrarRecurso(m.expedienteB(), m.resolucionB(), m.clubB(), "INTERPUESTO");

        iniciarSesion(perfilConRol("PRESIDENTE", "LIGA", null));
        assertThat(servicio.listar(null, 0, 100).contenido()).extracting(RecursoDto::id).contains(recursoA, recursoB);

        iniciarSesion(perfilConRol("DIRECTIVA_CLUB", "CLUB", m.clubA()));
        Pagina<RecursoDto> delClub = servicio.listar(null, 0, 100);
        assertThat(delClub.contenido()).extracting(RecursoDto::id).containsExactly(recursoA);
        assertThat(delClub.totalElementos()).isEqualTo(1);
        RecursoDto recurso = delClub.contenido().getFirst();
        assertThat(recurso.club().nombre()).isEqualTo("Club A " + m.clubA());
        assertThat(recurso.plazo().diasHabiles()).isEqualTo(3);
        assertThat(recurso.plazo().noOficial()).isTrue();

        iniciarSesion(perfilConRol("JUGADOR_TUTOR", "PROPIO", null));
        Pagina<RecursoDto> propio = servicio.listar(null, 0, 100);
        assertThat(propio.contenido()).isEmpty();
        assertThat(propio.totalElementos()).isZero();
    }

    @Test
    @DisplayName("UI-017: el filtro de estado se aplica en la página y en el total")
    void filtroDeEstado() {
        Mundo m = sembrar(0);
        UUID interpuesto = sembrarRecurso(m.expedienteA(), m.resolucionA(), m.clubA(), "INTERPUESTO");
        iniciarSesion(perfilConRol("DIRECTIVA_CLUB", "CLUB", m.clubA()));

        assertThat(servicio.listar(EstadoRecurso.INTERPUESTO, 0, 100).contenido()).extracting(RecursoDto::id)
                .containsExactly(interpuesto);
        Pagina<RecursoDto> resueltos = servicio.listar(EstadoRecurso.RESUELTO, 0, 100);
        assertThat(resueltos.contenido()).isEmpty();
        assertThat(resueltos.totalElementos()).isZero();
    }

    @Test
    @DisplayName("UI-017: el plazo del expediente sale de los parámetros y lista solo los clubes de la sesión")
    void plazoDelExpediente() {
        Mundo m = sembrar(0);
        iniciarSesion(perfilConRol("DIRECTIVA_CLUB", "CLUB", m.clubA()));

        PlazoRecursoExpedienteDto plazo = servicio.plazoDe(m.expedienteA());

        assertThat(plazo.resolucionId()).isEqualTo(m.resolucionA());
        assertThat(plazo.plazo().diasHabiles()).isEqualTo(3);
        assertThat(plazo.plazo().noOficial()).isTrue();
        assertThat(plazo.vencido()).isFalse();
        assertThat(plazo.diasHabilesRestantes()).isBetween(1, 3);
        assertThat(plazo.clubes()).extracting(ReferenciaDto::id).containsExactly(m.clubA());

        // El expediente del otro club no es de su ámbito: 404 como si no existiera (VAL-024).
        assertThatThrownBy(() -> servicio.plazoDe(m.expedienteB())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RF-067: con una resolución de hace un mes el plazo viene vencido y el recurso responde 409")
    void plazoVencido() {
        Mundo m = sembrar(30);
        iniciarSesion(perfilConRol("DIRECTIVA_CLUB", "CLUB", m.clubA()));

        PlazoRecursoExpedienteDto plazo = servicio.plazoDe(m.expedienteA());
        assertThat(plazo.vencido()).isTrue();
        assertThat(plazo.diasHabilesRestantes()).isZero();

        assertThatThrownBy(() -> servicio.interponer(m.expedienteA(), new InterponerRecursoRequest(null, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.codigo()).isEqualTo("RF-067");
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                });
        assertThat(estadoExpediente(m.expedienteA())).isEqualTo("RESUELTO");
    }

    @Test
    @DisplayName("RF-067, DEC-31: la Directiva interpone (EN_RECURSO) y el Presidente resuelve (CERRADO), con historial y auditoría")
    void interponerYResolver() {
        Mundo m = sembrar(0);
        iniciarSesion(perfilConRol("DIRECTIVA_CLUB", "CLUB", m.clubA()));

        RecursoDto interpuesto = servicio.interponer(m.expedienteA(), new InterponerRecursoRequest(null, MOTIVO));

        assertThat(interpuesto.estado()).isEqualTo(EstadoRecurso.INTERPUESTO);
        assertThat(interpuesto.club().id()).isEqualTo(m.clubA());
        assertThat(estadoExpediente(m.expedienteA())).isEqualTo("EN_RECURSO");
        assertThat(auditado("INTERPONER_RECURSO", interpuesto.id())).isEqualTo(1);
        // Un segundo recurso sobre el mismo expediente ya no procede.
        assertThatThrownBy(() -> servicio.interponer(m.expedienteA(), new InterponerRecursoRequest(null, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> assertThat(error.codigo()).isEqualTo("RF-067"));

        iniciarSesion(perfilConRol("PRESIDENTE", "LIGA", null));
        RecursoDto resuelto = servicio.resolver(interpuesto.id(), new ResolverRecursoRequest(FUNDAMENTOS));

        assertThat(resuelto.estado()).isEqualTo(EstadoRecurso.RESUELTO);
        assertThat(resuelto.resolucionFinalId()).isNotNull();
        assertThat(estadoExpediente(m.expedienteA())).isEqualTo("CERRADO");
        assertThat(jdbc.sql("SELECT instancia::text FROM siglim.resoluciones WHERE id = :id")
                .param("id", resuelto.resolucionFinalId()).query(String.class).single()).isEqualTo("RECURSO");
        assertThat(auditado("RESOLVER_RECURSO", interpuesto.id())).isEqualTo(1);
        // RN-021: cada transición queda en el historial con su motivo fijo.
        assertThat(jdbc.sql("""
                        SELECT estado_nuevo::text || ': ' || motivo FROM siglim.expediente_estado_historial
                         WHERE expediente_id = :id AND estado_nuevo IN ('EN_RECURSO', 'CERRADO')
                         ORDER BY cambiado_en, id
                        """).param("id", m.expedienteA()).query(String.class).list())
                .containsExactly("EN_RECURSO: " + RecursosService.MOTIVO_INTERPOSICION,
                        "CERRADO: " + RecursosService.MOTIVO_RESOLUCION);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private record Mundo(UUID clubA, UUID clubB, UUID expedienteA, UUID resolucionA, UUID expedienteB,
                         UUID resolucionB) {
    }

    /**
     * Siembra sin triggers la temporada con parámetros, dos clubes y un expediente {@code RESUELTO} por club, con
     * una resolución de primera instancia de hace {@code diasAtras} días que sanciona al club.
     */
    private Mundo sembrar(int diasAtras) {
        UUID[] id = new UUID[11];
        for (int i = 0; i < id.length; i++) {
            id[i] = UUID.randomUUID();
        }
        UUID resolutor = jdbc.sql("SELECT id FROM siglim.perfiles WHERE usuario_auth_id = :sub")
                .param("sub", SUB_ADMIN).query(UUID.class).single();
        String sufijo = id[0].toString().substring(0, 8);
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Recursos %1$s', DATE '2033-01-01');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo, plazo_recurso_dias_habiles, es_demo)
                  VALUES ('%1$s', 1, 'Parámetros de prueba de recursos', 3, true);
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES
                  ('%3$s', '%2$s', 'Club A %3$s'), ('%4$s', '%2$s', 'Club B %4$s');
                INSERT INTO siglim.articulos (id, liga_id, numero, descripcion, tipo_sancion, sujeto, efecto, monto_multa)
                  VALUES ('%5$s', '%2$s', 'B21-%11$s', 'Artículo de prueba de recursos', 'MULTA', 'CLUB',
                          'HACIA_ADELANTE', 500);
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado) VALUES
                  ('%6$s', '%2$s', '%1$s', 'EXP-B21A-%11$s', 'MANUAL', 'RESUELTO'),
                  ('%8$s', '%2$s', '%1$s', 'EXP-B21B-%11$s', 'MANUAL', 'RESUELTO');
                INSERT INTO siglim.resoluciones (id, expediente_id, articulo_id, fundamentos, resuelta_por, resuelta_en)
                  VALUES ('%7$s', '%6$s', '%5$s', 'Primera instancia A', '%10$s', now() - interval '%12$s days'),
                         ('%9$s', '%8$s', '%5$s', 'Primera instancia B', '%10$s', now() - interval '%12$s days');
                INSERT INTO siglim.sanciones (resolucion_id, tipo, sujeto, efecto, club_id, temporada_id, monto) VALUES
                  ('%7$s', 'MULTA', 'CLUB', 'HACIA_ADELANTE', '%3$s', '%1$s', 500),
                  ('%9$s', 'MULTA', 'CLUB', 'HACIA_ADELANTE', '%4$s', '%1$s', 500);
                SET session_replication_role = origin;
                """.formatted(id[0], LIGA, id[1], id[2], id[3], id[4], id[5], id[6], id[7], resolutor, sufijo,
                diasAtras));
        return new Mundo(id[1], id[2], id[4], id[5], id[6], id[7]);
    }

    /** Recurso sembrado sin el trigger, para probar solo el listado. */
    private UUID sembrarRecurso(UUID expediente, UUID resolucion, UUID club, String estado) {
        UUID recurso = UUID.randomUUID();
        UUID perfil = jdbc.sql("SELECT id FROM siglim.perfiles WHERE usuario_auth_id = :sub")
                .param("sub", SUB_ADMIN).query(UUID.class).single();
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.recursos (id, expediente_id, resolucion_id, club_id, motivo, interpuesto_por, estado)
                  VALUES ('%s', '%s', '%s', '%s', '%s', '%s', '%s');
                SET session_replication_role = origin;
                """.formatted(recurso, expediente, resolucion, club, MOTIVO, perfil, estado));
        return recurso;
    }

    private String estadoExpediente(UUID expediente) {
        return jdbc.sql("SELECT estado::text FROM siglim.expedientes WHERE id = :id").param("id", expediente)
                .query(String.class).single();
    }

    private int auditado(String accion, UUID recurso) {
        return jdbc.sql("""
                        SELECT count(*) FROM siglim.auditoria
                         WHERE accion = :accion AND entidad = 'recursos' AND entidad_id = :id AND modulo = 'M-09'
                        """).param("accion", accion).param("id", recurso.toString()).query(Integer.class).single();
    }

    private void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private UUID perfilConRol(String codigoRol, String ambito, UUID club) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("nombre", codigoRol + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx").query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, r.id, r.liga_id, CAST(:ambito AS siglim.ambito), :club
                          FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).param("ambito", ambito)
                .param("club", club, java.sql.Types.OTHER).update();
        return perfil;
    }
}
