package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ClasificadoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.LlaveDto;
import mx.tecnm.morelia.siglim.partidos.RegistrarSorteoRequest;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-25.1 contra PostgreSQL real: cada prueba siembra, sin triggers, un grupo propio con todos contra
 * todos y resultados oficiales vigentes, como {@code TablaPosicionesIT}. Comprueba lo que queda
 * guardado (fase, clasificación, llaves enlazadas y auditoría), el orden de los {@code 409}, el sorteo
 * que destraba un empate en el corte y el permiso del Programador.
 *
 * <p>Refs: B-25.1, RF-076, RF-077, RF-078, RF-093, VAL-011, VAL-015, DEC-291 a DEC-295
 */
class LiguillaIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String MOTIVO = "Sorteo con moneda ante los delegados de los clubes";

    @Autowired
    private LiguillaService servicio;

    @Autowired
    private TablaPosicionesService tablas;

    @Test
    @DisplayName("DEC-291: con 5 equipos y 4 clasificados genera 1.º-4.º y 2.º-3.º, la final enlazada y la auditoría")
    void generaLaLiguilla() {
        Mundo m = sembrar(5, 4, "PARTIDO_UNICO", Desenlace.ESCALONADO, false);
        UUID programador = iniciarSesion(perfilConRol("PROGRAMADOR"));

        LiguillaDto previa = servicio.consultar(m.grupo());
        assertThat(previa.fase()).isNull();
        assertThat(previa.bloqueos()).isEmpty();
        assertThat(previa.clasificados()).extracting(c -> c.equipo().id())
                .containsExactlyElementsOf(m.equipos().subList(0, 4));

        LiguillaDto liguilla = servicio.generar(m.grupo());

        assertThat(liguilla.fase().estado()).isEqualTo("EN_JUEGO");
        assertThat(liguilla.fase().parametrosVersion()).as("la versión vigente, no la 1").isEqualTo(2);
        assertThat(liguilla.fase().configuradaPor().id()).isEqualTo(programador);
        assertThat(liguilla.parametros().clasificados()).isEqualTo(4);
        assertThat(liguilla.rondas()).isEqualTo(2);
        assertThat(liguilla.bloqueos()).isEmpty();
        assertThat(liguilla.clasificados()).extracting(ClasificadoDto::siembra, ClasificadoDto::posicionTabla,
                        c -> c.equipo().id(), ClasificadoDto::puntos)
                .containsExactly(
                        tuple(1, 1, m.equipos().get(0), 12),
                        tuple(2, 2, m.equipos().get(1), 9),
                        tuple(3, 3, m.equipos().get(2), 6),
                        tuple(4, 4, m.equipos().get(3), 3));
        assertThat(liguilla.llaves()).hasSize(3);
        LlaveDto unoContraCuatro = liguilla.llaves().get(0);
        LlaveDto dosContraTres = liguilla.llaves().get(1);
        LlaveDto laFinal = liguilla.llaves().get(2);
        assertThat(unoContraCuatro.ronda() + ":" + unoContraCuatro.orden()).isEqualTo("1:1");
        assertThat(unoContraCuatro.equipoA().id()).as("el mejor sembrado es A y local").isEqualTo(m.equipos().get(0));
        assertThat(unoContraCuatro.equipoB().id()).isEqualTo(m.equipos().get(3));
        assertThat(dosContraTres.equipoA().id()).isEqualTo(m.equipos().get(1));
        assertThat(dosContraTres.equipoB().id()).isEqualTo(m.equipos().get(2));
        assertThat(laFinal.ronda() + ":" + laFinal.orden()).isEqualTo("2:1");
        assertThat(laFinal.equipoA()).isNull();
        assertThat(laFinal.equipoB()).isNull();
        assertThat(laFinal.siguienteLlaveId()).isNull();
        assertThat(unoContraCuatro.siguienteLlaveId()).isEqualTo(laFinal.id());
        assertThat(dosContraTres.siguienteLlaveId()).isEqualTo(laFinal.id());

        UUID fase = liguilla.fase().id();
        assertThat(jdbc.sql("SELECT parametros_id FROM siglim.fases WHERE id = :f").param("f", fase)
                .query(UUID.class).single()).isEqualTo(m.parametrosVigentes());
        assertThat(jdbc.sql("SELECT siembra || ':' || equipo_id FROM siglim.clasificados_fase WHERE fase_id = :f "
                        + "ORDER BY siembra").param("f", fase).query(String.class).list())
                .containsExactly("1:" + m.equipos().get(0), "2:" + m.equipos().get(1), "3:" + m.equipos().get(2),
                        "4:" + m.equipos().get(3));
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.llaves WHERE fase_id = :f AND ganador_id IS NULL")
                .param("f", fase).query(Integer.class).single()).isEqualTo(3);
        Map<String, Object> auditoria = jdbc.sql("""
                        SELECT perfil_id, motivo, detalle->>'grupoId' AS grupo,
                               (detalle->>'versionParametros')::int AS version, detalle->'clasificados' AS clasificados
                          FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'GENERAR_LIGUILLA' AND entidad = 'fases'
                           AND entidad_id = :f
                        """).param("f", fase.toString()).query().singleRow();
        assertThat(auditoria.get("perfil_id")).isEqualTo(programador);
        assertThat(auditoria.get("motivo")).isNull();
        assertThat(auditoria.get("grupo")).isEqualTo(m.grupo().toString());
        assertThat(auditoria.get("version")).isEqualTo(2);
        assertThat(auditoria.get("clasificados").toString()).contains(m.equipos().get(0).toString())
                .doesNotContain(m.equipos().get(4).toString());

        assertThat(servicio.consultar(m.grupo())).as("el GET devuelve lo guardado").isEqualTo(liguilla);
        assertThatThrownBy(() -> servicio.generar(m.grupo())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-076");
                });
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.fases WHERE grupo_id = :g").param("g", m.grupo())
                .query(Integer.class).single()).as("no se regenera").isEqualTo(1);
    }

    @Test
    @DisplayName("RF-077: con un partido regular PROGRAMADO responde 409 con pendientes = 1 y no guarda nada")
    void faseRegularSinTerminar() {
        Mundo m = sembrar(5, 4, "PARTIDO_UNICO", Desenlace.ESCALONADO, true);
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        assertThatThrownBy(() -> servicio.generar(m.grupo())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.codigo()).isEqualTo("RF-077");
                    assertThat(error.propiedades()).containsEntry("pendientes", 1);
                });
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.fases WHERE grupo_id = :g").param("g", m.grupo())
                .query(Integer.class).single()).isZero();
        assertThat(servicio.consultar(m.grupo()).bloqueos()).extracting(LiguillaDto.BloqueoDto::codigo)
                .containsExactly("RF-077");
    }

    @Test
    @DisplayName("VAL-011: un triple empate en el corte bloquea; tras el sorteo del Presidente se genera con su orden")
    void empateEnElCorteYSorteo() {
        Mundo m = sembrar(4, 4, "PARTIDO_UNICO", Desenlace.TRIPLE_EMPATE, false);
        UUID programador = perfilConRol("PROGRAMADOR");
        iniciarSesion(programador);

        assertThatThrownBy(() -> servicio.generar(m.grupo())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.codigo()).isEqualTo("VAL-011");
                    assertThat(error.propiedades()).containsKey("empatesPendientes");
                });
        assertThat(servicio.consultar(m.grupo()).clasificados()).as("sin vista previa con el empate").isEmpty();

        iniciarSesion(perfilConRol("PRESIDENTE"));
        List<UUID> orden = List.of(m.equipos().get(2), m.equipos().get(0), m.equipos().get(1));
        tablas.registrarSorteo(m.grupo(), new RegistrarSorteoRequest(orden, MOTIVO));

        iniciarSesion(programador);
        LiguillaDto liguilla = servicio.generar(m.grupo());

        assertThat(liguilla.clasificados()).extracting(c -> c.equipo().id())
                .containsExactly(orden.get(0), orden.get(1), orden.get(2), m.equipos().get(3));
        assertThat(liguilla.llaves().getFirst().equipoA().id()).isEqualTo(orden.get(0));
        assertThat(liguilla.llaves().getFirst().equipoB().id()).isEqualTo(m.equipos().get(3));
    }

    @Test
    @DisplayName("DEC-294: con formato IDA_Y_VUELTA responde 409 RF-076")
    void idaYVuelta() {
        Mundo m = sembrar(5, 4, "IDA_Y_VUELTA", Desenlace.ESCALONADO, false);
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        assertThatThrownBy(() -> servicio.generar(m.grupo())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> assertThat(error.codigo()).isEqualTo("RF-076"));
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.fases WHERE grupo_id = :g").param("g", m.grupo())
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("VAL-015: el Presidente consulta la liguilla pero no la genera (403)")
    void sinPermiso() {
        Mundo m = sembrar(5, 4, "PARTIDO_UNICO", Desenlace.ESCALONADO, false);
        iniciarSesion(perfilConRol("PRESIDENTE"));

        assertThat(servicio.consultar(m.grupo()).clasificados()).hasSize(4);
        assertThatThrownBy(() -> servicio.generar(m.grupo())).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(error.codigo()).isEqualTo("VAL-015");
                });
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.fases WHERE grupo_id = :g").param("g", m.grupo())
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("DEC-291: siglim_app inserta y lee clasificados_fase, pero no la actualiza ni la borra")
    void privilegiosDeLaTabla() {
        Map<String, Object> privilegios = jdbc.sql("""
                        SELECT has_table_privilege('siglim_app', 'siglim.clasificados_fase', 'SELECT') AS leer,
                               has_table_privilege('siglim_app', 'siglim.clasificados_fase', 'INSERT') AS insertar,
                               has_table_privilege('siglim_app', 'siglim.clasificados_fase', 'UPDATE') AS actualizar,
                               has_table_privilege('siglim_app', 'siglim.clasificados_fase', 'DELETE') AS borrar,
                               (SELECT relrowsecurity FROM pg_class WHERE oid = 'siglim.clasificados_fase'::regclass)
                                 AS rls
                        """).query().singleRow();
        assertThat(privilegios).containsEntry("leer", true).containsEntry("insertar", true)
                .containsEntry("actualizar", false).containsEntry("borrar", false).containsEntry("rls", true);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    /** Cómo terminan los partidos de todos contra todos. */
    enum Desenlace {
        /** El equipo de menor índice gana 1-0: puntos 3·(n−1), 3·(n−2)… sin empates. */
        ESCALONADO,
        /**
         * Los tres primeros forman un ciclo 1-0 (0 vence a 1, 1 a 2 y 2 a 0) y le ganan 1-0 al cuarto:
         * los tres quedan iguales en todo y comparten la posición 1, como en {@code prueba_tabla.sql}.
         */
        TRIPLE_EMPATE
    }

    /**
     * @param equipos           equipos en orden de lugar esperado
     * @param parametrosVigentes id de la versión 2 de los parámetros, la vigente
     */
    record Mundo(UUID grupo, List<UUID> equipos, UUID parametrosVigentes) {
    }

    /**
     * Temporada {@code ACTIVA} (cierra la que estuviera activa en la liga: solo puede haber una) con dos versiones de parámetros (la 1 con 8 clasificados y la 2, vigente,
     * con {@code clasificados}), un grupo de {@code n} equipos de clubes distintos y todos contra todos
     * {@code FINALIZADO} con resultado oficial vigente. También la usa {@code AvanceLiguillaIT} (B-25.2).
     *
     * @param conPendiente agrega un partido regular {@code PROGRAMADO} sin resultado
     */
    static Mundo sembrar(int n, int clasificados, String formato, Desenlace desenlace, boolean conPendiente) {
        UUID temporada = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID grupo = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID jornada = UUID.randomUUID();
        UUID vigentes = UUID.randomUUID();
        List<UUID> equipos = new ArrayList<>();
        StringBuilder sql = new StringBuilder("SET session_replication_role = replica;\n");
        sql.append("""
                UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE liga_id = '%2$s' AND estado = 'ACTIVA';
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado) VALUES
                  ('%1$s', '%2$s', 'Liguilla %1$s', DATE '2031-01-01', 'ACTIVA');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, clasificados_liguilla, motivo) VALUES
                  ('%1$s', 1, 8, 'Parámetros iniciales de la prueba de liguilla');
                INSERT INTO siglim.parametros_temporada (id, temporada_id, version, clasificados_liguilla,
                                                         formato_liguilla, motivo) VALUES
                  ('%8$s', '%1$s', 2, %9$d, '%10$s', 'Parámetros vigentes de la prueba de liguilla');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%3$s', '%2$s', 'Categoría liguilla %3$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                  VALUES ('%4$s', '%1$s', '%3$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%5$s', '%4$s', 'A');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%6$s', '%2$s', 'Cancha liguilla %6$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.jornadas (id, grupo_id, numero) VALUES ('%7$s', '%5$s', 1);
                """.formatted(temporada, LIGA, categoria, ct, grupo, cancha, jornada, vigentes, clasificados,
                formato));
        for (int i = 0; i < n; i++) {
            UUID club = UUID.randomUUID();
            UUID equipo = UUID.randomUUID();
            equipos.add(equipo);
            sql.append("""
                    INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%1$s', '%2$s', 'Club liguilla %1$s');
                    INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES ('%3$s', '%1$s', '%4$s', '%5$s');
                    """.formatted(club, LIGA, equipo, grupo, "Equipo " + (i + 1)));
        }
        int dia = 0;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                boolean ganaElPrimero = desenlace == Desenlace.ESCALONADO || j == 3 || !(i == 0 && j == 2);
                // En el ciclo: 0 vence a 1, 1 vence a 2 y 2 vence a 0.
                UUID ganador = ganaElPrimero ? equipos.get(i) : equipos.get(j);
                UUID perdedor = ganaElPrimero ? equipos.get(j) : equipos.get(i);
                partido(sql, jornada, cancha, ganador, perdedor, dia++, true);
            }
        }
        if (conPendiente) {
            partido(sql, jornada, cancha, equipos.get(n - 1), equipos.get(0), dia, false);
        }
        sql.append("SET session_replication_role = origin;\n");
        psql("-c", sql.toString());
        return new Mundo(grupo, equipos, vigentes);
    }

    /** Partido del local contra el visitante; si está jugado, {@code FINALIZADO} 1-0 con resultado vigente. */
    private static void partido(StringBuilder sql, UUID jornada, UUID cancha, UUID local, UUID visitante, int dia,
            boolean jugado) {
        UUID partido = UUID.randomUUID();
        OffsetDateTime inicio = OffsetDateTime.parse("2031-10-01T09:00:00-06:00").plusDays(dia);
        sql.append("""
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                VALUES ('%1$s', '%2$s', '%3$s', '%4$s', '%5$s', '%6$s', '%7$s', '%8$s');
                """.formatted(partido, jornada, local, visitante, cancha, inicio, inicio.plusHours(2),
                jugado ? "FINALIZADO" : "PROGRAMADO"));
        if (jugado) {
            sql.append("""
                    INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, origen,
                                                   resolucion_id, motivo)
                    VALUES ('%1$s', 1, 1, 0, 'RESOLUCION', '%2$s', 'prueba');
                    """.formatted(partido, UUID.randomUUID()));
        }
    }

    private UUID iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
        return perfil;
    }

    /** Cuenta con el rol sembrado y ámbito de liga. */
    private UUID perfilConRol(String codigoRol) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("""
                        INSERT INTO auth.users (id, email, aud, role)
                        VALUES (:id, :correo, 'authenticated', 'authenticated')
                        """)
                .param("id", usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo)
                        RETURNING id
                        """)
                .param("usuario", usuarioAuth)
                .param("nombre", codigoRol + " " + usuarioAuth)
                .param("correo", usuarioAuth + "@prueba.mx")
                .query(UUID.class)
                .single();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }
}
