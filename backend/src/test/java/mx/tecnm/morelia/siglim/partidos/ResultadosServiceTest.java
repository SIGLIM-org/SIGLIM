package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.ConsultaResoluciones.ResolucionDeCorreccion;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.JornadaDto;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ResultadoDto;
import mx.tecnm.morelia.siglim.partidos.PartidosRepository.DatosPartido;
import mx.tecnm.morelia.siglim.partidos.ResultadoVersionDto.ResolucionDto;
import mx.tecnm.morelia.siglim.partidos.eventos.ResultadoCorregido;
import mx.tecnm.morelia.siglim.programacion.EstadoJornada;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reglas de la corrección del resultado oficial por resolución (H-28.1) con dobles del repositorio y
 * de {@link ConsultaResoluciones}.
 *
 * <p>Refs: H-28.1, B-25.2, RF-047, RF-052, RF-093, RN-021, RN-024, VAL-010, VAL-015, DEC-290, DEC-298
 */
class ResultadosServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID PARTIDO = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID TEMPORADA = UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID RESOLUCION = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final UUID PERFIL = UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final UUID NUEVA = UUID.fromString("66666666-6666-4666-8666-666666666666");
    private static final String MOTIVO = "Alineación indebida del equipo local, resolución EXP-2031-0004";
    private static final String FOLIO = "EXP-2031-0004";
    private static final AlcanceAutorizacion LIGA_COMPLETA = new AlcanceAutorizacion(true, Set.of(), false);
    private static final ResultadoDto VIGENTE = new ResultadoDto(2, 1, null, null, false, 1);

    private final PartidosRepository partidos = mock(PartidosRepository.class);
    private final ResultadosRepository resultados = mock(ResultadosRepository.class);
    private final ConsultaResoluciones resoluciones = mock(ConsultaResoluciones.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final MotivoOperacion motivoOperacion = mock(MotivoOperacion.class);
    private final ApplicationEventPublisher eventos = mock(ApplicationEventPublisher.class);
    private final ResultadosService servicio = new ResultadosService(partidos, resultados, resoluciones, autorizacion,
            auditoria, motivoOperacion, eventos, new SiglimPropiedades(null, null, null, LIGA));

    @BeforeEach
    void iniciarSesion() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(autorizacion.alcance(PartidosService.CONSULTAR)).willReturn(LIGA_COMPLETA);
        given(partidos.bloquear(LIGA, PARTIDO)).willReturn(Optional.of(partido()));
        given(partidos.resultadoVigente(PARTIDO)).willReturn(Optional.of(VIGENTE));
        given(resoluciones.buscar(RESOLUCION))
                .willReturn(Optional.of(new ResolucionDeCorreccion(RESOLUCION, TEMPORADA, FOLIO, false)));
        given(resoluciones.folios(Set.of(RESOLUCION))).willReturn(Map.of(RESOLUCION, FOLIO));
        given(resultados.insertarDeResolucion(any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean(), any(),
                any())).willReturn(NUEVA);
        given(resultados.versiones(PARTIDO)).willReturn(List.of(
                version(NUEVA, 2, true, 0, 3, OrigenResultado.RESOLUCION),
                version(UUID.randomUUID(), 1, false, 2, 1, OrigenResultado.CEDULA)));
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    private static DatosPartido partido() {
        return new DatosPartido(PARTIDO, new JornadaDto(UUID.randomUUID(), 3, EstadoJornada.PUBLICADO),
                new ReferenciaDto(TEMPORADA, "Temporada 2031"), new ReferenciaDto(UUID.randomUUID(), "Libre"),
                new ReferenciaDto(UUID.randomUUID(), "Grupo A"), new ReferenciaDto(UUID.randomUUID(), "Halcones"),
                new ReferenciaDto(UUID.randomUUID(), "Toros"), new ReferenciaDto(UUID.randomUUID(), "Morelos 2"),
                OffsetDateTime.parse("2031-03-10T10:00:00-06:00"), OffsetDateTime.parse("2031-03-10T12:00:00-06:00"),
                EstadoPartido.FINALIZADO);
    }

    private static ResultadoVersionDto version(UUID id, int numero, boolean vigente, int local, int visitante,
            OrigenResultado origen) {
        return new ResultadoVersionDto(id, numero, vigente, local, visitante, null, null, false, origen,
                origen == OrigenResultado.CEDULA ? UUID.randomUUID() : null,
                origen == OrigenResultado.RESOLUCION ? new ResolucionDto(RESOLUCION, null) : null, MOTIVO,
                OffsetDateTime.parse("2031-03-12T10:00:00-06:00"), new ReferenciaDto(PERFIL, "Comisión"));
    }

    private static CorregirResultadoRequest correccion(UUID resolucion) {
        return new CorregirResultadoRequest(resolucion, 0, 3, null, null, true, MOTIVO);
    }

    private static void esperaError(Runnable accion, HttpStatus estado, String codigo) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.estado()).isEqualTo(estado);
            assertThat(error.codigo()).isEqualTo(codigo);
        });
    }

    // ── Versión nueva ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-052 · RN-024: la corrección inserta una versión nueva por resolución, la audita y responde las versiones")
    void corrige() {
        List<ResultadoVersionDto> versiones = servicio.corregir(PARTIDO, correccion(RESOLUCION));

        InOrder orden = inOrder(autorizacion, partidos, resoluciones, motivoOperacion, resultados, auditoria);
        orden.verify(autorizacion).exigir(ResultadosService.CORREGIR, ObjetivoAutorizacion.deLiga());
        orden.verify(partidos).bloquear(LIGA, PARTIDO);
        orden.verify(resoluciones).buscar(RESOLUCION);
        orden.verify(motivoOperacion).fijar(MOTIVO);
        orden.verify(resultados).insertarDeResolucion(PARTIDO, RESOLUCION, 0, 3, null, null, true, MOTIVO, PERFIL);
        orden.verify(auditoria).registrar(any());
        assertThat(versiones).extracting(ResultadoVersionDto::version, ResultadoVersionDto::vigente)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(2, true),
                        org.assertj.core.groups.Tuple.tuple(1, false));
        assertThat(versiones.getFirst().resolucion()).isEqualTo(new ResolucionDto(RESOLUCION, FOLIO));
        assertThat(versiones.get(1).resolucion()).isNull();
    }

    @Test
    @DisplayName("RF-093: la auditoría CORREGIR_RESULTADO lleva resolución, folio y los dos marcadores")
    void audita() {
        servicio.corregir(PARTIDO, new CorregirResultadoRequest(RESOLUCION, 1, 1, 4, 3, null, "  " + MOTIVO + "  "));

        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().modulo()).isEqualTo("M-08");
        assertThat(evento.getValue().accion()).isEqualTo("CORREGIR_RESULTADO");
        assertThat(evento.getValue().entidad()).isEqualTo("resultados");
        assertThat(evento.getValue().entidadId()).isEqualTo(NUEVA.toString());
        assertThat(evento.getValue().motivo()).isEqualTo(MOTIVO);
        assertThat(evento.getValue().detalle()).containsExactly(
                Map.entry("partidoId", PARTIDO.toString()), Map.entry("resolucionId", RESOLUCION.toString()),
                Map.entry("folio", FOLIO), Map.entry("versionAnterior", 1), Map.entry("marcadorAnterior", "2-1"),
                Map.entry("marcadorNuevo", "1-1 (4-3)"), Map.entry("porDefaultAnterior", false),
                Map.entry("porDefault", false));
        verify(resultados).insertarDeResolucion(PARTIDO, RESOLUCION, 1, 1, 4, 3, false, MOTIVO, PERFIL);
    }

    @Test
    @DisplayName("DEC-298: después de insertar y auditar publica ResultadoCorregido con la versión nueva")
    void publicaResultadoCorregido() {
        servicio.corregir(PARTIDO, correccion(RESOLUCION));

        InOrder orden = inOrder(resultados, auditoria, eventos);
        orden.verify(resultados).insertarDeResolucion(PARTIDO, RESOLUCION, 0, 3, null, null, true, MOTIVO, PERFIL);
        orden.verify(auditoria).registrar(any());
        orden.verify(eventos).publishEvent(new ResultadoCorregido(LIGA, PARTIDO, NUEVA));
    }

    @Test
    @DisplayName("RF-047: en un partido de llave un empate sin penales (o con penales empatados) responde 422 y no escribe")
    void empateSinPenalesEnLlave() {
        given(partidos.partidoDeLlave(PARTIDO)).willReturn(true);

        esperaError(() -> servicio.corregir(PARTIDO, new CorregirResultadoRequest(RESOLUCION, 1, 1, null, null, null,
                MOTIVO)), HttpStatus.UNPROCESSABLE_CONTENT, "RF-047");
        esperaError(() -> servicio.corregir(PARTIDO, new CorregirResultadoRequest(RESOLUCION, 1, 1, 4, 4, null,
                MOTIVO)), HttpStatus.UNPROCESSABLE_CONTENT, "RF-047");

        verify(partidos, times(2)).bloquear(LIGA, PARTIDO);
        verifyNoInteractions(resoluciones);
        verify(resultados, never()).insertarDeResolucion(any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean(),
                any(), any());
        verifyNoInteractions(eventos);
    }

    @Test
    @DisplayName("RF-047: en la fase regular el empate sin penales se sigue corrigiendo")
    void empateSinPenalesFueraDeLlave() {
        given(partidos.partidoDeLlave(PARTIDO)).willReturn(false);

        servicio.corregir(PARTIDO, new CorregirResultadoRequest(RESOLUCION, 1, 1, null, null, null, MOTIVO));

        verify(resultados).insertarDeResolucion(PARTIDO, RESOLUCION, 1, 1, null, null, false, MOTIVO, PERFIL);
    }

    @Test
    @DisplayName("RF-052: la consulta responde las versiones del partido visible con el folio de la resolución")
    void consulta() {
        given(partidos.buscarVisible(LIGA, PARTIDO, LIGA_COMPLETA)).willReturn(Optional.of(partido()));

        List<ResultadoVersionDto> versiones = servicio.versiones(PARTIDO);

        assertThat(versiones).hasSize(2);
        assertThat(versiones.getFirst().resolucion().folio()).isEqualTo(FOLIO);
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("VAL-024: un partido fuera del ámbito de la sesión responde 404 en la consulta")
    void consultaFueraDeAlcance() {
        given(partidos.buscarVisible(LIGA, PARTIDO, LIGA_COMPLETA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.versiones(PARTIDO)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(resultados, never()).versiones(any());
    }

    // ── VAL-010 ───────────────────────────────────────────────────────────────────────────────

    static Stream<Arguments> resolucionesInvalidas() {
        UUID otra = UUID.randomUUID();
        return Stream.of(
                Arguments.of("sin resolución", null, Optional.empty()),
                Arguments.of("resolución inexistente", otra, Optional.empty()),
                Arguments.of("resolución de otra temporada", otra,
                        Optional.of(new ResolucionDeCorreccion(otra, UUID.randomUUID(), FOLIO, false))),
                Arguments.of("resolución sin sanción", otra,
                        Optional.of(new ResolucionDeCorreccion(otra, TEMPORADA, FOLIO, true))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("resolucionesInvalidas")
    @DisplayName("VAL-010: sin una resolución válida la corrección responde 403 y no escribe")
    void sinResolucionValida(String caso, UUID resolucion, Optional<ResolucionDeCorreccion> encontrada) {
        if (resolucion != null) {
            given(resoluciones.buscar(resolucion)).willReturn(encontrada);
        }

        esperaError(() -> servicio.corregir(PARTIDO, correccion(resolucion)), HttpStatus.FORBIDDEN, "VAL-010");
        verify(resultados, never()).insertarDeResolucion(any(), any(), anyInt(), anyInt(), any(), any(), anyBoolean(),
                any(), any());
        verifyNoInteractions(auditoria, motivoOperacion);
    }

    // ── Otros errores ─────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("VAL-015: sin disciplina.expediente:RESOLVER no lee ni escribe")
    void sinPermiso() {
        willThrow(ReglaNegocioException.prohibida(ErroresTecnicos.SIN_PERMISO, "Sin permiso"))
                .given(autorizacion).exigir(eq(ResultadosService.CORREGIR), any());

        assertThatThrownBy(() -> servicio.corregir(PARTIDO, correccion(RESOLUCION)))
                .hasFieldOrPropertyWithValue("codigo", ErroresTecnicos.SIN_PERMISO);
        verifyNoInteractions(partidos, resultados, resoluciones, auditoria);
    }

    @Test
    @DisplayName("RF-052: un partido de otra liga o inexistente responde 404 antes de revisar la resolución")
    void partidoInexistente() {
        given(partidos.bloquear(LIGA, PARTIDO)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.corregir(PARTIDO, correccion(null)))
                .isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(resoluciones, resultados, auditoria);
    }

    @Test
    @DisplayName("RF-052: un partido sin resultado oficial responde 409 y no crea la primera versión")
    void sinResultadoOficial() {
        given(partidos.resultadoVigente(PARTIDO)).willReturn(Optional.empty());

        esperaError(() -> servicio.corregir(PARTIDO, correccion(RESOLUCION)), HttpStatus.CONFLICT, "RF-052");
        verifyNoInteractions(resultados, auditoria);
    }

    @Test
    @DisplayName("DEC-290: una corrección igual a la versión vigente responde 409 RF-052")
    void igualAlVigente() {
        esperaError(() -> servicio.corregir(PARTIDO,
                new CorregirResultadoRequest(RESOLUCION, 2, 1, null, null, false, MOTIVO)), HttpStatus.CONFLICT,
                "RF-052");
        verifyNoInteractions(resultados, auditoria);
    }

    static Stream<Arguments> peticionesInvalidas() {
        return Stream.of(
                Arguments.of("sin goles locales", new CorregirResultadoRequest(RESOLUCION, null, 1, null, null, null,
                        MOTIVO), HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION),
                Arguments.of("goles negativos", new CorregirResultadoRequest(RESOLUCION, -1, 1, null, null, null,
                        MOTIVO), HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION),
                Arguments.of("goles de más", new CorregirResultadoRequest(RESOLUCION, 100, 1, null, null, null,
                        MOTIVO), HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION),
                Arguments.of("un solo penal", new CorregirResultadoRequest(RESOLUCION, 1, 1, 4, null, null,
                        MOTIVO), HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION),
                Arguments.of("motivo corto", new CorregirResultadoRequest(RESOLUCION, 0, 3, null, null, null,
                        "   corto   "), HttpStatus.BAD_REQUEST, "RN-021"),
                Arguments.of("sin motivo", new CorregirResultadoRequest(RESOLUCION, 0, 3, null, null, null, null),
                        HttpStatus.BAD_REQUEST, "RN-021"),
                Arguments.of("penales sin empate", new CorregirResultadoRequest(RESOLUCION, 2, 1, 4, 3, null,
                        MOTIVO), HttpStatus.UNPROCESSABLE_CONTENT, "RF-047"));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("peticionesInvalidas")
    @DisplayName("RF-052 · RN-021: una petición inválida se rechaza antes de buscar el partido")
    void peticionInvalida(String caso, CorregirResultadoRequest peticion, HttpStatus estado, String codigo) {
        esperaError(() -> servicio.corregir(PARTIDO, peticion), estado, codigo);
        verifyNoInteractions(partidos, resultados, resoluciones, auditoria);
    }
}
