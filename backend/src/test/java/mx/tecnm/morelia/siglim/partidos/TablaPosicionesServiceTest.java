package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.FilaCalculada;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.GrupoTabla;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesRepository.ParametrosVigentes;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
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
 * Reglas de la tabla interna y del sorteo (H-18.1) con dobles del repositorio. El cálculo real de
 * {@code calcular_tabla()} lo prueba {@code TablaPosicionesIT}.
 *
 * <p>Refs: H-18.1, RF-049, RF-050, RF-055, RF-093, VAL-011, RN-021, DEC-27
 */
class TablaPosicionesServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto ZETA = new ReferenciaDto(UUID.randomUUID(), "Zeta");
    private static final ReferenciaDto ALFA = new ReferenciaDto(UUID.randomUUID(), "Alfa");
    private static final ReferenciaDto BETA = new ReferenciaDto(UUID.randomUUID(), "Beta");
    private static final ReferenciaDto OTRO = new ReferenciaDto(UUID.randomUUID(), "Otro");
    private static final String MOTIVO = "Sorteo con moneda ante los delegados";
    private static final List<CriterioDesempate> DEMO = List.of(CriterioDesempate.PUNTOS,
            CriterioDesempate.DIFERENCIA_GOLES, CriterioDesempate.GOLES_FAVOR, CriterioDesempate.ENFRENTAMIENTO_DIRECTO,
            CriterioDesempate.MENOS_EXPULSIONES, CriterioDesempate.SORTEO);
    private static final GrupoTabla DATOS_GRUPO = new GrupoTabla(new ReferenciaDto(GRUPO, "A"),
            new ReferenciaDto(UUID.randomUUID(), "Temporada 2031"), new ReferenciaDto(UUID.randomUUID(), "Libre"));

    private final TablaPosicionesRepository tablas = mock(TablaPosicionesRepository.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final TablaPosicionesService servicio = new TablaPosicionesService(tablas, autorizacion, auditoria,
            new SiglimPropiedades(null, null, null, LIGA));

    @BeforeEach
    void preparar() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(autorizacion.alcance(TablaPosicionesService.CONSULTAR))
                .willReturn(new AlcanceAutorizacion(true, Set.of(), false));
        given(tablas.buscarVisible(any(), any(), any())).willReturn(Optional.of(DATOS_GRUPO));
        given(tablas.bloquear(LIGA, GRUPO)).willReturn(Optional.of(DATOS_GRUPO));
        given(tablas.parametros(GRUPO)).willReturn(Optional.of(parametros(DEMO)));
        given(tablas.calcularTabla(GRUPO)).willReturn(tripleEmpate());
        given(tablas.sorteos(GRUPO)).willReturn(Map.of());
        given(tablas.enfrentamientos(GRUPO)).willReturn(List.of());
        given(tablas.ultimoOrdenSorteo(GRUPO)).willReturn(4);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    private static ParametrosVigentes parametros(List<CriterioDesempate> criterios) {
        return new ParametrosVigentes(3, true, 3, 1, 0, criterios);
    }

    /** Zeta, Alfa y Beta con 3 puntos y todo igual comparten la posición 1; Otro no ha jugado. */
    private static List<FilaCalculada> tripleEmpate() {
        return List.of(fila(1, ALFA, 2, 3), fila(1, BETA, 2, 3), fila(1, ZETA, 2, 3), fila(4, OTRO, 0, 0));
    }

    private static FilaCalculada fila(int posicion, ReferenciaDto equipo, int pj, int puntos) {
        int pg = puntos / 3;
        return new FilaCalculada(posicion, equipo, pj, pg, 0, pj - pg, 1, 1, 0, puntos, 0);
    }

    // ── Consulta ────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-049: la tabla trae las filas de calcular_tabla con la versión de parámetros y esDemo")
    void consultar() {
        TablaPosicionesDto tabla = servicio.consultar(GRUPO);

        assertThat(tabla.grupo().nombre()).isEqualTo("A");
        assertThat(tabla.parametros().version()).isEqualTo(3);
        assertThat(tabla.parametros().esDemo()).as("rotular «No oficial»").isTrue();
        assertThat(tabla.parametros().criteriosDesempate()).isEqualTo(DEMO);
        assertThat(tabla.parametros().admiteSorteo()).isTrue();
        assertThat(tabla.filas()).extracting(f -> f.equipo().nombre()).containsExactly("Alfa", "Beta", "Zeta", "Otro");
        assertThat(tabla.filas()).extracting(TablaPosicionesDto.FilaTablaDto::definidoPor).containsOnlyNulls();
    }

    @Test
    @DisplayName("VAL-011: el empate persistente de equipos que ya jugaron es un empate pendiente; sin partidos no")
    void empatesPendientes() {
        TablaPosicionesDto tabla = servicio.consultar(GRUPO);

        assertThat(tabla.empatesPendientes()).singleElement().satisfies(empate -> {
            assertThat(empate.posicion()).isEqualTo(1);
            assertThat(empate.equipoIds()).containsExactly(ALFA.id(), BETA.id(), ZETA.id());
        });

        given(tablas.calcularTabla(GRUPO)).willReturn(List.of(fila(1, ALFA, 0, 0), fila(1, BETA, 0, 0)));
        assertThat(servicio.consultar(GRUPO).empatesPendientes()).as("al inicio no hay nada que sortear").isEmpty();
    }

    @Test
    @DisplayName("RF-055: la efectividad es un indicador calculado aparte, nulo sin partidos")
    void indicadores() {
        TablaPosicionesDto tabla = servicio.consultar(GRUPO);

        assertThat(tabla.filas().get(0).indicadores().efectividad()).isEqualByComparingTo(new BigDecimal("50.0"));
        assertThat(tabla.filas().get(3).indicadores().efectividad()).isNull();
        assertThat(TablaPosicionesService.efectividad(4, 3, 3)).isEqualByComparingTo(new BigDecimal("44.4"));
    }

    @Test
    @DisplayName("RF-049: sin parámetros la tabla va vacía y sin parámetros")
    void sinParametros() {
        given(tablas.parametros(GRUPO)).willReturn(Optional.empty());

        TablaPosicionesDto tabla = servicio.consultar(GRUPO);

        assertThat(tabla.parametros()).isNull();
        assertThat(tabla.filas()).isEmpty();
        verify(tablas, never()).calcularTabla(GRUPO);
    }

    @Test
    @DisplayName("VAL-024: un grupo fuera de ámbito responde 404, igual que uno inexistente")
    void fueraDeAmbito() {
        AlcanceAutorizacion club = new AlcanceAutorizacion(false, Set.of(UUID.randomUUID()), false);
        given(autorizacion.alcance(TablaPosicionesService.CONSULTAR)).willReturn(club);
        given(tablas.buscarVisible(LIGA, GRUPO, club)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.consultar(GRUPO)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("VAL-015: sin partidos.partido:CONSULTAR no consulta nada")
    void consultarSinPermiso() {
        given(autorizacion.alcance(TablaPosicionesService.CONSULTAR)).willThrow(Autorizacion.sinPermiso());

        assertThatThrownBy(() -> servicio.consultar(GRUPO)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(tablas);
    }

    // ── Sorteo ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-27: el sorteo guarda el orden tras el último lugar usado, audita con motivo y responde la tabla")
    void registrarSorteo() {
        servicio.registrarSorteo(GRUPO, new RegistrarSorteoRequest(List.of(BETA.id(), ZETA.id(), ALFA.id()),
                "  " + MOTIVO + "  "));

        InOrder orden = Mockito.inOrder(autorizacion, tablas);
        orden.verify(autorizacion).exigir(TablaPosicionesService.REGISTRAR_SORTEO, ObjetivoAutorizacion.deLiga());
        orden.verify(tablas).bloquear(LIGA, GRUPO);
        orden.verify(tablas).insertarSorteo(GRUPO, BETA.id(), 5, PERFIL);
        orden.verify(tablas).insertarSorteo(GRUPO, ZETA.id(), 6, PERFIL);
        orden.verify(tablas).insertarSorteo(GRUPO, ALFA.id(), 7, PERFIL);
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        assertThat(evento.getValue().modulo()).isEqualTo("M-08");
        assertThat(evento.getValue().accion()).isEqualTo("REGISTRAR_SORTEO");
        assertThat(evento.getValue().entidad()).isEqualTo("sorteos_desempate");
        assertThat(evento.getValue().entidadId()).isEqualTo(GRUPO.toString());
        assertThat(evento.getValue().motivo()).isEqualTo(MOTIVO);
        assertThat(evento.getValue().detalle()).containsEntry("posicion", 1)
                .containsEntry("equipos", List.of(BETA.id().toString(), ZETA.id().toString(), ALFA.id().toString()))
                .containsEntry("versionParametros", 3);
    }

    @Test
    @DisplayName("VAL-011: solo una parte del empate, o equipos sin empate, responde 409 sin escribir")
    void noEsUnEmpate() {
        for (List<UUID> equipos : List.of(List.of(BETA.id(), ZETA.id()), List.of(ALFA.id(), BETA.id(), ZETA.id(),
                OTRO.id()))) {
            assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO, new RegistrarSorteoRequest(equipos, MOTIVO)))
                    .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                        assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                        assertThat(error.codigo()).isEqualTo("VAL-011");
                        assertThat(error.propiedades()).containsKey("empatesPendientes");
                    });
        }
        verify(tablas, never()).insertarSorteo(any(), any(), anyInt(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-050: si los criterios vigentes no incluyen el sorteo responde 409 sin escribir")
    void sinCriterioSorteo() {
        given(tablas.parametros(GRUPO)).willReturn(Optional.of(parametros(DEMO.subList(0, 5))));

        assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO,
                new RegistrarSorteoRequest(List.of(BETA.id(), ZETA.id(), ALFA.id()), MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error -> assertThat(error.codigo()).isEqualTo("RF-050"));
        verify(tablas, never()).insertarSorteo(any(), any(), anyInt(), any());
    }

    @Test
    @DisplayName("RN-021: sin motivo suficiente responde 400 antes de leer el grupo")
    void sinMotivo() {
        for (String motivo : new String[] {null, "corto", "x".repeat(501)}) {
            assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO,
                    new RegistrarSorteoRequest(List.of(BETA.id(), ZETA.id(), ALFA.id()), motivo)))
                    .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                        assertThat(error.estado()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(error.codigo()).isEqualTo("RN-021");
                    });
        }
        verify(tablas, never()).bloquear(any(), any());
    }

    @Test
    @DisplayName("Equipos vacíos, uno solo, nulos o repetidos responden 400 VALIDACION")
    void equiposInvalidos() {
        java.util.List<UUID> conNulo = new java.util.ArrayList<>(List.of(BETA.id()));
        conNulo.add(null);
        List<List<UUID>> casos = java.util.Arrays.asList(null, List.of(), List.of(BETA.id()), conNulo,
                List.of(BETA.id(), BETA.id()));
        for (List<UUID> equipos : casos) {
            assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO, new RegistrarSorteoRequest(equipos, MOTIVO)))
                    .isInstanceOfSatisfying(ReglaNegocioException.class,
                            error -> assertThat(error.codigo()).isEqualTo(ErroresTecnicos.VALIDACION));
        }
        verify(tablas, never()).bloquear(any(), any());
    }

    @Test
    @DisplayName("VAL-015: sin partidos.sorteo:REGISTRAR no lee ni escribe")
    void sorteoSinPermiso() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion)
                .exigir(TablaPosicionesService.REGISTRAR_SORTEO, ObjetivoAutorizacion.deLiga());

        assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO,
                new RegistrarSorteoRequest(List.of(BETA.id(), ZETA.id(), ALFA.id()), MOTIVO)))
                .isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(tablas, auditoria);
    }

    @Test
    @DisplayName("VAL-024: un grupo de otra liga o inexistente responde 404 al sortear")
    void sorteoGrupoInexistente() {
        given(tablas.bloquear(LIGA, GRUPO)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.registrarSorteo(GRUPO,
                new RegistrarSorteoRequest(List.of(BETA.id(), ZETA.id(), ALFA.id()), MOTIVO)))
                .isInstanceOf(RecursoNoEncontradoException.class);
        verifyNoInteractions(auditoria);
    }
}
