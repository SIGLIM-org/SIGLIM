package mx.tecnm.morelia.siglim.notificaciones;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Supplier;
import javax.sql.DataSource;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.PartidosPrueba;
import mx.tecnm.morelia.siglim.compartido.config.PropiedadesInvitacion;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.EjecutorSistema;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.notificaciones.NotificacionService.AvisosDelUsuario;
import mx.tecnm.morelia.siglim.partidos.PlazoCedulasService;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaDevuelta;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaEnviada;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaPlazoVencido;
import mx.tecnm.morelia.siglim.programacion.eventos.JornadaPublicada;
import mx.tecnm.morelia.siglim.tesoreria.VencimientoCobrosService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.request.RequestContextHolder;

/**
 * H-25.1 contra PostgreSQL real: un caso por evento de dominio que escucha M-14 (con sus
 * destinatarios por permiso y RLS) y la consulta y lectura de los avisos propios.
 *
 * <p>Los oyentes se invocan dentro de una transacción con la sesión de quien publica el evento, como
 * lo hace Spring al publicarlo. El vencimiento de cobros y el plazo de la cédula (H-17.2) se ejecutan
 * con la tarea real del contexto para comprobar el camino completo con el perfil Sistema.
 *
 * <p>Los destinatarios por permiso de liga (la Comisión, los capturistas) incluyen los perfiles que
 * crean otras pruebas en la misma base: por eso se revisan los avisos de cada perfil y no el total.
 */
class NotificacionesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    @Autowired
    private OyenteAvisos oyente;

    @Autowired
    private NotificacionService servicio;

    @Autowired
    private VencimientoCobrosService vencimiento;

    @Autowired
    private PlazoCedulasService plazoCedulas;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private DataSource fuenteDatos;

    @Autowired
    private NotificacionRepository repositorioAvisos;

    @Autowired
    private CorreoSalienteRepository repositorioCorreos;

    @Autowired
    private PropiedadesInvitacion propiedadesInvitacion;

    @Autowired
    private EjecutorSistema ejecutorSistema;

    /** Árbitros que crea la prueba: se borran al final para no alterar los listados de ArbitrosIT. */
    private final List<UUID> arbitrosCreados = new ArrayList<>();

    @AfterEach
    void borrarArbitros() {
        for (UUID arbitro : arbitrosCreados) {
            jdbc.sql("DELETE FROM siglim.designaciones WHERE arbitro_id = :id").param("id", arbitro).update();
            jdbc.sql("DELETE FROM siglim.arbitros WHERE id = :id").param("id", arbitro).update();
        }
        arbitrosCreados.clear();
    }

    // ── CedulaEnviada ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CedulaEnviada → árbitro central designado (RF-122)")
    class CedulaPendiente {

        @Test
        @DisplayName("RF-142 · H-25 criterio 1: el árbitro central designado recibe el aviso con enlace al partido; el asistente no")
        void avisaAlCentral() {
            UUID partido = partido();
            UUID central = perfilDeArbitro(designar(partido, "CENTRAL"));
            UUID asistente = perfilDeArbitro(designar(partido, "ASISTENTE"));
            OffsetDateTime plazo = OffsetDateTime.parse("2036-03-10T18:30:00Z");

            int escritos = comoUsuario(perfilConRol("CAPTURISTA"),
                    () -> oyente.alEnviarCedula(new CedulaEnviada(LIGA, UUID.randomUUID(), partido, plazo)));

            assertThat(escritos).isEqualTo(1);
            List<Aviso> avisos = avisos(central);
            assertThat(avisos).singleElement().satisfies(aviso -> {
                assertThat(aviso.evento()).isEqualTo("CEDULA_PENDIENTE");
                assertThat(aviso.titulo()).isEqualTo("Cédula pendiente de validación");
                assertThat(aviso.cuerpo()).contains("Local vs Visitante (jornada 1)", "antes del 10/03/2036 12:30");
                assertThat(aviso.enlace()).as("DEC-232").isEqualTo("/app/partidos/" + partido + "/validacion");
                assertThat(aviso.leidaEn()).isNull();
            });
            assertThat(avisos(asistente)).as("solo el central valida la cédula (H-17)").isEmpty();
        }

        @Test
        @DisplayName("ADR-0007: el perfil del árbitro sin partidos.cedula:APROBAR o desactivado no recibe el aviso")
        void sinPermisoNoRecibe() {
            UUID partido = partido();
            UUID arbitro = designar(partido, "CENTRAL");
            UUID sinRol = perfilDePersona(personaDe(arbitro));

            int escritos = comoUsuario(perfilConRol("CAPTURISTA"),
                    () -> oyente.alEnviarCedula(new CedulaEnviada(LIGA, UUID.randomUUID(), partido, null)));

            assertThat(escritos).isZero();
            assertThat(avisos(sinRol)).isEmpty();
        }

        @Test
        @DisplayName("RNF-004: sin árbitro designado no se escribe nada y la operación sigue")
        void sinDesignacion() {
            UUID partido = partido();

            int escritos = comoUsuario(perfilConRol("CAPTURISTA"),
                    () -> oyente.alEnviarCedula(new CedulaEnviada(LIGA, UUID.randomUUID(), partido, null)));

            assertThat(escritos).isZero();
        }

        @Test
        @DisplayName("ADR-0010 §1: el oyente exige la transacción de quien publica el evento")
        void exigeTransaccion() {
            UUID partido = partido();

            assertThatThrownBy(() -> oyente.alEnviarCedula(new CedulaEnviada(LIGA, UUID.randomUUID(), partido, null)))
                    .isInstanceOf(IllegalTransactionStateException.class);
        }
    }

    // ── CedulaPlazoVencido ────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CedulaPlazoVencido → Comisión de Arbitraje y árbitro central (RF-124, DEC-230)")
    class CedulaVencida {

        @Test
        @DisplayName("H-17.2 · DEC-230 · DEC-232: la Comisión y el central reciben su aviso; capturista, asistente y quien no lee avisos no")
        void avisaAComisionYCentral() {
            UUID partido = partido();
            UUID central = perfilDeArbitro(designar(partido, "CENTRAL"));
            UUID asistente = perfilDeArbitro(designar(partido, "ASISTENTE"));
            UUID comision = perfilConRol("COMISION_ARBITRAJE");
            UUID capturista = perfilConRol("CAPTURISTA");
            UUID sinAvisos = perfilConRolSinAvisos("partidos.cedula:APROBAR_VENCIDA");

            comoUsuario(EjecutorSistema.PERFIL_SISTEMA, () -> oyente.alVencerPlazoCedula(
                    new CedulaPlazoVencido(LIGA, UUID.randomUUID(), partido, OffsetDateTime.parse("2036-03-10T18:30:00Z"))));

            assertThat(avisos(comision)).singleElement().satisfies(aviso -> {
                assertThat(aviso.evento()).isEqualTo("CEDULA_VENCIDA");
                assertThat(aviso.titulo()).isEqualTo("Cédula con plazo vencido");
                assertThat(aviso.cuerpo()).isEqualTo("Venció el plazo del árbitro para validar la cédula de Local vs "
                        + "Visitante (jornada 1). La Comisión de Arbitraje ya puede aprobarla.");
                assertThat(aviso.enlace()).isEqualTo("/app/cedulas?plazoVencido=true");
            });
            assertThat(avisos(central)).singleElement().satisfies(aviso -> {
                assertThat(aviso.evento()).isEqualTo("CEDULA_VENCIDA");
                assertThat(aviso.titulo()).isEqualTo("Cédula con plazo vencido");
                assertThat(aviso.cuerpo()).isEqualTo("Venció tu plazo para validar la cédula de Local vs Visitante "
                        + "(jornada 1). Aún puedes validarla; la Comisión de Arbitraje ya puede aprobarla.");
                assertThat(aviso.enlace()).isEqualTo("/app/partidos/" + partido + "/validacion");
            });
            assertThat(avisos(capturista)).isEmpty();
            assertThat(avisos(asistente)).isEmpty();
            assertThat(avisos(sinAvisos)).as("sin notificaciones.aviso:CONSULTAR").isEmpty();
        }

        @Test
        @DisplayName("H-17.2 · DEC-230: quien es Comisión y central del partido recibe un solo aviso, el de la Comisión")
        void unoSoloSiEsAmbos() {
            UUID partido = partido();
            UUID ambos = perfilDeArbitro(designar(partido, "CENTRAL"));
            asignar(ambos, "COMISION_ARBITRAJE", "LIGA", null);

            comoUsuario(EjecutorSistema.PERFIL_SISTEMA, () -> oyente.alVencerPlazoCedula(
                    new CedulaPlazoVencido(LIGA, UUID.randomUUID(), partido, null)));

            assertThat(avisos(ambos)).singleElement().satisfies(aviso ->
                    assertThat(aviso.enlace()).isEqualTo("/app/cedulas?plazoVencido=true"));
        }

        @Test
        @DisplayName("ADR-0010 §1 · RNF-015: si la transacción de la tarea falla al confirmar, no quedan ni la marca ni los avisos")
        void reversionSinMarcaNiAvisos() {
            UUID partido = partido();
            UUID central = perfilDeArbitro(designar(partido, "CENTRAL"));
            UUID comision = perfilConRol("COMISION_ARBITRAJE");
            UUID cedula = cedulaPendiente(partido, OffsetDateTime.now().minusMinutes(1));
            // Falla al confirmar: después del UPDATE, la auditoría, el evento y los avisos.
            jdbc.sql("""
                            CREATE FUNCTION siglim.prueba_falla_al_confirmar() RETURNS trigger LANGUAGE plpgsql
                            SET search_path = siglim, pg_temp AS $$
                            BEGIN RAISE EXCEPTION 'falla al confirmar la tarea'; END $$
                            """).update();
            jdbc.sql(("CREATE CONSTRAINT TRIGGER tg_prueba_falla_al_confirmar AFTER UPDATE ON siglim.cedulas"
                    + " DEFERRABLE INITIALLY DEFERRED FOR EACH ROW WHEN (NEW.id = '%s')"
                    + " EXECUTE FUNCTION siglim.prueba_falla_al_confirmar()").formatted(cedula)).update();
            try {
                RequestContextHolder.resetRequestAttributes();
                SecurityContextHolder.clearContext();

                assertThatThrownBy(plazoCedulas::marcarVencidas).hasStackTraceContaining("falla al confirmar la tarea");
            } finally {
                jdbc.sql("DROP TRIGGER tg_prueba_falla_al_confirmar ON siglim.cedulas").update();
                jdbc.sql("DROP FUNCTION siglim.prueba_falla_al_confirmar()").update();
            }

            assertThat(jdbc.sql("SELECT plazo_vencido FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                    .query(Boolean.class).single()).isFalse();
            assertThat(avisos(comision)).isEmpty();
            assertThat(avisos(central)).isEmpty();
            jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = TIMESTAMPTZ '2999-01-01 00:00:00+00' WHERE id = :id")
                    .param("id", cedula).update();
        }
    }

    // ── CedulaDevuelta ────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CedulaDevuelta → capturista (RF-123, DEC-231)")
    class CedulaDevueltaAvisos {

        @Test
        @DisplayName("H-17.2 · DEC-231 · DEC-232: el capturista original recibe el aviso con enlace a la captura y sin las observaciones")
        void avisaAlCapturista() {
            UUID partido = partido();
            UUID capturista = perfilConRol("CAPTURISTA");
            UUID otroCapturista = perfilConRol("CAPTURISTA");

            int escritos = comoUsuario(perfilDeArbitro(designar(partido, "CENTRAL")),
                    () -> oyente.alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, capturista)));

            assertThat(escritos).isEqualTo(1);
            assertThat(avisos(capturista)).singleElement().satisfies(aviso -> {
                assertThat(aviso.evento()).isEqualTo("CEDULA_DEVUELTA");
                assertThat(aviso.titulo()).isEqualTo("Cédula devuelta");
                assertThat(aviso.cuerpo()).isEqualTo("El árbitro devolvió la cédula de Local vs Visitante (jornada 1) "
                        + "con observaciones. Revísalas, reábrela y vuelve a enviarla.");
                assertThat(aviso.enlace()).isEqualTo("/app/partidos/" + partido + "/cedula");
            });
            assertThat(avisos(otroCapturista)).isEmpty();
        }

        @Test
        @DisplayName("H-17.2 · DEC-231 [PROPUESTA]: con el capturista desactivado, lo reciben los perfiles con CAPTURAR en la liga")
        void capturistaDesactivado() {
            UUID partido = partido();
            UUID capturista = perfilConRol("CAPTURISTA");
            jdbc.sql("UPDATE siglim.perfiles SET activo = false WHERE id = :id").param("id", capturista).update();
            UUID otroCapturista = perfilConRol("CAPTURISTA");

            int escritos = comoUsuario(perfilDeArbitro(designar(partido, "CENTRAL")),
                    () -> oyente.alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, capturista)));

            assertThat(escritos).isPositive();
            assertThat(avisos(capturista)).isEmpty();
            assertThat(avisos(otroCapturista)).singleElement().satisfies(aviso ->
                    assertThat(aviso.evento()).isEqualTo("CEDULA_DEVUELTA"));
        }
    }

    // ── CobroVencido ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("CobroVencido → directiva del club deudor (RF-141)")
    class CobroVencidoAvisos {

        @Test
        @DisplayName("RF-142: al vencer un cobro con la tarea real, la directiva del club recibe el aviso; otro club y la liga no")
        void avisaALaDirectiva() {
            RequestContextHolder.resetRequestAttributes();
            UUID club = club();
            UUID directiva = perfilDeDirectiva(club);
            UUID otraDirectiva = perfilDeDirectiva(club());
            UUID tesorero = perfilConRol("TESORERO");
            LocalDate ayer = LocalDate.now(ZONA_DE_NEGOCIO).minusDays(1);
            cobroPendiente(club, ayer);

            vencimiento.vencer();

            assertThat(avisos(directiva)).singleElement().satisfies(aviso -> {
                assertThat(aviso.evento()).isEqualTo("COBRO_VENCIDO");
                assertThat(aviso.titulo()).isEqualTo("Cobro vencido");
                assertThat(aviso.cuerpo()).contains("cuota", "1,500.00", "MXN",
                        ayer.format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
                assertThat(aviso.enlace()).isEqualTo("/app/tesoreria");
            });
            assertThat(avisos(otraDirectiva)).isEmpty();
            assertThat(avisos(tesorero)).as("[PROPUESTA] la liga no recibe los avisos de cada club").isEmpty();
        }
    }

    // ── JornadaPublicada ──────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("JornadaPublicada → directivas de los clubes de la jornada (RF-121)")
    class ProgramacionPublicada {

        @Test
        @DisplayName("RF-142: cada club que juega en la jornada recibe el aviso de programación publicada")
        void avisaALosClubes() {
            UUID partido = partido();
            UUID jornada = jdbc.sql("SELECT jornada_id FROM siglim.partidos WHERE id = :id")
                    .param("id", partido).query(UUID.class).single();
            List<UUID> clubes = jdbc.sql("""
                            SELECT e.club_id FROM siglim.partidos p
                              JOIN siglim.equipos e ON e.id IN (p.equipo_local_id, p.equipo_visitante_id)
                             WHERE p.id = :id
                            """).param("id", partido).query(UUID.class).list();
            UUID local = perfilDeDirectiva(clubes.get(0));
            UUID visitante = perfilDeDirectiva(clubes.get(1));
            UUID ajena = perfilDeDirectiva(club());
            UUID presidente = perfilConRol("PRESIDENTE");

            int escritos = comoUsuario(presidente,
                    () -> oyente.alPublicarJornada(new JornadaPublicada(LIGA, jornada, presidente)));

            assertThat(escritos).isEqualTo(2);
            for (UUID directiva : List.of(local, visitante)) {
                assertThat(avisos(directiva)).singleElement().satisfies(aviso -> {
                    assertThat(aviso.evento()).isEqualTo("PROGRAMACION_PUBLICADA");
                    assertThat(aviso.cuerpo()).startsWith("Se publicó la jornada 1 de Categoría ").contains("– A.");
                    assertThat(aviso.enlace()).isEqualTo("/app/programacion/jornadas");
                });
            }
            assertThat(avisos(ajena)).isEmpty();
            assertThat(avisos(presidente)).isEmpty();
        }

        @Test
        @DisplayName("ADR-0010 §1: si la publicación se revierte, sus avisos también")
        void reversionSinAvisos() {
            UUID partido = partido();
            UUID jornada = jdbc.sql("SELECT jornada_id FROM siglim.partidos WHERE id = :id")
                    .param("id", partido).query(UUID.class).single();
            UUID club = jdbc.sql("""
                            SELECT e.club_id FROM siglim.partidos p JOIN siglim.equipos e ON e.id = p.equipo_local_id
                             WHERE p.id = :id
                            """).param("id", partido).query(UUID.class).single();
            UUID directiva = perfilDeDirectiva(club);
            UUID presidente = perfilConRol("PRESIDENTE");

            assertThatThrownBy(() -> comoUsuario(presidente, () -> {
                assertThat(oyente.alPublicarJornada(new JornadaPublicada(LIGA, jornada, presidente))).isEqualTo(1);
                throw new IllegalStateException("falla posterior de la publicación");
            })).isInstanceOf(IllegalStateException.class);

            assertThat(avisos(directiva)).isEmpty();
        }
    }

    // ── Consulta y lectura ────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Consulta y lectura de los avisos propios (convenciones de API §6.14)")
    class ConsultaYLectura {

        @Test
        @DisplayName("RF-142: lista solo los avisos propios, más recientes primero, con el conteo de no leídos")
        void listaLosPropios() {
            UUID usuario = perfilConRol("CAPTURISTA");
            UUID otro = perfilConRol("CAPTURISTA");
            UUID viejo = aviso(usuario, "2036-01-01T10:00:00Z", true);
            UUID nuevo = aviso(usuario, "2036-01-02T10:00:00Z", false);
            aviso(otro, "2036-01-03T10:00:00Z", false);

            AvisosDelUsuario todos = como(usuario, () -> servicio.listar(null, 0, 20));
            AvisosDelUsuario noLeidos = como(usuario, () -> servicio.listar(false, 0, 20));

            assertThat(todos.pagina().contenido()).extracting(NotificacionDto::id).containsExactly(nuevo, viejo);
            assertThat(todos.pagina().totalElementos()).isEqualTo(2);
            assertThat(todos.noLeidas()).isEqualTo(1);
            assertThat(noLeidos.pagina().contenido()).extracting(NotificacionDto::id).containsExactly(nuevo);
        }

        @Test
        @DisplayName("H-25 criterio 2: abrir un aviso lo deja leído y conserva la primera lectura")
        void marcarLeida() {
            UUID usuario = perfilConRol("CAPTURISTA");
            UUID id = aviso(usuario, "2036-01-02T10:00:00Z", false);

            NotificacionDto primera = como(usuario, () -> servicio.marcarLeida(id));
            NotificacionDto segunda = como(usuario, () -> servicio.marcarLeida(id));

            assertThat(primera.leidaEn()).isNotNull();
            assertThat(segunda.leidaEn()).isEqualTo(primera.leidaEn());
            assertThat(segunda.enlace()).isEqualTo("/app/partidos/prueba");
            assertThat(como(usuario, () -> servicio.listar(null, 0, 20)).noLeidas()).isZero();
        }

        @Test
        @DisplayName("VAL-024: el aviso de otro usuario responde 404 y no se marca")
        void ajenoEs404() {
            UUID usuario = perfilConRol("CAPTURISTA");
            UUID ajeno = aviso(perfilConRol("CAPTURISTA"), "2036-01-02T10:00:00Z", false);

            assertThatThrownBy(() -> como(usuario, () -> servicio.marcarLeida(ajeno)))
                    .isInstanceOf(RecursoNoEncontradoException.class);
            assertThat(jdbc.sql("SELECT leida_en IS NULL FROM siglim.notificaciones WHERE id = :id").param("id", ajeno)
                    .query(Boolean.class).single()).isTrue();
        }

        @Test
        @DisplayName("RF-142: marcar todas deja leídos solo los propios y responde cuántos cambió")
        void marcarTodas() {
            UUID usuario = perfilConRol("CAPTURISTA");
            UUID otro = perfilConRol("CAPTURISTA");
            aviso(usuario, "2036-01-01T10:00:00Z", false);
            aviso(usuario, "2036-01-02T10:00:00Z", false);
            aviso(usuario, "2036-01-03T10:00:00Z", true);
            aviso(otro, "2036-01-03T10:00:00Z", false);

            LecturaMasivaDto resultado = como(usuario, servicio::marcarTodas);

            assertThat(resultado.marcadas()).isEqualTo(2);
            assertThat(como(usuario, () -> servicio.listar(false, 0, 20)).pagina().contenido()).isEmpty();
            assertThat(como(otro, () -> servicio.listar(false, 0, 20)).pagina().contenido()).hasSize(1);
        }

        @Test
        @DisplayName("VAL-015: sin notificaciones.aviso:CONSULTAR responde 403")
        void sinPermiso() {
            UUID sinRol = jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES ('Sin rol') RETURNING id")
                    .query(UUID.class).single();

            assertThatThrownBy(() -> como(sinRol, () -> servicio.listar(null, 0, 20)))
                    .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                        assertThat(error.codigo()).isEqualTo("VAL-015");
                        assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
                    });
        }

        @Test
        @DisplayName("Convenciones §4: el tamaño de página va de 1 a 100")
        void tamanoInvalido() {
            UUID usuario = perfilConRol("CAPTURISTA");

            assertThatThrownBy(() -> como(usuario, () -> servicio.listar(null, 0, 101)))
                    .isInstanceOfSatisfying(ReglaNegocioException.class,
                            error -> assertThat(error.codigo()).isEqualTo("VALIDACION"));
        }
    }

    // ── Correo de los avisos (B-32.1) ─────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Correo de los avisos: bandeja de salida y despacho (B-32.1, RF-143, ADR-0010)")
    class CorreoDeLosAvisos {

        /** El oyente con el correo habilitado; el del contexto lo tiene apagado (BaseDatosPrueba, DEC-280). */
        private OyenteAvisos oyenteConCorreo() {
            return new OyenteAvisos(repositorioAvisos, repositorioCorreos,
                    new PropiedadesCorreo(true, "avisos@siglim.test", 20, null), propiedadesInvitacion);
        }

        private EnvioCorreosService despachador(EnvioCorreo envio) {
            return new EnvioCorreosService(repositorioCorreos, envio, ejecutorSistema, transacciones,
                    Clock.systemUTC(), new PropiedadesCorreo(false, null, 100, null), false);
        }

        @Test
        @DisplayName("DEC-267 · DEC-269: la devolución del árbitro (ámbito PROPIO) encola el correo del capturista con su plantilla y el enlace absoluto")
        void encolaAunqueRlsOculteElPerfil() {
            UUID partido = partido();
            UUID capturista = perfilConRol("CAPTURISTA");
            String correo = conCorreo(capturista);
            UUID otroCapturista = perfilConRol("CAPTURISTA");
            conCorreo(otroCapturista);

            comoUsuario(perfilDeArbitro(designar(partido, "CENTRAL")), () -> oyenteConCorreo()
                    .alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, capturista)));

            assertThat(correos(capturista)).singleElement().satisfies(fila -> {
                assertThat(fila.destinatario()).isEqualTo(correo);
                assertThat(fila.asunto()).isEqualTo("SIGLIM · Cédula devuelta");
                assertThat(fila.cuerpo()).startsWith("Hola:\n\nEl árbitro devolvió la cédula de Local vs Visitante "
                                + "(jornada 1)")
                        .contains("Corrige la cédula y vuelve a enviarla en SIGLIM:\n"
                                + propiedadesInvitacion.origenFrontend() + "/app/partidos/" + partido + "/cedula")
                        .endsWith(PlantillaCorreo.PIE + "\n");
                assertThat(fila.estado()).isEqualTo("PENDIENTE");
                assertThat(fila.intentos()).isZero();
            });
            assertThat(correos(otroCapturista)).isEmpty();
        }

        @Test
        @DisplayName("DEC-267: sin correo en el perfil o con el correo apagado se escribe el aviso pero no se encola nada")
        void sinCorreoNoEncola() {
            UUID partido = partido();
            UUID sinCorreo = perfilConRol("CAPTURISTA");
            UUID conCorreoApagado = perfilConRol("CAPTURISTA");
            conCorreo(conCorreoApagado);
            UUID arbitro = perfilDeArbitro(designar(partido, "CENTRAL"));

            comoUsuario(arbitro, () -> oyenteConCorreo()
                    .alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, sinCorreo)));
            comoUsuario(arbitro, () -> oyente
                    .alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, conCorreoApagado)));

            assertThat(avisos(sinCorreo)).hasSize(1);
            assertThat(avisos(conCorreoApagado)).hasSize(1);
            assertThat(correos(sinCorreo)).isEmpty();
            assertThat(correos(conCorreoApagado)).isEmpty();
        }

        @Test
        @DisplayName("RNF-004 · ADR-0010 §1: si la operación se revierte, no quedan ni el aviso ni su correo")
        void reversionSinCorreo() {
            UUID partido = partido();
            UUID capturista = perfilConRol("CAPTURISTA");
            conCorreo(capturista);
            UUID arbitro = perfilDeArbitro(designar(partido, "CENTRAL"));
            iniciarSesion(arbitro);

            new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
                oyenteConCorreo().alDevolverCedula(new CedulaDevuelta(LIGA, UUID.randomUUID(), partido, capturista));
                estado.setRollbackOnly();
            });

            assertThat(avisos(capturista)).isEmpty();
            assertThat(correos(capturista)).isEmpty();
        }

        @Test
        @DisplayName("ADR-0010 §2 · DEC-268: como el perfil Sistema envía lo pendiente, reprograma un fallo y deja FALLIDO el quinto, sin el correo en el error")
        void despachaYReintenta() {
            String exito = "exito-" + UUID.randomUUID() + "@siglim.test";
            String falla = "falla-" + UUID.randomUUID() + "@siglim.test";
            String ultimo = "ultimo-" + UUID.randomUUID() + "@siglim.test";
            UUID enviado = correoPendiente(exito, 0);
            UUID reintento = correoPendiente(falla, 0);
            UUID agotado = correoPendiente(ultimo, 4);
            List<String> entregados = new ArrayList<>();
            OffsetDateTime antes = OffsetDateTime.now();
            // La tarea corre en el planificador, sin petición HTTP ni sesión (EjecutorSistema).
            RequestContextHolder.resetRequestAttributes();
            SecurityContextHolder.clearContext();

            despachador((destinatario, asunto, cuerpo) -> {
                if (destinatario.equals(falla) || destinatario.equals(ultimo)) {
                    throw new IllegalStateException("550 Message rejected: Email address is not verified: " + destinatario);
                }
                entregados.add(destinatario);
            }).enviarPendientes();

            assertThat(entregados).contains(exito).doesNotContain(falla, ultimo);
            assertThat(fila(enviado)).satisfies(fila -> {
                assertThat(fila.estado()).isEqualTo("ENVIADO");
                assertThat(fila.intentos()).isEqualTo(1);
                assertThat(fila.enviadoEn()).isNotNull();
            });
            assertThat(fila(reintento)).satisfies(fila -> {
                assertThat(fila.estado()).isEqualTo("PENDIENTE");
                assertThat(fila.intentos()).isEqualTo(1);
                assertThat(fila.proximoIntentoEn()).isAfter(antes.plusSeconds(50));
                assertThat(fila.ultimoError()).isEqualTo("IllegalStateException: 550 Message rejected: Email address "
                        + "is not verified: <correo>");
            });
            assertThat(fila(agotado)).satisfies(fila -> {
                assertThat(fila.estado()).isEqualTo("FALLIDO");
                assertThat(fila.intentos()).isEqualTo(5);
                assertThat(fila.ultimoError()).doesNotContain(ultimo);
            });
        }

        private String conCorreo(UUID perfil) {
            String correo = "perfil-" + UUID.randomUUID() + "@siglim.test";
            jdbc.sql("UPDATE siglim.perfiles SET correo = :correo WHERE id = :id")
                    .param("correo", correo).param("id", perfil).update();
            return correo;
        }

        private UUID correoPendiente(String destinatario, int intentos) {
            return jdbc.sql("""
                            INSERT INTO siglim.correos_salientes (destinatario, asunto, cuerpo, intentos, proximo_intento_en)
                            VALUES (:destinatario, 'SIGLIM · Prueba', 'Cuerpo de prueba', :intentos, now() - interval '1 minute')
                            RETURNING id
                            """).param("destinatario", destinatario).param("intentos", intentos)
                    .query(UUID.class).single();
        }

        private List<Correo> correos(UUID perfil) {
            return jdbc.sql("""
                            SELECT c.destinatario, c.asunto, c.cuerpo, CAST(c.estado AS text) AS estado, c.intentos,
                                   c.proximo_intento_en, c.ultimo_error, c.enviado_en
                              FROM siglim.correos_salientes c
                              JOIN siglim.notificaciones n ON n.id = c.notificacion_id
                             WHERE n.perfil_id = :perfil
                            """).param("perfil", perfil).query(Correo.class).list();
        }

        private Correo fila(UUID id) {
            return jdbc.sql("""
                            SELECT destinatario, asunto, cuerpo, CAST(estado AS text) AS estado, intentos,
                                   proximo_intento_en, ultimo_error, enviado_en
                              FROM siglim.correos_salientes WHERE id = :id
                            """).param("id", id).query(Correo.class).single();
        }
    }

    private record Correo(String destinatario, String asunto, String cuerpo, String estado, int intentos,
            OffsetDateTime proximoIntentoEn, String ultimoError, OffsetDateTime enviadoEn) {
    }

    // ── Apoyo ─────────────────────────────────────────────────────────────────────────────────

    private <T> T comoUsuario(UUID perfil, Supplier<T> accion) {
        iniciarSesion(perfil);
        return new TransactionTemplate(transacciones).execute(estado -> accion.get());
    }

    private <T> T como(UUID perfil, Supplier<T> accion) {
        iniciarSesion(perfil);
        return accion.get();
    }

    private UUID partido() {
        UUID cancha = jdbc.sql("""
                        INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario)
                        VALUES (:liga, :nombre, 'UNIDAD_DEPORTIVA', 'LIGA') RETURNING id
                        """).param("liga", LIGA).param("nombre", "Cancha " + UUID.randomUUID())
                .query(UUID.class).single();
        // Cada partido en un horario propio para que el árbitro no choque consigo mismo (RF-039).
        OffsetDateTime inicio = OffsetDateTime.parse("2036-03-08T10:00:00-06:00")
                .plusDays(ThreadLocalRandom.current().nextInt(1, 3000));
        return new PartidosPrueba(jdbc).programar(cancha, inicio);
    }

    /** Árbitro validado de un club ajeno al partido, designado con esa función. */
    private UUID designar(UUID partido, String funcion) {
        UUID persona = persona();
        UUID arbitro = jdbc.sql("""
                        INSERT INTO siglim.arbitros (persona_id, club_id, estado) VALUES (:persona, :club, 'VALIDADO')
                        RETURNING id
                        """).param("persona", persona).param("club", club()).query(UUID.class).single();
        arbitrosCreados.add(arbitro);
        jdbc.sql("""
                        INSERT INTO siglim.designaciones (partido_id, arbitro_id, funcion)
                        VALUES (:partido, :arbitro, CAST(:funcion AS siglim.funcion_arbitral))
                        """).param("partido", partido).param("arbitro", arbitro).param("funcion", funcion).update();
        return arbitro;
    }

    private UUID personaDe(UUID arbitro) {
        return jdbc.sql("SELECT persona_id FROM siglim.arbitros WHERE id = :id").param("id", arbitro)
                .query(UUID.class).single();
    }

    /** Perfil de la persona del árbitro con el rol ARBITRO de ámbito propio. */
    private UUID perfilDeArbitro(UUID arbitro) {
        UUID perfil = perfilDePersona(personaDe(arbitro));
        asignar(perfil, "ARBITRO", "PROPIO", null);
        return perfil;
    }

    private UUID perfilDePersona(UUID persona) {
        return jdbc.sql("""
                        INSERT INTO siglim.perfiles (persona_id, nombre_mostrado) VALUES (:persona, 'Árbitro de prueba')
                        RETURNING id
                        """).param("persona", persona).query(UUID.class).single();
    }

    private UUID persona() {
        String curp = "XEXA" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
                + "HMNXXX" + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
        return jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Árbitro', 'Prueba', 'Aviso', DATE '1990-01-01') RETURNING id
                        """).param("curp", curp).query(UUID.class).single();
    }

    private UUID club() {
        return jdbc.sql("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :nombre) RETURNING id")
                .param("liga", LIGA).param("nombre", "Club avisos " + UUID.randomUUID())
                .query(UUID.class).single();
    }

    private void cobroPendiente(UUID club, LocalDate fechaLimite) {
        jdbc.sql("""
                        INSERT INTO siglim.cobros (liga_id, club_id, tipo, concepto, monto, periodo_inicio, fecha_limite)
                        VALUES (:liga, :club, 'MANUAL', 'Cuota de prueba', :monto, :inicio, :limite)
                        """)
                .param("liga", LIGA).param("club", club).param("monto", new BigDecimal("1500.00"))
                .param("inicio", fechaLimite.minusDays(30)).param("limite", fechaLimite).update();
    }

    private UUID perfilConRol(String rol) {
        UUID perfil = jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES (:nombre) RETURNING id")
                .param("nombre", rol + " de prueba").query(UUID.class).single();
        asignar(perfil, rol, "LIGA", null);
        return perfil;
    }

    /** Perfil con un rol de liga creado para la prueba que solo otorga {@code permiso}, sin leer avisos. */
    private UUID perfilConRolSinAvisos(String permiso) {
        String codigo = "PRUEBA_" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        jdbc.sql("""
                        INSERT INTO siglim.roles (liga_id, codigo, nombre, ambito_predeterminado)
                        VALUES (:liga, :codigo, 'Rol de prueba sin avisos', 'LIGA')
                        """).param("liga", LIGA).param("codigo", codigo).update();
        jdbc.sql("""
                        INSERT INTO siglim.rol_permisos (rol_id, permiso_id)
                        SELECT r.id, p.id FROM siglim.roles r, siglim.permisos p
                         WHERE r.liga_id = :liga AND r.codigo = :codigo AND p.codigo = :permiso
                        """).param("liga", LIGA).param("codigo", codigo).param("permiso", permiso).update();
        UUID perfil = jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES ('Sin avisos') RETURNING id")
                .query(UUID.class).single();
        asignar(perfil, codigo, "LIGA", null);
        return perfil;
    }

    /**
     * Cédula {@code PENDIENTE_VALIDACION} del partido con el plazo indicado, por SQL y con los triggers
     * apagados ({@code session_replication_role = replica}): solo la necesita la tarea del plazo.
     */
    private UUID cedulaPendiente(UUID partido, OffsetDateTime plazo) {
        UUID capturista = perfilConRol("CAPTURISTA");
        return conTriggersApagados(() -> jdbc.sql("""
                        INSERT INTO siglim.cedulas (partido_id, estado, capturista_id, goles_local, goles_visitante,
                                                    enviada_en, plazo_vence_en)
                        VALUES (:partido, 'PENDIENTE_VALIDACION', :capturista, 1, 0, :plazo, :plazo)
                        RETURNING id
                        """)
                .param("partido", partido).param("capturista", capturista).param("plazo", plazo)
                .query(UUID.class).single());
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

    private UUID perfilDeDirectiva(UUID club) {
        UUID perfil = jdbc.sql("INSERT INTO siglim.perfiles (nombre_mostrado) VALUES ('Directiva de prueba') RETURNING id")
                .query(UUID.class).single();
        asignar(perfil, "DIRECTIVA_CLUB", "CLUB", club);
        return perfil;
    }

    private void asignar(UUID perfil, String rol, String ambito, UUID club) {
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, id, liga_id, CAST(:ambito AS siglim.ambito), :club FROM siglim.roles WHERE codigo = :rol
                        """)
                .param("perfil", perfil).param("rol", rol).param("ambito", ambito).param("club", club).update();
    }

    /** Aviso insertado como dueño del esquema con fecha fija; leído o no. */
    private UUID aviso(UUID perfil, String creadaEn, boolean leida) {
        return jdbc.sql("""
                        INSERT INTO siglim.notificaciones (perfil_id, evento, titulo, enlace, creada_en, leida_en)
                        VALUES (:perfil, 'CEDULA_PENDIENTE', 'Aviso de prueba', '/app/partidos/prueba', :creada,
                                CASE WHEN :leida THEN CAST(:creada AS timestamptz) END)
                        RETURNING id
                        """)
                .param("perfil", perfil).param("creada", OffsetDateTime.parse(creadaEn)).param("leida", leida)
                .query(UUID.class).single();
    }

    private List<Aviso> avisos(UUID perfil) {
        return jdbc.sql("""
                        SELECT evento, titulo, cuerpo, enlace, leida_en FROM siglim.notificaciones
                         WHERE perfil_id = :perfil ORDER BY creada_en
                        """).param("perfil", perfil).query(Aviso.class).list();
    }

    private static void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private record Aviso(String evento, String titulo, String cuerpo, String enlace, OffsetDateTime leidaEn) {
    }
}
