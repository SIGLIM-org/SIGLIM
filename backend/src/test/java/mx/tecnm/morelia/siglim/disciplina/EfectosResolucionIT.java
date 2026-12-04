package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest.SancionRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-22.1 contra PostgreSQL real: al resolver un expediente se aplican en la misma transacción la baja del equipo,
 * sus partidos restantes por default al rival y la sanción retroactiva de un jugador, cada uno auditado; si un
 * efecto falla, nada se guarda.
 *
 * <p>Escenario (grupo A, parámetros 3/1/0 y default 3-0): jornada 1 con P1 Halcones 2-1 Toros y P2 Pumas 3-0
 * Halcones, ambos con cédula aprobada en la que Halcones alineó a la persona X; jornada 2 con P3 Halcones vs
 * Toros {@code PROGRAMADO} y P4 Pumas vs Halcones {@code SUSPENDIDO}.
 *
 * <p>Refs: B-22.1, RF-130, RF-131, RF-132, RF-052, RF-051, RF-093, RN-022, RN-024, RNF-004, DEC-32, DEC-302
 */
class EfectosResolucionIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String FUNDAMENTOS = "Hechos acreditados con el informe arbitral y la cédula.";

    @Autowired
    private ExpedientesService servicio;

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("RF-130 · RF-132: la baja del equipo lo da de baja y otorga sus partidos pendientes al rival, que cierran la jornada")
    void bajaYRestantes() {
        Mundo m = sembrar(true);
        UUID articulo = articulo("BAJA", "EQUIPO", "HACIA_ADELANTE", true);
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, null, m.halcones(), null, null, null, null, null, null))));

        assertThat(texto("SELECT estado || ':' || motivo_baja FROM siglim.equipos WHERE id = :id", m.halcones()))
                .isEqualTo("BAJA:Baja por la resolución del expediente " + m.folio());
        assertThat(texto("SELECT estado::text FROM siglim.equipos WHERE id = :id", m.toros())).isEqualTo("ACTIVO");
        assertThat(vigente(m.p3())).isEqualTo("FINALIZADO 0-3 default RESOLUCION v1");
        assertThat(vigente(m.p4())).isEqualTo("FINALIZADO 3-0 default RESOLUCION v1");
        assertThat(vigente(m.p1())).as("lo jugado no cambia").isEqualTo("FINALIZADO 2-1 cedula CEDULA v1");
        assertThat(jdbc.sql("""
                        SELECT estado_anterior || '>' || estado_nuevo FROM siglim.partido_estado_historial
                         WHERE partido_id IN (:p3, :p4) ORDER BY estado_anterior
                        """).param("p3", m.p3()).param("p4", m.p4()).query(String.class).list())
                .as("la transición queda en el historial con su motivo (RN-021)")
                .containsExactly("PROGRAMADO>FINALIZADO", "SUSPENDIDO>FINALIZADO");
        assertThat(puntos(m)).containsExactly("Pumas:6", "Toros:3", "Halcones:3");
        assertThat(cuenta("SELECT count(*) FROM siglim.tabla_historial WHERE jornada_id = :id", m.jornada2()))
                .as("el último pendiente cerró la jornada 2 (B-16.1)").isEqualTo(1);
        assertThat(acciones(m)).contains("DAR_BAJA_EQUIPO", "OTORGAR_DEFAULT_RESTANTE", "OTORGAR_DEFAULT_RESTANTE",
                "GUARDAR_TABLA_HISTORIAL", "RESOLVER_EXPEDIENTE");
        assertThat(texto("""
                        SELECT detalle -> 'efectos' ->> 'partidosOtorgadosPorDefault' FROM siglim.auditoria
                         WHERE accion = 'RESOLVER_EXPEDIENTE' AND entidad_id = :id
                        """, m.expediente().toString())).contains(m.p3().toString(), m.p4().toString());
    }

    @Test
    @DisplayName("DEC-32: si el artículo no otorga los restantes, el equipo queda de baja y sus partidos pendientes no cambian")
    void bajaSinRestantes() {
        Mundo m = sembrar(true);
        UUID articulo = articulo("BAJA", "EQUIPO", "HACIA_ADELANTE", false);
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, null, m.halcones(), null, null, null, null, null, null))));

        assertThat(texto("SELECT estado::text FROM siglim.equipos WHERE id = :id", m.halcones())).isEqualTo("BAJA");
        assertThat(vigente(m.p3())).isEqualTo("PROGRAMADO sin resultado");
        assertThat(vigente(m.p4())).isEqualTo("SUSPENDIDO sin resultado");
    }

    @Test
    @DisplayName("RF-131: con efecto retroactivo, Halcones pierde por default el partido que ganó con la persona; el que ya perdió se conserva")
    void retroactiva() {
        Mundo m = sembrar(true);
        UUID articulo = articulo("SUSPENSION_PARTIDOS", "JUGADOR", "RETROACTIVO", true);
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));
        assertThat(puntos(m)).as("antes").containsExactly("Pumas:3", "Halcones:3", "Toros:0");

        servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS, false,
                List.of(new SancionRequest(null, null, m.persona(), null, null, null, null, null, null, null))));

        assertThat(vigente(m.p1())).isEqualTo("FINALIZADO 0-3 default RESOLUCION v2");
        assertThat(cuenta("SELECT count(*) FROM siglim.resultados WHERE partido_id = :id", m.p1()))
                .as("la versión de la cédula se conserva (RN-024)").isEqualTo(2);
        assertThat(vigente(m.p2())).as("ya la había perdido").isEqualTo("FINALIZADO 3-0 cedula CEDULA v1");
        assertThat(vigente(m.p3())).as("lo pendiente no cambia").isEqualTo("PROGRAMADO sin resultado");
        assertThat(puntos(m)).as("la tabla cuenta la vigente (RN-022)").containsExactly("Pumas:3", "Toros:3",
                "Halcones:0");
        assertThat(acciones(m)).containsOnlyOnce("APLICAR_SANCION_RETROACTIVA");
        assertThat(texto("SELECT estado::text FROM siglim.equipos WHERE id = :id", m.halcones())).isEqualTo("ACTIVO");
    }

    @Test
    @DisplayName("RNF-004: sin parámetros vigentes no hay marcador por default: 409 RF-100 y la resolución completa se revierte")
    void sinParametrosSeRevierte() {
        Mundo m = sembrar(false);
        UUID articulo = articulo("BAJA", "EQUIPO", "HACIA_ADELANTE", true);
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));

        assertThatThrownBy(() -> servicio.resolver(m.expediente(), new ResolverExpedienteRequest(articulo, FUNDAMENTOS,
                false, List.of(new SancionRequest(null, null, null, m.halcones(), null, null, null, null, null,
                        null)))))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-100");
                });

        assertThat(texto("SELECT estado::text FROM siglim.expedientes WHERE id = :id", m.expediente()))
                .isEqualTo("EN_REVISION");
        assertThat(texto("SELECT estado::text FROM siglim.equipos WHERE id = :id", m.halcones())).isEqualTo("ACTIVO");
        assertThat(cuenta("SELECT count(*) FROM siglim.resoluciones WHERE expediente_id = :id", m.expediente()))
                .isZero();
        assertThat(vigente(m.p3())).isEqualTo("PROGRAMADO sin resultado");
        assertThat(acciones(m)).isEmpty();
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private record Mundo(UUID temporada, UUID grupo, UUID jornada2, UUID halcones, UUID toros, UUID pumas,
                         UUID persona, UUID p1, UUID p2, UUID p3, UUID p4, UUID expediente, String folio) {
    }

    /** Siembra sin triggers el escenario de la clase; {@code conParametros} decide si hay marcador por default. */
    private Mundo sembrar(boolean conParametros) {
        UUID[] id = new UUID[22];
        for (int i = 0; i < id.length; i++) {
            id[i] = UUID.randomUUID();
        }
        UUID capturista = perfil("CAPTURISTA");
        UUID arbitro = perfil("ARBITRO");
        String folio = "EXP-B22-" + id[0].toString().substring(0, 8);
        String curp = "XEXB" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000)) + "HMNXXX"
                + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio) VALUES
                  ('%1$s', '%2$s', 'Efectos %1$s', DATE '2032-01-01');
                %22$s
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%3$s', '%2$s', 'Categoría efectos %3$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%4$s', '%1$s', '%3$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%5$s', '%4$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%6$s', '%2$s', 'Cancha efectos %6$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion) VALUES
                  ('%7$s', '%5$s', 1, 'PUBLICADO'), ('%8$s', '%5$s', 2, 'PUBLICADO');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%9$s', '%2$s', 'Club efectos %9$s');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES
                  ('%10$s', '%9$s', '%5$s', 'Halcones'), ('%11$s', '%9$s', '%5$s', 'Toros'),
                  ('%12$s', '%9$s', '%5$s', 'Pumas');
                INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                  VALUES ('%13$s', '%23$s', 'Persona', 'Sancionada', 'Prueba', DATE '1998-01-01');
                INSERT INTO siglim.registros_jugador (id, persona_id, equipo_id, temporada_id, estado, alta_en)
                  VALUES ('%14$s', '%13$s', '%10$s', '%1$s', 'ACTIVO', DATE '2032-01-02');
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado) VALUES
                  ('%15$s', '%7$s', '%10$s', '%11$s', '%6$s', '2032-02-01 09:00-06', '2032-02-01 11:00-06', 'FINALIZADO'),
                  ('%16$s', '%7$s', '%12$s', '%10$s', '%6$s', '2032-02-01 12:00-06', '2032-02-01 14:00-06', 'FINALIZADO'),
                  ('%17$s', '%8$s', '%10$s', '%11$s', '%6$s', '2032-02-08 09:00-06', '2032-02-08 11:00-06', 'PROGRAMADO'),
                  ('%18$s', '%8$s', '%12$s', '%10$s', '%6$s', '2032-02-08 12:00-06', '2032-02-08 14:00-06', 'SUSPENDIDO');
                INSERT INTO siglim.cedulas (id, partido_id, estado, capturista_id, aprobada_por, aprobada_en) VALUES
                  ('%19$s', '%15$s', 'APROBADA', '%24$s', '%26$s', now()),
                  ('%20$s', '%16$s', 'APROBADA', '%24$s', '%26$s', now());
                INSERT INTO siglim.alineaciones (cedula_id, registro_jugador_id, equipo_id) VALUES
                  ('%19$s', '%14$s', '%10$s'), ('%20$s', '%14$s', '%10$s');
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen, cedula_id, motivo)
                VALUES ('%15$s', 1, 2, 1, 'CEDULA', '%19$s', 'Cédula aprobada por el árbitro'),
                       ('%16$s', 1, 3, 0, 'CEDULA', '%20$s', 'Cédula aprobada por el árbitro');
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado) VALUES
                  ('%21$s', '%2$s', '%1$s', '%25$s', 'MANUAL', 'EN_REVISION');
                SET session_replication_role = origin;
                """.formatted(id[0], LIGA, id[1], id[2], id[3], id[4], id[5], id[6], id[7], id[8], id[9], id[10],
                id[11], id[12], id[13], id[14], id[15], id[16], id[17], id[18], id[19],
                conParametros ? "INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES ('"
                        + id[0] + "', 1, 'Parámetros de prueba de efectos');" : "",
                curp, capturista, folio, arbitro));
        return new Mundo(id[0], id[3], id[6], id[8], id[9], id[10], id[11], id[13], id[14], id[15], id[16], id[19],
                folio);
    }

    private UUID articulo(String tipo, String sujeto, String efecto, boolean otorgaRestantes) {
        return jdbc.sql("""
                        INSERT INTO siglim.articulos (liga_id, numero, descripcion, tipo_sancion, sujeto, efecto,
                                                      partidos_suspension, otorga_default_restantes)
                        VALUES (:liga, :numero, 'Artículo de prueba de efectos', CAST(:tipo AS siglim.tipo_sancion),
                                CAST(:sujeto AS siglim.sujeto_sancion), CAST(:efecto AS siglim.efecto_sancion),
                                :partidos, :otorga)
                        RETURNING id
                        """)
                .param("liga", LIGA).param("numero", "B22-" + ThreadLocalRandom.current().nextInt(1_000_000))
                .param("tipo", tipo).param("sujeto", sujeto).param("efecto", efecto)
                .param("partidos", "SUSPENSION_PARTIDOS".equals(tipo) ? 2 : null).param("otorga", otorgaRestantes)
                .query(UUID.class).single();
    }

    /** Estado del partido y su resultado vigente: «FINALIZADO 0-3 default RESOLUCION v1». */
    private String vigente(UUID partido) {
        return jdbc.sql("""
                        SELECT p.estado || ' ' || coalesce(r.goles_local || '-' || r.goles_visitante || ' '
                               || CASE WHEN r.por_default THEN 'default' ELSE 'cedula' END || ' ' || r.origen
                               || ' v' || r.version, 'sin resultado')
                          FROM siglim.partidos p
                          LEFT JOIN siglim.resultados r ON r.partido_id = p.id AND r.vigente
                         WHERE p.id = :id
                        """).param("id", partido).query(String.class).single();
    }

    private List<String> puntos(Mundo m) {
        return jdbc.sql("""
                        SELECT e.nombre || ':' || t.puntos
                          FROM siglim.calcular_tabla(:g) t JOIN siglim.equipos e ON e.id = t.equipo_id
                         ORDER BY t.posicion, e.nombre
                        """).param("g", m.grupo()).query(String.class).list();
    }

    /** Acciones auditadas del escenario: las que nombran algo del mundo en su entidad o en su detalle. */
    private List<String> acciones(Mundo m) {
        return jdbc.sql("""
                        SELECT accion FROM siglim.auditoria
                         WHERE entidad_id IN (:ids) OR detalle ->> 'folio' = :folio
                            OR detalle ->> 'grupoId' = :grupo
                         ORDER BY ocurrido_en, accion
                        """)
                .param("ids", List.of(m.halcones().toString(), m.p1().toString(), m.p2().toString(),
                        m.p3().toString(), m.p4().toString(), m.expediente().toString(), m.jornada2().toString()))
                .param("folio", m.folio()).param("grupo", m.grupo().toString())
                .query(String.class).list();
    }

    private String texto(String sql, Object id) {
        return jdbc.sql(sql).param("id", id).query(String.class).single();
    }

    private int cuenta(String sql, UUID id) {
        return jdbc.sql(sql).param("id", id).query(Integer.class).single();
    }

    private void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600)).build();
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
                        """).param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }
}
