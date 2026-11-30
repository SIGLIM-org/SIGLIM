package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import javax.sql.DataSource;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.partidos.GuardarAlineacionesRequest.JugadorRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * H-17.2 contra PostgreSQL real: la tarea del plazo vencido con el {@code UPDATE} condicional, RLS y los
 * triggers de la cédula con el perfil Sistema, la auditoría {@code MARCAR_PLAZO_VENCIDO}, los avisos
 * {@code CEDULA_VENCIDA} del oyente real y el criterio 4 de H-17 con la marca de la tarea (DEC-227 a
 * DEC-230).
 *
 * <p>Las cédulas se capturan y envían con {@link CedulaService} (como en {@link CedulasIT}) y después se
 * les pone por SQL un plazo en 2001; la tarea se construye con los beans reales y un reloj fijo relativo
 * a ese plazo. Así no alcanza las cédulas de las demás pruebas en la misma base, cuyos plazos son
 * posteriores. Al terminar, las cédulas pendientes de 2001 sin marca pasan a un plazo lejano para no
 * contar en la siguiente prueba. La cédula de otra liga se arma por SQL con los triggers apagados
 * ({@code session_replication_role = replica}), porque {@link CedulaService} solo opera en la liga
 * configurada.
 *
 * <p>Refs: H-17.2, RF-124, RF-142, RN-021, DEC-224, DEC-227, DEC-228, DEC-229, DEC-230, ADR-0009
 */
class PlazoCedulasIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2036-03-08T10:00:00-06:00");
    /** Fin del plazo de las cédulas de esta clase: anterior al de cualquier otra prueba. */
    private static final OffsetDateTime PLAZO = OffsetDateTime.parse("2001-06-01T12:00:00-06:00");

    @Autowired
    private CedulaService servicio;

    @Autowired
    private CedulaRepository cedulas;

    @Autowired
    private AuditoriaService auditoria;

    @Autowired
    private MotivoOperacion motivoOperacion;

    @Autowired
    private ApplicationEventPublisher eventos;

    @Autowired
    private EjecutorSistema ejecutorSistema;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private DataSource fuenteDatos;

    @Autowired
    private SiglimPropiedades propiedades;

    private final List<UUID> arbitrosCreados = new ArrayList<>();

    @BeforeEach
    @AfterEach
    void apartarPendientesDe2001() {
        jdbc.sql("""
                        UPDATE siglim.cedulas SET plazo_vence_en = TIMESTAMPTZ '2999-01-01 00:00:00+00'
                         WHERE estado = 'PENDIENTE_VALIDACION' AND NOT plazo_vencido
                           AND plazo_vence_en < TIMESTAMPTZ '2002-01-01 00:00:00+00'
                        """).update();
    }

    /** Como CedulasIT: no deja árbitros validados que alteren los listados de ArbitrosIT ni la designación automática. */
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
    @DisplayName("H-17.2 · DEC-227: antes del plazo no marca nada ni audita")
    void antesDelPlazo() {
        UUID cedula = cedulaPendiente(PLAZO);

        assertThat(marcar(PLAZO.minusMinutes(1))).isZero();

        assertThat(plazoVencido(cedula)).isFalse();
        assertThat(auditadas(cedula)).isEmpty();
    }

    @Test
    @DisplayName("H-17.2 · DEC-227 · DEC-229: en el plazo exacto marca, audita como Sistema y no toca el historial de estados")
    void enElPlazoMarca() {
        UUID cedula = cedulaPendiente(PLAZO);
        int historialAntes = historial(cedula);

        assertThat(marcar(PLAZO)).isEqualTo(1);

        assertThat(plazoVencido(cedula)).isTrue();
        assertThat(estado(cedula)).isEqualTo("PENDIENTE_VALIDACION");
        assertThat(auditadas(cedula)).containsExactly("MARCAR_PLAZO_VENCIDO por " + EjecutorSistema.PERFIL_SISTEMA
                + ": " + PlazoCedulasService.MOTIVO);
        assertThat(jdbc.sql("""
                        SELECT detalle ->> 'partidoId' || ' ' || (detalle ->> 'plazoVencido')
                          FROM siglim.auditoria WHERE entidad_id = :id AND accion = 'MARCAR_PLAZO_VENCIDO'
                        """).param("id", cedula.toString()).query(String.class).single())
                .isEqualTo(partidoDe(cedula) + " true");
        assertThat(historial(cedula)).as("DEC-229: el estado no cambia").isEqualTo(historialAntes);
    }

    @Test
    @DisplayName("H-17.2 · ADR-0009 §2: la segunda ejecución con el mismo reloj no marca, no audita ni avisa otra vez")
    void idempotente() {
        UUID comision = perfilConRol("COMISION_ARBITRAJE");
        UUID cedula = cedulaPendiente(PLAZO);

        assertThat(marcar(PLAZO.plusMinutes(5))).isEqualTo(1);
        int avisos = avisosVencida(comision);
        assertThat(marcar(PLAZO.plusMinutes(5))).isZero();

        assertThat(auditadas(cedula)).hasSize(1);
        assertThat(avisos).isEqualTo(1);
        assertThat(avisosVencida(comision)).isEqualTo(1);
    }

    @Test
    @DisplayName("H-17.2 · DEC-227: no toca cédulas en captura, devueltas ni aprobadas aunque su plazo haya pasado")
    void noTocaOtrosEstados() {
        UUID enCaptura = abrirCedula(escenario());
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = :plazo WHERE id = :id")
                .param("plazo", PLAZO.minusHours(1)).param("id", enCaptura).update();
        UUID devuelta = cedulaPendiente(PLAZO.minusHours(1));
        iniciarSesion(designar(partidoDe(devuelta), "CENTRAL"));
        servicio.devolver(devuelta, new DevolverCedulaRequest("Revisa la alineación del visitante"));
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = :plazo WHERE id = :id")
                .param("plazo", PLAZO.minusHours(1)).param("id", devuelta).update();
        UUID aprobada = cedulaPendiente(PLAZO.minusHours(1));
        iniciarSesion(designar(partidoDe(aprobada), "CENTRAL"));
        servicio.aprobar(aprobada);
        List<UUID> todas = List.of(enCaptura, devuelta, aprobada);
        List<String> antes = todas.stream().map(this::fila).toList();

        assertThat(marcar(PLAZO)).isZero();

        assertThat(todas.stream().map(this::fila).toList()).as("estado, marca y actualizado_en sin cambios")
                .isEqualTo(antes);
        assertThat(todas).allSatisfy(cedula -> assertThat(auditadas(cedula)).isEmpty());
    }

    @Test
    @DisplayName("H-17.2 · DEC-228: devolver limpia la marca; la ronda reenviada vuelve a vencer y avisa otra vez")
    void reenvioVuelveAVencer() {
        UUID comision = perfilConRol("COMISION_ARBITRAJE");
        UUID cedula = cedulaPendiente(PLAZO);
        UUID capturista = capturistaDe(cedula);
        assertThat(marcar(PLAZO)).isEqualTo(1);

        iniciarSesion(designar(partidoDe(cedula), "CENTRAL"));
        servicio.devolver(cedula, new DevolverCedulaRequest("Falta el gol del local en el minuto 80"));
        assertThat(plazoVencido(cedula)).as("DEC-228: la marca es de la ronda").isFalse();
        iniciarSesion(capturista);
        servicio.reabrir(cedula);
        servicio.enviar(cedula);
        OffsetDateTime plazoNuevo = PLAZO.plusDays(1);
        ponerPlazo(cedula, plazoNuevo);

        assertThat(marcar(plazoNuevo.minusMinutes(1))).isZero();
        assertThat(plazoVencido(cedula)).isFalse();
        assertThat(marcar(plazoNuevo)).isEqualTo(1);

        assertThat(plazoVencido(cedula)).isTrue();
        assertThat(auditadas(cedula)).hasSize(2);
        assertThat(avisosVencida(comision)).as("un aviso por ronda").isEqualTo(2);
    }

    @Test
    @DisplayName("H-17 criterio 4 · DEC-224: tras la marca, la bandeja ofrece APROBAR_VENCIDA a la Comisión y esta aprueba")
    void comisionApruebaTrasLaMarca() {
        UUID cedula = cedulaPendiente(PLAZO);
        assertThat(marcar(PLAZO)).isEqualTo(1);

        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        CedulaBandejaDto fila = servicio.listar(new FiltroCedulas(EstadoCedula.PENDIENTE_VALIDACION, true, 0, 100))
                .contenido().stream().filter(cedulaBandeja -> cedulaBandeja.id().equals(cedula)).findFirst()
                .orElseThrow();
        assertThat(fila.plazoVencido()).isTrue();
        assertThat(fila.acciones()).containsExactly(AccionCedula.APROBAR_VENCIDA);
        CedulaDto aprobada = servicio.aprobar(cedula);

        assertThat(aprobada.estado()).isEqualTo(EstadoCedula.APROBADA);
        assertThat(aprobada.aprobadaPorComision()).isTrue();
        assertThat(auditadas(cedula)).as("la aprobación no vuelve a marcar").hasSize(1);
    }

    @Test
    @DisplayName("H-17.2 · DEC-228: el árbitro todavía aprueba tras la marca; conserva plazo_vencido sin ser de la Comisión")
    void arbitroApruebaTrasLaMarca() {
        UUID cedula = cedulaPendiente(PLAZO);
        assertThat(marcar(PLAZO)).isEqualTo(1);

        iniciarSesion(designar(partidoDe(cedula), "CENTRAL"));
        CedulaDto aprobada = servicio.aprobar(cedula);

        assertThat(aprobada.estado()).isEqualTo(EstadoCedula.APROBADA);
        assertThat(jdbc.sql("SELECT plazo_vencido || ' ' || aprobada_por_comision FROM siglim.cedulas WHERE id = :id")
                .param("id", cedula).query(String.class).single()).isEqualTo("true false");
    }

    @Test
    @DisplayName("H-17.2 · DEC-227: una cédula vencida de otra liga no se marca")
    void otraLigaNoSeMarca() {
        UUID propia = cedulaPendiente(PLAZO);
        UUID ajena = cedulaDeOtraLiga(PLAZO.minusHours(1));

        assertThat(marcar(PLAZO)).isEqualTo(1);

        assertThat(plazoVencido(propia)).isTrue();
        assertThat(plazoVencido(ajena)).isFalse();
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = TIMESTAMPTZ '2999-01-01 00:00:00+00' WHERE id = :id")
                .param("id", ajena).update();
    }

    // ── Tarea ───────────────────────────────────────────────────────────────────────────────────

    /** Ejecuta la tarea con el reloj fijo en {@code ahora}, sin sesión ni petición, como el planificador. */
    private int marcar(OffsetDateTime ahora) {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
        return new PlazoCedulasService(cedulas, auditoria, motivoOperacion, eventos, ejecutorSistema, transacciones,
                Clock.fixed(ahora.toInstant(), ZoneOffset.UTC), propiedades, true).marcarVencidas();
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────────────────

    private boolean plazoVencido(UUID cedula) {
        return jdbc.sql("SELECT plazo_vencido FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                .query(Boolean.class).single();
    }

    private String estado(UUID cedula) {
        return jdbc.sql("SELECT estado::text FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                .query(String.class).single();
    }

    /** Estado, marca, plazo y última modificación de la cédula. */
    private String fila(UUID cedula) {
        return jdbc.sql("""
                        SELECT estado || ' ' || plazo_vencido || ' ' || plazo_vence_en || ' ' || actualizado_en
                          FROM siglim.cedulas WHERE id = :id
                        """).param("id", cedula).query(String.class).single();
    }

    private int historial(UUID cedula) {
        return jdbc.sql("SELECT count(*) FROM siglim.cedula_estado_historial WHERE cedula_id = :id")
                .param("id", cedula).query(Integer.class).single();
    }

    private List<String> auditadas(UUID cedula) {
        return jdbc.sql("""
                        SELECT accion || ' por ' || perfil_id || ': ' || motivo FROM siglim.auditoria
                         WHERE entidad_id = :id AND accion = 'MARCAR_PLAZO_VENCIDO' ORDER BY id
                        """).param("id", cedula.toString()).query(String.class).list();
    }

    private int avisosVencida(UUID perfil) {
        return jdbc.sql("SELECT count(*) FROM siglim.notificaciones WHERE perfil_id = :perfil AND evento = 'CEDULA_VENCIDA'")
                .param("perfil", perfil).query(Integer.class).single();
    }

    private UUID partidoDe(UUID cedula) {
        return jdbc.sql("SELECT partido_id FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                .query(UUID.class).single();
    }

    private UUID capturistaDe(UUID cedula) {
        return jdbc.sql("SELECT capturista_id FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                .query(UUID.class).single();
    }

    private void ponerPlazo(UUID cedula, OffsetDateTime plazo) {
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = :plazo WHERE id = :id")
                .param("plazo", plazo).param("id", cedula).update();
    }

    // ── Escenario (copiado de CedulasIT, con una sola categoría) ────────────────────────────────

    private record Escenario(UUID partido, UUID equipoLocal, UUID equipoVisitante, UUID local, UUID visitante) {
    }

    /** Cédula de un escenario nuevo capturada (2-1) y enviada a validación, con el plazo indicado. */
    private UUID cedulaPendiente(OffsetDateTime plazo) {
        Escenario datos = escenario();
        UUID cedula = abrirCedula(datos);
        servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(datos.local(), datos.equipoLocal(), 10, true),
                new JugadorRequest(datos.visitante(), datos.equipoVisitante(), 9, true))));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        servicio.enviar(cedula);
        ponerPlazo(cedula, plazo);
        return cedula;
    }

    private Escenario escenario() {
        UUID temporada = jdbc.sql("""
                        INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio)
                        VALUES (:liga, :nombre, DATE '2035-08-01') RETURNING id
                        """).param("liga", LIGA).param("nombre", "Temporada " + UUID.randomUUID())
                .query(UUID.class).single();
        jdbc.sql("INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES (:t, 1, 'Parámetros [DEMO]')")
                .param("t", temporada).update();
        UUID grupo = grupo(temporada, categoria(LIGA));
        UUID local = equipo(club(temporada, "Halcones"), grupo, "Halcones");
        UUID visitante = equipo(club(temporada, "Toros"), grupo, "Toros");
        UUID secretario = perfilConRol("SECRETARIO");
        UUID registroLocal = registroActivo(local, temporada, "Primer Halcón", secretario);
        UUID registroVisitante = registroActivo(visitante, temporada, "Primer Toro", secretario);
        UUID jornada = jdbc.sql("INSERT INTO siglim.jornadas (grupo_id, numero) VALUES (:g, 1) RETURNING id")
                .param("g", grupo).query(UUID.class).single();
        UUID partido = jdbc.sql("""
                        INSERT INTO siglim.partidos (jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                                     fin_bloque)
                        VALUES (:jornada, :local, :visitante, :cancha, :inicio, :inicio)
                        RETURNING id
                        """)
                .param("jornada", jornada).param("local", local).param("visitante", visitante)
                .param("cancha", cancha(LIGA)).param("inicio", INICIO).query(UUID.class).single();
        SecurityContextHolder.clearContext();
        return new Escenario(partido, local, visitante, registroLocal, registroVisitante);
    }

    /** Pone el partido en curso con una sesión de la liga, abre la cédula como un Capturista y deja su sesión. */
    private UUID abrirCedula(Escenario datos) {
        iniciarSesionComoAdministrador();
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            motivoOperacion.fijar("Inicio del partido a su hora");
            jdbc.sql("UPDATE siglim.partidos SET estado = 'EN_CURSO' WHERE id = :id").param("id", datos.partido()).update();
        });
        iniciarSesion(perfilConRol("CAPTURISTA"));
        return servicio.abrir(datos.partido()).id();
    }

    /**
     * Cédula {@code PENDIENTE_VALIDACION} de un partido de otra liga, por SQL y con los triggers apagados:
     * solo importa la cadena partido → jornada → grupo → categoría de la temporada → temporada.
     */
    private UUID cedulaDeOtraLiga(OffsetDateTime plazo) {
        UUID capturista = perfilConRol("CAPTURISTA");
        UUID cancha = cancha(LIGA);
        UUID club = jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club ajeno " + UUID.randomUUID()).query(UUID.class).single();
        return conTriggersApagados(() -> {
            UUID otraLiga = jdbc.sql("INSERT INTO siglim.ligas (nombre) VALUES (:nombre) RETURNING id")
                    .param("nombre", "Liga ajena " + UUID.randomUUID()).query(UUID.class).single();
            UUID temporada = jdbc.sql("""
                            INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio)
                            VALUES (:liga, 'Temporada ajena', DATE '2035-08-01') RETURNING id
                            """).param("liga", otraLiga).query(UUID.class).single();
            UUID grupo = grupo(temporada, categoria(otraLiga));
            UUID jornada = jdbc.sql("INSERT INTO siglim.jornadas (grupo_id, numero) VALUES (:g, 1) RETURNING id")
                    .param("g", grupo).query(UUID.class).single();
            UUID local = equipo(club, grupo, "Local ajeno");
            UUID visitante = equipo(club, grupo, "Visitante ajeno");
            UUID partido = jdbc.sql("""
                            INSERT INTO siglim.partidos (jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                                         fin_bloque, estado)
                            VALUES (:jornada, :local, :visitante, :cancha, :inicio, :fin, 'EN_CURSO')
                            RETURNING id
                            """)
                    .param("jornada", jornada).param("local", local).param("visitante", visitante)
                    .param("cancha", cancha).param("inicio", INICIO).param("fin", INICIO.plusHours(2))
                    .query(UUID.class).single();
            return jdbc.sql("""
                            INSERT INTO siglim.cedulas (partido_id, estado, capturista_id, goles_local, goles_visitante,
                                                        enviada_en, plazo_vence_en)
                            VALUES (:partido, 'PENDIENTE_VALIDACION', :capturista, 1, 0, :plazo, :plazo)
                            RETURNING id
                            """)
                    .param("partido", partido).param("capturista", capturista).param("plazo", plazo)
                    .query(UUID.class).single();
        });
    }

    /**
     * Ejecuta {@code accion} con los triggers apagados ({@code session_replication_role = replica}) en una
     * sola transacción del dueño del esquema.
     *
     * <p>Por qué así: un {@code SET} de sesión en llamadas separadas a {@code jdbc.sql} puede caer en otra
     * conexión del pool y dejarla con los triggers apagados para las pruebas siguientes. Dentro de la
     * transacción, todas las sentencias usan la misma conexión y {@code SET LOCAL} se deshace solo al
     * confirmar o revertir, así que la conexión vuelve a {@code origin} pase lo que pase. Se usa un
     * {@link JdbcTransactionManager} simple sobre el mismo {@link DataSource} de {@code jdbc} y no el gestor
     * de SIGLIM, que fija {@code SET LOCAL ROLE siglim_app} o {@code siglim_publico}, roles que no pueden
     * cambiar {@code session_replication_role}.
     */
    private <T> T conTriggersApagados(Supplier<T> accion) {
        return new TransactionTemplate(new JdbcTransactionManager(fuenteDatos)).execute(estado -> {
            jdbc.sql("SET LOCAL session_replication_role = replica").update();
            return accion.get();
        });
    }

    private UUID cancha(UUID liga) {
        return jdbc.sql("""
                        INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario)
                        VALUES (:liga, :nombre, 'UNIDAD_DEPORTIVA', 'LIGA') RETURNING id
                        """).param("liga", liga).param("nombre", "Cancha " + UUID.randomUUID()).query(UUID.class).single();
    }

    private UUID categoria(UUID liga) {
        return jdbc.sql("""
                        INSERT INTO siglim.categorias (liga_id, nombre, tipo, orden)
                        SELECT :liga, :nombre, 'LIBRE', coalesce(max(orden), 0) + 1 FROM siglim.categorias
                        RETURNING id
                        """)
                .param("liga", liga).param("nombre", "Categoría " + UUID.randomUUID()).query(UUID.class).single();
    }

    private UUID grupo(UUID temporada, UUID categoria) {
        UUID categoriaTemporada = jdbc.sql("""
                        INSERT INTO siglim.categorias_temporada (temporada_id, categoria_id, dias_juego)
                        VALUES (:t, :c, '{7}') RETURNING id
                        """).param("t", temporada).param("c", categoria).query(UUID.class).single();
        return jdbc.sql("INSERT INTO siglim.grupos (categoria_temporada_id, nombre) VALUES (:ct, 'A') RETURNING id")
                .param("ct", categoriaTemporada).query(UUID.class).single();
    }

    private UUID club(UUID temporada, String nombre) {
        UUID club = jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club " + nombre + " " + UUID.randomUUID())
                .query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.afiliaciones (club_id, temporada_id, folio, colores_uniforme, estado, capturada_por)
                        VALUES (:club, :temporada, :folio, 'Azul y blanco', 'APROBADA', :perfil)
                        """)
                .param("club", club).param("temporada", temporada)
                .param("folio", "F-" + ThreadLocalRandom.current().nextInt(1_000_000_000))
                .param("perfil", perfilConRol("SECRETARIO")).update();
        return club;
    }

    private UUID equipo(UUID club, UUID grupo, String nombre) {
        return jdbc.sql("INSERT INTO siglim.equipos (club_id, grupo_id, nombre) VALUES (:club, :grupo, :nombre) RETURNING id")
                .param("club", club).param("grupo", grupo).param("nombre", nombre + " " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    /** Registro con los documentos que exige LIBRE aprobados y validado por el Secretario. */
    private UUID registroActivo(UUID equipo, UUID temporada, String nombre, UUID secretario) {
        String curp = "XEXV" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
                + "HMNXXX" + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
        UUID persona = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, :nombre, :paterno, 'Prueba', DATE '1995-01-01') RETURNING id
                        """)
                .param("curp", curp).param("nombre", nombre.split(" ")[0]).param("paterno", nombre.split(" ")[1])
                .query(UUID.class).single();
        UUID registro = jdbc.sql("""
                        INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, alta_en)
                        VALUES (:persona, :equipo, :temporada, DATE '2035-08-15') RETURNING id
                        """)
                .param("persona", persona).param("equipo", equipo).param("temporada", temporada)
                .query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.documentos (tipo_documento_id, registro_id, s3_bucket, s3_clave, url, tipo_mime,
                                                       tamano_bytes, sha256, estado_validacion, cargado_por)
                        SELECT rd.tipo_documento_id, :registro, 'siglim-documentos-prueba',
                               'liga/plazo/' || :registro || '/' || rd.tipo_documento_id || '-' || n,
                               'https://example.test/documento', 'image/jpeg', 1024, repeat('a', 64), 'APROBADO', :perfil
                          FROM siglim.requisitos_documento rd CROSS JOIN LATERAL generate_series(1, rd.cantidad) n
                         WHERE rd.liga_id = :liga AND rd.tipo_categoria = 'LIBRE' AND NOT rd.solo_menores
                        """)
                .param("registro", registro).param("perfil", secretario).param("liga", LIGA).update();
        iniciarSesion(secretario);
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            motivoOperacion.fijar("Registro validado para la prueba del plazo de la cédula");
            jdbc.sql("""
                            UPDATE siglim.registros_jugador
                               SET estado = 'ACTIVO', validado_por = :perfil, validado_en = now()
                             WHERE id = :id
                            """).param("id", registro).param("perfil", secretario).update();
        });
        return registro;
    }

    /** Árbitro validado de un club ajeno, designado con esa función; devuelve su perfil (rol ARBITRO propio). */
    private UUID designar(UUID partido, String funcion) {
        UUID persona = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Árbitro', 'Central', 'Plazo', DATE '1990-01-01') RETURNING id
                        """)
                .param("curp", "XEXW" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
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
                        SELECT :partido, a.id, CAST(:funcion AS siglim.funcion_arbitral)
                          FROM siglim.arbitros a JOIN siglim.perfiles p ON p.persona_id = a.persona_id
                         WHERE p.id = :perfil
                        """).param("partido", partido).param("funcion", funcion).param("perfil", perfil).update();
        return perfil;
    }

    private UUID perfilConRol(String codigoRol) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("nombre", codigoRol + " de prueba")
                .param("correo", usuarioAuth + "@prueba.mx").query(UUID.class).single();
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }

    private static void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }
}
