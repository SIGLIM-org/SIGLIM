package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.competencias.CalculoMovimientos.Restricciones;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseRegular;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.CategoriaOmitidaDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.MovimientoDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoDto.ReglasMovimientoDto;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.CategoriaTemporada;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.PropuestaGuardada;
import mx.tecnm.morelia.siglim.competencias.PropuestaMovimientoRepository.Reglas;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesService;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reglas de la propuesta de ascensos y descensos (B-24.1) con dobles del repositorio y de la tabla: el
 * orden de validación de la generación, lo que se guarda y audita, y la resolución por un usuario distinto
 * con motivo. La escritura real la prueban {@code PropuestaMovimientoIT} y
 * {@code supabase/pruebas/prueba_propuestas_movimiento.sql}.
 *
 * <p>Refs: B-24.1, RF-069 a RF-075, RF-093, RF-100, VAL-011, VAL-015, RN-021, RN-035, RN-052, DEC-312 a DEC-316
 */
class PropuestaMovimientoServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("51000000-0000-4000-8000-000000000001");
    private static final UUID PARAMETROS = UUID.fromString("53000000-0000-4000-8000-000000000001");
    private static final UUID PROPUESTA = UUID.fromString("54000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final UUID PROGRAMADOR = UUID.fromString("30000000-0000-4000-8000-000000000002");
    private static final UUID PRESIDENTE = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto PRIMERA = new ReferenciaDto(UUID.randomUUID(), "Primera");
    private static final ReferenciaDto SEGUNDA = new ReferenciaDto(UUID.randomUUID(), "Segunda");
    private static final ReferenciaDto TERCERA = new ReferenciaDto(UUID.randomUUID(), "Tercera");
    private static final ReglasMovimientoDto REGLAS_DEMO = new ReglasMovimientoDto(3, true, 2, 2);
    /** Seis equipos: el de índice i termina en el lugar i + 1. */
    private static final List<PartidoDetalleDto.ReferenciaDto> EQUIPOS = IntStream.rangeClosed(1, 6)
            .mapToObj(i -> new PartidoDetalleDto.ReferenciaDto(
                    UUID.fromString("61000000-0000-4000-8000-0000000000%02d".formatted(i)), "Equipo " + i))
            .toList();

    private final PropuestaMovimientoRepository propuestas = mock(PropuestaMovimientoRepository.class);
    private final LiguillaRepository liguillas = mock(LiguillaRepository.class);
    private final TablaPosicionesService tablas = mock(TablaPosicionesService.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final PropuestaMovimientoService servicio = new PropuestaMovimientoService(propuestas, liguillas, tablas,
            autorizacion, auditoria, new SiglimPropiedades(null, null, null, LIGA));
    private final List<MovimientoDto> guardados = new ArrayList<>();

    @BeforeEach
    void preparar() {
        sesion(PROGRAMADOR);
        given(propuestas.bloquearTemporada(LIGA, TEMPORADA)).willReturn(Optional.of(temporada(EstadoTemporada.ACTIVA)));
        given(propuestas.buscarTemporada(LIGA, TEMPORADA)).willReturn(Optional.of(temporada(EstadoTemporada.ACTIVA)));
        given(propuestas.estadoVigente(TEMPORADA)).willReturn(Optional.empty());
        given(propuestas.reglasVigentes(TEMPORADA)).willReturn(Optional.of(new Reglas(PARAMETROS, REGLAS_DEMO)));
        given(propuestas.reglas(PARAMETROS)).willReturn(new Reglas(PARAMETROS, REGLAS_DEMO));
        given(propuestas.categorias(LIGA, TEMPORADA)).willReturn(List.of(segunda(1, 1)));
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(15, 0));
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(List.of()));
        given(propuestas.restricciones(TEMPORADA)).willReturn(Map.of());
        given(propuestas.insertarPropuesta(eq(TEMPORADA), eq(PARAMETROS), eq(PROGRAMADOR), any())).willReturn(PROPUESTA);
        doAnswer(invocacion -> guardados.add(invocacion.getArgument(1)))
                .when(propuestas).insertarMovimiento(eq(PROPUESTA), any());
        given(propuestas.movimientos(PROPUESTA)).willAnswer(invocacion -> List.copyOf(guardados));
        given(propuestas.buscarPropuesta(LIGA, PROPUESTA)).willReturn(Optional.of(guardada(
                EstadoPropuestaMovimiento.PROPUESTA)));
        given(propuestas.bloquearPropuesta(LIGA, PROPUESTA)).willReturn(Optional.of(guardada(
                EstadoPropuestaMovimiento.PROPUESTA)));
        given(propuestas.resolver(eq(PROPUESTA), any(), any(), anyString())).willReturn(1);
    }

    @AfterEach
    void limpiar() {
        SecurityContextHolder.clearContext();
    }

    // Generación ------------------------------------------------------------------------------------------

    @Test
    @DisplayName("RF-073, RF-075: guarda la propuesta con la versión de reglas [DEMO], el detalle y la auditoría")
    void generaLaPropuesta() {
        given(propuestas.restricciones(TEMPORADA)).willReturn(Map.of(
                EQUIPOS.get(0).id(), new Restricciones(true, false, false)));

        PropuestaMovimientoDto propuesta = servicio.generar(TEMPORADA);

        verify(autorizacion).exigir(PropuestaMovimientoService.GENERAR, ObjetivoAutorizacion.deLiga());
        verify(propuestas).insertarPropuesta(TEMPORADA, PARAMETROS, PROGRAMADOR, List.of());
        assertThat(propuesta.estado()).isEqualTo(EstadoPropuestaMovimiento.PROPUESTA);
        assertThat(propuesta.reglas()).as("las reglas viajan con esDemo para rotularlas «No oficial»")
                .isEqualTo(REGLAS_DEMO);
        assertThat(propuesta.movimientos()).extracting(m -> m.equipo().nombre(), MovimientoDto::tipo,
                        MovimientoDto::excluido, MovimientoDto::motivoExclusion, m -> m.categoriaDestino().nombre())
                .containsExactly(
                        tuple("Equipo 1", TipoMovimiento.ASCENSO, true, "Tiene adeudos pendientes o vencidos",
                                "Primera"),
                        tuple("Equipo 2", TipoMovimiento.ASCENSO, false, null, "Primera"),
                        tuple("Equipo 3", TipoMovimiento.ASCENSO, false, null, "Primera"),
                        tuple("Equipo 5", TipoMovimiento.DESCENSO, false, null, "Tercera"),
                        tuple("Equipo 6", TipoMovimiento.DESCENSO, false, null, "Tercera"));

        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().modulo()).isEqualTo("M-10");
        assertThat(evento.getValue().accion()).isEqualTo("GENERAR_PROPUESTA_MOVIMIENTO");
        assertThat(evento.getValue().entidad()).isEqualTo("propuestas_movimiento");
        assertThat(evento.getValue().entidadId()).isEqualTo(PROPUESTA.toString());
        assertThat(evento.getValue().detalle()).containsEntry("versionParametros", 3).containsEntry("esDemo", true)
                .containsEntry("ascensos", 2).containsEntry("descensos", 2).containsEntry("excluidos", 1)
                .containsEntry("categoriasOmitidas", 0);
    }

    @Test
    @DisplayName("VAL-015: sin el permiso de generar no lee ni escribe nada")
    void sinPermisoDeGenerar() {
        willThrow(ReglaNegocioException.prohibida("VAL-015", "Sin permiso")).given(autorizacion)
                .exigir(PropuestaMovimientoService.GENERAR, ObjetivoAutorizacion.deLiga());

        assertThatThrownBy(() -> servicio.generar(TEMPORADA)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(propuestas, tablas, auditoria);
    }

    @Test
    @DisplayName("404: una temporada de otra liga o inexistente")
    void temporadaInexistente() {
        given(propuestas.bloquearTemporada(LIGA, TEMPORADA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.generar(TEMPORADA)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RF-073: con una propuesta pendiente responde 409 antes de revisar lo demás")
    void yaHayPropuesta() {
        given(propuestas.estadoVigente(TEMPORADA)).willReturn(Optional.of(EstadoPropuestaMovimiento.PROPUESTA));
        given(propuestas.bloquearTemporada(LIGA, TEMPORADA))
                .willReturn(Optional.of(temporada(EstadoTemporada.CONFIGURACION)));

        assertConflicto("RF-073", "pendiente de validar");
        verify(propuestas, never()).insertarPropuesta(any(), any(), any(), any());
    }

    @Test
    @DisplayName("RF-073: una propuesta validada es definitiva")
    void yaHayPropuestaValidada() {
        given(propuestas.estadoVigente(TEMPORADA)).willReturn(Optional.of(EstadoPropuestaMovimiento.VALIDADA));

        assertConflicto("RF-073", "validada");
    }

    @Test
    @DisplayName("RF-070: una temporada en configuración no tiene tabla final")
    void temporadaEnConfiguracion() {
        given(propuestas.bloquearTemporada(LIGA, TEMPORADA))
                .willReturn(Optional.of(temporada(EstadoTemporada.CONFIGURACION)));

        assertConflicto("RF-070", "configuración");
    }

    @Test
    @DisplayName("RF-100: sin parámetros vigentes no hay reglas de ascenso y descenso")
    void sinParametros() {
        given(propuestas.reglasVigentes(TEMPORADA)).willReturn(Optional.empty());

        assertConflicto("RF-100", "parámetros");
    }

    @Test
    @DisplayName("RF-069: reglas en 0 y 0 o categorías sin adyacentes no producen propuesta")
    void sinMovimientos() {
        given(propuestas.reglasVigentes(TEMPORADA))
                .willReturn(Optional.of(new Reglas(PARAMETROS, new ReglasMovimientoDto(3, true, 0, 0))));
        assertConflicto("RF-069", "0 y 0");

        given(propuestas.reglasVigentes(TEMPORADA)).willReturn(Optional.of(new Reglas(PARAMETROS, REGLAS_DEMO)));
        given(propuestas.categorias(LIGA, TEMPORADA)).willReturn(List.of(
                new CategoriaTemporada(SEGUNDA, null, 0, null, 1, GRUPO)));
        assertConflicto("RF-069", "superior o inferior");
    }

    @Test
    @DisplayName("DEC-316: una categoría que no se calcula se omite con su causa y no frena a las demás")
    void omiteLaCategoriaQueNoSeCalcula() {
        UUID grupoTercera = UUID.fromString("52000000-0000-4000-8000-000000000002");
        given(propuestas.categorias(LIGA, TEMPORADA)).willReturn(List.of(segunda(1, 1),
                new CategoriaTemporada(TERCERA, SEGUNDA, 0, null, 1, grupoTercera)));
        given(liguillas.faseRegular(grupoTercera)).willReturn(new FaseRegular(10, 2));

        servicio.generar(TEMPORADA);

        CategoriaOmitidaDto omitida = new CategoriaOmitidaDto(TERCERA, "RF-070",
                "Tercera tiene 2 partidos de la fase regular sin resultado oficial: la propuesta se genera con la "
                        + "tabla final.");
        verify(propuestas).insertarPropuesta(TEMPORADA, PARAMETROS, PROGRAMADOR, List.of(omitida));
        assertThat(guardados).as("solo se calcula Segunda").allSatisfy(m ->
                assertThat(m.categoriaOrigen()).isEqualTo(SEGUNDA)).hasSize(4);
        verify(tablas, never()).tablaDelGrupo(grupoTercera);
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().detalle()).containsEntry("categoriasOmitidas", 1);
    }

    @Test
    @DisplayName("DEC-315: la propuesta consultada devuelve las categorías omitidas guardadas")
    void devuelveLasOmitidas() {
        CategoriaOmitidaDto omitida = new CategoriaOmitidaDto(TERCERA, "RF-070", "Tercera tiene 2 grupos.");
        given(propuestas.buscarPropuesta(LIGA, PROPUESTA)).willReturn(Optional.of(new PropuestaGuardada(PROPUESTA,
                new ReferenciaDto(TEMPORADA, "Temporada 2031"), EstadoPropuestaMovimiento.PROPUESTA, PARAMETROS,
                new ReferenciaDto(PROGRAMADOR, "Programador"), OffsetDateTime.parse("2031-12-01T10:00:00-06:00"),
                null, null, null, List.of(omitida))));

        assertThat(servicio.consultar(PROPUESTA).categoriasOmitidas()).containsExactly(omitida);
    }

    @Test
    @DisplayName("RF-069, DEC-316: dos categorías con la misma superior hacen ambiguo el descenso y se omite")
    void inferiorAmbigua() {
        given(propuestas.categorias(LIGA, TEMPORADA)).willReturn(List.of(segunda(2, 1)));

        assertTodasOmitidas("RF-069", "Varias categorías");
    }

    @Test
    @DisplayName("RF-070 [PENDIENTE], DEC-316: una categoría con varios grupos se omite")
    void variosGrupos() {
        given(propuestas.categorias(LIGA, TEMPORADA)).willReturn(List.of(segunda(1, 2)));

        assertTodasOmitidas("RF-070", "2 grupos");
    }

    @Test
    @DisplayName("RF-070, DEC-316: con partidos de la fase regular sin resultado oficial la categoría se omite")
    void faseRegularSinTerminar() {
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(15, 2));

        assertTodasOmitidas("RF-070", "2 partidos");
        verifyNoInteractions(tablas);
    }

    @Test
    @DisplayName("VAL-011, DEC-316: un empate pendiente en la tabla final omite la categoría")
    void empatePendiente() {
        EmpatePendienteDto empate = new EmpatePendienteDto(5, List.of(EQUIPOS.get(4), EQUIPOS.get(5)));
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(List.of(empate)));

        assertTodasOmitidas("VAL-011", "sorteo");
    }

    // Resolución ------------------------------------------------------------------------------------------

    @Test
    @DisplayName("RF-074: el Presidente valida con motivo; se guarda quién y se audita con el motivo")
    void validaConMotivo() {
        sesion(PRESIDENTE);

        servicio.resolver(PROPUESTA, new ResolverPropuestaMovimientoRequest(DecisionPropuestaMovimiento.VALIDADA,
                "  Coincide con la tabla final y los adeudos  "));

        verify(autorizacion).exigir(PropuestaMovimientoService.APROBAR, ObjetivoAutorizacion.deLiga());
        verify(propuestas).resolver(PROPUESTA, EstadoPropuestaMovimiento.VALIDADA, PRESIDENTE,
                "Coincide con la tabla final y los adeudos");
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().accion()).isEqualTo("VALIDAR_PROPUESTA_MOVIMIENTO");
        assertThat(evento.getValue().motivo()).isEqualTo("Coincide con la tabla final y los adeudos");
        assertThat(evento.getValue().detalle()).containsEntry("estadoAnterior", "PROPUESTA")
                .containsEntry("estado", "VALIDADA");
    }

    @Test
    @DisplayName("RN-035: el Presidente observa con motivo y se audita OBSERVAR_PROPUESTA_MOVIMIENTO")
    void observaConMotivo() {
        sesion(PRESIDENTE);

        servicio.resolver(PROPUESTA, new ResolverPropuestaMovimientoRequest(DecisionPropuestaMovimiento.OBSERVADA,
                "El club del Equipo 2 pagó ayer su adeudo"));

        verify(propuestas).resolver(PROPUESTA, EstadoPropuestaMovimiento.OBSERVADA, PRESIDENTE,
                "El club del Equipo 2 pagó ayer su adeudo");
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().accion()).isEqualTo("OBSERVAR_PROPUESTA_MOVIMIENTO");
    }

    @Test
    @DisplayName("RF-074: quien generó la propuesta no la valida aunque tenga el permiso (403)")
    void quienGeneraNoValida() {
        ReglaNegocioException error = errorAlResolver(new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, "Me parece correcta la propuesta"));

        assertThat(error.estado()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(error.codigo()).isEqualTo("RF-074");
        verify(propuestas, never()).resolver(any(), any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RN-021: sin motivo de al menos 10 caracteres responde 400")
    void motivoCorto() {
        sesion(PRESIDENTE);

        ReglaNegocioException error = errorAlResolver(new ResolverPropuestaMovimientoRequest(
                DecisionPropuestaMovimiento.VALIDADA, " Bien     "));

        assertThat(error.estado()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.codigo()).isEqualTo("RN-021");
        verify(propuestas, never()).resolver(any(), any(), any(), any());
    }

    @Test
    @DisplayName("400 VALIDACION: sin decisión")
    void sinDecision() {
        sesion(PRESIDENTE);

        ReglaNegocioException error = errorAlResolver(new ResolverPropuestaMovimientoRequest(null,
                "Motivo suficientemente largo"));

        assertThat(error.estado()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(error.codigo()).isEqualTo("VALIDACION");
    }

    @Test
    @DisplayName("RF-074: una propuesta ya resuelta responde 409, antes de revisar la decisión")
    void yaResuelta() {
        sesion(PRESIDENTE);
        given(propuestas.bloquearPropuesta(LIGA, PROPUESTA))
                .willReturn(Optional.of(guardada(EstadoPropuestaMovimiento.OBSERVADA)));

        ReglaNegocioException error = errorAlResolver(null);

        assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(error.codigo()).isEqualTo("RF-074");
    }

    @Test
    @DisplayName("404: una propuesta de otra liga o inexistente")
    void propuestaInexistente() {
        given(propuestas.bloquearPropuesta(LIGA, PROPUESTA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.resolver(PROPUESTA, null)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    // Consulta --------------------------------------------------------------------------------------------

    @Test
    @DisplayName("DEC-315: quien puede generar consulta sin el permiso de aprobar")
    void consultaConPermisoDeGenerar() {
        given(autorizacion.permite(PropuestaMovimientoService.GENERAR, ObjetivoAutorizacion.deLiga())).willReturn(true);

        assertThat(servicio.consultar(PROPUESTA).id()).isEqualTo(PROPUESTA);
        verify(autorizacion, never()).exigir(any(), any());
    }

    @Test
    @DisplayName("DEC-315, VAL-015: sin ninguno de los dos permisos la consulta responde 403")
    void consultaSinPermiso() {
        willThrow(ReglaNegocioException.prohibida("VAL-015", "Sin permiso")).given(autorizacion)
                .exigir(PropuestaMovimientoService.APROBAR, ObjetivoAutorizacion.deLiga());

        assertThatThrownBy(() -> servicio.listar(TEMPORADA)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(propuestas);
    }

    // Apoyos ----------------------------------------------------------------------------------------------

    private ReglaNegocioException assertConflicto(String codigo, String fragmento) {
        Throwable error = catchThrowable(() -> servicio.generar(TEMPORADA));
        assertThat(error).isInstanceOf(ReglaNegocioException.class);
        ReglaNegocioException regla = (ReglaNegocioException) error;
        assertThat(regla.estado()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(regla.codigo()).isEqualTo(codigo);
        assertThat(regla.getMessage()).contains(fragmento);
        return regla;
    }

    /** Con la única categoría omitida: {@code 409 RF-070} con la causa en {@code categoriasOmitidas}. */
    private void assertTodasOmitidas(String codigo, String fragmento) {
        ReglaNegocioException error = assertConflicto("RF-070", "Ninguna categoría se pudo calcular");
        assertThat(error.propiedades().get("categoriasOmitidas")).asInstanceOf(InstanceOfAssertFactories.LIST)
                .singleElement().isInstanceOfSatisfying(CategoriaOmitidaDto.class, omitida -> {
                    assertThat(omitida.categoria()).isEqualTo(SEGUNDA);
                    assertThat(omitida.codigo()).isEqualTo(codigo);
                    assertThat(omitida.motivo()).contains(fragmento);
                });
        verify(propuestas, never()).insertarPropuesta(any(), any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    private ReglaNegocioException errorAlResolver(ResolverPropuestaMovimientoRequest peticion) {
        Throwable error = catchThrowable(() -> servicio.resolver(PROPUESTA, peticion));
        assertThat(error).isInstanceOf(ReglaNegocioException.class);
        return (ReglaNegocioException) error;
    }

    private static void sesion(UUID perfil) {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private static TemporadaDto temporada(EstadoTemporada estado) {
        return new TemporadaDto(TEMPORADA, "Temporada 2031", estado);
    }

    /** «Segunda», con superior «Primera» e inferior «Tercera». */
    private static CategoriaTemporada segunda(int inferiores, int grupos) {
        return new CategoriaTemporada(SEGUNDA, PRIMERA, inferiores, TERCERA, grupos, GRUPO);
    }

    private static TablaPosicionesDto tabla(List<EmpatePendienteDto> empates) {
        List<FilaTablaDto> filas = new ArrayList<>();
        for (int i = 0; i < EQUIPOS.size(); i++) {
            filas.add(new FilaTablaDto(i + 1, EQUIPOS.get(i), 5, 0, 0, 0, 0, 0, 0, 20 - i, 0, null, null, null));
        }
        return new TablaPosicionesDto(new PartidoDetalleDto.ReferenciaDto(GRUPO, "Único"), null, null, null, filas,
                empates);
    }

    private static PropuestaGuardada guardada(EstadoPropuestaMovimiento estado) {
        return new PropuestaGuardada(PROPUESTA, new ReferenciaDto(TEMPORADA, "Temporada 2031"), estado, PARAMETROS,
                new ReferenciaDto(PROGRAMADOR, "Programador"), OffsetDateTime.parse("2031-12-01T10:00:00-06:00"),
                null, null, null, List.of());
    }
}
