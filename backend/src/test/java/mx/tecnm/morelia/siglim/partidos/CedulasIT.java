package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.EstadoExpediente;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesService;
import mx.tecnm.morelia.siglim.disciplina.FiltroExpedientes;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest;
import mx.tecnm.morelia.siglim.partidos.GuardarAlineacionesRequest.JugadorRequest;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * H-16.1 contra PostgreSQL real: abrir la cédula de un partido en curso, guardar la alineación con la
 * elegibilidad de cada jugador (RF-019, RF-110, VAL-018) y el marcador con la no presentación por
 * default de los parámetros vigentes (RF-126, DEC-24, DEC-72). H-16.2: eventos, incidencias,
 * observaciones y el envío a validación con VAL-020 y el bloqueo fuera de captura (RF-122). Los triggers
 * {@code tg_cedulas_validar}, {@code tg_alineaciones_validar} y {@code tg_cedula_en_captura} se comprueban
 * como última garantía. H-17.1: aprobación del central y de la Comisión con la oficialización del resultado
 * (RF-048, RF-125), devolución y reapertura, separación de funciones (VAL-021), bandeja y consulta del árbitro
 * (criterios 1 a 5 de H-17, DEC-221 a DEC-226). H-27.1: la aprobación abre los expedientes de las incidencias
 * cuyo tipo lo pide, con folio consecutivo aunque el árbitro no vea los expedientes por RLS (RF-057, RF-058).
 */
class CedulasIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final OffsetDateTime INICIO = OffsetDateTime.parse("2036-03-08T10:00:00-06:00");

    @Autowired
    private CedulaService servicio;

    @Autowired
    private ExpedientesService expedientes;

    @Autowired
    private MotivoOperacion motivoOperacion;

    @Autowired
    private PlatformTransactionManager transacciones;

    private Escenario escenario;

    private final List<UUID> arbitrosCreados = new ArrayList<>();

    @BeforeEach
    void prepararEscenario() {
        escenario = escenario();
    }

    /** Como FechaIT: no deja árbitros validados que alteren los listados de ArbitrosIT ni la designación automática. */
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

    // ── Abrir ───────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-046 · RF-025: la cédula se abre con el partido en curso, una sola vez y con la sesión como capturista")
    void abrirCedula() {
        UUID capturista = iniciarSesion(perfilConRol("CAPTURISTA"));
        esperarError(() -> servicio.abrir(escenario.partido()), "RF-046", HttpStatus.CONFLICT);

        iniciarPartido(escenario.partido());
        CedulaDto cedula = servicio.abrir(escenario.partido());

        assertThat(cedula.estado()).isEqualTo(EstadoCedula.EN_CAPTURA);
        assertThat(cedula.capturista().id()).isEqualTo(capturista);
        assertThat(cedula.partido().estado()).isEqualTo(EstadoPartido.EN_CURSO);
        assertThat(cedula.partido().inicio()).isEqualTo(INICIO);
        assertThat(cedula.marcador().golesLocal()).isNull();
        assertThat(servicio.consultar(escenario.partido()).id()).isEqualTo(cedula.id());
        assertThat(accionesAuditadas(cedula.id())).containsExactly("ABRIR_CEDULA");
        assertThat(jdbc.sql("SELECT estado_nuevo::text FROM siglim.cedula_estado_historial WHERE cedula_id = :id")
                .param("id", cedula.id()).query(String.class).list()).containsExactly("EN_CAPTURA");

        esperarError(() -> servicio.abrir(escenario.partido()), "DUPLICADO", HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("VAL-015: una cuenta sin partidos.cedula:CAPTURAR no abre la cédula")
    void abrirSinPermiso() {
        iniciarPartido(escenario.partido());
        iniciarSesion(perfilConRol("PROGRAMADOR"));

        esperarError(() -> servicio.abrir(escenario.partido()), "VAL-015", HttpStatus.FORBIDDEN);
    }

    // ── Alineación ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-019 · RF-110: guarda la alineación y marca al jugador de la categoría inmediata inferior")
    void guardarAlineacion() {
        UUID cedula = abrirCedula(escenario);

        CedulaDto guardada = servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true),
                new JugadorRequest(escenario.localSegunda(), escenario.equipoLocal(), 14, false),
                new JugadorRequest(escenario.visitantePrimera(), escenario.equipoVisitante(), 9, true))));

        assertThat(guardada.alineaciones()).hasSize(3);
        assertThat(guardada.alineaciones()).filteredOn(jugador -> jugador.registroJugadorId().equals(escenario.localSegunda()))
                .singleElement().satisfies(jugador -> {
                    assertThat(jugador.categoriaSuperior()).isTrue();
                    assertThat(jugador.titular()).isFalse();
                    assertThat(jugador.nombre()).isEqualTo("Segundo Halcón Prueba");
                });
        assertThat(guardada.alineaciones()).filteredOn(jugador -> !jugador.categoriaSuperior()).hasSize(2);
        assertThat(guardada.alineaciones().getFirst().equipoId()).as("el local va primero")
                .isEqualTo(escenario.equipoLocal());
        assertThat(accionesAuditadas(cedula)).containsExactly("ABRIR_CEDULA", "CAPTURAR_ALINEACION");

        CedulaDto reemplazada = servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 7, true))));
        assertThat(reemplazada.alineaciones()).singleElement().satisfies(jugador ->
                assertThat(jugador.numeroPlayera()).isEqualTo(7));
    }

    @Test
    @DisplayName("VAL-002 · RF-019 · VAL-018 · RF-025: un error por jugador no elegible y no se guarda nadie")
    void alineacionNoElegible() {
        UUID cedula = abrirCedula(escenario);

        assertThatThrownBy(() -> servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true),
                new JugadorRequest(escenario.pendiente(), escenario.equipoLocal(), 11, true),
                new JugadorRequest(escenario.visitanteSegunda(), escenario.equipoLocal(), 12, true),
                new JugadorRequest(escenario.visitantePrimera(), escenario.equipoAjeno(), 9, true)))))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.codigo()).isEqualTo("VAL-002");
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> errores = (List<Map<String, Object>>) error.propiedades().get("errores");
                    assertThat(errores).extracting(e -> e.get("codigo")).containsExactly("RF-019", "VAL-018", "RF-025");
                    assertThat(errores).extracting(e -> e.get("indice")).containsExactly(1, 2, 3);
                    assertThat(errores.getFirst().get("mensaje")).asString()
                            .contains("«Pendiente Halcón Prueba»").contains("pendiente de validación");
                });
        assertThat(alineados(cedula)).isZero();
    }

    @Test
    @DisplayName("RF-019 · VAL-018: el trigger rechaza una alineación no elegible insertada sin el servicio")
    void triggerDeElegibilidad() {
        UUID cedula = abrirCedula(escenario);

        assertThatThrownBy(() -> insertarAlineacion(cedula, escenario.pendiente(), escenario.equipoLocal()))
                .hasStackTraceContaining("RF-019");
        assertThatThrownBy(() -> insertarAlineacion(cedula, escenario.visitanteSegunda(), escenario.equipoLocal()))
                .hasStackTraceContaining("VAL-018");
        assertThat(alineados(cedula)).isZero();
    }

    // ── Marcador ────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-047 · RF-126 · DEC-72: guarda el marcador y la no presentación con el default de la versión vigente")
    void guardarMarcador() {
        UUID cedula = abrirCedula(escenario);

        CedulaDto normal = servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        assertThat(normal.marcador().golesLocal()).isEqualTo(2);
        assertThat(normal.marcador().golesVisitante()).isEqualTo(1);
        assertThat(normal.marcador().porDefault()).isFalse();

        CedulaDto noPresentado = servicio.guardarMarcador(cedula,
                new GuardarMarcadorRequest(null, null, null, null, escenario.equipoVisitante()));
        assertThat(noPresentado.marcador().golesLocal()).as("3-0 [DEMO] de la primera versión").isEqualTo(3);
        assertThat(noPresentado.marcador().golesVisitante()).isZero();
        assertThat(noPresentado.marcador().porDefault()).isTrue();
        assertThat(noPresentado.marcador().valorDemo()).isTrue();
        assertThat(noPresentado.marcador().noPresentado().id()).isEqualTo(escenario.equipoVisitante());

        jdbc.sql("""
                        INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo, goles_default_ganador,
                                                                 goles_default_perdedor, es_demo)
                        VALUES (:temporada, 2, 'Reglamento de prueba', 2, 0, false)
                        """).param("temporada", escenario.temporada()).update();
        CedulaDto conReglamento = servicio.guardarMarcador(cedula,
                new GuardarMarcadorRequest(null, null, null, null, escenario.equipoLocal()));
        assertThat(conReglamento.marcador().golesLocal()).isZero();
        assertThat(conReglamento.marcador().golesVisitante()).isEqualTo(2);
        assertThat(conReglamento.marcador().valorDemo()).isFalse();

        esperarError(() -> servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, 4, 3, null)),
                "RF-047", HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(accionesAuditadas(cedula))
                .containsExactly("ABRIR_CEDULA", "CAPTURAR_MARCADOR", "CAPTURAR_MARCADOR", "CAPTURAR_MARCADOR");
    }

    // ── Contenido solo en captura ───────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-122: en validación ni el servicio ni la base modifican la alineación ni el marcador")
    void soloEnCaptura() {
        UUID cedula = abrirCedula(escenario);
        servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true),
                new JugadorRequest(escenario.visitantePrimera(), escenario.equipoVisitante(), 9, true))));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(1, 0, null, null, null));
        enTransaccion(() -> { // con la sesión del Capturista, como lo hará el envío de H-16.2
            motivoOperacion.fijar("Envío de prueba a validación");
            jdbc.sql("UPDATE siglim.cedulas SET estado = 'PENDIENTE_VALIDACION' WHERE id = :id")
                    .param("id", cedula).update();
        });

        esperarError(() -> servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(3, 0, null, null, null)),
                "RF-122", HttpStatus.CONFLICT);
        esperarError(() -> servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of())),
                "RF-122", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> jdbc.sql("DELETE FROM siglim.alineaciones WHERE cedula_id = :id")
                .param("id", cedula).update()).hasStackTraceContaining("RF-122");
        assertThat(alineados(cedula)).isEqualTo(2);
    }

    // ── Jugadores disponibles (H-16.3) ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-172: el Capturista ve los jugadores de los dos equipos y de la categoría inferior, con su elegibilidad")
    void jugadoresDisponibles() {
        UUID cedula = abrirCedula(escenario);

        List<JugadorDisponibleDto> jugadores = servicio.jugadoresDisponibles(cedula);

        assertThat(jugadores).extracting(JugadorDisponibleDto::nombre).containsExactly(
                "Pendiente Halcón Prueba", "Primer Halcón Prueba", "Segundo Halcón Prueba",
                "Primer Toro Prueba", "Segundo Toro Prueba");
        assertThat(jugadores.getFirst()).satisfies(pendiente -> {
            assertThat(pendiente.elegible()).isFalse();
            assertThat(pendiente.causa().codigo()).isEqualTo("RF-019");
        });
        assertThat(jugadores.get(2)).satisfies(deSegunda -> {
            assertThat(deSegunda.categoriaSuperior()).isTrue();
            assertThat(deSegunda.equipoId()).isEqualTo(escenario.equipoLocal());
            assertThat(deSegunda.elegible()).isTrue();
        });
        assertThat(jugadores.get(4).equipoId()).isEqualTo(escenario.equipoVisitante());

        assertThat(servicio.tiposIncidencia(cedula)).extracting(CedulaDto.TipoIncidenciaDto::nombre)
                .contains("Amonestación", "Expulsión", "Riña");

        iniciarSesion(perfilConRol("ARBITRO"));
        esperarError(() -> servicio.jugadoresDisponibles(cedula), "VAL-015", HttpStatus.FORBIDDEN);
        esperarError(() -> servicio.tiposIncidencia(cedula), "VAL-015", HttpStatus.FORBIDDEN);
    }

    // ── Eventos, incidencias y envío (H-16.2) ───────────────────────────────────────────────────

    @Test
    @DisplayName("RF-025 · RF-026: registra gol, tarjeta, sustitución e incidencia con involucrados, y quita un evento")
    void eventosEIncidencias() {
        UUID cedula = abrirCedula(escenario);
        CedulaDto alineada = alinearAmbos(cedula);
        UUID primerHalcon = fila(alineada, escenario.localPrimera());
        UUID segundoHalcon = fila(alineada, escenario.localSegunda());
        UUID primerToro = fila(alineada, escenario.visitantePrimera());

        CedulaDto conGol = servicio.registrarEvento(cedula,
                new RegistrarEventoRequest(TipoEventoCedula.GOL, 12, primerHalcon, null, "Tiro libre"));
        servicio.registrarEvento(cedula, new RegistrarEventoRequest(TipoEventoCedula.TARJETA_AMARILLA, 40, primerToro,
                null, null));
        servicio.registrarEvento(cedula, new RegistrarEventoRequest(TipoEventoCedula.SUSTITUCION, 60, primerHalcon,
                segundoHalcon, null));
        CedulaDto conIncidencia = servicio.registrarIncidencia(cedula, new RegistrarIncidenciaRequest(
                tipoIncidencia("EXPULSION"), 75, "Agresión a un rival después de la jugada",
                List.of(new RegistrarIncidenciaRequest.InvolucradoRequest(persona(escenario.visitantePrimera()), null),
                        new RegistrarIncidenciaRequest.InvolucradoRequest(null, escenario.equipoVisitante()))));

        assertThat(conIncidencia.eventos()).extracting(CedulaDto.EventoDto::tipo).containsExactly(
                TipoEventoCedula.GOL, TipoEventoCedula.TARJETA_AMARILLA, TipoEventoCedula.SUSTITUCION);
        assertThat(conIncidencia.eventos().get(0)).satisfies(gol -> {
            assertThat(gol.equipoId()).as("el equipo sale de la alineación").isEqualTo(escenario.equipoLocal());
            assertThat(gol.jugador().nombre()).isEqualTo("Primer Halcón Prueba");
        });
        assertThat(conIncidencia.eventos().get(2).entra().nombre()).isEqualTo("Segundo Halcón Prueba");
        assertThat(conIncidencia.incidencias()).singleElement().satisfies(incidencia -> {
            assertThat(incidencia.tipo().abreExpediente()).isTrue();
            assertThat(incidencia.involucrados()).extracting(CedulaDto.InvolucradoDto::equipoId)
                    .containsExactly(escenario.equipoVisitante(), null);
            assertThat(incidencia.involucrados()).extracting(CedulaDto.InvolucradoDto::nombre)
                    .satisfiesExactly(equipo -> assertThat(equipo).startsWith("Toros Primera"),
                            jugador -> assertThat(jugador).isEqualTo("Primer Toro Prueba"));
        });

        UUID gol = conGol.eventos().getFirst().id();
        servicio.eliminarEvento(cedula, gol);
        assertThat(servicio.consultar(escenario.partido()).eventos()).extracting(CedulaDto.EventoDto::id)
                .doesNotContain(gol).hasSize(2);
        assertThat(accionesAuditadas(cedula)).containsSubsequence("REGISTRAR_EVENTO_CEDULA",
                "REGISTRAR_INCIDENCIA_CEDULA", "ELIMINAR_EVENTO_CEDULA");
        esperarError(() -> servicio.registrarEvento(cedula,
                new RegistrarEventoRequest(TipoEventoCedula.SUSTITUCION, 70, primerHalcon, primerToro, null)),
                "RF-025", HttpStatus.UNPROCESSABLE_CONTENT);
    }

    @Test
    @DisplayName("VAL-020 · RF-122: la cédula incompleta no se envía; completa pasa a validación y ya no se edita")
    void enviarCedula() {
        UUID cedula = abrirCedula(escenario);

        assertThatThrownBy(() -> servicio.enviar(cedula)).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.codigo()).isEqualTo("VAL-020");
            assertThat(error.estado()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> faltantes = (List<Map<String, Object>>) error.propiedades().get("faltantes");
            assertThat(faltantes).extracting(falta -> falta.get("campo"))
                    .containsExactly("marcador", "alineacionLocal", "alineacionVisitante");
        });

        CedulaDto alineada = alinearAmbos(cedula);
        UUID primerHalcon = fila(alineada, escenario.localPrimera());
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(1, 0, null, null, null));
        servicio.guardarObservaciones(cedula, new GuardarObservacionesRequest("Lluvia en el segundo tiempo"));
        OffsetDateTime antes = OffsetDateTime.now();

        CedulaDto enviada = servicio.enviar(cedula);

        assertThat(enviada.estado()).isEqualTo(EstadoCedula.PENDIENTE_VALIDACION);
        assertThat(enviada.observaciones()).isEqualTo("Lluvia en el segundo tiempo");
        assertThat(enviada.enviadaEn()).isAfterOrEqualTo(antes.minusSeconds(5));
        assertThat(enviada.plazoVenceEn()).as("48 h [DEMO] de los parámetros")
                .isEqualTo(enviada.enviadaEn().plusHours(48));
        assertThat(jdbc.sql("SELECT estado_nuevo::text FROM siglim.cedula_estado_historial WHERE cedula_id = :id ORDER BY id")
                .param("id", cedula).query(String.class).list()).containsExactly("EN_CAPTURA", "PENDIENTE_VALIDACION");
        assertThat(accionesAuditadas(cedula)).last().isEqualTo("ENVIAR_CEDULA");

        esperarError(() -> servicio.registrarEvento(cedula,
                new RegistrarEventoRequest(TipoEventoCedula.GOL, 80, primerHalcon, null, null)), "RF-122", HttpStatus.CONFLICT);
        esperarError(() -> servicio.registrarIncidencia(cedula, new RegistrarIncidenciaRequest(tipoIncidencia("RINA"), 80,
                "Riña en la banca", List.of(new RegistrarIncidenciaRequest.InvolucradoRequest(null, escenario.equipoLocal())))),
                "RF-122", HttpStatus.CONFLICT);
        esperarError(() -> servicio.guardarObservaciones(cedula, new GuardarObservacionesRequest("Otra nota")),
                "RF-122", HttpStatus.CONFLICT);
        esperarError(() -> servicio.enviar(cedula), "RF-122", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> jdbc.sql("""
                        INSERT INTO siglim.eventos_cedula (cedula_id, tipo, equipo_id, alineacion_id)
                        VALUES (:cedula, 'GOL', :equipo, :fila)
                        """).param("cedula", cedula).param("equipo", escenario.equipoLocal()).param("fila", primerHalcon)
                .update()).as("el trigger es la última garantía").hasStackTraceContaining("RF-122");
    }

    @Test
    @DisplayName("VAL-020 · RF-126: con un equipo no presentado basta la alineación del que sí se presentó")
    void enviarConNoPresentacion() {
        UUID cedula = abrirCedula(escenario);
        servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true))));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(null, null, null, null, escenario.equipoVisitante()));

        assertThat(servicio.enviar(cedula).estado()).isEqualTo(EstadoCedula.PENDIENTE_VALIDACION);
    }

    @Test
    @DisplayName("RF-122 · H-25 criterio 1: al enviar la cédula, el árbitro central designado recibe el aviso en la misma transacción")
    void enviarAvisaAlArbitro() {
        UUID arbitroPerfil = designarCentral(escenario.partido());
        try {
            UUID cedula = abrirCedula(escenario);
            alinearAmbos(cedula);
            servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));

            servicio.enviar(cedula);

            assertThat(jdbc.sql("SELECT evento || ' ' || enlace FROM siglim.notificaciones WHERE perfil_id = :perfil")
                    .param("perfil", arbitroPerfil).query(String.class).list())
                    .as("DEC-232").containsExactly("CEDULA_PENDIENTE /app/partidos/" + escenario.partido() + "/validacion");
        } finally {
            // Como FechaIT: no deja árbitros que alteren los listados de ArbitrosIT.
            jdbc.sql("DELETE FROM siglim.designaciones WHERE partido_id = :partido")
                    .param("partido", escenario.partido()).update();
            jdbc.sql("""
                            DELETE FROM siglim.arbitros a USING siglim.perfiles p
                             WHERE p.id = :perfil AND a.persona_id = p.persona_id
                            """).param("perfil", arbitroPerfil).update();
        }
    }

    // ── Validación de la cédula y resultado oficial (H-17.1) ────────────────────────────────────

    @Test
    @DisplayName("H-17 criterio 1 · RF-048 · RF-125: el central aprueba; partido FINALIZADO y resultado vigente publicado")
    void centralApruebaYOficializa() {
        UUID cedula = cedulaEnviada(false);
        UUID central = designar(escenario.partido(), "CENTRAL");
        assertThat(resultados(escenario.partido())).as("criterio 5: sin resultado antes de aprobar").isZero();
        iniciarSesion(central);

        CedulaDto aprobada = servicio.aprobar(cedula);

        assertThat(aprobada.estado()).isEqualTo(EstadoCedula.APROBADA);
        assertThat(aprobada.aprobadaPor().id()).isEqualTo(central);
        assertThat(aprobada.aprobadaEn()).isNotNull();
        assertThat(aprobada.aprobadaPorComision()).isFalse();
        assertThat(aprobada.plazoVencido()).isFalse();
        assertThat(aprobada.partido().estado()).isEqualTo(EstadoPartido.FINALIZADO);
        assertThat(jdbc.sql("""
                        SELECT version || ' ' || vigente || ' ' || origen || ' ' || goles_local || '-' || goles_visitante
                               || ' ' || por_default || ' ' || (cedula_id = :cedula) || ' ' || (registrado_por = :perfil)
                               || ' ' || motivo
                          FROM siglim.resultados WHERE partido_id = :partido
                        """).param("cedula", cedula).param("perfil", central).param("partido", escenario.partido())
                .query(String.class).list())
                .containsExactly("1 true CEDULA 2-1 false true true " + CedulaService.MOTIVO_ARBITRO);
        assertThat(jdbc.sql("""
                        SELECT goles_local || '-' || goles_visitante || ' ' || origen || ' v' || version_resultado
                          FROM siglim.v_publica_resultados WHERE partido_id = :partido
                        """).param("partido", escenario.partido()).query(String.class).list())
                .as("RF-125: el portal lo ve al aprobarse").containsExactly("2-1 CEDULA v1");
        assertThat(jdbc.sql("""
                        SELECT estado_nuevo || ' ' || motivo FROM siglim.partido_estado_historial
                         WHERE partido_id = :partido ORDER BY id DESC LIMIT 1
                        """).param("partido", escenario.partido()).query(String.class).single())
                .isEqualTo("FINALIZADO " + CedulaService.MOTIVO_ARBITRO);
        assertThat(historialCedula(cedula)).last().isEqualTo("APROBADA " + CedulaService.MOTIVO_ARBITRO);
        assertThat(accionesAuditadas(cedula)).last().isEqualTo("APROBAR_CEDULA");

        esperarError(() -> servicio.aprobar(cedula), "RF-123", HttpStatus.CONFLICT);
        assertThat(resultados(escenario.partido())).as("criterio 5: una sola versión").isEqualTo(1);
        assertThat(expedientesDe(cedula)).as("RN-046: sin incidencias no se abre expediente").isEmpty();
    }

    // ── Apertura de expedientes (H-27.1) ────────────────────────────────────────────────────────

    @Test
    @DisplayName("H-27 criterio 1 · RF-057 · RF-058 · RN-046: al aprobar, cada incidencia que lo pide abre un expediente ABIERTO con sus involucrados")
    void aprobarAbreExpedientes() {
        UUID cedula = abrirCedula(escenario);
        alinearAmbos(cedula);
        UUID jugador = persona(escenario.visitantePrimera());
        UUID expulsion = registrarIncidencia(cedula, "EXPULSION", 75, "Agresión a un rival después de la jugada",
                new RegistrarIncidenciaRequest.InvolucradoRequest(jugador, null),
                new RegistrarIncidenciaRequest.InvolucradoRequest(null, escenario.equipoVisitante()));
        registrarIncidencia(cedula, "AMONESTACION", 30, "Protesta reiterada al árbitro",
                new RegistrarIncidenciaRequest.InvolucradoRequest(persona(escenario.localPrimera()), null));
        UUID rina = registrarIncidencia(cedula, "EXPULSION", 88, "Riña entre jugadores al final del partido",
                new RegistrarIncidenciaRequest.InvolucradoRequest(null, escenario.equipoLocal()));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        servicio.enviar(cedula);
        UUID central = designar(escenario.partido(), "CENTRAL");
        iniciarSesion(central);

        servicio.aprobar(cedula);

        List<Map<String, Object>> abiertos = expedientesDe(cedula);
        assertThat(abiertos).as("la amonestación no abre expediente (DEC-22)").hasSize(2);
        assertThat(abiertos).extracting(fila -> fila.get("incidencia_id")).containsExactly(expulsion, rina);
        assertThat(abiertos).allSatisfy(expediente -> {
            assertThat(expediente.get("estado")).hasToString("ABIERTO");
            assertThat(expediente.get("origen")).hasToString("INCIDENCIA");
            assertThat(expediente.get("liga_id")).isEqualTo(LIGA);
            assertThat(expediente.get("temporada_id")).isEqualTo(escenario.temporada());
            assertThat(expediente.get("abierto_por")).as("quien aprobó la cédula").isEqualTo(central);
            assertThat((String) expediente.get("folio")).matches("EXP-2035-\\d{4}");
        });
        assertThat(abiertos.getFirst().get("descripcion")).isEqualTo("Agresión a un rival después de la jugada");
        int primero = Integer.parseInt(((String) abiertos.get(0).get("folio")).substring(9));
        assertThat(abiertos.get(1).get("folio")).as("folio consecutivo en la liga")
                .isEqualTo(String.format("EXP-2035-%04d", primero + 1));

        UUID expediente = (UUID) abiertos.getFirst().get("id");
        assertThat(jdbc.sql("""
                        SELECT coalesce(persona_id, equipo_id) FROM siglim.incidencia_involucrados v
                          JOIN siglim.expedientes x ON x.incidencia_id = v.incidencia_id
                         WHERE x.id = :id
                        """).param("id", expediente).query(UUID.class).list())
                .as("RF-058: los involucrados son los de la incidencia")
                .containsExactlyInAnyOrder(jugador, escenario.equipoVisitante());
        assertThat(jdbc.sql("""
                        SELECT coalesce(estado_anterior::text, '-') || ' ' || estado_nuevo || ' ' || motivo || ' '
                               || (cambiado_por = :perfil)
                          FROM siglim.expediente_estado_historial WHERE expediente_id = :id
                        """).param("id", expediente).param("perfil", central).query(String.class).list())
                .containsExactly("- ABIERTO " + "Expediente abierto por una incidencia de la cédula aprobada" + " true");
        assertThat(jdbc.sql("""
                        SELECT accion || ' ' || modulo || ' ' || (detalle ->> 'cedulaId') || ' '
                               || (detalle ->> 'tipoIncidencia') || ' ' || (detalle ->> 'involucrados') || ' '
                               || ((detalle -> 'descripcion') IS NOT NULL)
                          FROM siglim.auditoria WHERE entidad = 'expedientes' AND entidad_id = :id
                        """).param("id", expediente.toString()).query(String.class).list())
                .containsExactly("ABRIR_EXPEDIENTE M-09 " + cedula + " EXPULSION 2 false");
        assertThat(accionesAuditadas(cedula)).last().isEqualTo("APROBAR_CEDULA");
    }

    @Test
    @DisplayName("H-27.2 · RF-058 · RF-062: la Comisión sanciona a un involucrado de la incidencia; a otro no, y el club del alineado ve el expediente")
    void resolverExpedienteDeIncidencia() {
        UUID cedula = abrirCedula(escenario);
        alinearAmbos(cedula);
        UUID jugador = persona(escenario.visitantePrimera());
        registrarIncidencia(cedula, "EXPULSION", 75, "Agresión a un rival después de la jugada",
                new RegistrarIncidenciaRequest.InvolucradoRequest(jugador, null));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        servicio.enviar(cedula);
        iniciarSesion(designar(escenario.partido(), "CENTRAL"));
        servicio.aprobar(cedula);
        UUID expediente = (UUID) expedientesDe(cedula).getFirst().get("id");
        UUID articulo = jdbc.sql("""
                        INSERT INTO siglim.articulos (liga_id, numero, descripcion, tipo_sancion, sujeto, partidos_suspension)
                        VALUES (:liga, :numero, 'Juego brusco grave', 'SUSPENSION_PARTIDOS', 'JUGADOR', 2) RETURNING id
                        """).param("liga", LIGA).param("numero", "P-" + ThreadLocalRandom.current().nextInt(1_000_000))
                .query(UUID.class).single();
        iniciarSesion(perfilConRol("COMISION_DISCIPLINARIA"));
        ExpedienteDto enRevision = expedientes.iniciarRevision(expediente);
        assertThat(enRevision.involucrados()).extracting(ExpedienteDto.InvolucradoDto::personaId).containsExactly(jugador);
        assertThat(enRevision.incidencia().tipo().codigo()).isEqualTo("EXPULSION");
        assertThat(enRevision.partido().id()).isEqualTo(escenario.partido());

        esperarError(() -> expedientes.resolver(expediente, new ResolverExpedienteRequest(articulo,
                "Entrada con fuerza excesiva acreditada.", false, List.of(new ResolverExpedienteRequest.SancionRequest(
                        null, null, persona(escenario.localPrimera()), null, null, null, null, null, null, null)))),
                "RF-058", HttpStatus.UNPROCESSABLE_CONTENT);
        ExpedienteDto resuelto = expedientes.resolver(expediente, new ResolverExpedienteRequest(articulo,
                "Entrada con fuerza excesiva acreditada.", false, List.of(new ResolverExpedienteRequest.SancionRequest(
                        null, null, jugador, null, null, null, null, null, null, null))));
        assertThat(resuelto.estado()).isEqualTo(EstadoExpediente.RESUELTO);
        assertThat(resuelto.resoluciones().getFirst().sanciones().getFirst().partidos()).isEqualTo(2);

        UUID clubVisitante = jdbc.sql("SELECT club_id FROM siglim.equipos WHERE id = :id")
                .param("id", escenario.equipoVisitante()).query(UUID.class).single();
        iniciarSesion(directivaDe(clubVisitante));
        assertThat(expedientes.listar(new FiltroExpedientes(null, escenario.temporada(), 0, 20)).contenido())
                .as("ADR-0007: el club del jugador alineado e involucrado ve el expediente").hasSize(1);
        assertThat(expedientes.consultar(expediente).acciones()).isEmpty();
    }

    @Test
    @DisplayName("H-27.1 · RF-057: el folio sigue al mayor de la liga aunque el árbitro no vea los expedientes por RLS")
    void folioSigueAlMayorDeLaLiga() {
        UUID cedula = abrirCedula(escenario);
        alinearAmbos(cedula);
        UUID expulsion = registrarIncidencia(cedula, "EXPULSION", 75, "Agresión a un rival después de la jugada",
                new RegistrarIncidenciaRequest.InvolucradoRequest(null, escenario.equipoVisitante()));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        servicio.enviar(cedula);
        UUID central = designar(escenario.partido(), "CENTRAL");
        int siguiente = jdbc.sql("SELECT siglim.siguiente_consecutivo_expediente(:liga, 'EXP-2035-')")
                .param("liga", LIGA).query(Integer.class).single();
        String manual = String.format("EXP-2035-%04d", siguiente + 5);
        iniciarSesionComoAdministrador();
        enTransaccion(() -> {
            motivoOperacion.fijar("Expediente manual de la prueba");
            jdbc.sql("""
                            INSERT INTO siglim.expedientes (liga_id, temporada_id, folio, origen, estado)
                            VALUES (:liga, :temporada, :folio, 'MANUAL', 'ABIERTO')
                            """).param("liga", LIGA).param("temporada", escenario.temporada())
                    .param("folio", manual).update();
        });
        iniciarSesion(central);
        enTransaccion(() -> assertThat(jdbc.sql("SELECT count(*) FROM siglim.expedientes WHERE folio = :folio")
                .param("folio", manual).query(Integer.class).single())
                .as("RLS: el árbitro (ámbito PROPIO) no ve el expediente manual").isZero());

        servicio.aprobar(cedula);

        assertThat(expedientesDe(cedula)).singleElement().satisfies(expediente -> {
            assertThat(expediente.get("incidencia_id")).isEqualTo(expulsion);
            assertThat(expediente.get("folio")).isEqualTo(String.format("EXP-2035-%04d", siguiente + 6));
        });
    }

    @Test
    @DisplayName("H-17 criterio 1 · RF-126: con un equipo no presentado el resultado oficial va por default")
    void aprobarConNoPresentacion() {
        UUID cedula = cedulaEnviada(true);
        iniciarSesion(designar(escenario.partido(), "CENTRAL"));

        servicio.aprobar(cedula);

        assertThat(jdbc.sql("""
                        SELECT goles_local || '-' || goles_visitante || ' ' || por_default
                          FROM siglim.v_publica_resultados WHERE partido_id = :partido
                        """).param("partido", escenario.partido()).query(String.class).single())
                .isEqualTo("3-0 true");
    }

    @Test
    @DisplayName("H-17 criterio 2 · DEC-225: devolver exige observaciones; reabrir, corregir y reenviar recalcula el plazo")
    void devolverReabrirYReenviar() {
        UUID cedula = cedulaEnviada(false);
        UUID capturista = capturistaDe(cedula);
        OffsetDateTime primerPlazo = servicio.consultar(escenario.partido()).plazoVenceEn();
        UUID central = designar(escenario.partido(), "CENTRAL");
        iniciarSesion(central);

        esperarError(() -> servicio.devolver(cedula, new DevolverCedulaRequest(null)), "RF-123", HttpStatus.BAD_REQUEST);
        esperarError(() -> servicio.devolver(cedula, new DevolverCedulaRequest("corta")), "RF-123", HttpStatus.BAD_REQUEST);
        CedulaDto devuelta = servicio.devolver(cedula, new DevolverCedulaRequest("  Falta el gol del local en el minuto 80  "));

        assertThat(devuelta.estado()).isEqualTo(EstadoCedula.DEVUELTA);
        assertThat(devuelta.devueltaObservaciones()).isEqualTo("Falta el gol del local en el minuto 80");
        assertThat(historialCedula(cedula)).last().isEqualTo("DEVUELTA Falta el gol del local en el minuto 80");
        esperarError(() -> servicio.reabrir(cedula), "VAL-015", HttpStatus.FORBIDDEN);

        iniciarSesion(capturista);
        CedulaDto reabierta = servicio.reabrir(cedula);
        assertThat(reabierta.estado()).isEqualTo(EstadoCedula.EN_CAPTURA);
        assertThat(reabierta.capturista().id()).as("el capturista no cambia").isEqualTo(capturista);
        assertThat(servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(3, 1, null, null, null)).marcador().golesLocal())
                .isEqualTo(3);
        CedulaDto reenviada = servicio.enviar(cedula);

        assertThat(reenviada.estado()).isEqualTo(EstadoCedula.PENDIENTE_VALIDACION);
        assertThat(reenviada.devueltaObservaciones()).as("el reenvío las borra; quedan en el historial").isNull();
        assertThat(reenviada.plazoVenceEn()).isAfter(primerPlazo);
        assertThat(reenviada.plazoVenceEn()).isEqualTo(reenviada.enviadaEn().plusHours(48));
        assertThat(jdbc.sql("SELECT estado_nuevo::text FROM siglim.cedula_estado_historial WHERE cedula_id = :id ORDER BY id")
                .param("id", cedula).query(String.class).list()).containsExactly("EN_CAPTURA", "PENDIENTE_VALIDACION",
                "DEVUELTA", "EN_CAPTURA", "PENDIENTE_VALIDACION");
        assertThat(historialCedula(cedula).get(3)).isEqualTo("EN_CAPTURA " + CedulaService.MOTIVO_REAPERTURA);
        assertThat(accionesAuditadas(cedula)).containsSubsequence("DEVOLVER_CEDULA", "REABRIR_CEDULA", "ENVIAR_CEDULA");
        assertThat(jdbc.sql("""
                        SELECT count(*) FROM siglim.auditoria
                         WHERE entidad_id = :id AND accion = 'DEVOLVER_CEDULA' AND detalle::text LIKE '%minuto 80%'
                        """).param("id", cedula.toString()).query(Long.class).single())
                .as("las observaciones no van a la auditoría").isZero();
    }

    @Test
    @DisplayName("H-17 criterio 3 · VAL-021: quien capturó la cédula no puede aprobarla; el trigger lo repite")
    void capturistaNoAprueba() {
        UUID cedula = cedulaEnviada(false);
        UUID capturista = capturistaDe(cedula);

        esperarError(() -> servicio.aprobar(cedula), "VAL-021", HttpStatus.FORBIDDEN);

        assertThatThrownBy(() -> enTransaccion(() -> jdbc.sql("""
                        UPDATE siglim.cedulas SET estado = 'APROBADA', aprobada_por = :perfil WHERE id = :id
                        """).param("perfil", capturista).param("id", cedula).update()))
                .as("tg_cedulas_validar es la última garantía").hasStackTraceContaining("VAL-021");
        assertThat(resultados(escenario.partido())).isZero();
    }

    @Test
    @DisplayName("H-17 criterio 4 · RF-124 · DEC-224: la Comisión aprueba solo con el plazo vencido y lo marca")
    void comisionApruebaConPlazoVencido() {
        UUID cedula = cedulaEnviada(false);
        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));

        esperarError(() -> servicio.aprobar(cedula), "RF-124", HttpStatus.CONFLICT);
        esperarError(() -> servicio.devolver(cedula, new DevolverCedulaRequest("La Comisión no devuelve cédulas")),
                "VAL-015", HttpStatus.FORBIDDEN);

        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = now() - interval '1 hour' WHERE id = :id")
                .param("id", cedula).update();
        CedulaDto aprobada = servicio.aprobar(cedula);

        assertThat(aprobada.estado()).isEqualTo(EstadoCedula.APROBADA);
        assertThat(aprobada.aprobadaPorComision()).isTrue();
        assertThat(aprobada.plazoVencido()).isTrue();
        assertThat(jdbc.sql("SELECT plazo_vencido AND aprobada_por_comision FROM siglim.cedulas WHERE id = :id")
                .param("id", cedula).query(Boolean.class).single()).isTrue();
        assertThat(jdbc.sql("SELECT motivo FROM siglim.resultados WHERE partido_id = :partido AND vigente")
                .param("partido", escenario.partido()).query(String.class).single())
                .isEqualTo(CedulaService.MOTIVO_COMISION);
        assertThat(historialCedula(cedula)).last().isEqualTo("APROBADA " + CedulaService.MOTIVO_COMISION);
    }

    @Test
    @DisplayName("H-17 criterio 5 · RF-123: un árbitro asistente no aprueba y uno no designado ni la encuentra")
    void soloElCentralAprueba() {
        UUID cedula = cedulaEnviada(false);
        UUID asistente = designar(escenario.partido(), "ASISTENTE");
        UUID ajeno = arbitroSinDesignar();

        iniciarSesion(asistente);
        esperarError(() -> servicio.aprobar(cedula), "RF-123", HttpStatus.CONFLICT);
        esperarError(() -> servicio.devolver(cedula, new DevolverCedulaRequest("Revisa la alineación del visitante")),
                "RF-123", HttpStatus.CONFLICT);
        assertThat(servicio.consultar(escenario.partido()).id()).as("el asistente sí la consulta (DEC-221)")
                .isEqualTo(cedula);

        iniciarSesion(ajeno);
        assertThatThrownBy(() -> servicio.aprobar(cedula)).isInstanceOf(RecursoNoEncontradoException.class);
        assertThat(resultados(escenario.partido())).isZero();
    }

    @Test
    @DisplayName("DEC-221 · VAL-024: el central vigente consulta la cédula; un árbitro no designado y un jugador del partido no")
    void consultaDelArbitro() {
        UUID cedula = cedulaEnviada(false);
        UUID central = designar(escenario.partido(), "CENTRAL");

        iniciarSesion(central);
        CedulaDto vista = servicio.consultar(escenario.partido());
        assertThat(vista.id()).isEqualTo(cedula);
        assertThat(vista.capturista().nombre()).as("DEF-17: el central ve el nombre del capturista")
                .isEqualTo("CAPTURISTA de prueba");

        iniciarSesion(arbitroSinDesignar());
        assertThatThrownBy(() -> servicio.consultar(escenario.partido())).isInstanceOf(RecursoNoEncontradoException.class);

        // Con la matriz inicial el jugador no tiene partidos.cedula:CONSULTAR (403); aun con ese permiso en su
        // ámbito propio, el objetivo de la cédula no lleva jugadores (404).
        UUID jugador = iniciarSesion(perfilDePersona(persona(escenario.localPrimera()), "JUGADOR_TUTOR"));
        esperarError(() -> servicio.consultar(escenario.partido()), "VAL-015", HttpStatus.FORBIDDEN);
        asignarRolPropio(jugador, "ARBITRO");
        assertThatThrownBy(() -> servicio.consultar(escenario.partido())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("DEF-15 · RF-123 · VAL-021: el central vigente ve la alineación, los eventos y los involucrados de la cédula que valida")
    void arbitroVeElContenidoDeLaCedula() {
        UUID cedula = abrirCedula(escenario);
        CedulaDto alineada = alinearAmbos(cedula);
        servicio.registrarEvento(cedula, new RegistrarEventoRequest(TipoEventoCedula.GOL, 30,
                fila(alineada, escenario.localPrimera()), null, null));
        servicio.registrarIncidencia(cedula, new RegistrarIncidenciaRequest(tipoIncidencia("EXPULSION"), 75,
                "Agresión a un rival después de la jugada",
                List.of(new RegistrarIncidenciaRequest.InvolucradoRequest(persona(escenario.visitantePrimera()), null))));
        servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(1, 0, null, null, null));
        servicio.enviar(cedula);
        UUID central = designar(escenario.partido(), "CENTRAL");
        UUID asistente = designar(escenario.partido(), "ASISTENTE");

        iniciarSesion(central);
        CedulaDto vista = servicio.consultar(escenario.partido());

        assertThat(vista.alineaciones()).as("antes: «Sin jugadores alineados»").hasSize(3)
                .allSatisfy(jugador -> assertThat(jugador.nombre()).isNotBlank());
        assertThat(vista.eventos()).as("antes: «Sin eventos capturados»").singleElement().satisfies(gol -> {
            assertThat(gol.minuto()).isEqualTo(30);
            assertThat(gol.jugador().nombre()).isEqualTo("Primer Halcón Prueba");
        });
        assertThat(vista.incidencias()).singleElement().satisfies(incidencia ->
                assertThat(incidencia.involucrados()).extracting(CedulaDto.InvolucradoDto::nombre)
                        .containsExactly("Primer Toro Prueba"));

        iniciarSesion(asistente);
        assertThat(servicio.consultar(escenario.partido()).alineaciones())
                .as("[PROPUESTA] DEC-221: el asistente la consulta y también la ve completa").hasSize(3);

        iniciarSesion(arbitroSinDesignar());
        assertThatThrownBy(() -> servicio.consultar(escenario.partido())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("DEC-222: la liga ve todas las cédulas, el árbitro solo las suyas; plazoVencido filtra y cada quien ve sus acciones")
    void bandeja() {
        UUID propia = cedulaEnviada(false);
        UUID capturista = capturistaDe(propia);
        UUID central = designar(escenario.partido(), "CENTRAL");
        Escenario otro = escenario();
        UUID vencida = abrirCedula(otro);
        servicio.guardarAlineaciones(vencida, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(otro.localPrimera(), otro.equipoLocal(), 10, true),
                new JugadorRequest(otro.visitantePrimera(), otro.equipoVisitante(), 9, true))));
        servicio.guardarMarcador(vencida, new GuardarMarcadorRequest(0, 0, 4, 3, null));
        servicio.enviar(vencida);
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = now() - interval '1 minute' WHERE id = :id")
                .param("id", vencida).update();

        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        Pagina<CedulaBandejaDto> todas = servicio.listar(new FiltroCedulas(EstadoCedula.PENDIENTE_VALIDACION, null, 0, 100));
        assertThat(acciones(todas, propia)).isEmpty();
        assertThat(acciones(todas, vencida)).containsExactly(AccionCedula.APROBAR_VENCIDA);
        assertThat(fila(todas, vencida)).satisfies(fila -> {
            assertThat(fila.plazoVencido()).isTrue();
            assertThat(fila.marcador().penalesLocal()).isEqualTo(4);
            assertThat(fila.partido().equipoLocal().id()).isEqualTo(otro.equipoLocal());
            assertThat(fila.partido().jornada().numero()).isEqualTo(1);
        });
        assertThat(ids(servicio.listar(new FiltroCedulas(null, true, 0, 100)))).contains(vencida).doesNotContain(propia);
        assertThat(ids(servicio.listar(new FiltroCedulas(null, false, 0, 100)))).contains(propia).doesNotContain(vencida);

        iniciarSesion(central);
        Pagina<CedulaBandejaDto> delArbitro = servicio.listar(new FiltroCedulas(null, null, 0, 20));
        assertThat(ids(delArbitro)).containsExactly(propia);
        assertThat(delArbitro.totalElementos()).isEqualTo(1);
        assertThat(fila(delArbitro, propia).capturista().nombre()).as("DEF-17: antes «Capturista: —»")
                .isEqualTo("CAPTURISTA de prueba");
        assertThat(acciones(delArbitro, propia)).containsExactly(AccionCedula.APROBAR, AccionCedula.DEVOLVER);
        servicio.devolver(propia, new DevolverCedulaRequest("Corrige el número de playera del portero"));
        assertThat(acciones(servicio.listar(new FiltroCedulas(null, null, 0, 20)), propia)).isEmpty();

        iniciarSesion(capturista);
        Pagina<CedulaBandejaDto> delCapturista = servicio.listar(new FiltroCedulas(EstadoCedula.DEVUELTA, null, 0, 100));
        assertThat(acciones(delCapturista, propia)).containsExactly(AccionCedula.REABRIR);
        assertThat(fila(delCapturista, propia).capturista().nombre()).isEqualTo("CAPTURISTA de prueba");
    }

    @Test
    @DisplayName("DEF-17 · DEC-221: el asistente designado también ve el nombre del capturista; un árbitro ajeno ni encuentra la cédula")
    void nombreDelCapturista() {
        cedulaEnviada(false);
        UUID asistente = designar(escenario.partido(), "ASISTENTE");

        iniciarSesion(asistente);
        assertThat(servicio.consultar(escenario.partido()).capturista().nombre())
                .as("[PROPUESTA] DEC-221: el asistente también").isEqualTo("CAPTURISTA de prueba");

        iniciarSesion(arbitroSinDesignar());
        assertThatThrownBy(() -> servicio.consultar(escenario.partido())).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("DEC-224: una cédula devuelta con el plazo ya pasado no sale como vencida en la bandeja")
    void devueltaNoSaleVencida() {
        UUID cedula = cedulaEnviada(false);
        iniciarSesion(designar(escenario.partido(), "CENTRAL"));
        servicio.devolver(cedula, new DevolverCedulaRequest("Corrige el número de playera del portero"));
        jdbc.sql("UPDATE siglim.cedulas SET plazo_vence_en = now() - interval '1 hour' WHERE id = :id")
                .param("id", cedula).update();

        iniciarSesion(perfilConRol("COMISION_ARBITRAJE"));
        assertThat(fila(servicio.listar(new FiltroCedulas(EstadoCedula.DEVUELTA, null, 0, 100)), cedula).plazoVencido())
                .isFalse();
        assertThat(ids(servicio.listar(new FiltroCedulas(null, true, 0, 100)))).doesNotContain(cedula);
    }

    private static CedulaBandejaDto fila(Pagina<CedulaBandejaDto> pagina, UUID cedula) {
        return pagina.contenido().stream().filter(fila -> fila.id().equals(cedula)).findFirst().orElseThrow();
    }

    private static List<AccionCedula> acciones(Pagina<CedulaBandejaDto> pagina, UUID cedula) {
        return fila(pagina, cedula).acciones();
    }

    private static List<UUID> ids(Pagina<CedulaBandejaDto> pagina) {
        return pagina.contenido().stream().map(CedulaBandejaDto::id).toList();
    }

    /**
     * Cédula del escenario capturada y enviada a validación por un Capturista: 2-1 con los dos equipos o,
     * con {@code noPresentacion}, el visitante no presentado (3-0 [DEMO]). Deja la sesión del Capturista.
     */
    private UUID cedulaEnviada(boolean noPresentacion) {
        UUID cedula = abrirCedula(escenario);
        if (noPresentacion) {
            servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                    new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true))));
            servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(null, null, null, null, escenario.equipoVisitante()));
        } else {
            alinearAmbos(cedula);
            servicio.guardarMarcador(cedula, new GuardarMarcadorRequest(2, 1, null, null, null));
        }
        servicio.enviar(cedula);
        return cedula;
    }

    private UUID capturistaDe(UUID cedula) {
        return jdbc.sql("SELECT capturista_id FROM siglim.cedulas WHERE id = :id").param("id", cedula)
                .query(UUID.class).single();
    }

    private int resultados(UUID partido) {
        return jdbc.sql("SELECT count(*) FROM siglim.resultados WHERE partido_id = :partido")
                .param("partido", partido).query(Integer.class).single();
    }

    /** Historial de la cédula como «estado motivo», del más antiguo al más reciente. */
    private List<String> historialCedula(UUID cedula) {
        return jdbc.sql("""
                        SELECT estado_nuevo || ' ' || coalesce(motivo, '') FROM siglim.cedula_estado_historial
                         WHERE cedula_id = :id ORDER BY id
                        """).param("id", cedula).query(String.class).list();
    }

    /** Perfil con un rol de ámbito propio para una persona que ya existe (un jugador del partido). */
    private UUID perfilDePersona(UUID persona, String codigoRol) {
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (persona_id, nombre_mostrado) VALUES (:persona, 'Perfil de prueba')
                        RETURNING id
                        """).param("persona", persona).query(UUID.class).single();
        asignarRolPropio(perfil, codigoRol);
        return perfil;
    }

    private void asignarRolPropio(UUID perfil, String codigoRol) {
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'PROPIO' FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).update();
    }

    /** Árbitro validado de un club ajeno, designado central, con perfil y rol ARBITRO (ámbito propio). */
    private UUID designarCentral(UUID partido) {
        return designar(partido, "CENTRAL");
    }

    /** Árbitro validado de un club ajeno, designado con esa función; devuelve su perfil (rol ARBITRO propio). */
    private UUID designar(UUID partido, String funcion) {
        UUID perfil = arbitroSinDesignar();
        jdbc.sql("""
                        INSERT INTO siglim.designaciones (partido_id, arbitro_id, funcion)
                        SELECT :partido, a.id, CAST(:funcion AS siglim.funcion_arbitral)
                          FROM siglim.arbitros a JOIN siglim.perfiles p ON p.persona_id = a.persona_id
                         WHERE p.id = :perfil
                        """).param("partido", partido).param("funcion", funcion).param("perfil", perfil).update();
        return perfil;
    }

    /**
     * Árbitro validado de un club ajeno, sin designación, con perfil y rol ARBITRO (ámbito propio). Se
     * borra al terminar la prueba ({@link #borrarArbitros()}).
     */
    private UUID arbitroSinDesignar() {
        UUID persona = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, 'Árbitro', 'Central', 'Prueba', DATE '1990-01-01') RETURNING id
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
        return perfil;
    }

    private CedulaDto alinearAmbos(UUID cedula) {
        return servicio.guardarAlineaciones(cedula, new GuardarAlineacionesRequest(List.of(
                new JugadorRequest(escenario.localPrimera(), escenario.equipoLocal(), 10, true),
                new JugadorRequest(escenario.localSegunda(), escenario.equipoLocal(), 14, false),
                new JugadorRequest(escenario.visitantePrimera(), escenario.equipoVisitante(), 9, true))));
    }

    private static UUID fila(CedulaDto cedula, UUID registro) {
        return cedula.alineaciones().stream().filter(jugador -> jugador.registroJugadorId().equals(registro))
                .findFirst().orElseThrow().id();
    }

    private UUID persona(UUID registro) {
        return jdbc.sql("SELECT persona_id FROM siglim.registros_jugador WHERE id = :id")
                .param("id", registro).query(UUID.class).single();
    }

    /** Registra la incidencia con el servicio (cédula en captura) y devuelve su identificador. */
    private UUID registrarIncidencia(UUID cedula, String tipo, int minuto, String descripcion,
            RegistrarIncidenciaRequest.InvolucradoRequest... involucrados) {
        servicio.registrarIncidencia(cedula, new RegistrarIncidenciaRequest(tipoIncidencia(tipo), minuto, descripcion,
                List.of(involucrados)));
        return jdbc.sql("SELECT id FROM siglim.incidencias WHERE cedula_id = :cedula AND descripcion = :descripcion")
                .param("cedula", cedula).param("descripcion", descripcion).query(UUID.class).single();
    }

    /** Expedientes abiertos por las incidencias de la cédula, en el orden de su folio (H-27.1). */
    private List<Map<String, Object>> expedientesDe(UUID cedula) {
        return jdbc.sql("""
                        SELECT x.id, x.liga_id, x.temporada_id, x.folio, x.origen::text AS origen, x.incidencia_id,
                               x.estado::text AS estado, x.descripcion, x.abierto_por
                          FROM siglim.expedientes x JOIN siglim.incidencias i ON i.id = x.incidencia_id
                         WHERE i.cedula_id = :cedula
                         ORDER BY x.folio
                        """).param("cedula", cedula).query().listOfRows();
    }

    private long tipoIncidencia(String codigo) {
        return jdbc.sql("SELECT id FROM siglim.tipos_incidencia WHERE liga_id = :liga AND codigo = :codigo")
                .param("liga", LIGA).param("codigo", codigo).query(Long.class).single();
    }

    // ── Escenario ───────────────────────────────────────────────────────────────────────────────

    /**
     * Temporada con Primera y Segunda (Segunda sube a Primera), clubes Halcones y Toros con un equipo en
     * cada categoría, un partido Halcones Primera vs. Toros Primera programado y registros de jugadores.
     */
    private record Escenario(UUID temporada, UUID partido, UUID equipoLocal, UUID equipoVisitante, UUID equipoAjeno,
                             UUID localPrimera, UUID localSegunda, UUID visitantePrimera, UUID visitanteSegunda,
                             UUID pendiente) {
    }

    private Escenario escenario() {
        UUID temporada = jdbc.sql("""
                        INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio)
                        VALUES (:liga, :nombre, DATE '2035-08-01') RETURNING id
                        """).param("liga", LIGA).param("nombre", "Temporada " + UUID.randomUUID())
                .query(UUID.class).single();
        jdbc.sql("INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES (:t, 1, 'Parámetros [DEMO]')")
                .param("t", temporada).update();
        UUID primera = categoria(null);
        UUID segunda = categoria(primera);
        UUID grupoPrimera = grupo(temporada, primera);
        UUID grupoSegunda = grupo(temporada, segunda);
        UUID halcones = club(temporada, "Halcones");
        UUID toros = club(temporada, "Toros");
        UUID halconesPrimera = equipo(halcones, grupoPrimera, "Halcones Primera");
        UUID halconesSegunda = equipo(halcones, grupoSegunda, "Halcones Segunda");
        UUID torosPrimera = equipo(toros, grupoPrimera, "Toros Primera");
        UUID torosSegunda = equipo(toros, grupoSegunda, "Toros Segunda");

        UUID secretario = perfilConRol("SECRETARIO");
        UUID localPrimera = registroActivo(halconesPrimera, temporada, "Primer Halcón", secretario);
        UUID localSegunda = registroActivo(halconesSegunda, temporada, "Segundo Halcón", secretario);
        UUID visitantePrimera = registroActivo(torosPrimera, temporada, "Primer Toro", secretario);
        UUID visitanteSegunda = registroActivo(torosSegunda, temporada, "Segundo Toro", secretario);
        UUID pendiente = registro(halconesPrimera, temporada, "Pendiente Halcón");

        UUID jornada = jdbc.sql("INSERT INTO siglim.jornadas (grupo_id, numero) VALUES (:g, 1) RETURNING id")
                .param("g", grupoPrimera).query(UUID.class).single();
        UUID cancha = jdbc.sql("""
                        INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario)
                        VALUES (:liga, :nombre, 'UNIDAD_DEPORTIVA', 'LIGA') RETURNING id
                        """).param("liga", LIGA).param("nombre", "Cancha " + UUID.randomUUID()).query(UUID.class).single();
        UUID partido = jdbc.sql("""
                        INSERT INTO siglim.partidos (jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                                     fin_bloque)
                        VALUES (:jornada, :local, :visitante, :cancha, :inicio, :inicio)
                        RETURNING id
                        """)
                .param("jornada", jornada).param("local", halconesPrimera).param("visitante", torosPrimera)
                .param("cancha", cancha).param("inicio", INICIO).query(UUID.class).single();
        SecurityContextHolder.clearContext();
        return new Escenario(temporada, partido, halconesPrimera, torosPrimera, torosSegunda, localPrimera,
                localSegunda, visitantePrimera, visitanteSegunda, pendiente);
    }

    /**
     * Pone el partido en curso, como lo hará la tarea programada de H-15, con una sesión de la liga
     * (sin sesión la transacción corre como {@code siglim_publico}) y deja la sesión que había.
     */
    private void iniciarPartido(UUID partido) {
        var sesionPrevia = SecurityContextHolder.getContext().getAuthentication();
        iniciarSesionComoAdministrador();
        enTransaccion(() -> {
            motivoOperacion.fijar("Inicio del partido a su hora");
            jdbc.sql("UPDATE siglim.partidos SET estado = 'EN_CURSO' WHERE id = :id").param("id", partido).update();
        });
        SecurityContextHolder.getContext().setAuthentication(sesionPrevia);
    }

    private UUID abrirCedula(Escenario datos) {
        iniciarPartido(datos.partido());
        iniciarSesion(perfilConRol("CAPTURISTA"));
        return servicio.abrir(datos.partido()).id();
    }

    private UUID categoria(UUID superior) {
        return jdbc.sql("""
                        INSERT INTO siglim.categorias (liga_id, nombre, tipo, orden, categoria_superior_id)
                        SELECT :liga, :nombre, 'LIBRE', coalesce(max(orden), 0) + 1, :superior FROM siglim.categorias
                        RETURNING id
                        """)
                .param("liga", LIGA).param("nombre", "Categoría " + UUID.randomUUID()).param("superior", superior)
                .query(UUID.class).single();
    }

    private UUID grupo(UUID temporada, UUID categoria) {
        UUID categoriaTemporada = jdbc.sql("""
                        INSERT INTO siglim.categorias_temporada (temporada_id, categoria_id)
                        VALUES (:t, :c) RETURNING id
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

    private UUID registro(UUID equipo, UUID temporada, String nombre) {
        String curp = "XEXP" + String.format("%06d", ThreadLocalRandom.current().nextInt(1_000_000))
                + "HMNXXX" + String.format("%02d", ThreadLocalRandom.current().nextInt(100));
        UUID persona = jdbc.sql("""
                        INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                        VALUES (:curp, :nombre, :paterno, 'Prueba', DATE '1995-01-01') RETURNING id
                        """)
                .param("curp", curp).param("nombre", nombre.split(" ")[0]).param("paterno", nombre.split(" ")[1])
                .query(UUID.class).single();
        return jdbc.sql("""
                        INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, alta_en)
                        VALUES (:persona, :equipo, :temporada, DATE '2035-08-15') RETURNING id
                        """)
                .param("persona", persona).param("equipo", equipo).param("temporada", temporada)
                .query(UUID.class).single();
    }

    /** Registro con los documentos que exige LIBRE aprobados y validado por el Secretario. */
    private UUID registroActivo(UUID equipo, UUID temporada, String nombre, UUID secretario) {
        UUID registro = registro(equipo, temporada, nombre);
        jdbc.sql("""
                        INSERT INTO siglim.documentos (tipo_documento_id, registro_id, s3_bucket, s3_clave, url, tipo_mime,
                                                       tamano_bytes, sha256, estado_validacion, cargado_por)
                        SELECT rd.tipo_documento_id, :registro, 'siglim-documentos-prueba',
                               'liga/cedula/' || :registro || '/' || rd.tipo_documento_id || '-' || n,
                               'https://example.test/documento', 'image/jpeg', 1024, repeat('a', 64), 'APROBADO', :perfil
                          FROM siglim.requisitos_documento rd CROSS JOIN LATERAL generate_series(1, rd.cantidad) n
                         WHERE rd.liga_id = :liga AND rd.tipo_categoria = 'LIBRE' AND NOT rd.solo_menores
                        """)
                .param("registro", registro).param("perfil", secretario).param("liga", LIGA).update();
        iniciarSesion(secretario);
        enTransaccion(() -> {
            motivoOperacion.fijar("Registro validado para la prueba de la cédula");
            jdbc.sql("""
                            UPDATE siglim.registros_jugador
                               SET estado = 'ACTIVO', validado_por = :perfil, validado_en = now()
                             WHERE id = :id
                            """).param("id", registro).param("perfil", secretario).update();
        });
        return registro;
    }

    private void insertarAlineacion(UUID cedula, UUID registro, UUID equipo) {
        jdbc.sql("""
                        INSERT INTO siglim.alineaciones (cedula_id, registro_jugador_id, equipo_id)
                        VALUES (:cedula, :registro, :equipo)
                        """).param("cedula", cedula).param("registro", registro).param("equipo", equipo).update();
    }

    private int alineados(UUID cedula) {
        return jdbc.sql("SELECT count(*) FROM siglim.alineaciones WHERE cedula_id = :id")
                .param("id", cedula).query(Integer.class).single();
    }

    private List<String> accionesAuditadas(UUID cedula) {
        return jdbc.sql("SELECT accion FROM siglim.auditoria WHERE entidad_id = :id ORDER BY ocurrido_en, id")
                .param("id", cedula.toString()).query(String.class).list();
    }

    private UUID perfilConRol(String codigoRol) {
        UUID perfil = perfilSinRol(codigoRol);
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito)
                        SELECT :perfil, r.id, r.liga_id, 'LIGA' FROM siglim.roles r WHERE r.codigo = :rol
                        """).param("perfil", perfil).param("rol", codigoRol).update();
        return perfil;
    }

    /** Perfil con cuenta de Supabase y sin asignaciones; {@code codigoRol} solo nombra el perfil. */
    private UUID perfilSinRol(String codigoRol) {
        UUID usuarioAuth = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuarioAuth).param("correo", usuarioAuth + "@prueba.mx").update();
        UUID perfil = jdbc.sql("""
                        INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo)
                        VALUES (:usuario, :nombre, :correo) RETURNING id
                        """)
                .param("usuario", usuarioAuth).param("nombre", codigoRol + " de prueba")
                .param("correo", usuarioAuth + "@prueba.mx").query(UUID.class).single();
        return perfil;
    }

    /** Perfil con el rol DIRECTIVA_CLUB en ámbito CLUB de ese club. */
    private UUID directivaDe(UUID club) {
        UUID perfil = perfilSinRol("DIRECTIVA_CLUB");
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :perfil, r.id, r.liga_id, 'CLUB', :club FROM siglim.roles r WHERE r.codigo = 'DIRECTIVA_CLUB'
                        """).param("perfil", perfil).param("club", club).update();
        return perfil;
    }

    private UUID iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
        return perfil;
    }

    private void enTransaccion(Runnable accion) {
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> accion.run());
    }

    private static void esperarError(Runnable accion, String codigo, HttpStatus estado) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.codigo()).isEqualTo(codigo);
            assertThat(error.estado()).isEqualTo(estado);
        });
    }
}
