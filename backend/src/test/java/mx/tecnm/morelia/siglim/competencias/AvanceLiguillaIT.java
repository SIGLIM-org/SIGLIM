package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.LlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaIT.Desenlace;
import mx.tecnm.morelia.siglim.competencias.LiguillaIT.Mundo;
import mx.tecnm.morelia.siglim.partidos.CedulaService;
import mx.tecnm.morelia.siglim.partidos.CorregirResultadoRequest;
import mx.tecnm.morelia.siglim.partidos.ResultadosService;
import mx.tecnm.morelia.siglim.programacion.CrearJornadaRequest;
import mx.tecnm.morelia.siglim.programacion.CrearPartidoRequest;
import mx.tecnm.morelia.siglim.programacion.JornadaService;
import mx.tecnm.morelia.siglim.programacion.PartidoDto;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-25.2 contra PostgreSQL real, de punta a punta: liguilla de 4 generada por B-25.1 → jornada de la fase →
 * semifinales programadas con {@code llaveId} → cédulas aprobadas por el árbitro central (una empatada, que
 * sin penales se rechaza) → la final queda con A/B por siembra y programable → corrección de una semifinal
 * antes de programar la final (recalcula) y después (409 y la versión vigente no cambia) → final aprobada
 * con campeón, subcampeón y fase {@code CONCLUIDA}. La cédula se siembra por SQL ya enviada (su captura la
 * prueban {@code CedulasIT}); la aprobación, el resultado oficial, el evento y el avance son los reales.
 *
 * <p>Refs: B-25.2, RF-047, RF-079, RF-080, RF-081, RF-093, DEC-296 a DEC-300
 */
class AvanceLiguillaIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2031-11-16T10:00:00-06:00");
    private static final String MOTIVO = "Alineación indebida según la resolución de la Comisión";

    @Autowired
    private LiguillaService liguillas;

    @Autowired
    private JornadaService jornadas;

    @Autowired
    private CedulaService cedulas;

    @Autowired
    private ResultadosService resultados;

    private final List<UUID> arbitrosCreados = new ArrayList<>();

    /** Como CedulasIT: no deja árbitros validados que alteren los listados de ArbitrosIT. */
    @AfterEach
    void borrarArbitros() {
        for (UUID perfil : arbitrosCreados) {
            jdbc.sql("""
                            DELETE FROM siglim.designaciones d USING siglim.arbitros a, siglim.perfiles p
                             WHERE p.id = :perfil AND a.persona_id = p.persona_id AND d.arbitro_id = a.id
                            """).param("perfil", perfil).update();
            jdbc.sql("""
                            DELETE FROM siglim.arbitros a USING siglim.perfiles p
                             WHERE p.id = :perfil AND a.persona_id = p.persona_id
                            """).param("perfil", perfil).update();
        }
    }

    @Test
    @DisplayName("DEC-296 a DEC-300: semifinales, final por siembra, correcciones antes y después, campeón y fase concluida")
    void liguillaDePuntaAPunta() {
        Mundo m = LiguillaIT.sembrar(4, 4, "PARTIDO_UNICO", Desenlace.ESCALONADO, false);
        UUID uno = m.equipos().get(0);
        UUID dos = m.equipos().get(1);
        UUID tres = m.equipos().get(2);
        UUID cuatro = m.equipos().get(3);
        UUID programador = iniciarSesion(perfilConRol("PROGRAMADOR"));
        LiguillaDto generada = liguillas.generar(m.grupo());
        UUID fase = generada.fase().id();
        UUID semi1 = generada.llaves().get(0).id();
        UUID semi2 = generada.llaves().get(1).id();
        UUID laFinal = generada.llaves().get(2).id();
        assertThat(generada.llaves()).extracting(LlaveDto::programable).containsExactly(true, true, false);

        // Semifinales: 1 contra 4 y 2 contra 3, con el mejor sembrado de local.
        UUID jornada = jornadas.crear(new CrearJornadaRequest(m.grupo(), fase, 1)).id();
        UUID cancha = crearCancha();
        PartidoDto p1 = jornadas.registrarPartido(jornada, deLlave(uno, cuatro, cancha, INICIO, semi1));
        PartidoDto p2 = jornadas.registrarPartido(jornada, deLlave(dos, tres, cancha, INICIO.plusHours(3), semi2));
        LiguillaDto programada = liguillas.consultar(m.grupo());
        assertThat(programada.llaves().getFirst().partido()).satisfies(partido -> {
            assertThat(partido.id()).isEqualTo(p1.id());
            assertThat(partido.jornadaId()).isEqualTo(jornada);
            assertThat(partido.jornadaNumero()).isEqualTo(1);
            assertThat(partido.inicio()).isEqualTo(INICIO);
            assertThat(partido.cancha().id()).isEqualTo(cancha);
            assertThat(partido.estado()).isEqualTo("PROGRAMADO");
            assertThat(partido.oficial()).isFalse();
            assertThat(partido.golesLocal()).isNull();
        });
        assertThat(programada.llaves()).extracting(LlaveDto::programable).containsExactly(false, false, false);

        // Semifinal 2 empatada: sin penales no se aprueba (DEC-297); con 3-4 pasa el 3 a la final como A provisional.
        UUID cedula2 = cedulaEnviada(p2.id(), 1, 1);
        iniciarSesion(designarCentral(p2.id()));
        assertThatThrownBy(() -> cedulas.aprobar(cedula2)).isInstanceOfSatisfying(ReglaNegocioException.class,
                error(HttpStatus.UNPROCESSABLE_CONTENT, "RF-047"));
        assertThat(versiones(p2.id())).as("nada se guardó").isZero();
        capturarPenales(cedula2, 3, 4);
        cedulas.aprobar(cedula2);
        iniciarSesion(programador);
        assertThat(laFinal(m)).satisfies(llave -> {
            assertThat(llave.equipoA().id()).isEqualTo(tres);
            assertThat(llave.equipoB()).isNull();
            assertThat(llave.programable()).isFalse();
        });

        // Semifinal 1, 2-0: el 1 llega segundo pero por siembra queda como A (local).
        UUID cedula1 = cedulaEnviada(p1.id(), 2, 0);
        iniciarSesion(designarCentral(p1.id()));
        cedulas.aprobar(cedula1);
        iniciarSesion(programador);
        LiguillaDto conFinal = liguillas.consultar(m.grupo());
        assertThat(conFinal.llaves().get(0).ganador().id()).isEqualTo(uno);
        assertThat(conFinal.llaves().get(1).ganador().id()).isEqualTo(tres);
        assertThat(conFinal.llaves().get(1).partido()).satisfies(partido -> {
            assertThat(partido.estado()).isEqualTo("FINALIZADO");
            assertThat(partido.oficial()).isTrue();
            assertThat(List.of(partido.golesLocal(), partido.golesVisitante(), partido.penalesLocal(),
                    partido.penalesVisitante())).containsExactly(1, 1, 3, 4);
        });
        assertThat(conFinal.llaves().get(2)).satisfies(llave -> {
            assertThat(llave.equipoA().id()).isEqualTo(uno);
            assertThat(llave.equipoA().siembra()).isEqualTo(1);
            assertThat(llave.equipoB().id()).isEqualTo(tres);
            assertThat(llave.partido()).isNull();
            assertThat(llave.programable()).isTrue();
        });
        assertThat(jdbc.sql("""
                        SELECT (detalle->>'porPenales') || ':' || (detalle->>'ganadorId') FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'AVANZAR_LLAVE' AND entidad = 'llaves' AND entidad_id = :llave
                        """).param("llave", semi2.toString()).query(String.class).single())
                .isEqualTo("true:" + tres);
        assertThat(jdbc.sql("SELECT count(*) FROM siglim.tabla_historial WHERE jornada_id = :j")
                .param("j", jornada).query(Integer.class).single())
                .as("DEC-300: cerrar una jornada de liguilla no guarda foto de la tabla").isZero();

        // Corrección de la semifinal 2 antes de programar la final: el 2 gana en penales y reemplaza al 3.
        UUID comision = iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));
        UUID resolucion = resolucion(m, comision);
        resultados.corregir(p2.id(), new CorregirResultadoRequest(resolucion, 1, 1, 5, 3, null, MOTIVO));
        iniciarSesion(programador);
        LiguillaDto corregida = liguillas.consultar(m.grupo());
        assertThat(corregida.llaves().get(1).ganador().id()).isEqualTo(dos);
        assertThat(corregida.llaves().get(2).equipoA().id()).isEqualTo(uno);
        assertThat(corregida.llaves().get(2).equipoB().id()).isEqualTo(dos);
        assertThat(jdbc.sql("""
                        SELECT (detalle->>'ganadorAnteriorId') || '>' || (detalle->>'ganadorNuevoId') FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'CORREGIR_AVANCE' AND entidad_id = :llave
                        """).param("llave", semi2.toString()).query(String.class).single())
                .isEqualTo(tres + ">" + dos);

        // Final programada: corregir la semifinal 1 ahora responde 409 RF-080 y no cambia la versión vigente.
        iniciarSesion(programador);
        PartidoDto pf = jornadas.registrarPartido(jornada, deLlave(uno, dos, cancha, INICIO.plusDays(7), laFinal));
        iniciarSesion(comision);
        assertThatThrownBy(() -> resultados.corregir(p1.id(),
                new CorregirResultadoRequest(resolucion, 0, 1, null, null, null, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error(HttpStatus.CONFLICT, "RF-080"));
        assertThat(resultados.versiones(p1.id())).singleElement().satisfies(version -> {
            assertThat(version.vigente()).isTrue();
            assertThat(version.golesLocal()).isEqualTo(2);
        });
        iniciarSesion(programador);
        assertThat(liguillas.consultar(m.grupo()).llaves().getFirst().ganador().id()).isEqualTo(uno);

        // Final 0-1: campeón el 2, subcampeón el 1 y la fase concluye.
        UUID cedulaFinal = cedulaEnviada(pf.id(), 0, 1);
        iniciarSesion(designarCentral(pf.id()));
        cedulas.aprobar(cedulaFinal);
        iniciarSesion(programador);
        LiguillaDto concluida = liguillas.consultar(m.grupo());
        assertThat(concluida.fase().estado()).isEqualTo("CONCLUIDA");
        assertThat(concluida.fase().campeon().id()).isEqualTo(dos);
        assertThat(concluida.fase().campeon().nombre()).isEqualTo("Equipo 2");
        assertThat(concluida.fase().subcampeon().id()).isEqualTo(uno);
        assertThat(concluida.llaves().get(2).ganador().id()).isEqualTo(dos);
        assertThat(concluida.llaves().get(2).partido().oficial()).isTrue();
        assertThat(concluida.llaves()).extracting(LlaveDto::programable).containsOnly(false);
        assertThat(concluida.llaves().getFirst().equipoB().id()).as("el 4 quedó fuera en semifinales").isEqualTo(cuatro);
        assertThat(jdbc.sql("""
                        SELECT detalle->>'campeonId' FROM siglim.auditoria
                         WHERE modulo = 'M-10' AND accion = 'CONCLUIR_FASE' AND entidad = 'fases' AND entidad_id = :fase
                        """).param("fase", fase.toString()).query(String.class).single()).isEqualTo(dos.toString());
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private static CrearPartidoRequest deLlave(UUID local, UUID visitante, UUID cancha, OffsetDateTime inicio,
            UUID llave) {
        return new CrearPartidoRequest(local, visitante, cancha, inicio, null, null, llave);
    }

    /** La final, tercera llave de una liguilla de 4 (ronda 2, orden 1). */
    private LlaveDto laFinal(Mundo m) {
        return liguillas.consultar(m.grupo()).llaves().get(2);
    }

    /**
     * Partido en curso con su cédula ya enviada a validación con ese marcador, como la dejaría el Capturista
     * (la captura la prueban {@code CedulasIT}).
     */
    private UUID cedulaEnviada(UUID partido, int golesLocal, int golesVisitante) {
        UUID cedula = UUID.randomUUID();
        UUID capturista = perfilConRol("CAPTURISTA");
        psql("-c", """
                SET session_replication_role = replica;
                UPDATE siglim.partidos SET estado = 'EN_CURSO' WHERE id = '%1$s';
                INSERT INTO siglim.cedulas (id, partido_id, estado, capturista_id, goles_local, goles_visitante,
                                            enviada_en, plazo_vence_en)
                VALUES ('%2$s', '%1$s', 'PENDIENTE_VALIDACION', '%3$s', %4$d, %5$d, now(), now() + interval '2 days');
                SET session_replication_role = origin;
                """.formatted(partido, cedula, capturista, golesLocal, golesVisitante));
        return cedula;
    }

    /** El Capturista corrige los penales de la cédula devuelta; aquí basta con escribirlos. */
    private void capturarPenales(UUID cedula, int local, int visitante) {
        psql("-c", """
                SET session_replication_role = replica;
                UPDATE siglim.cedulas SET penales_local = %2$d, penales_visitante = %3$d WHERE id = '%1$s';
                SET session_replication_role = origin;
                """.formatted(cedula, local, visitante));
    }

    private int versiones(UUID partido) {
        return jdbc.sql("SELECT count(*) FROM siglim.resultados WHERE partido_id = :partido")
                .param("partido", partido).query(Integer.class).single();
    }

    /** Resolución con sanción de un expediente de la temporada del grupo (VAL-010). */
    private UUID resolucion(Mundo m, UUID resolutor) {
        UUID temporada = jdbc.sql("""
                        SELECT ct.temporada_id FROM siglim.grupos g
                          JOIN siglim.categorias_temporada ct ON ct.id = g.categoria_temporada_id
                         WHERE g.id = :grupo
                        """).param("grupo", m.grupo()).query(UUID.class).single();
        UUID expediente = UUID.randomUUID();
        UUID resolucion = UUID.randomUUID();
        psql("-c", """
                SET session_replication_role = replica;
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado) VALUES
                  ('%1$s', '%2$s', '%3$s', 'EXP-LIGUILLA-%5$s', 'MANUAL', 'RESUELTO');
                INSERT INTO siglim.resoluciones (id, expediente_id, articulo_id, fundamentos, sin_sancion, resuelta_por)
                SELECT '%4$s', '%1$s', a.id, 'Fundamentos de prueba', false, '%6$s'
                  FROM siglim.articulos a WHERE a.liga_id = '%2$s' AND a.numero = 'DEMO-1';
                SET session_replication_role = origin;
                """.formatted(expediente, LIGA, temporada, resolucion, expediente.toString().substring(0, 8),
                resolutor));
        return resolucion;
    }

    private UUID crearCancha() {
        return jdbc.sql("""
                        INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario)
                        VALUES (:liga, :nombre, 'UNIDAD_DEPORTIVA', 'LIGA')
                        RETURNING id
                        """)
                .param("liga", LIGA).param("nombre", "Cancha liguilla " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    /** Árbitro validado de un club ajeno, designado central, con perfil y rol ARBITRO (ámbito propio). */
    private UUID designarCentral(UUID partido) {
        UUID persona = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Árbitro', 'Central', 'Liguilla', DATE '1990-01-01') RETURNING id
                        """)
                .param("curp", "XEXR" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
                        + "HMNXXX" + String.format("%02d", ThreadLocalRandom.current().nextInt(100)))
                .query(UUID.class).single();
        UUID club = jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club arbitral " + UUID.randomUUID()).query(UUID.class).single();
        jdbc.sql("INSERT INTO siglim.arbitros (persona_id, club_id, estado) VALUES (:persona, :club, 'VALIDADO')")
                .param("persona", persona).param("club", club).update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (persona_id, nombre_mostrado) VALUES (:persona, 'Árbitro central')
                        RETURNING id
                        """).param("persona", persona).query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'PROPIO' FROM siglim.roles r WHERE r.codigo = 'ARBITRO'
                        """).param("perfil", perfil).update();
        arbitrosCreados.add(perfil);
        jdbc.sql("""
                        INSERT INTO siglim.designaciones (partido_id, arbitro_id, funcion)
                        SELECT :partido, a.id, 'CENTRAL' FROM siglim.arbitros a WHERE a.persona_id = :persona
                        """).param("partido", partido).param("persona", persona).update();
        return perfil;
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

    private static Consumer<ReglaNegocioException> error(HttpStatus estado, String codigo) {
        return excepcion -> {
            assertThat(excepcion.estado()).isEqualTo(estado);
            assertThat(excepcion.codigo()).isEqualTo(codigo);
        };
    }
}
