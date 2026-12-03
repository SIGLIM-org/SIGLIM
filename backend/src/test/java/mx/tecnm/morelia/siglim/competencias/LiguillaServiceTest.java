package mx.tecnm.morelia.siglim.competencias;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.InstanceOfAssertFactories.list;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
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
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.BloqueoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ClasificadoDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.PartidoLlaveDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaDto.TemporadaDto;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseGuardada;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.FaseRegular;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.GrupoLiguilla;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.LlaveGuardada;
import mx.tecnm.morelia.siglim.competencias.LiguillaRepository.ParametrosLiguilla;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.EmpatePendienteDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesService;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * Reglas de la liguilla (B-25.1) con dobles del repositorio y de la tabla: el orden de validación del
 * {@code POST}, los bloqueos del {@code GET}, la vista previa, la llave armada y la auditoría. La
 * escritura real la prueba {@code LiguillaIT}.
 *
 * <p>Refs: B-25.1, RF-076, RF-077, RF-078, RF-093, RF-100, VAL-011, VAL-015, DEC-291 a DEC-295
 */
class LiguillaServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("51000000-0000-4000-8000-000000000001");
    private static final UUID PARAMETROS = UUID.fromString("53000000-0000-4000-8000-000000000001");
    private static final UUID FASE = UUID.fromString("54000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    /** Diez equipos: el de índice i termina en el lugar i + 1. */
    private static final List<PartidoDetalleDto.ReferenciaDto> EQUIPOS = IntStream.rangeClosed(1, 10)
            .mapToObj(i -> new PartidoDetalleDto.ReferenciaDto(
                    UUID.fromString("61000000-0000-4000-8000-0000000000%02d".formatted(i)), "Equipo " + i))
            .toList();

    private final LiguillaRepository liguillas = mock(LiguillaRepository.class);
    private final TablaPosicionesService tablas = mock(TablaPosicionesService.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    /** La fase existe para {@code fase(GRUPO)} desde que se inserta. */
    private boolean faseCreada;
    private final LiguillaService servicio = new LiguillaService(liguillas, tablas, autorizacion, auditoria,
            new SiglimPropiedades(null, null, null, LIGA));

    @BeforeEach
    void preparar() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(liguillas.bloquearGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.ACTIVA)));
        given(liguillas.buscarGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.ACTIVA)));
        given(liguillas.fase(GRUPO)).willAnswer(invocacion -> faseCreada
                ? Optional.of(faseGuardada()) : Optional.empty());
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.of(parametros(8, "PARTIDO_UNICO", true)));
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(45, 0));
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(posicionesSinEmpate(10)));
        given(tablas.consultar(GRUPO)).willReturn(tabla(posicionesSinEmpate(10)));
        given(liguillas.insertarFase(any(), any(), any())).willAnswer(invocacion -> {
            faseCreada = true;
            return FASE;
        });
        prepararGuardada();
        given(liguillas.insertarLlave(any(), anyInt(), anyInt(), any(), any(), any()))
                .willAnswer(invocacion -> UUID.randomUUID());
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    private static GrupoLiguilla grupo(EstadoTemporada estado) {
        return new GrupoLiguilla(new ReferenciaDto(GRUPO, "A"), new TemporadaDto(TEMPORADA, "Temporada 2031", estado),
                new ReferenciaDto(UUID.randomUUID(), "Libre"));
    }

    private static ParametrosLiguilla parametros(int clasificados, String formato, boolean penales) {
        return new ParametrosLiguilla(PARAMETROS, 4, true, clasificados, formato, penales);
    }

    private static int[] posicionesSinEmpate(int equipos) {
        return IntStream.rangeClosed(1, equipos).toArray();
    }

    /** Tabla con un equipo por posición dada, en el orden de {@code EQUIPOS}; menos lugar, menos puntos. */
    private static TablaPosicionesDto tabla(int... posiciones) {
        List<FilaTablaDto> filas = new ArrayList<>();
        for (int i = 0; i < posiciones.length; i++) {
            int puntos = 30 - posiciones[i];
            filas.add(new FilaTablaDto(posiciones[i], EQUIPOS.get(i), 9, 0, 0, 0, 0, 0, 0, puntos, 0, null, null,
                    null));
        }
        return new TablaPosicionesDto(new PartidoDetalleDto.ReferenciaDto(GRUPO, "A"), null, null, null, filas,
                List.of());
    }

    private ReglaNegocioException errorAlGenerar() {
        Throwable error = catchThrowable();
        assertThat(error).isInstanceOf(ReglaNegocioException.class);
        ReglaNegocioException regla = (ReglaNegocioException) error;
        assertThat(regla.estado()).isEqualTo(HttpStatus.CONFLICT);
        verify(liguillas, never()).insertarFase(any(), any(), any());
        verify(liguillas, never()).insertarClasificado(any(), any(), anyInt(), anyInt(), anyInt());
        verify(liguillas, never()).insertarLlave(any(), anyInt(), anyInt(), any(), any(), any());
        verifyNoInteractions(auditoria);
        return regla;
    }

    private Throwable catchThrowable() {
        try {
            servicio.generar(GRUPO);
            return null;
        } catch (RuntimeException error) {
            return error;
        }
    }

    // ── Generar: permiso, existencia y orden de validación ────────────────────────────────────

    @Test
    @DisplayName("VAL-015: sin competencias.fase:EDITAR no bloquea, no lee ni escribe nada")
    void sinPermiso() {
        willThrow(ReglaNegocioException.prohibida("VAL-015", "Sin permiso."))
                .given(autorizacion).exigir(LiguillaService.EDITAR, ObjetivoAutorizacion.deLiga());

        assertThatThrownBy(() -> servicio.generar(GRUPO)).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> assertThat(error.codigo()).isEqualTo("VAL-015"));
        verifyNoInteractions(liguillas, tablas, auditoria);
    }

    @Test
    @DisplayName("DEC-295: generar exige competencias.fase:EDITAR sobre la liga antes de bloquear el grupo")
    void exigeElPermisoPrimero() {
        servicio.generar(GRUPO);

        InOrder orden = Mockito.inOrder(autorizacion, liguillas);
        orden.verify(autorizacion).exigir(LiguillaService.EDITAR, ObjetivoAutorizacion.deLiga());
        orden.verify(liguillas).bloquearGrupo(LIGA, GRUPO);
    }

    @Test
    @DisplayName("404: un grupo inexistente o de otra liga no genera nada")
    void grupoInexistente() {
        given(liguillas.bloquearGrupo(LIGA, GRUPO)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.generar(GRUPO)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(liguillas, never()).insertarFase(any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-076: si la liguilla ya existe responde 409 aunque falte todo lo demás (DEC-291)")
    void yaExiste() {
        given(liguillas.fase(GRUPO)).willReturn(Optional.of(faseGuardada()));
        given(liguillas.bloquearGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.CERRADA)));
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.empty());

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-076");
        assertThat(error.getMessage()).contains("ya se generó");
    }

    @Test
    @DisplayName("RF-077: con la temporada en configuración responde 409 antes que los parámetros")
    void temporadaNoActiva() {
        given(liguillas.bloquearGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.CONFIGURACION)));
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.empty());

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-077");
        assertThat(error.getMessage()).contains("configuración").contains("temporada activa");
    }

    @Test
    @DisplayName("RF-100: sin parámetros vigentes responde 409 antes que el formato o los partidos")
    void sinParametros() {
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.empty());
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(45, 3));

        assertThat(errorAlGenerar().codigo()).isEqualTo("RF-100");
    }

    @Test
    @DisplayName("DEC-294: IDA_Y_VUELTA responde 409 RF-076 antes que la fase regular")
    void idaYVuelta() {
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.of(parametros(8, "IDA_Y_VUELTA", true)));
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(45, 3));

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-076");
        assertThat(error.getMessage()).isEqualTo("Por ahora la liguilla solo se genera a partido único con penales; "
                + "cambia los parámetros de la temporada.");
    }

    @Test
    @DisplayName("DEC-294: un empate de liguilla sin penales responde 409 RF-076")
    void sinPenales() {
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.of(parametros(8, "PARTIDO_UNICO", false)));

        assertThat(errorAlGenerar().codigo()).isEqualTo("RF-076");
    }

    @Test
    @DisplayName("RF-077: con partidos regulares pendientes responde 409 con pendientes, antes que los equipos")
    void faseRegularSinTerminar() {
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(45, 2));
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(1, 2, 3));

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-077");
        assertThat(error.propiedades()).containsEntry("pendientes", 2);
        assertThat(error.getMessage()).startsWith("Faltan 2 partidos de la fase regular");
    }

    @Test
    @DisplayName("RF-077: sin ningún partido regular responde 409 con pendientes = 0")
    void sinPartidosRegulares() {
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(0, 0));

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-077");
        assertThat(error.propiedades()).containsEntry("pendientes", 0);
        assertThat(error.getMessage()).contains("no tiene partidos");
    }

    @Test
    @DisplayName("RF-077: con menos equipos en la tabla que clasificados responde 409")
    void equiposInsuficientes() {
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(1, 2, 3, 4, 5));

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("RF-077");
        assertThat(error.getMessage()).contains("5 equipos").contains("8 clasificados");
        assertThat(error.propiedades()).doesNotContainKey("pendientes");
    }

    @Test
    @DisplayName("VAL-011: un empate en el corte (lugares 8 y 8) responde 409 con empatesPendientes")
    void empateEnElCorte() {
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(1, 2, 3, 4, 5, 6, 7, 8, 8, 10));

        ReglaNegocioException error = errorAlGenerar();

        assertThat(error.codigo()).isEqualTo("VAL-011");
        assertThat(error.propiedades().get("empatesPendientes")).asInstanceOf(list(EmpatePendienteDto.class))
                .singleElement().satisfies(empate -> {
                    assertThat(empate.posicion()).isEqualTo(8);
                    assertThat(empate.equipoIds()).containsExactly(EQUIPOS.get(7).id(), EQUIPOS.get(8).id());
                });
    }

    @Test
    @DisplayName("VAL-011: un empate dentro de los clasificados también bloquea; uno debajo del corte no")
    void empatesDentroYFuera() {
        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(1, 2, 2, 4, 5, 6, 7, 8, 9, 9));
        assertThat(errorAlGenerar().codigo()).isEqualTo("VAL-011");

        given(tablas.tablaDelGrupo(GRUPO)).willReturn(tabla(1, 2, 3, 4, 5, 6, 7, 8, 9, 9));
        Mockito.clearInvocations(liguillas);
        servicio.generar(GRUPO);
        verify(liguillas).insertarFase(GRUPO, PARAMETROS, PERFIL);
    }

    // ── Generar: lo que se guarda ──────────────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-293: con 8 de 10 guarda la fase, las siembras 1 a 8 y 7 llaves enlazadas desde la final")
    void generaLaLlave() {
        servicio.generar(GRUPO);

        verify(liguillas).insertarFase(GRUPO, PARAMETROS, PERFIL);
        for (int siembra = 1; siembra <= 8; siembra++) {
            verify(liguillas).insertarClasificado(FASE, EQUIPOS.get(siembra - 1).id(), siembra, siembra,
                    30 - siembra);
        }
        verify(liguillas, never()).insertarClasificado(eq(FASE), eq(EQUIPOS.get(8).id()), anyInt(), anyInt(),
                anyInt());

        ArgumentCaptor<Integer> rondas = ArgumentCaptor.forClass(Integer.class);
        verify(liguillas, times(7)).insertarLlave(eq(FASE), rondas.capture(), anyInt(), any(), any(), any());
        assertThat(rondas.getAllValues()).as("de la final hacia atrás").containsExactly(3, 2, 2, 1, 1, 1, 1);
        verify(liguillas).insertarLlave(eq(FASE), eq(3), eq(1), isNull(), isNull(), isNull());
        verify(liguillas).insertarLlave(eq(FASE), eq(1), eq(1), eq(EQUIPOS.get(0).id()), eq(EQUIPOS.get(7).id()),
                any(UUID.class));
        verify(liguillas).insertarLlave(eq(FASE), eq(1), eq(2), eq(EQUIPOS.get(3).id()), eq(EQUIPOS.get(4).id()),
                any(UUID.class));
        verify(liguillas).insertarLlave(eq(FASE), eq(1), eq(3), eq(EQUIPOS.get(1).id()), eq(EQUIPOS.get(6).id()),
                any(UUID.class));
        verify(liguillas).insertarLlave(eq(FASE), eq(1), eq(4), eq(EQUIPOS.get(2).id()), eq(EQUIPOS.get(5).id()),
                any(UUID.class));
    }

    @Test
    @DisplayName("RF-078: las llaves 1 y 2 de la ronda 1 avanzan a la misma semifinal, y ésta a la final")
    void enlazaLasRondas() {
        List<UUID> ids = new ArrayList<>();
        given(liguillas.insertarLlave(any(), anyInt(), anyInt(), any(), any(), any())).willAnswer(invocacion -> {
            UUID id = UUID.randomUUID();
            ids.add(id);
            return id;
        });

        servicio.generar(GRUPO);

        UUID finalId = ids.get(0);
        UUID semifinal1 = ids.get(1);
        UUID semifinal2 = ids.get(2);
        verify(liguillas).insertarLlave(FASE, 2, 1, null, null, finalId);
        verify(liguillas).insertarLlave(FASE, 2, 2, null, null, finalId);
        verify(liguillas).insertarLlave(FASE, 1, 1, EQUIPOS.get(0).id(), EQUIPOS.get(7).id(), semifinal1);
        verify(liguillas).insertarLlave(FASE, 1, 2, EQUIPOS.get(3).id(), EQUIPOS.get(4).id(), semifinal1);
        verify(liguillas).insertarLlave(FASE, 1, 3, EQUIPOS.get(1).id(), EQUIPOS.get(6).id(), semifinal2);
        verify(liguillas).insertarLlave(FASE, 1, 4, EQUIPOS.get(2).id(), EQUIPOS.get(5).id(), semifinal2);
    }

    @Test
    @DisplayName("RF-093: audita GENERAR_LIGUILLA en M-10 sobre fases, sin motivo, con grupo, versión y siembras")
    void audita() {
        servicio.generar(GRUPO);

        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().ligaId()).isEqualTo(LIGA);
        assertThat(evento.getValue().modulo()).isEqualTo("M-10");
        assertThat(evento.getValue().accion()).isEqualTo("GENERAR_LIGUILLA");
        assertThat(evento.getValue().entidad()).isEqualTo("fases");
        assertThat(evento.getValue().entidadId()).isEqualTo(FASE.toString());
        assertThat(evento.getValue().motivo()).isNull();
        assertThat(evento.getValue().detalle()).containsExactly(
                Map.entry("grupoId", GRUPO.toString()),
                Map.entry("versionParametros", 4),
                Map.entry("clasificados", EQUIPOS.subList(0, 8).stream().map(e -> e.id().toString()).toList()));
    }

    @Test
    @DisplayName("DEC-291: la respuesta del POST es la liguilla guardada, sin bloqueos")
    void respondeLoGuardado() {
        LiguillaDto liguilla = servicio.generar(GRUPO);

        assertThat(liguilla.fase().id()).isEqualTo(FASE);
        assertThat(liguilla.fase().estado()).isEqualTo("EN_JUEGO");
        assertThat(liguilla.bloqueos()).isEmpty();
        assertThat(liguilla.rondas()).isEqualTo(2);
        verify(tablas, never()).consultar(any());
    }

    // ── Consultar ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-295: el GET aplica el permiso y el ámbito de la tabla; un 404 no lee nada más")
    void consultarFueraDeAmbito() {
        given(tablas.consultar(GRUPO)).willThrow(new RecursoNoEncontradoException("Grupo " + GRUPO));

        assertThatThrownBy(() -> servicio.consultar(GRUPO)).isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(liguillas, autorizacion);
    }

    @Test
    @DisplayName("DEC-295: vista previa con 8 de 10: siembra = posición y ronda 1 como 1-8, 4-5, 2-7 y 3-6")
    void vistaPrevia() {
        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.fase()).isNull();
        assertThat(liguilla.bloqueos()).isEmpty();
        assertThat(liguilla.rondas()).isEqualTo(3);
        assertThat(liguilla.parametros().clasificados()).isEqualTo(8);
        assertThat(liguilla.parametros().esDemo()).isTrue();
        assertThat(liguilla.clasificados()).extracting(ClasificadoDto::siembra).containsExactly(1, 2, 3, 4, 5, 6, 7, 8);
        assertThat(liguilla.clasificados()).extracting(c -> c.equipo().id())
                .containsExactlyElementsOf(EQUIPOS.subList(0, 8).stream().map(e -> e.id()).toList());
        assertThat(liguilla.llaves()).extracting(l -> l.ronda() + ":" + l.orden() + ":" + l.equipoA().siembra() + "-"
                + l.equipoB().siembra()).containsExactly("1:1:1-8", "1:2:4-5", "1:3:2-7", "1:4:3-6");
        assertThat(liguilla.llaves()).allSatisfy(llave -> {
            assertThat(llave.id()).isNull();
            assertThat(llave.siguienteLlaveId()).isNull();
            assertThat(llave.ganador()).isNull();
            assertThat(llave.partido()).isNull();
            assertThat(llave.programable()).as("DEC-299: la vista previa no se programa").isFalse();
        });
        verify(liguillas, never()).insertarFase(any(), any(), any());
        verify(liguillas, never()).partidosDeLlaves(any());
    }

    @Test
    @DisplayName("DEC-295: el GET lista todos los bloqueos a la vez, en el orden del POST, sin códigos en el mensaje")
    void variosBloqueos() {
        given(liguillas.buscarGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.CONFIGURACION)));
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.of(parametros(4, "IDA_Y_VUELTA", true)));
        given(liguillas.faseRegular(GRUPO)).willReturn(new FaseRegular(10, 1));
        given(tablas.consultar(GRUPO)).willReturn(tabla(1, 2, 3, 3, 5));

        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.bloqueos()).extracting(BloqueoDto::codigo)
                .containsExactly("RF-077", "RF-076", "RF-077", "VAL-011");
        assertThat(liguilla.bloqueos().get(2).mensaje()).startsWith("Falta 1 partido de la fase regular");
        assertThat(liguilla.bloqueos()).extracting(BloqueoDto::mensaje)
                .noneMatch(mensaje -> mensaje.matches(".*\\b(RF|VAL|RN)-\\d+.*"));
        assertThat(liguilla.clasificados()).as("empate en el corte: sin vista previa").isEmpty();
        assertThat(liguilla.llaves()).isEmpty();
        assertThat(liguilla.rondas()).isEqualTo(2);
    }

    @Test
    @DisplayName("RF-100: sin parámetros el GET no evalúa equipos ni empates y responde rondas 0")
    void consultarSinParametros() {
        given(liguillas.parametrosVigentes(TEMPORADA)).willReturn(Optional.empty());

        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.parametros()).isNull();
        assertThat(liguilla.rondas()).isZero();
        assertThat(liguilla.bloqueos()).extracting(BloqueoDto::codigo).containsExactly("RF-100");
        assertThat(liguilla.clasificados()).isEmpty();
    }

    @Test
    @DisplayName("RF-077: con menos equipos que clasificados la vista previa va vacía")
    void consultarEquiposInsuficientes() {
        given(tablas.consultar(GRUPO)).willReturn(tabla(1, 2, 3, 4, 5));

        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.bloqueos()).extracting(BloqueoDto::codigo).containsExactly("RF-077");
        assertThat(liguilla.clasificados()).isEmpty();
        assertThat(liguilla.llaves()).isEmpty();
    }

    @Test
    @DisplayName("DEC-291: con fase el GET devuelve lo guardado con la versión que usó y sin bloqueos")
    void consultarGuardada() {
        given(liguillas.fase(GRUPO)).willReturn(Optional.of(faseGuardada()));
        given(liguillas.buscarGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.CERRADA)));

        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.fase().parametrosVersion()).isEqualTo(2);
        assertThat(liguilla.parametros().version()).isEqualTo(2);
        assertThat(liguilla.bloqueos()).as("la temporada cerrada ya no importa").isEmpty();
        assertThat(liguilla.clasificados()).hasSize(4);
        assertThat(liguilla.llaves()).hasSize(3);
        assertThat(liguilla.llaves().getFirst().equipoA().siembra()).isEqualTo(1);
        assertThat(liguilla.llaves().getFirst().equipoB().siembra()).isEqualTo(4);
        assertThat(liguilla.llaves().get(2).equipoA()).isNull();
        verify(liguillas, never()).faseRegular(any());
        verify(liguillas, never()).parametrosVigentes(any());
    }

    @Test
    @DisplayName("DEC-299: con fase cada llave trae su partido y si es programable; la fase, campeón y subcampeón")
    void consultarConPartidosYCampeon() {
        UUID semi1 = UUID.randomUUID();
        UUID semi2 = UUID.randomUUID();
        UUID finalId = UUID.randomUUID();
        given(liguillas.fase(GRUPO)).willReturn(Optional.of(new FaseGuardada(FASE, "CONCLUIDA", PARAMETROS,
                new ReferenciaDto(PERFIL, "Programador"), OffsetDateTime.parse("2031-11-30T10:00:00-06:00"),
                referencia(1), referencia(2))));
        given(liguillas.buscarGrupo(LIGA, GRUPO)).willReturn(Optional.of(grupo(EstadoTemporada.ACTIVA)));
        given(liguillas.llaves(FASE)).willReturn(List.of(
                new LlaveGuardada(semi1, 1, 1, referencia(1), referencia(4), referencia(1), finalId),
                new LlaveGuardada(semi2, 1, 2, referencia(2), referencia(3), null, finalId),
                new LlaveGuardada(finalId, 2, 1, referencia(1), null, null, null)));
        PartidoLlaveDto jugado = new PartidoLlaveDto(UUID.randomUUID(), UUID.randomUUID(), 1,
                OffsetDateTime.parse("2031-12-06T10:00:00-06:00"), new ReferenciaDto(UUID.randomUUID(), "Morelos 2"),
                "FINALIZADO", 1, 1, 4, 3, true);
        given(liguillas.partidosDeLlaves(FASE)).willReturn(Map.of(semi1, jugado));

        LiguillaDto liguilla = servicio.consultar(GRUPO);

        assertThat(liguilla.llaves().getFirst().partido()).isEqualTo(jugado);
        assertThat(liguilla.llaves().getFirst().programable()).as("ya tiene partido y ganador").isFalse();
        assertThat(liguilla.llaves().get(1).partido()).isNull();
        assertThat(liguilla.llaves().get(1).programable()).as("dos equipos, sin partido ni ganador").isTrue();
        assertThat(liguilla.llaves().get(2).programable()).as("a la final le falta un equipo").isFalse();
        assertThat(liguilla.fase().campeon()).isEqualTo(referencia(1));
        assertThat(liguilla.fase().subcampeon()).isEqualTo(referencia(2));
        verify(liguillas, times(1)).partidosDeLlaves(FASE);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private static FaseGuardada faseGuardada() {
        return new FaseGuardada(FASE, "EN_JUEGO", PARAMETROS, new ReferenciaDto(PERFIL, "Programador"),
                OffsetDateTime.parse("2031-11-30T10:00:00-06:00"), null, null);
    }

    /** Fase de 4 con los parámetros versión 2: semifinales 1-4 y 2-3 y la final vacía. */
    private void prepararGuardada() {
        given(liguillas.parametros(PARAMETROS)).willReturn(new ParametrosLiguilla(PARAMETROS, 2, true, 4,
                "PARTIDO_UNICO", true));
        List<ClasificadoDto> clasificados = IntStream.rangeClosed(1, 4)
                .mapToObj(i -> new ClasificadoDto(i, i, referencia(i), 30 - i)).toList();
        given(liguillas.clasificados(FASE)).willReturn(clasificados);
        UUID finalId = UUID.randomUUID();
        given(liguillas.llaves(FASE)).willReturn(List.of(
                new LlaveGuardada(UUID.randomUUID(), 1, 1, referencia(1), referencia(4), null, finalId),
                new LlaveGuardada(UUID.randomUUID(), 1, 2, referencia(2), referencia(3), null, finalId),
                new LlaveGuardada(finalId, 2, 1, null, null, null, null)));
    }

    private static ReferenciaDto referencia(int lugar) {
        PartidoDetalleDto.ReferenciaDto equipo = EQUIPOS.get(lugar - 1);
        return new ReferenciaDto(equipo.id(), equipo.nombre());
    }
}
