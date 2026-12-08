package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.ExpedienteBloqueado;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.FilaExpediente;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Involucrados;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Partes;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.SancionBloqueada;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.SancionNueva;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.TemporadaFolio;
import mx.tecnm.morelia.siglim.disciplina.ResolverExpedienteRequest.SancionRequest;
import mx.tecnm.morelia.siglim.organizacion.EquipoService;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService.EfectoRetroactivo;
import mx.tecnm.morelia.siglim.partidos.EfectosResolucionService.ResolucionAplicada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import mx.tecnm.morelia.siglim.tesoreria.CobroMultaService;
import mx.tecnm.morelia.siglim.tesoreria.MultaSancionada;
import org.assertj.core.api.InstanceOfAssertFactories;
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

/** Reglas de {@link ExpedientesService} (H-27.2). Sin Spring ni base de datos. */
class ExpedientesServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID INCIDENCIA = UUID.fromString("d0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID ARTICULO = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID RESOLUCION = UUID.fromString("a2000000-0000-4000-8000-000000000001");
    private static final UUID SANCION = UUID.fromString("a3000000-0000-4000-8000-000000000001");
    private static final UUID JUGADOR = UUID.fromString("21000000-0000-4000-8000-000000000001");
    private static final UUID OTRO = UUID.fromString("21000000-0000-4000-8000-000000000002");
    private static final UUID EQUIPO = UUID.fromString("44000000-0000-4000-8000-000000000001");
    private static final UUID CLUB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final String FUNDAMENTOS = "Conducta acreditada con el informe arbitral.";
    /** 05:00 UTC del 10 de septiembre: en México todavía es el 9 (UTC-6). */
    private static final Clock RELOJ = Clock.fixed(Instant.parse("2035-09-10T05:00:00Z"), ZoneOffset.UTC);
    private static final LocalDate HOY_MEXICO = LocalDate.of(2035, 9, 9);

    private final ExpedientesRepository expedientes = mock(ExpedientesRepository.class);
    private final AperturaExpedientesRepository folios = mock(AperturaExpedientesRepository.class);
    private final ArticulosRepository articulos = mock(ArticulosRepository.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final MotivoOperacion motivoOperacion = mock(MotivoOperacion.class);
    private final EquipoService equipos = mock(EquipoService.class);
    private final EfectosResolucionService efectos = mock(EfectosResolucionService.class);
    private final CobroMultaService cobrosDeMulta = mock(CobroMultaService.class);
    private final ExpedientesService servicio = new ExpedientesService(expedientes, folios, articulos, autorizacion,
            auditoria, motivoOperacion, RELOJ, equipos, efectos, cobrosDeMulta,
            new SiglimPropiedades(null, null, null, LIGA));

    @BeforeEach
    void iniciarSesion() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(expedientes.buscar(LIGA, EXPEDIENTE)).willReturn(Optional.of(fila(EstadoExpediente.EN_REVISION)));
        given(expedientes.involucradosDeIncidencia(INCIDENCIA))
                .willReturn(new Involucrados(Set.of(JUGADOR), Set.of(EQUIPO), Set.of(CLUB)));
        given(expedientes.insertarResolucion(any(), any(), anyString(), Mockito.anyBoolean(), any()))
                .willReturn(RESOLUCION);
        given(expedientes.insertarSancion(any(), any(), any())).willReturn(SANCION);
        given(efectos.aplicarRetroactiva(any(), any())).willReturn(new EfectoRetroactivo(List.of(), List.of()));
        given(cobrosDeMulta.generar(any())).willReturn(COBRO);
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    // ── Consultas ───────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("VAL-015: sin CONSULTAR el listado responde 403 antes de validar la página")
    void listarSinPermiso() {
        given(autorizacion.alcance(ExpedientesService.CONSULTAR)).willThrow(Autorizacion.sinPermiso());

        assertThatThrownBy(() -> servicio.listar(new FiltroExpedientes(null, null, -1, 0)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> assertThat(error.codigo()).isEqualTo("VAL-015"));
        verifyNoInteractions(expedientes);
    }

    @Test
    @DisplayName("Convenciones §4: página o tamaño fuera de rango responden 400 VALIDACION")
    void listarPaginaInvalida() {
        given(autorizacion.alcance(ExpedientesService.CONSULTAR)).willReturn(new AlcanceAutorizacion(true, Set.of(), false));

        esperarError(() -> servicio.listar(new FiltroExpedientes(null, null, 0, 101)), "VALIDACION", HttpStatus.BAD_REQUEST);
        esperarError(() -> servicio.listarSanciones(new FiltroSanciones(null, null, null, -1, 20)), "VALIDACION",
                HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("VAL-024: el detalle exige CONSULTAR sobre los clubes y personas del expediente; inexistente es 404")
    void consultarConObjetivoDeLasPartes() {
        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(CLUB), Set.of(JUGADOR)));

        servicio.consultar(EXPEDIENTE);

        verify(autorizacion).exigir(ExpedientesService.CONSULTAR,
                ObjetivoAutorizacion.deClubesYPersonas(Set.of(CLUB), Set.of(JUGADOR)));
        UUID otro = UUID.randomUUID();
        assertThatThrownBy(() -> servicio.consultar(otro)).isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RF-062: las acciones dependen del estado y del permiso RESOLVER")
    void accionesDelDetalle() {
        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(), Set.of()));
        given(autorizacion.permite(ExpedientesService.RESOLVER, ObjetivoAutorizacion.deLiga())).willReturn(true);

        assertThat(servicio.consultar(EXPEDIENTE).acciones()).containsExactly(AccionExpediente.RESOLVER);

        given(expedientes.buscar(LIGA, EXPEDIENTE)).willReturn(Optional.of(fila(EstadoExpediente.ABIERTO)));
        assertThat(servicio.consultar(EXPEDIENTE).acciones()).containsExactly(AccionExpediente.INICIAR_REVISION);

        given(expedientes.buscar(LIGA, EXPEDIENTE)).willReturn(Optional.of(fila(EstadoExpediente.RESUELTO)));
        assertThat(servicio.consultar(EXPEDIENTE).acciones()).isEmpty();
    }

    // ── Expediente manual ───────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-057: el expediente manual nace con folio EXP-<año>-<consecutivo> y se audita")
    void abrirManual() {
        given(expedientes.buscarTemporada(LIGA, TEMPORADA)).willReturn(Optional.of(new TemporadaFolio(TEMPORADA, 2035)));
        given(folios.siguienteConsecutivo(LIGA, "EXP-2035-")).willReturn(12);
        given(expedientes.insertarManual(LIGA, TEMPORADA, "EXP-2035-0012", "Protesta por alineación indebida", PERFIL))
                .willReturn(EXPEDIENTE);

        servicio.abrirManual(new CrearExpedienteRequest(TEMPORADA, "  Protesta por alineación indebida  "));

        InOrder orden = Mockito.inOrder(autorizacion, motivoOperacion, expedientes);
        orden.verify(autorizacion).exigir(ExpedientesService.RESOLVER, ObjetivoAutorizacion.deLiga());
        orden.verify(motivoOperacion).fijar(ExpedientesService.MOTIVO_MANUAL);
        orden.verify(expedientes).insertarManual(LIGA, TEMPORADA, "EXP-2035-0012", "Protesta por alineación indebida",
                PERFIL);
        assertThat(auditada().accion()).isEqualTo("ABRIR_EXPEDIENTE");
        assertThat(auditada().detalle()).containsEntry("folio", "EXP-2035-0012").containsEntry("origen", "MANUAL")
                .doesNotContainKey("descripcion");
    }

    @Test
    @DisplayName("RF-057: sin temporada o con descripción corta responde 400; temporada ajena 422 REFERENCIA_INVALIDA")
    void abrirManualInvalido() {
        esperarError(() -> servicio.abrirManual(new CrearExpedienteRequest(null, "corta")), "VALIDACION",
                HttpStatus.BAD_REQUEST);
        given(expedientes.buscarTemporada(LIGA, TEMPORADA)).willReturn(Optional.empty());
        esperarError(() -> servicio.abrirManual(new CrearExpedienteRequest(TEMPORADA, "Hechos del partido")),
                "REFERENCIA_INVALIDA", HttpStatus.UNPROCESSABLE_CONTENT);
        verify(expedientes, never()).insertarManual(any(), any(), any(), any(), any());
    }

    // ── Revisión ────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-062: iniciar la revisión pasa ABIERTO → EN_REVISION con motivo y auditoría")
    void iniciarRevision() {
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(bloqueado(EstadoExpediente.ABIERTO)));

        servicio.iniciarRevision(EXPEDIENTE);

        InOrder orden = Mockito.inOrder(motivoOperacion, expedientes);
        orden.verify(motivoOperacion).fijar(ExpedientesService.MOTIVO_REVISION);
        orden.verify(expedientes).cambiarEstado(EXPEDIENTE, EstadoExpediente.EN_REVISION);
        assertThat(auditada().accion()).isEqualTo("INICIAR_REVISION_EXPEDIENTE");
    }

    @Test
    @DisplayName("VAL-015 · RF-062: sin RESOLVER responde 403 sin leer; inexistente 404; fuera de ABIERTO 409")
    void iniciarRevisionErrores() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion).exigir(ExpedientesService.RESOLVER,
                ObjetivoAutorizacion.deLiga());
        esperarError(() -> servicio.iniciarRevision(EXPEDIENTE), "VAL-015", HttpStatus.FORBIDDEN);
        verify(expedientes, never()).bloquear(any(), any());

        Mockito.reset(autorizacion);
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.iniciarRevision(EXPEDIENTE)).isInstanceOf(RecursoNoEncontradoException.class);

        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(bloqueado(EstadoExpediente.EN_REVISION)));
        esperarError(() -> servicio.iniciarRevision(EXPEDIENTE), "RF-062", HttpStatus.CONFLICT);
        verify(expedientes, never()).cambiarEstado(any(), any());
    }

    // ── Resolución ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("H-27 criterio 2 · RF-063: la suspensión toma los partidos y el efecto del artículo y empieza hoy en México")
    void resolverCalculaVigencia() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.RETROACTIVO, 3, null, null, true)));

        servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(ARTICULO, "  " + FUNDAMENTOS + " ", null,
                List.of(sancionA(JUGADOR, null, null))));

        ArgumentCaptor<SancionNueva> sancion = ArgumentCaptor.forClass(SancionNueva.class);
        InOrder orden = Mockito.inOrder(motivoOperacion, expedientes);
        orden.verify(motivoOperacion).fijar(ExpedientesService.MOTIVO_RESOLUCION);
        orden.verify(expedientes).insertarResolucion(EXPEDIENTE, ARTICULO, FUNDAMENTOS, false, PERFIL);
        orden.verify(expedientes).insertarSancion(eq(RESOLUCION), eq(TEMPORADA), sancion.capture());
        orden.verify(expedientes).cambiarEstado(EXPEDIENTE, EstadoExpediente.RESUELTO);
        assertThat(sancion.getValue()).isEqualTo(new SancionNueva(TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR,
                EfectoSancion.RETROACTIVO, JUGADOR, null, null, 3, null, null, HOY_MEXICO, null));

        EventoAuditoria evento = auditada();
        assertThat(evento.accion()).isEqualTo("RESOLVER_EXPEDIENTE");
        assertThat(evento.motivo()).isEqualTo(ExpedientesService.MOTIVO_RESOLUCION);
        assertThat(evento.detalle()).containsEntry("articuloId", ARTICULO.toString())
                .containsEntry("sinSancion", false).doesNotContainKey("fundamentos");
        assertThat(evento.detalle().get("sanciones")).asInstanceOf(InstanceOfAssertFactories.LIST)
                .singleElement().satisfies(auditadaSancion -> {
                    Map<?, ?> campos = (Map<?, ?>) auditadaSancion;
                    assertThat(campos.get("id")).isEqualTo(SANCION.toString());
                    assertThat(campos.get("partidos")).isEqualTo(3);
                    assertThat(campos.get("vigenteDesde")).isEqualTo("2035-09-09");
                });
    }

    @Test
    @DisplayName("RF-063: una multa toma el monto enviado y acepta vigencia por fechas")
    void resolverMultaPorFechas() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.MULTA, SujetoSancion.CLUB,
                EfectoSancion.HACIA_ADELANTE, null, null, new BigDecimal("500.00"), true)));

        servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(ARTICULO, FUNDAMENTOS, false, List.of(
                new SancionRequest(TipoSancion.MULTA, SujetoSancion.CLUB, null, null, CLUB, null, null,
                        new BigDecimal("750.50"), LocalDate.of(2035, 9, 15), LocalDate.of(2035, 10, 15)))));

        ArgumentCaptor<SancionNueva> sancion = ArgumentCaptor.forClass(SancionNueva.class);
        verify(expedientes).insertarSancion(eq(RESOLUCION), eq(TEMPORADA), sancion.capture());
        assertThat(sancion.getValue().clubId()).isEqualTo(CLUB);
        assertThat(sancion.getValue().monto()).isEqualByComparingTo("750.50");
        assertThat(sancion.getValue().vigenteDesde()).isEqualTo(LocalDate.of(2035, 9, 15));
        assertThat(sancion.getValue().vigenteHasta()).isEqualTo(LocalDate.of(2035, 10, 15));
    }

    @Test
    @DisplayName("RF-062: sin sanción no exige artículo ni escribe sanciones")
    void resolverSinSancion() {
        enRevision();

        servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(null, FUNDAMENTOS, true, null));

        verify(expedientes).insertarResolucion(EXPEDIENTE, null, FUNDAMENTOS, true, PERFIL);
        verify(expedientes, never()).insertarSancion(any(), any(), any());
        verify(expedientes).cambiarEstado(EXPEDIENTE, EstadoExpediente.RESUELTO);
        verifyNoInteractions(articulos);
    }

    @Test
    @DisplayName("400 VALIDACION: fundamentos, sanciones con sinSancion, sujeto doble y vigencia invertida, sin leer el expediente")
    void resolverFormaInvalida() {
        assertThatThrownBy(() -> servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(ARTICULO, "corto", true,
                List.of(new SancionRequest(null, null, JUGADOR, EQUIPO, null, 0, null, new BigDecimal("1.001"),
                        LocalDate.of(2035, 9, 2), LocalDate.of(2035, 9, 1))))))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.codigo()).isEqualTo("VALIDACION");
                    assertThat(error.propiedades().get("errores")).asInstanceOf(
                                    InstanceOfAssertFactories.LIST)
                            .extracting(campo -> (Object) ((Map<?, ?>) campo).get("campo"))
                            .containsExactly((Object) "fundamentos", "sanciones", "sanciones[0]", "sanciones[0].partidos",
                                    "sanciones[0].monto", "sanciones[0].vigenteHasta");
                });
        verify(expedientes, never()).bloquear(any(), any());
    }

    @Test
    @DisplayName("RF-062 · RF-065: un expediente abierto o ya resuelto responde 409 y no escribe")
    void resolverEstadoInvalido() {
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(bloqueado(EstadoExpediente.ABIERTO)));
        esperarError(() -> resolverCon(sancionA(JUGADOR, null, null)), "RF-062", HttpStatus.CONFLICT);
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(bloqueado(EstadoExpediente.RESUELTO)));
        esperarError(() -> resolverCon(sancionA(JUGADOR, null, null)), "RF-062", HttpStatus.CONFLICT);
        assertThatThrownBy(() -> servicio.resolver(UUID.randomUUID(), new ResolverExpedienteRequest(ARTICULO, FUNDAMENTOS,
                false, List.of(sancionA(JUGADOR, null, null))))).isInstanceOf(RecursoNoEncontradoException.class);
        sinEscrituras();
    }

    @Test
    @DisplayName("H-27 criterio 5 · VAL-012: sin artículo identificado responde 422 y no escribe")
    void resolverSinArticulo() {
        enRevision();

        esperarError(() -> servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(null, FUNDAMENTOS, false,
                List.of(sancionA(JUGADOR, null, null)))), "VAL-012", HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    @Test
    @DisplayName("D-07: un artículo inexistente o inactivo responde 422 REFERENCIA_INVALIDA; sin sanciones 422 RF-062")
    void resolverArticuloYSanciones() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, 2, null, null, false)));
        esperarError(() -> resolverCon(sancionA(JUGADOR, null, null)), "REFERENCIA_INVALIDA",
                HttpStatus.UNPROCESSABLE_CONTENT);

        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, 2, null, null, true)));
        esperarError(() -> servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(ARTICULO, FUNDAMENTOS, false,
                List.of())), "RF-062", HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    @Test
    @DisplayName("VAL-013: tipo o sujeto distintos del artículo, valor que no aplica o valor que el artículo no fija")
    void resolverFueraDelCatalogo() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, null, null, null, true)));

        esperarError(() -> resolverCon(new SancionRequest(TipoSancion.BAJA, null, JUGADOR, null, null, null, null, null,
                null, null)), "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> resolverCon(new SancionRequest(null, SujetoSancion.EQUIPO, JUGADOR, null, null, 2, null, null,
                null, null)), "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> resolverCon(sancionA(null, EQUIPO, null)), "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> resolverCon(new SancionRequest(null, null, JUGADOR, null, null, 2, 3, null, null, null)),
                "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        esperarError(() -> resolverCon(sancionA(JUGADOR, null, null)), "VAL-013", HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    @Test
    @DisplayName("RF-058: en un expediente por incidencia solo se sanciona a un involucrado o al club de un equipo involucrado")
    void resolverSujetoNoInvolucrado() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, 2, null, null, true)));

        esperarError(() -> resolverCon(sancionA(OTRO, null, null)), "RF-058", HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    @Test
    @DisplayName("RF-058: en un expediente manual el sujeto debe existir en la liga")
    void resolverManualSujetoInexistente() {
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(new ExpedienteBloqueado(EXPEDIENTE,
                "EXP-2035-0001", OrigenExpediente.MANUAL, EstadoExpediente.EN_REVISION, null, TEMPORADA)));
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.BAJA, SujetoSancion.EQUIPO,
                EfectoSancion.HACIA_ADELANTE, null, null, null, true)));
        given(expedientes.existeEquipo(LIGA, EQUIPO)).willReturn(false);

        esperarError(() -> resolverCon(sancionA(null, EQUIPO, null)), "REFERENCIA_INVALIDA",
                HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    @Test
    @DisplayName("RF-063: la suspensión por partidos no lleva fecha de fin")
    void suspensionSinFechaDeFin() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.SUSPENSION_PARTIDOS,
                SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, 2, null, null, true)));

        esperarError(() -> resolverCon(new SancionRequest(null, null, JUGADOR, null, null, null, null, null, null,
                LocalDate.of(2035, 12, 1))), "RF-063", HttpStatus.UNPROCESSABLE_CONTENT);
        sinEscrituras();
    }

    // ── Publicación de sanciones (B-20.1) ───────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-068: publicar bloquea, marca publicable y publicada_en y audita PUBLICAR_SANCION sin datos personales")
    void publicarSancion() {
        given(expedientes.bloquearSancion(LIGA, SANCION)).willReturn(Optional.of(sancionBloqueada(EstadoSancion.VIGENTE,
                null)));
        given(expedientes.buscarSancion(LIGA, SANCION)).willReturn(Optional.of(sancion(EstadoSancion.VIGENTE,
                OffsetDateTime.parse("2035-09-10T12:00:00-06:00"))));
        given(autorizacion.permite(ExpedientesService.PUBLICAR, ObjetivoAutorizacion.deLiga())).willReturn(true);

        SancionDto publicada = servicio.publicarSancion(SANCION);

        InOrder orden = Mockito.inOrder(autorizacion, expedientes, auditoria);
        orden.verify(autorizacion).exigir(ExpedientesService.PUBLICAR, ObjetivoAutorizacion.deLiga());
        orden.verify(expedientes).bloquearSancion(LIGA, SANCION);
        orden.verify(expedientes).publicarSancion(SANCION);
        orden.verify(auditoria).registrar(any());
        assertThat(publicada.acciones()).as("ya publicada: sin PUBLICAR").isEmpty();

        EventoAuditoria evento = auditada();
        assertThat(evento.modulo()).isEqualTo("M-09");
        assertThat(evento.accion()).isEqualTo("PUBLICAR_SANCION");
        assertThat(evento.entidad()).isEqualTo("sanciones");
        assertThat(evento.entidadId()).isEqualTo(SANCION.toString());
        assertThat(evento.motivo()).isEqualTo(ExpedientesService.MOTIVO_PUBLICACION);
        assertThat(evento.detalle()).containsExactlyInAnyOrderEntriesOf(Map.of("folio", "EXP-2035-0001",
                        "tipo", "SUSPENSION_PARTIDOS", "sujeto", "JUGADOR", "temporadaId", TEMPORADA.toString()))
                .doesNotContainKeys("nombre", "curp", "monto", "persona", "personaId");
    }

    @Test
    @DisplayName("VAL-015 · RF-068: sin PUBLICAR 403 sin leer → inexistente 404 → no VIGENTE 409 → ya publicada 409")
    void publicarSancionErrores() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion).exigir(ExpedientesService.PUBLICAR,
                ObjetivoAutorizacion.deLiga());
        esperarError(() -> servicio.publicarSancion(SANCION), "VAL-015", HttpStatus.FORBIDDEN);
        verify(expedientes, never()).bloquearSancion(any(), any());

        Mockito.reset(autorizacion);
        given(expedientes.bloquearSancion(LIGA, SANCION)).willReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.publicarSancion(SANCION)).isInstanceOf(RecursoNoEncontradoException.class);

        given(expedientes.bloquearSancion(LIGA, SANCION)).willReturn(Optional.of(sancionBloqueada(EstadoSancion.CUMPLIDA,
                OffsetDateTime.parse("2035-09-10T12:00:00-06:00"))));
        assertThatThrownBy(() -> servicio.publicarSancion(SANCION)).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.codigo()).isEqualTo("RF-068");
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getMessage()).isEqualTo("Solo se publican sanciones vigentes.");
                });

        given(expedientes.bloquearSancion(LIGA, SANCION)).willReturn(Optional.of(sancionBloqueada(EstadoSancion.VIGENTE,
                OffsetDateTime.parse("2035-09-10T12:00:00-06:00"))));
        assertThatThrownBy(() -> servicio.publicarSancion(SANCION)).isInstanceOfSatisfying(ReglaNegocioException.class,
                error -> {
                    assertThat(error.codigo()).isEqualTo("RF-068");
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getMessage()).isEqualTo("La sanción ya está publicada.");
                });
        verify(expedientes, never()).publicarSancion(any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-068: PUBLICAR aparece solo en una sanción vigente sin publicar y con el permiso")
    void accionesDeLaSancion() {
        given(autorizacion.alcance(ExpedientesService.CONSULTAR)).willReturn(new AlcanceAutorizacion(true, Set.of(), false));
        FiltroSanciones filtro = new FiltroSanciones(null, null, null, 0, 20);
        given(expedientes.listarSanciones(LIGA, filtro, new AlcanceAutorizacion(true, Set.of(), false))).willReturn(List.of(
                sancion(EstadoSancion.VIGENTE, null),
                sancion(EstadoSancion.VIGENTE, OffsetDateTime.parse("2035-09-10T12:00:00-06:00")),
                sancion(EstadoSancion.CUMPLIDA, null)));

        assertThat(servicio.listarSanciones(filtro).contenido()).extracting(SancionDto::acciones)
                .as("sin PUBLICAR no hay acciones").containsOnly(List.of());

        given(autorizacion.permite(ExpedientesService.PUBLICAR, ObjetivoAutorizacion.deLiga())).willReturn(true);
        assertThat(servicio.listarSanciones(filtro).contenido()).extracting(SancionDto::acciones)
                .containsExactly(List.of(AccionSancion.PUBLICAR), List.of(), List.of());
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private static SancionBloqueada sancionBloqueada(EstadoSancion estado, OffsetDateTime publicadaEn) {
        return new SancionBloqueada(SANCION, "EXP-2035-0001", TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR,
                estado, TEMPORADA, publicadaEn);
    }

    private static SancionDto sancion(EstadoSancion estado, OffsetDateTime publicadaEn) {
        return new SancionDto(SANCION, TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR,
                EfectoSancion.HACIA_ADELANTE, new ReferenciaDto(JUGADOR, "Miguel Pantoja"), null, null, 2, 0, null, null,
                LocalDate.of(2035, 9, 9), null, estado, new ExpedienteDto.FolioDto(EXPEDIENTE, "EXP-2035-0001"), null,
                publicadaEn, new SancionDto.ContextoDto(new ReferenciaDto(EQUIPO, "Halcones"), new ReferenciaDto(CLUB,
                "Club Halcones"), null), List.of());
    }

    // ── Efectos automáticos (B-22.1) ────────────────────────────────────────────────────────────

    private static final UUID PARTIDO_1 = UUID.fromString("b2200000-0000-4000-8000-000000000001");
    private static final UUID PARTIDO_2 = UUID.fromString("b2200000-0000-4000-8000-000000000002");
    private static final ResolucionAplicada APLICADA = new ResolucionAplicada(RESOLUCION, "EXP-2035-0001", TEMPORADA);
    private static final UUID COBRO = UUID.fromString("b2300000-0000-4000-8000-000000000001");

    @Test
    @DisplayName("RF-130 · RF-132: la baja de un equipo lo da de baja y otorga sus partidos restantes en la misma resolución")
    void resolverBajaDeEquipoAplicaEfectos() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(TipoSancion.BAJA,
                SujetoSancion.EQUIPO, EfectoSancion.HACIA_ADELANTE, true)));
        given(equipos.darDeBajaPorResolucion(EQUIPO, RESOLUCION, "EXP-2035-0001")).willReturn(true);
        given(efectos.otorgarRestantes(APLICADA, EQUIPO)).willReturn(List.of(PARTIDO_1, PARTIDO_2));

        resolverCon(sancionA(null, EQUIPO, null));

        InOrder orden = Mockito.inOrder(expedientes, equipos, efectos, motivoOperacion, auditoria);
        orden.verify(expedientes).insertarSancion(eq(RESOLUCION), eq(TEMPORADA), any());
        orden.verify(expedientes).cambiarEstado(EXPEDIENTE, EstadoExpediente.RESUELTO);
        orden.verify(equipos).darDeBajaPorResolucion(EQUIPO, RESOLUCION, "EXP-2035-0001");
        orden.verify(efectos).otorgarRestantes(APLICADA, EQUIPO);
        orden.verify(motivoOperacion).fijar(ExpedientesService.MOTIVO_RESOLUCION);
        orden.verify(auditoria).registrar(any());
        verify(efectos, never()).aplicarRetroactiva(any(), any());
        assertThat(efectosAuditados()).containsEntry("equiposDadosDeBaja", List.of(EQUIPO.toString()))
                .containsEntry("partidosOtorgadosPorDefault", List.of(PARTIDO_1.toString(), PARTIDO_2.toString()))
                .containsEntry("partidosPerdidosRetroactivos", List.of());
    }

    @Test
    @DisplayName("RF-133: una multa genera su cobro con la sanción, el sancionado y el monto, y queda en la auditoría")
    void resolverMultaGeneraCobro() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.MULTA, SujetoSancion.EQUIPO,
                EfectoSancion.HACIA_ADELANTE, null, null, new BigDecimal("500.00"), true)));

        resolverCon(sancionA(null, EQUIPO, null));

        InOrder orden = Mockito.inOrder(expedientes, cobrosDeMulta, auditoria);
        orden.verify(expedientes).insertarSancion(eq(RESOLUCION), eq(TEMPORADA), any());
        orden.verify(expedientes).cambiarEstado(EXPEDIENTE, EstadoExpediente.RESUELTO);
        orden.verify(cobrosDeMulta).generar(new MultaSancionada(LIGA, TEMPORADA, SANCION, "EXP-2035-0001", "48",
                null, EQUIPO, null, new BigDecimal("500.00")));
        orden.verify(auditoria).registrar(any());
        verifyNoInteractions(efectos, equipos);
        assertThat(efectosAuditados()).containsEntry("cobrosDeMulta", List.of(COBRO.toString()));
    }

    @Test
    @DisplayName("RF-133: una sanción que no es multa no genera cobro")
    void resolverSinMultaSinCobro() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(
                TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, false)));

        resolverCon(new SancionRequest(null, null, JUGADOR, null, null, 2, null, null, null, null));

        verifyNoInteractions(cobrosDeMulta);
        assertThat(efectosAuditados()).containsEntry("cobrosDeMulta", List.of());
    }

    @Test
    @DisplayName("RNF-004: si el cobro de la multa falla, la resolución no se audita y la excepción revierte la transacción")
    void resolverCobroFallido() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articulo(TipoSancion.MULTA, SujetoSancion.JUGADOR,
                EfectoSancion.HACIA_ADELANTE, null, null, new BigDecimal("300.00"), true)));
        given(cobrosDeMulta.generar(any())).willThrow(ReglaNegocioException.noProcesable("RF-133",
                "El jugador sancionado no tiene registro en la temporada."));

        esperarError(() -> resolverCon(sancionA(JUGADOR, null, null)), "RF-133", HttpStatus.UNPROCESSABLE_CONTENT);
        verify(auditoria, never()).registrar(any());
    }

    @Test
    @DisplayName("DEC-32: si el artículo no otorga los restantes, la baja del equipo deja sus partidos como están")
    void resolverBajaSinRestantes() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(TipoSancion.BAJA,
                SujetoSancion.EQUIPO, EfectoSancion.HACIA_ADELANTE, false)));
        given(equipos.darDeBajaPorResolucion(EQUIPO, RESOLUCION, "EXP-2035-0001")).willReturn(true);

        resolverCon(sancionA(null, EQUIPO, null));

        verify(equipos).darDeBajaPorResolucion(EQUIPO, RESOLUCION, "EXP-2035-0001");
        verifyNoInteractions(efectos);
        assertThat(efectosAuditados()).containsEntry("partidosOtorgadosPorDefault", List.of());
    }

    @Test
    @DisplayName("RF-131: un artículo retroactivo hace perder al equipo los partidos en que jugó la persona sancionada")
    void resolverRetroactivaDeJugador() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(TipoSancion.BAJA,
                SujetoSancion.JUGADOR, EfectoSancion.RETROACTIVO, true)));
        given(efectos.aplicarRetroactiva(APLICADA, JUGADOR))
                .willReturn(new EfectoRetroactivo(List.of(PARTIDO_1), List.of(PARTIDO_2)));

        resolverCon(sancionA(JUGADOR, null, null));

        verify(efectos).aplicarRetroactiva(APLICADA, JUGADOR);
        verify(efectos, never()).otorgarRestantes(any(), any());
        verifyNoInteractions(equipos);
        assertThat(efectosAuditados()).containsEntry("partidosPerdidosRetroactivos", List.of(PARTIDO_1.toString()))
                .containsEntry("partidosYaPerdidos", List.of(PARTIDO_2.toString()));
    }

    @Test
    @DisplayName("DEC-302: un efecto hacia adelante de un jugador no toca partidos jugados")
    void resolverHaciaAdelanteSinEfectos() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(
                TipoSancion.SUSPENSION_PARTIDOS, SujetoSancion.JUGADOR, EfectoSancion.HACIA_ADELANTE, true)));

        resolverCon(new SancionRequest(null, null, JUGADOR, null, null, 2, null, null, null, null));

        verifyNoInteractions(efectos, equipos);
    }

    @Test
    @DisplayName("DEC-302: la baja de un club queda registrada y no da de baja a sus equipos")
    void resolverBajaDeClubSinEfectos() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(TipoSancion.BAJA,
                SujetoSancion.CLUB, EfectoSancion.RETROACTIVO, true)));

        resolverCon(sancionA(null, null, CLUB));

        verify(expedientes).insertarSancion(eq(RESOLUCION), eq(TEMPORADA), any());
        verifyNoInteractions(efectos, equipos);
    }

    @Test
    @DisplayName("RNF-004: si un efecto falla, la resolución no se audita y la excepción revierte la transacción")
    void resolverEfectoFallido() {
        enRevision();
        given(articulos.buscar(LIGA, ARTICULO)).willReturn(Optional.of(articuloConRestantes(TipoSancion.BAJA,
                SujetoSancion.EQUIPO, EfectoSancion.HACIA_ADELANTE, true)));
        given(equipos.darDeBajaPorResolucion(EQUIPO, RESOLUCION, "EXP-2035-0001")).willReturn(true);
        given(efectos.otorgarRestantes(APLICADA, EQUIPO)).willThrow(ReglaNegocioException.conflicto("RF-100",
                "La temporada no tiene parámetros vigentes."));

        esperarError(() -> resolverCon(sancionA(null, EQUIPO, null)), "RF-100", HttpStatus.CONFLICT);
        verify(auditoria, never()).registrar(any());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> efectosAuditados() {
        return (Map<String, Object>) auditada().detalle().get("efectos");
    }

    private static ArticuloDto articuloConRestantes(TipoSancion tipo, SujetoSancion sujeto, EfectoSancion efecto,
            boolean otorgaRestantes) {
        return new ArticuloDto(ARTICULO, "DEMO-1", "Baja del equipo", tipo, sujeto, efecto, false,
                tipo == TipoSancion.SUSPENSION_PARTIDOS ? 2 : null, null, null, otorgaRestantes, true, true);
    }

    private void resolverCon(SancionRequest sancion) {
        servicio.resolver(EXPEDIENTE, new ResolverExpedienteRequest(ARTICULO, FUNDAMENTOS, false, List.of(sancion)));
    }

    private void enRevision() {
        given(expedientes.bloquear(LIGA, EXPEDIENTE)).willReturn(Optional.of(bloqueado(EstadoExpediente.EN_REVISION)));
    }

    private void sinEscrituras() {
        verify(expedientes, never()).insertarResolucion(any(), any(), any(), Mockito.anyBoolean(), any());
        verify(expedientes, never()).insertarSancion(any(), any(), any());
        verify(expedientes, never()).cambiarEstado(any(), any());
        verifyNoInteractions(auditoria, motivoOperacion);
    }

    private EventoAuditoria auditada() {
        ArgumentCaptor<EventoAuditoria> captura = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(captura.capture());
        return captura.getValue();
    }

    private static SancionRequest sancionA(UUID persona, UUID equipo, UUID club) {
        return new SancionRequest(null, null, persona, equipo, club, null, null, null, null, null);
    }

    private static ExpedienteBloqueado bloqueado(EstadoExpediente estado) {
        return new ExpedienteBloqueado(EXPEDIENTE, "EXP-2035-0001", OrigenExpediente.INCIDENCIA, estado, INCIDENCIA,
                TEMPORADA);
    }

    private static FilaExpediente fila(EstadoExpediente estado) {
        return new FilaExpediente(EXPEDIENTE, "EXP-2035-0001", OrigenExpediente.INCIDENCIA, estado, "Agresión",
                OffsetDateTime.parse("2035-09-01T10:00:00-06:00"), new ReferenciaDto(TEMPORADA, "Temporada 2035"),
                null, null);
    }

    private static ArticuloDto articulo(TipoSancion tipo, SujetoSancion sujeto, EfectoSancion efecto, Integer partidos,
            Integer puntos, BigDecimal monto, boolean activo) {
        return new ArticuloDto(ARTICULO, "48", "Juego brusco grave", tipo, sujeto, efecto, false, partidos, puntos, monto,
                true, activo, true);
    }

    private static void esperarError(Runnable accion, String codigo, HttpStatus estado) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.codigo()).isEqualTo(codigo);
            assertThat(error.estado()).isEqualTo(estado);
        });
    }
}
