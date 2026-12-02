package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.portal.EstadisticasJugadorPublicasDto;
import mx.tecnm.morelia.siglim.portal.PortalService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-17.1 contra PostgreSQL real: estadísticas de jugador desde las cédulas aprobadas, consulta interna con
 * su ámbito y consulta pública solo con consentimiento de difusión (RF-054, RF-145).
 *
 * <p>Un grupo con Halcones (club A) y Toros (club B). Partido 1 {@code FINALIZADO} con cédula
 * {@code APROBADA}: Ana (Halcones, titular) anota dos goles y ve una amarilla; Beto (suplente de Halcones)
 * entra por sustitución y anota un autogol; Ciro (suplente de Halcones) no entra; Dora (Toros, titular) ve
 * una roja. Partido 2 {@code EN_CURSO} con cédula {@code PENDIENTE_VALIDACION}: un gol de Ana que no cuenta.
 * Ana dio consentimiento con la finalidad DIFUSION; Dora, solo para el registro deportivo.
 *
 * <p>Refs: B-17.1, RF-054, RF-145, RNF-012, VAL-015, VAL-024, DEC-272, DEC-273
 */
class EstadisticasJugadorIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");

    @Autowired
    private EstadisticasJugadorService servicio;

    @Autowired
    private PortalService portal;

    private Mundo m;

    private record Mundo(UUID grupo, UUID grupoNoPublicado, UUID clubHalcones, UUID ana, UUID beto, UUID ciro,
                         UUID dora) {
    }

    @BeforeEach
    void preparar() {
        m = sembrar();
    }

    @AfterEach
    void cerrar() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-054 · DEC-272: la liga ve partidos, goles, autogoles y tarjetas de las cédulas aprobadas; el suplente que no entró no aparece")
    void calculaDesdeCedulasAprobadas() {
        iniciarSesion(perfilConRol("PRESIDENTE"));

        Pagina<EstadisticaJugadorDto> pagina = servicio.listar(m.grupo(), 0, 20);

        assertThat(pagina.totalElementos()).isEqualTo(3);
        assertThat(pagina.contenido()).extracting(EstadisticaJugadorDto::registroJugadorId)
                .containsExactly(m.ana(), m.beto(), m.dora());
        assertThat(pagina.contenido().get(0)).satisfies(ana -> {
            assertThat(ana.jugador()).startsWith("Ana ");
            assertThat(ana.equipo().nombre()).isEqualTo("Halcones");
            assertThat(ana.partidos()).isEqualTo(1);
            assertThat(ana.goles()).as("el gol de la cédula pendiente no cuenta").isEqualTo(2);
            assertThat(ana.tarjetasAmarillas()).isEqualTo(1);
            assertThat(ana.tarjetasRojas()).isZero();
        });
        assertThat(pagina.contenido().get(1)).satisfies(beto -> {
            assertThat(beto.partidos()).as("suplente que entró").isEqualTo(1);
            assertThat(beto.goles()).isZero();
            assertThat(beto.autogoles()).isEqualTo(1);
        });
        assertThat(pagina.contenido().get(2)).satisfies(dora -> {
            assertThat(dora.equipo().nombre()).isEqualTo("Toros");
            assertThat(dora.tarjetasRojas()).isEqualTo(1);
        });
        assertThat(pagina.contenido()).extracting(EstadisticaJugadorDto::registroJugadorId).doesNotContain(m.ciro());
    }

    @Test
    @DisplayName("Convenciones §4: la página y el tamaño acotan la lista con el total de la misma condición")
    void pagina() {
        iniciarSesion(perfilConRol("PRESIDENTE"));

        Pagina<EstadisticaJugadorDto> segunda = servicio.listar(m.grupo(), 1, 2);

        assertThat(segunda.contenido()).extracting(EstadisticaJugadorDto::registroJugadorId).containsExactly(m.dora());
        assertThat(segunda.totalElementos()).isEqualTo(3);
        assertThat(segunda.totalPaginas()).isEqualTo(2);
    }

    @Test
    @DisplayName("ADR-0007 · RNF-012: la directiva solo ve a los jugadores alineados con los equipos de su club")
    void ambitoClub() {
        iniciarSesion(perfilDeClub(m.clubHalcones()));

        Pagina<EstadisticaJugadorDto> pagina = servicio.listar(m.grupo(), 0, 20);

        assertThat(pagina.contenido()).extracting(EstadisticaJugadorDto::registroJugadorId)
                .containsExactly(m.ana(), m.beto());
        assertThat(pagina.totalElementos()).isEqualTo(2);
    }

    @Test
    @DisplayName("VAL-015 · VAL-024: sin partidos.partido:CONSULTAR responde 403; un grupo inexistente, 404; el tamaño inválido, 400 antes que todo")
    void errores() {
        iniciarSesion(perfilConRol("TESORERO"));
        assertThatThrownBy(() -> servicio.listar(m.grupo(), 0, 0)).isInstanceOf(ReglaNegocioException.class)
                .satisfies(e -> assertThat(((ReglaNegocioException) e).codigo()).isEqualTo("VALIDACION"));
        assertThatThrownBy(() -> servicio.listar(m.grupo(), 0, 20)).isInstanceOf(ReglaNegocioException.class)
                .satisfies(e -> assertThat(((ReglaNegocioException) e).codigo()).isEqualTo("VAL-015"));

        iniciarSesion(perfilConRol("PRESIDENTE"));
        assertThatThrownBy(() -> servicio.listar(UUID.randomUUID(), 0, 20))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RF-145 · DEC-273: el portal solo publica a quien dio consentimiento de difusión, con nombre y primer apellido")
    void publicoConConsentimiento() {
        SecurityContextHolder.clearContext();

        EstadisticasJugadorPublicasDto publicas = portal.estadisticasJugador(m.grupo());

        assertThat(publicas.grupo().id()).isEqualTo(m.grupo());
        assertThat(publicas.jugadores()).singleElement().satisfies(ana -> {
            assertThat(ana.jugador()).isEqualTo("Ana Halcón");
            assertThat(ana.equipo().nombre()).isEqualTo("Halcones");
            assertThat(ana.partidos()).isEqualTo(1);
            assertThat(ana.goles()).isEqualTo(2);
            assertThat(ana.tarjetasAmarillas()).isEqualTo(1);
        });
    }

    @Test
    @DisplayName("VAL-024: un grupo de una temporada sin publicar responde 404 en el portal")
    void publicoSinPublicar() {
        SecurityContextHolder.clearContext();

        assertThatThrownBy(() -> portal.estadisticasJugador(m.grupoNoPublicado()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> portal.estadisticasJugador(UUID.randomUUID()))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    /** El mundo de la prueba, sembrado como dueño del esquema y sin triggers para fijar los estados. */
    private Mundo sembrar() {
        UUID temporada = UUID.randomUUID();
        UUID temporadaConfiguracion = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID ctConfiguracion = UUID.randomUUID();
        UUID grupo = UUID.randomUUID();
        UUID grupoNoPublicado = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID jornada = UUID.randomUUID();
        UUID clubA = UUID.randomUUID();
        UUID clubB = UUID.randomUUID();
        UUID halcones = UUID.randomUUID();
        UUID toros = UUID.randomUUID();
        UUID[] personas = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        UUID[] registros = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        UUID[] alineaciones = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        UUID partido1 = UUID.randomUUID();
        UUID partido2 = UUID.randomUUID();
        UUID cedula1 = UUID.randomUUID();
        UUID cedula2 = UUID.randomUUID();
        UUID alineacionPendiente = UUID.randomUUID();
        UUID capturista = perfil("Capturista");
        UUID arbitro = perfil("Árbitro");

        StringBuilder sql = new StringBuilder("SET session_replication_role = replica;\n");
        sql.append("""
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado) VALUES
                  ('%1$s', '%2$s', 'Estadísticas %1$s', DATE '2032-01-01', 'CERRADA'),
                  ('%3$s', '%2$s', 'Estadísticas sin publicar %3$s', DATE '2033-01-01', 'CONFIGURACION');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%4$s', '%2$s', 'Categoría estadísticas %4$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
                  ('%5$s', '%1$s', '%4$s', '{7}'), ('%6$s', '%3$s', '%4$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES
                  ('%7$s', '%5$s', 'A'), ('%8$s', '%6$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%9$s', '%2$s', 'Cancha estadísticas %9$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion) VALUES ('%10$s', '%7$s', 1, 'PUBLICADO');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES
                  ('%11$s', '%2$s', 'Club Halcones %11$s'), ('%12$s', '%2$s', 'Club Toros %12$s');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES
                  ('%13$s', '%11$s', '%7$s', 'Halcones'), ('%14$s', '%12$s', '%7$s', 'Toros');
                """.formatted(temporada, LIGA, temporadaConfiguracion, categoria, ct, ctConfiguracion, grupo,
                grupoNoPublicado, cancha, jornada, clubA, clubB, halcones, toros));
        String[][] jugadores = {{"Ana", "Halcón"}, {"Beto", "Halcón"}, {"Ciro", "Halcón"}, {"Dora", "Toro"}};
        UUID[] equipos = {halcones, halcones, halcones, toros};
        for (int i = 0; i < personas.length; i++) {
            sql.append("""
                    INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                    VALUES ('%1$s', '%2$s', '%3$s', '%4$s', 'Prueba', DATE '1995-05-05');
                    INSERT INTO siglim.registros_jugador (id, persona_id, equipo_id, temporada_id, estado, alta_en)
                    VALUES ('%5$s', '%1$s', '%6$s', '%7$s', 'ACTIVO', DATE '2032-01-02');
                    """.formatted(personas[i], curp(), jugadores[i][0], jugadores[i][1], registros[i], equipos[i],
                    temporada));
        }
        sql.append("""
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio, fin_bloque, estado)
                VALUES ('%1$s', '%2$s', '%3$s', '%4$s', '%5$s', '2032-02-01 09:00-06', '2032-02-01 11:00-06', 'FINALIZADO'),
                       ('%6$s', '%2$s', '%4$s', '%3$s', '%5$s', '2032-02-08 09:00-06', '2032-02-08 11:00-06', 'EN_CURSO');
                INSERT INTO siglim.cedulas (id, partido_id, estado, capturista_id, goles_local, goles_visitante, aprobada_por, aprobada_en)
                VALUES ('%7$s', '%1$s', 'APROBADA', '%9$s', 2, 1, '%10$s', now()),
                       ('%8$s', '%6$s', 'PENDIENTE_VALIDACION', '%9$s', 0, 1, NULL, NULL);
                """.formatted(partido1, jornada, halcones, toros, cancha, partido2, cedula1, cedula2, capturista,
                arbitro));
        // Partido 1: Ana titular, Beto y Ciro suplentes, Dora titular.
        boolean[] titulares = {true, false, false, true};
        for (int i = 0; i < alineaciones.length; i++) {
            sql.append("""
                    INSERT INTO siglim.alineaciones (id, cedula_id, registro_jugador_id, equipo_id, titular)
                    VALUES ('%s', '%s', '%s', '%s', %s);
                    """.formatted(alineaciones[i], cedula1, registros[i], equipos[i], titulares[i]));
        }
        sql.append("""
                INSERT INTO siglim.eventos_cedula (cedula_id, tipo, minuto, equipo_id, alineacion_id, alineacion_entra_id) VALUES
                  ('%1$s', 'GOL', 10, '%2$s', '%3$s', NULL),
                  ('%1$s', 'GOL', 40, '%2$s', '%3$s', NULL),
                  ('%1$s', 'TARJETA_AMARILLA', 50, '%2$s', '%3$s', NULL),
                  ('%1$s', 'SUSTITUCION', 60, '%2$s', '%3$s', '%4$s'),
                  ('%1$s', 'AUTOGOL', 70, '%2$s', '%4$s', NULL),
                  ('%1$s', 'TARJETA_ROJA', 80, '%5$s', '%6$s', NULL);
                INSERT INTO siglim.alineaciones (id, cedula_id, registro_jugador_id, equipo_id, titular)
                VALUES ('%7$s', '%8$s', '%9$s', '%2$s', true);
                INSERT INTO siglim.eventos_cedula (cedula_id, tipo, minuto, equipo_id, alineacion_id)
                VALUES ('%8$s', 'GOL', 15, '%2$s', '%7$s');
                """.formatted(cedula1, halcones, alineaciones[0], alineaciones[1], toros, alineaciones[3],
                alineacionPendiente, cedula2, registros[0]));
        // Consentimientos: Ana con DIFUSION; Dora solo para el registro deportivo.
        sql.append("""
                INSERT INTO siglim.consentimientos (persona_id, otorgado_por_id, aviso_id, finalidades)
                SELECT p.persona, p.persona, a.id, p.finalidades
                  FROM siglim.avisos_privacidad a,
                       (VALUES ('%1$s'::uuid, ARRAY['REGISTRO_DEPORTIVO', 'DIFUSION']),
                               ('%2$s'::uuid, ARRAY['REGISTRO_DEPORTIVO'])) AS p (persona, finalidades)
                 WHERE a.liga_id = '%3$s' AND a.tipo = 'SIMPLIFICADO' AND a.version = 'v1';
                SET session_replication_role = origin;
                """.formatted(personas[0], personas[3], LIGA));
        psql("-c", sql.toString());
        return new Mundo(grupo, grupoNoPublicado, clubA, registros[0], registros[1], registros[2], registros[3]);
    }

    private static String curp() {
        ThreadLocalRandom azar = ThreadLocalRandom.current();
        return "XEXB" + String.format("%06d", azar.nextInt(1_000_000)) + "HMNXXX" + String.format("%02d", azar.nextInt(100));
    }

    private void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private UUID perfil(String nombre) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        return jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("nombre", nombre + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx").query(UUID.class).single();
    }

    private UUID perfilConRol(String codigoRol) {
        UUID perfil = perfil(codigoRol);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }

    private UUID perfilDeClub(UUID club) {
        UUID perfil = perfil("DIRECTIVA_CLUB");
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, r.id, r.liga_id, 'CLUB', :club FROM siglim.roles r WHERE r.codigo = 'DIRECTIVA_CLUB'
                        """)
                .param("perfil", perfil).param("club", club).update();
        return perfil;
    }
}
