package mx.tecnm.morelia.siglim.disciplina;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.api.Pagina;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.contexto.MotivoOperacion;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.disciplina.ExpedienteDto.FolioDto;
import mx.tecnm.morelia.siglim.disciplina.ExpedientesRepository.Partes;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ExpedienteRecurrible;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.FilaRecurso;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ParametroPlazo;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.RecursoBloqueado;
import mx.tecnm.morelia.siglim.disciplina.RecursosRepository.ResolucionImpugnada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/** Reglas de {@link RecursosService} (B-21.1, B-21.2, RF-067). Sin Spring ni base de datos. */
class RecursosServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000005");
    private static final UUID EXPEDIENTE = UUID.fromString("e0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("c0000000-0000-4000-8000-000000000001");
    private static final UUID ARTICULO = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID RESOLUCION = UUID.fromString("a2000000-0000-4000-8000-000000000001");
    private static final UUID RESOLUCION_FINAL = UUID.fromString("a2000000-0000-4000-8000-000000000002");
    private static final UUID RECURSO = UUID.fromString("a4000000-0000-4000-8000-000000000001");
    private static final UUID CLUB = UUID.fromString("20000000-0000-4000-8000-000000000001");
    private static final UUID OTRO_CLUB = UUID.fromString("20000000-0000-4000-8000-000000000002");
    private static final String MOTIVO = "La expulsión no está acreditada en la cédula.";
    private static final String FUNDAMENTOS = "Se confirma la resolución de primera instancia.";
    /** Resuelta el viernes 7 de septiembre de 2035 en México: con 3 días hábiles vence el miércoles 12. */
    private static final OffsetDateTime RESUELTA_EN = OffsetDateTime.parse("2035-09-07T18:00:00-06:00");
    /** 23:00 del miércoles 12 en México (UTC-6): último día del plazo. */
    private static final Clock ULTIMO_DIA = Clock.fixed(Instant.parse("2035-09-13T05:00:00Z"), ZoneOffset.UTC);
    /** 00:00 del jueves 13 en México: plazo vencido. */
    private static final Clock VENCIDO = Clock.fixed(Instant.parse("2035-09-13T06:00:00Z"), ZoneOffset.UTC);

    private final RecursosRepository recursos = mock(RecursosRepository.class);
    private final ExpedientesRepository expedientes = mock(ExpedientesRepository.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final MotivoOperacion motivoOperacion = mock(MotivoOperacion.class);
    private final SiglimPropiedades propiedades = new SiglimPropiedades(null, null, null, LIGA);
    private final RecursosService servicio = servicio(ULTIMO_DIA);

    @BeforeEach
    void iniciarSesion() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(autorizacion.alcance(RecursosService.INTERPONER)).willReturn(new AlcanceAutorizacion(false, Set.of(CLUB), false));
        given(recursos.buscarExpediente(LIGA, EXPEDIENTE)).willReturn(Optional.of(expediente(EstadoExpediente.RESUELTO)));
        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(CLUB, OTRO_CLUB), Set.of()));
        given(recursos.resolucionImpugnable(EXPEDIENTE))
                .willReturn(Optional.of(new ResolucionImpugnada(RESOLUCION, ARTICULO, false, RESUELTA_EN)));
        given(recursos.parametroPlazo(TEMPORADA)).willReturn(Optional.of(new ParametroPlazo(3, true)));
        given(recursos.insertar(any(), any(), any(), anyString(), any())).willReturn(RECURSO);
        given(recursos.buscar(LIGA, RECURSO)).willReturn(Optional.of(fila(EstadoRecurso.INTERPUESTO, null)));
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    // ── Interponer ──────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-067: dentro del plazo interpone el recurso por el club de la sesión, con motivo y auditoría")
    void interponerDentroDelPlazo() {
        RecursoDto recurso = servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(null, "  " + MOTIVO + " "));

        InOrder orden = inOrder(motivoOperacion, recursos);
        orden.verify(motivoOperacion).fijar(RecursosService.MOTIVO_INTERPOSICION);
        orden.verify(recursos).insertar(EXPEDIENTE, RESOLUCION, CLUB, MOTIVO, PERFIL);
        EventoAuditoria evento = eventoAuditado();
        assertThat(evento.accion()).isEqualTo("INTERPONER_RECURSO");
        assertThat(evento.entidad()).isEqualTo("recursos");
        assertThat(evento.entidadId()).isEqualTo(RECURSO.toString());
        assertThat(evento.motivo()).isEqualTo(RecursosService.MOTIVO_INTERPOSICION);
        assertThat(evento.detalle()).containsEntry("clubId", CLUB.toString())
                .containsEntry("resolucionId", RESOLUCION.toString())
                .containsEntry("plazoDiasHabiles", 3)
                .containsEntry("fechaLimite", "2035-09-12")
                .containsEntry("plazoNoOficial", true)
                .doesNotContainKey("motivo");
        assertThat(recurso.estado()).isEqualTo(EstadoRecurso.INTERPUESTO);
        assertThat(recurso.plazo()).isEqualTo(new PlazoRecurso(3, java.time.LocalDate.of(2035, 9, 12), true));
    }

    @Test
    @DisplayName("RF-067: fuera del plazo responde 409 y no interpone nada")
    void interponerFueraDelPlazo() {
        RecursosService tarde = servicio(VENCIDO);

        assertThatThrownBy(() -> tarde.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO)))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.codigo()).isEqualTo("RF-067");
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.propiedades()).containsEntry("fechaLimite", "2035-09-12");
                });
        verify(recursos, never()).insertar(any(), any(), any(), anyString(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("PEN-041: el plazo sale de los parámetros de la temporada, no del código")
    void plazoConfigurable() {
        given(recursos.parametroPlazo(TEMPORADA)).willReturn(Optional.of(new ParametroPlazo(4, false)));

        RecursoDto recurso = servicio(VENCIDO).interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO));

        assertThat(recurso).isNotNull();
        verify(recursos).insertar(EXPEDIENTE, RESOLUCION, CLUB, MOTIVO, PERFIL);
        assertThat(eventoAuditado().detalle()).containsEntry("fechaLimite", "2035-09-13")
                .containsEntry("plazoNoOficial", false);
    }

    @Test
    @DisplayName("RF-100: sin parámetros en la temporada no se conoce el plazo y responde 409")
    void sinParametros() {
        given(recursos.parametroPlazo(TEMPORADA)).willReturn(Optional.empty());

        esperarError(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO)), "RF-100",
                HttpStatus.CONFLICT);
    }

    @Test
    @DisplayName("VAL-015: sin INTERPONER responde 403 antes de leer nada")
    void interponerSinPermiso() {
        given(autorizacion.alcance(RecursosService.INTERPONER)).willThrow(Autorizacion.sinPermiso());

        esperarError(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO)), "VAL-015",
                HttpStatus.FORBIDDEN);
        verifyNoInteractions(recursos, expedientes);
    }

    @Test
    @DisplayName("RF-067: un motivo de menos de 10 caracteres responde 400 VALIDACION")
    void motivoCorto() {
        esperarError(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, " corto ")),
                "VALIDACION", HttpStatus.BAD_REQUEST);
        verifyNoInteractions(recursos);
    }

    @Test
    @DisplayName("VAL-024: un club que no es de la sesión o no es parte del expediente responde 404")
    void clubAjeno() {
        assertThatThrownBy(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(OTRO_CLUB, MOTIVO)))
                .isInstanceOf(RecursoNoEncontradoException.class);
        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(OTRO_CLUB), Set.of()));
        assertThatThrownBy(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(null, MOTIVO)))
                .isInstanceOf(RecursoNoEncontradoException.class);
        verify(recursos, never()).insertar(any(), any(), any(), anyString(), any());
    }

    @Test
    @DisplayName("RF-067: con varios clubes posibles y sin clubId responde 400 VALIDACION")
    void variosClubesSinClubId() {
        given(autorizacion.alcance(RecursosService.INTERPONER))
                .willReturn(new AlcanceAutorizacion(false, Set.of(CLUB, OTRO_CLUB), false));

        esperarError(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(null, MOTIVO)), "VALIDACION",
                HttpStatus.BAD_REQUEST);
    }

    @Test
    @DisplayName("RF-067: un expediente inexistente responde 404")
    void expedienteInexistente() {
        given(recursos.buscarExpediente(LIGA, EXPEDIENTE)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO)))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("RF-067: solo un expediente RESUELTO admite recurso; en recurso, cerrado o sin resolver responde 409")
    void expedienteNoResuelto() {
        for (EstadoExpediente estado : new EstadoExpediente[] {EstadoExpediente.EN_REVISION,
                EstadoExpediente.EN_RECURSO, EstadoExpediente.CERRADO}) {
            given(recursos.buscarExpediente(LIGA, EXPEDIENTE)).willReturn(Optional.of(expediente(estado)));
            esperarError(() -> servicio.interponer(EXPEDIENTE, new InterponerRecursoRequest(CLUB, MOTIVO)), "RF-067",
                    HttpStatus.CONFLICT);
        }
        verify(recursos, never()).insertar(any(), any(), any(), anyString(), any());
    }

    // ── Resolver ────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-067, DEC-31: el Presidente resuelve con fundamentos; cita el artículo impugnado y se audita")
    void resolver() {
        given(recursos.bloquear(LIGA, RECURSO)).willReturn(Optional.of(bloqueado(EstadoRecurso.INTERPUESTO)));
        given(recursos.insertarResolucionDeRecurso(any(), any(), anyString(), anyBoolean(), any()))
                .willReturn(RESOLUCION_FINAL);
        given(recursos.buscar(LIGA, RECURSO)).willReturn(Optional.of(fila(EstadoRecurso.RESUELTO, RESOLUCION_FINAL)));

        RecursoDto recurso = servicio.resolver(RECURSO, new ResolverRecursoRequest(FUNDAMENTOS));

        verify(autorizacion).exigir(RecursosService.RESOLVER, ObjetivoAutorizacion.deLiga());
        InOrder orden = inOrder(motivoOperacion, recursos);
        orden.verify(motivoOperacion).fijar(RecursosService.MOTIVO_RESOLUCION);
        orden.verify(recursos).insertarResolucionDeRecurso(EXPEDIENTE, ARTICULO, FUNDAMENTOS, false, PERFIL);
        orden.verify(recursos).marcarResuelto(RECURSO, RESOLUCION_FINAL);
        EventoAuditoria evento = eventoAuditado();
        assertThat(evento.accion()).isEqualTo("RESOLVER_RECURSO");
        assertThat(evento.detalle()).containsEntry("resolucionFinalId", RESOLUCION_FINAL.toString())
                .containsEntry("resolucionImpugnadaId", RESOLUCION.toString())
                .doesNotContainKey("fundamentos");
        assertThat(recurso.estado()).isEqualTo(EstadoRecurso.RESUELTO);
        assertThat(recurso.resolucionFinalId()).isEqualTo(RESOLUCION_FINAL);
    }

    @Test
    @DisplayName("RF-067: un recurso ya resuelto responde 409 y no emite otra resolución")
    void resolverYaResuelto() {
        given(recursos.bloquear(LIGA, RECURSO)).willReturn(Optional.of(bloqueado(EstadoRecurso.RESUELTO)));

        esperarError(() -> servicio.resolver(RECURSO, new ResolverRecursoRequest(FUNDAMENTOS)), "RF-067",
                HttpStatus.CONFLICT);
        verify(recursos, never()).insertarResolucionDeRecurso(any(), any(), anyString(), anyBoolean(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-067: resolver sin fundamentos responde 400 y un recurso inexistente 404")
    void resolverInvalido() {
        esperarError(() -> servicio.resolver(RECURSO, new ResolverRecursoRequest("   ")), "VALIDACION",
                HttpStatus.BAD_REQUEST);
        given(recursos.bloquear(LIGA, RECURSO)).willReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.resolver(RECURSO, new ResolverRecursoRequest(FUNDAMENTOS)))
                .isInstanceOf(RecursoNoEncontradoException.class);
    }

    @Test
    @DisplayName("VAL-015: sin RESOLVER del recurso responde 403")
    void resolverSinPermiso() {
        org.mockito.BDDMockito.willThrow(Autorizacion.sinPermiso()).given(autorizacion)
                .exigir(RecursosService.RESOLVER, ObjetivoAutorizacion.deLiga());

        esperarError(() -> servicio.resolver(RECURSO, new ResolverRecursoRequest(FUNDAMENTOS)), "VAL-015",
                HttpStatus.FORBIDDEN);
        verifyNoInteractions(recursos);
    }

    // ── Consultas (B-21.2) ──────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("UI-017: el listado usa el ámbito de CONSULTAR en la página y el total, con el plazo de cada recurso")
    void listar() {
        AlcanceAutorizacion alcance = new AlcanceAutorizacion(false, Set.of(CLUB), false);
        given(autorizacion.alcance(RecursosService.CONSULTAR)).willReturn(alcance);
        given(recursos.listar(LIGA, alcance, EstadoRecurso.INTERPUESTO, 0, 20))
                .willReturn(List.of(fila(EstadoRecurso.INTERPUESTO, null), fila(EstadoRecurso.INTERPUESTO, null)));
        given(recursos.contar(LIGA, alcance, EstadoRecurso.INTERPUESTO)).willReturn(2L);

        Pagina<RecursoDto> pagina = servicio.listar(EstadoRecurso.INTERPUESTO, 0, 20);

        assertThat(pagina.totalElementos()).isEqualTo(2);
        assertThat(pagina.contenido()).extracting(RecursoDto::plazo)
                .containsOnly(new PlazoRecurso(3, LocalDate.of(2035, 9, 12), true));
        verify(recursos, times(1)).parametroPlazo(TEMPORADA);
    }

    @Test
    @DisplayName("VAL-015: sin CONSULTAR el listado responde 403; una página inválida, 400")
    void listarInvalido() {
        given(autorizacion.alcance(RecursosService.CONSULTAR)).willThrow(Autorizacion.sinPermiso());
        esperarError(() -> servicio.listar(null, 0, 20), "VAL-015", HttpStatus.FORBIDDEN);

        org.mockito.BDDMockito.willReturn(new AlcanceAutorizacion(true, Set.of(), false)).given(autorizacion)
                .alcance(RecursosService.CONSULTAR);
        esperarError(() -> servicio.listar(null, -1, 20), "VALIDACION", HttpStatus.BAD_REQUEST);
        esperarError(() -> servicio.listar(null, 0, 101), "VALIDACION", HttpStatus.BAD_REQUEST);
        verifyNoInteractions(recursos);
    }

    @Test
    @DisplayName("UI-017: el plazo del expediente dice cuánto queda y por qué clubes de la sesión se puede interponer")
    void plazoDelExpediente() {
        given(recursos.clubes(List.of(CLUB))).willReturn(List.of(new ReferenciaDto(CLUB, "Club Halcones")));

        PlazoRecursoExpedienteDto plazo = servicio.plazoDe(EXPEDIENTE);

        assertThat(plazo.expediente()).isEqualTo(new FolioDto(EXPEDIENTE, "EXP-2035-0001"));
        assertThat(plazo.resolucionId()).isEqualTo(RESOLUCION);
        assertThat(plazo.plazo()).isEqualTo(new PlazoRecurso(3, LocalDate.of(2035, 9, 12), true));
        assertThat(plazo.diasHabilesRestantes()).isEqualTo(1);
        assertThat(plazo.vencido()).isFalse();
        assertThat(plazo.clubes()).containsExactly(new ReferenciaDto(CLUB, "Club Halcones"));
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-067: un plazo vencido se informa con vencido y 0 días, sin error")
    void plazoVencido() {
        given(recursos.clubes(List.of(CLUB))).willReturn(List.of(new ReferenciaDto(CLUB, "Club Halcones")));

        PlazoRecursoExpedienteDto plazo = servicio(VENCIDO).plazoDe(EXPEDIENTE);

        assertThat(plazo.vencido()).isTrue();
        assertThat(plazo.diasHabilesRestantes()).isZero();
    }

    @Test
    @DisplayName("VAL-024: sin club de la sesión entre las partes responde 404; un expediente no RESUELTO, 409")
    void plazoInvalido() {
        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(OTRO_CLUB), Set.of()));
        assertThatThrownBy(() -> servicio.plazoDe(EXPEDIENTE)).isInstanceOf(RecursoNoEncontradoException.class);

        given(expedientes.partes(EXPEDIENTE)).willReturn(new Partes(Set.of(CLUB), Set.of()));
        given(recursos.buscarExpediente(LIGA, EXPEDIENTE)).willReturn(Optional.of(expediente(EstadoExpediente.EN_RECURSO)));
        esperarError(() -> servicio.plazoDe(EXPEDIENTE), "RF-067", HttpStatus.CONFLICT);
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────────

    private RecursosService servicio(Clock reloj) {
        return new RecursosService(recursos, expedientes, autorizacion, auditoria, motivoOperacion, reloj, propiedades);
    }

    private static ExpedienteRecurrible expediente(EstadoExpediente estado) {
        return new ExpedienteRecurrible(EXPEDIENTE, "EXP-2035-0001", estado, TEMPORADA);
    }

    private static RecursoBloqueado bloqueado(EstadoRecurso estado) {
        return new RecursoBloqueado(RECURSO, EXPEDIENTE, "EXP-2035-0001", RESOLUCION, ARTICULO, false, CLUB, estado);
    }

    private static FilaRecurso fila(EstadoRecurso estado, UUID resolucionFinal) {
        return new FilaRecurso(RECURSO, new FolioDto(EXPEDIENTE, "EXP-2035-0001"), TEMPORADA, RESOLUCION, RESUELTA_EN,
                new ReferenciaDto(CLUB, "Club Halcones"), MOTIVO, estado,
                OffsetDateTime.parse("2035-09-10T10:00:00-06:00"), resolucionFinal);
    }

    private EventoAuditoria eventoAuditado() {
        ArgumentCaptor<EventoAuditoria> evento = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(evento.capture());
        return evento.getValue();
    }

    private static void esperarError(Runnable accion, String codigo, HttpStatus estado) {
        assertThatThrownBy(accion::run).isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
            assertThat(error.codigo()).isEqualTo(codigo);
            assertThat(error.estado()).isEqualTo(estado);
        });
    }
}
