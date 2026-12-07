package mx.tecnm.morelia.siglim.partidos;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.auditoria.AuditoriaService;
import mx.tecnm.morelia.siglim.auditoria.EventoAuditoria;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.partidos.PartidoDetalleDto.ReferenciaDto;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.EstadoCierre;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.JornadaEnLiga;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.Registro;
import mx.tecnm.morelia.siglim.partidos.TablaHistorialRepository.Resumen;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.FilaTablaDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.IndicadoresDto;
import mx.tecnm.morelia.siglim.partidos.TablaPosicionesDto.ParametrosTablaDto;
import mx.tecnm.morelia.siglim.partidos.eventos.CedulaAprobada;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.temporadas.CriterioDesempate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reglas de la foto de la tabla por jornada (B-16.1) con dobles del repositorio. La base real, el
 * evento y la consulta con ámbito los prueba {@code TablaHistorialIT}.
 *
 * <p>Refs: B-16.1, RF-051, RF-093, VAL-024, ADR-0006
 */
class TablaHistorialServiceTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID GRUPO = UUID.fromString("52000000-0000-4000-8000-000000000001");
    private static final UUID JORNADA = UUID.fromString("53000000-0000-4000-8000-000000000001");
    private static final UUID PARTIDO = UUID.fromString("54000000-0000-4000-8000-000000000001");
    private static final UUID PERFIL = UUID.fromString("30000000-0000-4000-8000-000000000001");
    private static final ReferenciaDto ALFA = new ReferenciaDto(UUID.randomUUID(), "Alfa");
    private static final ReferenciaDto BETA = new ReferenciaDto(UUID.randomUUID(), "Beta");
    private static final AlcanceAutorizacion ALCANCE = new AlcanceAutorizacion(true, Set.of(), false);
    private static final JornadaEnLiga JORNADA_EN_LIGA = new JornadaEnLiga(JORNADA, 3, GRUPO);
    private static final OffsetDateTime GENERADA = OffsetDateTime.parse("2026-12-01T10:00:00-06:00");

    private static final TablaPosicionesDto TABLA = new TablaPosicionesDto(new ReferenciaDto(GRUPO, "A"),
            new ReferenciaDto(UUID.randomUUID(), "Temporada 2031"), new ReferenciaDto(UUID.randomUUID(), "Libre"),
            new ParametrosTablaDto(1, true, 3, 1, 0, List.of(CriterioDesempate.PUNTOS), false),
            List.of(new FilaTablaDto(1, ALFA, 1, 1, 0, 0, 2, 1, 1, 3, 0, null, null,
                    new IndicadoresDto(new BigDecimal("100.0")))),
            List.of());

    private final TablaHistorialRepository historial = mock(TablaHistorialRepository.class);
    private final TablaPosicionesService tablas = mock(TablaPosicionesService.class);
    private final Autorizacion autorizacion = mock(Autorizacion.class);
    private final AuditoriaService auditoria = mock(AuditoriaService.class);
    private final JsonMapper json = JsonMapper.builder().build();
    private final TablaHistorialService servicio = new TablaHistorialService(historial, tablas, autorizacion,
            auditoria, json, new SiglimPropiedades(null, null, null, LIGA));

    @BeforeEach
    void preparar() {
        Instant ahora = Instant.now();
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString()).issuedAt(ahora).expiresAt(ahora.plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, PERFIL));
        given(historial.bloquearJornadaDePartido(LIGA, PARTIDO)).willReturn(Optional.of(JORNADA_EN_LIGA));
        given(historial.buscarJornada(LIGA, JORNADA)).willReturn(Optional.of(JORNADA_EN_LIGA));
        given(historial.estadoCierre(JORNADA)).willReturn(Optional.of(new EstadoCierre(3, 2, 0)));
        given(historial.insertar(any(), any(), any())).willReturn(Optional.of(GENERADA));
        given(tablas.tablaParaHistorial(GRUPO)).willReturn(TABLA);
        given(autorizacion.alcance(TablaHistorialService.CONSULTAR)).willReturn(ALCANCE);
        given(tablas.grupoVisible(GRUPO, ALCANCE)).willReturn(true);
        given(historial.buscar(JORNADA)).willReturn(Optional.of(new Registro(json.writeValueAsString(TABLA), GENERADA)));
        given(historial.listar(GRUPO)).willReturn(List.of(new Resumen(JORNADA, 3, GENERADA)));
    }

    @AfterEach
    void cerrarSesion() {
        SecurityContextHolder.clearContext();
    }

    private static CedulaAprobada evento(UUID partido) {
        return new CedulaAprobada(LIGA, UUID.randomUUID(), partido, UUID.randomUUID(), false);
    }

    // ── Foto ─────────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-051: al cerrar la jornada guarda la tabla completa y audita el cierre sin datos personales")
    void guardaLaFoto() {
        servicio.alAprobarCedula(evento(PARTIDO));

        ArgumentCaptor<String> datos = ArgumentCaptor.forClass(String.class);
        verify(historial).insertar(eq(GRUPO), eq(JORNADA), datos.capture());
        assertThat(json.readValue(datos.getValue(), TablaPosicionesDto.class))
                .as("la foto es la misma tabla que responde GET /grupos/{id}/tabla").isEqualTo(TABLA);

        ArgumentCaptor<EventoAuditoria> capturado = ArgumentCaptor.forClass(EventoAuditoria.class);
        verify(auditoria).registrar(capturado.capture());
        EventoAuditoria event = capturado.getValue();
        assertThat(event.modulo()).isEqualTo("M-08");
        assertThat(event.accion()).isEqualTo("GUARDAR_TABLA_HISTORIAL");
        assertThat(event.entidad()).isEqualTo("tabla_historial");
        assertThat(event.entidadId()).isEqualTo(JORNADA.toString());
        assertThat(event.motivo()).isEqualTo(TablaHistorialService.MOTIVO_CIERRE);
        assertThat(event.detalle()).containsEntry("grupoId", GRUPO.toString())
                .containsEntry("jornadaNumero", 3)
                .containsEntry("filas", 1)
                .containsEntry("versionParametros", 1)
                .containsEntry("partidos", 3)
                .containsEntry("finalizados", 2)
                .containsEntry("cancelados", 1);
    }

    @Test
    @DisplayName("RF-051: si la jornada tiene partidos pendientes no guarda nada")
    void jornadaAbierta() {
        given(historial.estadoCierre(JORNADA)).willReturn(Optional.of(new EstadoCierre(3, 2, 1)));

        servicio.alAprobarCedula(evento(PARTIDO));

        verify(tablas, never()).tablaParaHistorial(any());
        verify(historial, never()).insertar(any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-051: una jornada sin partidos finalizados (todos cancelados) no genera foto [PROPUESTA]")
    void jornadaSinJugar() {
        given(historial.estadoCierre(JORNADA)).willReturn(Optional.of(new EstadoCierre(2, 0, 0)));

        servicio.alAprobarCedula(evento(PARTIDO));

        verify(tablas, never()).tablaParaHistorial(any());
        verify(historial, never()).insertar(any(), any(), any());
        verifyNoInteractions(auditoria);
    }

    @Test
    @DisplayName("RF-051: si la jornada ya tiene foto no la reemplaza ni audita otra vez")
    void fotoExistente() {
        given(historial.existe(JORNADA)).willReturn(true);

        servicio.alAprobarCedula(evento(PARTIDO));

        verify(historial, never()).estadoCierre(any());
        verify(historial, never()).insertar(any(), any(), any());
        verifyNoInteractions(tablas, auditoria);
    }

    @Test
    @DisplayName("RF-051: una aprobación de un partido de otra liga no toca la foto")
    void partidoDeOtraLiga() {
        given(historial.bloquearJornadaDePartido(LIGA, PARTIDO)).willReturn(Optional.empty());

        servicio.alAprobarCedula(evento(PARTIDO));

        verifyNoInteractions(tablas, auditoria);
        verify(historial, never()).insertar(any(), any(), any());
    }

    @Test
    @DisplayName("ADR-0006: el oyente exige la transacción de la aprobación de la cédula")
    void transaccionObligatoria() throws NoSuchMethodException {
        Method metodo = TablaHistorialService.class.getMethod("alAprobarCedula", CedulaAprobada.class);

        assertThat(metodo.getAnnotation(EventListener.class)).isNotNull();
        assertThat(metodo.getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }

    // ── Consulta ─────────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("B-16.2: GET /grupos/{id}/tabla/historial lista las jornadas con foto del grupo")
    void listar() {
        List<TablaHistorialResumenDto> fotos = servicio.listar(GRUPO);

        assertThat(fotos).singleElement().satisfies(foto -> {
            assertThat(foto.jornada().id()).isEqualTo(JORNADA);
            assertThat(foto.jornada().numero()).isEqualTo(3);
            assertThat(foto.generadaEn()).isEqualTo(GENERADA);
        });
        verify(autorizacion).alcance(TablaHistorialService.CONSULTAR);
        verify(tablas).grupoVisible(GRUPO, ALCANCE);
    }

    @Test
    @DisplayName("VAL-024: el listado de un grupo inexistente o fuera de ámbito responde 404")
    void listarFueraDeAmbito() {
        given(tablas.grupoVisible(GRUPO, ALCANCE)).willReturn(false);

        assertThatThrownBy(() -> servicio.listar(GRUPO)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(historial, never()).listar(any());
    }

    @Test
    @DisplayName("VAL-015: sin partidos.partido:CONSULTAR no lista las fotos del grupo")
    void listarSinPermiso() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion).alcance(TablaHistorialService.CONSULTAR);

        assertThatThrownBy(() -> servicio.listar(GRUPO)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(historial, tablas);
    }

    @Test
    @DisplayName("RF-051: GET /jornadas/{id}/tabla devuelve la foto con la jornada y su fecha")
    void consultar() {
        TablaHistorialDto foto = servicio.consultar(JORNADA);

        assertThat(foto.jornada().id()).isEqualTo(JORNADA);
        assertThat(foto.jornada().numero()).isEqualTo(3);
        assertThat(foto.generadaEn()).isEqualTo(GENERADA);
        assertThat(foto.tabla()).isEqualTo(TABLA);
        verify(autorizacion).alcance(TablaHistorialService.CONSULTAR);
        verify(tablas).grupoVisible(GRUPO, ALCANCE);
    }

    @Test
    @DisplayName("RF-051: una jornada que todavía no cerró responde 409 con su explicación")
    void consultarSinFoto() {
        given(historial.buscar(JORNADA)).willReturn(Optional.empty());

        assertThatThrownBy(() -> servicio.consultar(JORNADA))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error -> {
                    assertThat(error.estado()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.codigo()).isEqualTo("RF-051");
                    assertThat(error.getMessage()).contains("todavía no ha cerrado");
                });
    }

    @Test
    @DisplayName("VAL-024: una jornada de otra liga o de un grupo fuera de ámbito responde 404")
    void consultarFueraDeAmbito() {
        given(historial.buscarJornada(LIGA, JORNADA)).willReturn(Optional.empty());
        assertThatThrownBy(() -> servicio.consultar(JORNADA)).isInstanceOf(RecursoNoEncontradoException.class);

        given(historial.buscarJornada(LIGA, JORNADA)).willReturn(Optional.of(JORNADA_EN_LIGA));
        given(tablas.grupoVisible(GRUPO, ALCANCE)).willReturn(false);
        assertThatThrownBy(() -> servicio.consultar(JORNADA)).isInstanceOf(RecursoNoEncontradoException.class);
        verify(historial, never()).buscar(any());
    }

    @Test
    @DisplayName("VAL-015: sin partidos.partido:CONSULTAR no lee la jornada ni la foto")
    void consultarSinPermiso() {
        willThrow(Autorizacion.sinPermiso()).given(autorizacion).alcance(TablaHistorialService.CONSULTAR);

        assertThatThrownBy(() -> servicio.consultar(JORNADA)).isInstanceOf(ReglaNegocioException.class);
        verifyNoInteractions(historial, tablas);
    }
}
