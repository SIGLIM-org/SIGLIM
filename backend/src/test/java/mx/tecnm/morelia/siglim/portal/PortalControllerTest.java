package mx.tecnm.morelia.siglim.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.config.SeguridadPrueba;
import mx.tecnm.morelia.siglim.programacion.EstadoPartido;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import mx.tecnm.morelia.siglim.temporadas.TipoCategoria;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

/**
 * Contrato HTTP del portal público (convenciones de API §8) con la cadena de seguridad real, el
 * servicio real (rangos de fechas y validaciones) y el repositorio simulado. El reloj está fijo en
 * el jueves 26 de noviembre de 2026 a las 12:00 de la Ciudad de México.
 *
 * <p>Refs: H-19.1, B-26.1, RF-082 a RF-089, DEC-246 a DEC-251, DEC-276 a DEC-279
 */
@WebMvcTest(controllers = PortalController.class, properties = {
        "SUPABASE_URL=" + SeguridadPrueba.URL_SUPABASE,
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=" + SeguridadPrueba.ORIGEN_FRONTEND
})
@Import({SeguridadPrueba.class, PortalService.class, PortalControllerTest.RelojFijo.class})
class PortalControllerTest {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final UUID TEMPORADA = UUID.fromString("55555555-5555-4555-8555-555555555555");
    private static final UUID CATEGORIA = UUID.fromString("77777777-7777-4777-8777-777777777777");
    private static final UUID GRUPO = UUID.fromString("33333333-3333-4333-8333-333333333333");
    private static final UUID EQUIPO = UUID.fromString("44444444-4444-4444-8444-444444444444");
    private static final String CACHE_PUBLICA = "max-age=60, public";
    private static final ZoneOffset MEXICO = ZoneOffset.ofHours(-6);

    @TestConfiguration(proxyBeanMethods = false)
    static class RelojFijo {
        @Bean
        Clock reloj() {
            return Clock.fixed(Instant.parse("2026-11-26T18:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvcTester mvc;

    @MockitoBean
    private PortalRepository repositorio;

    // ── Rangos de fechas (DEC-248, DEC-249) ──────────────────────────────────────────────────

    @Test
    @DisplayName("DEC-248: sin fechas, la programación es de lunes a domingo de la semana actual en la zona de la liga")
    void programacionSemanaActual() {
        ArgumentCaptor<ConsultaPortal> consulta = ArgumentCaptor.forClass(ConsultaPortal.class);
        given(repositorio.programacion(eq(LIGA), consulta.capture())).willReturn(List.of());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/programacion").exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.desde").isEqualTo("2026-11-23");
        assertThat(resultado).bodyJson().extractingPath("$.hasta").isEqualTo("2026-11-29");
        assertThat(resultado).bodyJson().extractingPath("$.partidos").asArray().isEmpty();
        assertThat(consulta.getValue().desde()).isEqualTo(OffsetDateTime.of(2026, 11, 23, 0, 0, 0, 0, MEXICO));
        assertThat(consulta.getValue().hasta()).as("hasta exclusivo: el lunes siguiente a las 00:00")
                .isEqualTo(OffsetDateTime.of(2026, 11, 30, 0, 0, 0, 0, MEXICO));
    }

    @Test
    @DisplayName("DEC-249: sin fechas, los resultados son de los últimos 7 días con hoy incluido")
    void resultadosUltimosSieteDias() {
        given(repositorio.resultados(eq(LIGA), any())).willReturn(List.of());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/resultados").exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.desde").isEqualTo("2026-11-20");
        assertThat(resultado).bodyJson().extractingPath("$.hasta").isEqualTo("2026-11-26");
    }

    @Test
    @DisplayName("DEC-248: con un solo extremo, el otro queda 6 días después o antes; los filtros llegan al repositorio")
    void unSoloExtremo() {
        ArgumentCaptor<ConsultaPortal> consulta = ArgumentCaptor.forClass(ConsultaPortal.class);
        given(repositorio.programacion(eq(LIGA), consulta.capture())).willReturn(List.of());
        given(repositorio.resultados(eq(LIGA), any())).willReturn(List.of());

        assertThat(mvc.get().uri("/api/v1/publico/programacion?desde=2026-12-01&categoriaId={c}&grupoId={g}&equipoId={e}",
                CATEGORIA, GRUPO, EQUIPO)).bodyJson().extractingPath("$.hasta").isEqualTo("2026-12-07");
        assertThat(consulta.getValue().categoriaId()).isEqualTo(CATEGORIA);
        assertThat(consulta.getValue().grupoId()).isEqualTo(GRUPO);
        assertThat(consulta.getValue().equipoId()).isEqualTo(EQUIPO);
        assertThat(mvc.get().uri("/api/v1/publico/resultados?hasta=2026-12-07"))
                .bodyJson().extractingPath("$.desde").isEqualTo("2026-12-01");
    }

    @Test
    @DisplayName("DEC-248: un rango de 31 días se acepta")
    void rangoDeTreintaYUnDias() {
        given(repositorio.programacion(eq(LIGA), any())).willReturn(List.of());

        assertThat(mvc.get().uri("/api/v1/publico/programacion?desde=2026-12-01&hasta=2026-12-31")).hasStatusOk();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"programacion", "resultados"})
    @DisplayName("DEC-248, DEC-249: más de 31 días responde 400 VALIDACION con el campo hasta y no-store")
    void rangoDemasiadoLargo(String recurso) {
        MvcTestResult resultado = mvc.get()
                .uri("/api/v1/publico/" + recurso + "?desde=2026-12-01&hasta=2027-01-01").exchange();

        esValidacion(resultado);
        assertThat(resultado).bodyJson().extractingPath("$.errores[0].campo").isEqualTo("hasta");
        assertThat(resultado).bodyJson().extractingPath("$.detail").isEqualTo("Consulta un rango de 31 días como máximo.");
        then(repositorio).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"programacion", "resultados"})
    @DisplayName("DEC-248, DEC-249: hasta anterior a desde responde 400 VALIDACION con el campo hasta")
    void hastaAnteriorADesde(String recurso) {
        MvcTestResult resultado = mvc.get()
                .uri("/api/v1/publico/" + recurso + "?desde=2026-12-10&hasta=2026-12-09").exchange();

        esValidacion(resultado);
        assertThat(resultado).bodyJson().extractingPath("$.errores[0].campo").isEqualTo("hasta");
        then(repositorio).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "/api/v1/publico/programacion?desde=30-11-2026",
            "/api/v1/publico/resultados?hasta=2026-02-30",
            "/api/v1/publico/programacion?categoriaId=no-es-uuid",
            "/api/v1/publico/resultados?grupoId=123",
            "/api/v1/publico/programacion?equipoId=xyz",
            "/api/v1/publico/grupos/no-es-uuid/tabla"})
    @DisplayName("RF-089: una fecha o un UUID mal formado responde 400 VALIDACION (no 500) con no-store")
    void valoresMalFormados(String ruta) {
        esValidacion(mvc.get().uri(ruta).exchange());
        then(repositorio).shouldHaveNoInteractions();
    }

    // ── Respuestas ──────────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-082: la programación trae referencias anidadas, inicio en la zona de la liga y omite la sede vacía")
    void formaDeLaProgramacion() {
        given(repositorio.programacion(eq(LIGA), any())).willReturn(List.of(new PartidoPublicoDto(
                UUID.randomUUID(), OffsetDateTime.of(2026, 11, 29, 10, 0, 0, 0, MEXICO), EstadoPartido.PROGRAMADO,
                new ReferenciaPublicaDto(CATEGORIA, "Libre"), new ReferenciaPublicaDto(GRUPO, "A"),
                new JornadaPublicaDto(3, false), new ReferenciaPublicaDto(EQUIPO, "Halcones"),
                new ReferenciaPublicaDto(UUID.randomUUID(), "Toros"), new CanchaPublicaDto("Unidad Morelos 2"), null)));

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/programacion").exchange();

        assertThat(resultado).hasStatusOk();
        assertThat(resultado).bodyJson().extractingPath("$.partidos[0].inicio").isEqualTo("2026-11-29T10:00:00-06:00");
        assertThat(resultado).bodyJson().extractingPath("$.partidos[0].equipoLocal.nombre").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$.partidos[0].jornada.numero").isEqualTo(3);
        assertThat(resultado).bodyJson().extractingPath("$.partidos[0].cancha.nombre").isEqualTo("Unidad Morelos 2");
        assertThat(resultado).bodyJson().doesNotHavePath("$.partidos[0].sede");
    }

    @Test
    @DisplayName("RF-089: la temporada trae categorías con sus grupos, parametrosDemo y Cache-Control público")
    void temporada() {
        given(repositorio.estructuraVigente(LIGA)).willReturn(List.of(
                new FilaEstructura(TEMPORADA, "2026", EstadoTemporada.ACTIVA, LocalDate.of(2026, 8, 1), null, true,
                        CATEGORIA, "Libre", TipoCategoria.LIBRE, 1, GRUPO, "A")));

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/temporada").exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.estado").isEqualTo("ACTIVA");
        assertThat(resultado).bodyJson().extractingPath("$.parametrosDemo").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.categorias[0].grupos[0].nombre").isEqualTo("A");
        assertThat(resultado).bodyJson().doesNotHavePath("$.fechaFin");
    }

    @Test
    @DisplayName("DEC-247: sin temporada publicada responde 404 con no-store")
    void sinTemporada() {
        given(repositorio.estructuraVigente(LIGA)).willReturn(List.of());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/temporada").exchange();

        assertThat(resultado).hasStatus(HttpStatus.NOT_FOUND).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("NO_ENCONTRADO");
    }

    @Test
    @DisplayName("DEC-250: un grupo que no está publicado responde 404 sin consultar la tabla")
    void tablaDeGrupoNoPublicado() {
        given(repositorio.grupoPublicado(LIGA, GRUPO)).willReturn(Optional.empty());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/grupos/{id}/tabla", GRUPO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.NOT_FOUND).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        then(repositorio).should(never()).tabla(any());
    }

    @Test
    @DisplayName("RF-145 · DEC-273: GET /publico/grupos/{id}/estadisticas-jugador devuelve el grupo y sus jugadores con caché pública")
    void estadisticasJugador() {
        given(repositorio.grupoPublicado(LIGA, GRUPO)).willReturn(Optional.of(new FilaEstructura(TEMPORADA, "2026",
                EstadoTemporada.ACTIVA, LocalDate.of(2026, 8, 1), null, true, CATEGORIA, "Libre", TipoCategoria.LIBRE,
                1, GRUPO, "A")));
        given(repositorio.estadisticasJugador(LIGA, GRUPO)).willReturn(List.of(new EstadisticaJugadorPublicaDto(
                "Ana Halcón", new ReferenciaPublicaDto(EQUIPO, "Halcones"), 3, 4, 0, 1, 0)));

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/grupos/{id}/estadisticas-jugador", GRUPO).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.grupo.nombre").isEqualTo("A");
        assertThat(resultado).bodyJson().extractingPath("$.jugadores[0].jugador").isEqualTo("Ana Halcón");
        assertThat(resultado).bodyJson().extractingPath("$.jugadores[0].goles").isEqualTo(4);
        assertThat(resultado).bodyJson().extractingPath("$.jugadores[0].tarjetasAmarillas").isEqualTo(1);
        assertThat(resultado).bodyJson().doesNotHavePath("$.jugadores[0].personaId");
    }

    @Test
    @DisplayName("DEC-273: las estadísticas de un grupo que no está publicado responden 404 sin consultarlas")
    void estadisticasDeGrupoNoPublicado() {
        given(repositorio.grupoPublicado(LIGA, GRUPO)).willReturn(Optional.empty());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/grupos/{id}/estadisticas-jugador", GRUPO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.NOT_FOUND).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        then(repositorio).should(never()).estadisticasJugador(any(), any());
    }

    // ── Calendario (B-26.1, DEC-276) ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-085 · DEC-276: sin grupoId el calendario responde 400 VALIDACION con el campo y no-store")
    void calendarioSinGrupo() {
        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/calendario").exchange();

        esValidacion(resultado);
        assertThat(resultado).bodyJson().extractingPath("$.errores[0].campo").isEqualTo("grupoId");
        then(repositorio).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("RF-085 · DEC-276: el calendario agrupa por jornada, con resultado, descanso al final y nulos explícitos")
    void formaDelCalendario() {
        UUID jornada = UUID.randomUUID();
        UUID vacia = UUID.randomUUID();
        UUID partido = UUID.randomUUID();
        UUID descanso = UUID.randomUUID();
        given(repositorio.grupoPublicado(LIGA, GRUPO)).willReturn(Optional.of(grupoPublicado()));
        given(repositorio.jornadasPublicadas(LIGA, GRUPO)).willReturn(List.of(
                new JornadaCalendarioDto(jornada, 1, false, LocalDate.of(2026, 11, 28), LocalDate.of(2026, 11, 29), List.of()),
                new JornadaCalendarioDto(vacia, 2, false, null, null, List.of())));
        given(repositorio.partidosCalendario(LIGA, GRUPO)).willReturn(List.of(new FilaCalendario(jornada,
                new PartidoCalendarioDto(partido, false, OffsetDateTime.of(2026, 11, 29, 10, 0, 0, 0, MEXICO),
                        new CanchaPublicaDto("Unidad Morelos 2"), null, new ReferenciaPublicaDto(EQUIPO, "Halcones"),
                        new ReferenciaPublicaDto(UUID.randomUUID(), "Toros"), EstadoPartido.FINALIZADO,
                        new ResultadoCalendarioDto(2, 1, null, null, false)))));
        given(repositorio.descansos(LIGA, GRUPO)).willReturn(List.of(new FilaCalendario(jornada,
                new PartidoCalendarioDto(descanso, true, null, null, null,
                        new ReferenciaPublicaDto(UUID.randomUUID(), "Lobos"), null, null, null))));

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/calendario?grupoId={g}", GRUPO).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.grupo.nombre").isEqualTo("A");
        assertThat(resultado).bodyJson().extractingPath("$.grupo.categoria.id").isEqualTo(CATEGORIA.toString());
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].numero").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].fechaInicio").isEqualTo("2026-11-28");
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].fechaFin").isEqualTo("2026-11-29");
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].partidos[0].id").isEqualTo(partido.toString());
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].partidos[0].inicio")
                .isEqualTo("2026-11-29T10:00:00-06:00");
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].partidos[0].resultado.golesLocal").isEqualTo(2);
        assertThat(resultado).bodyJson().hasPathSatisfying("$.jornadas[0].partidos[0].resultado.penalesLocal",
                valor -> assertThat(valor).isNull());
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].partidos[1].descanso").isEqualTo(true);
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[0].partidos[1].equipoLocal.nombre").isEqualTo("Lobos");
        for (String campo : List.of("equipoVisitante", "cancha", "inicio", "estado", "resultado")) {
            assertThat(resultado).bodyJson().hasPathSatisfying("$.jornadas[0].partidos[1]." + campo,
                    valor -> assertThat(valor).as(campo).isNull());
        }
        assertThat(resultado).bodyJson().extractingPath("$.jornadas[1].partidos").asArray().isEmpty();
        assertThat(resultado).bodyJson().hasPathSatisfying("$.jornadas[1].fechaInicio", valor -> assertThat(valor).isNull());
    }

    @Test
    @DisplayName("DEC-276: el calendario de un grupo que no está publicado responde 404 sin consultar jornadas")
    void calendarioDeGrupoNoPublicado() {
        given(repositorio.grupoPublicado(LIGA, GRUPO)).willReturn(Optional.empty());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/calendario?grupoId={g}", GRUPO).exchange();

        assertThat(resultado).hasStatus(HttpStatus.NOT_FOUND).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        then(repositorio).should(never()).jornadasPublicadas(any(), any());
    }

    // ── Comunicados (B-26.1, DEC-277) ────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-086 · DEC-277: los comunicados se paginan de 10 en 10 por defecto, con resumen y sin redactor")
    void comunicadosPaginados() {
        UUID id = UUID.randomUUID();
        given(repositorio.comunicados(LIGA, 0, 10)).willReturn(List.of(new ComunicadoPublicoDto(id, "Aviso",
                "Se suspende la jornada por lluvia.", OffsetDateTime.of(2026, 11, 25, 9, 0, 0, 0, MEXICO))));
        given(repositorio.contarComunicados(LIGA)).willReturn(11L);

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/comunicados").exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.pagina").isEqualTo(0);
        assertThat(resultado).bodyJson().extractingPath("$.tamano").isEqualTo(10);
        assertThat(resultado).bodyJson().extractingPath("$.totalElementos").isEqualTo(11);
        assertThat(resultado).bodyJson().extractingPath("$.totalPaginas").isEqualTo(2);
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].id").isEqualTo(id.toString());
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].resumen")
                .isEqualTo("Se suspende la jornada por lluvia.");
        assertThat(resultado).bodyJson().extractingPath("$.contenido[0].publicadoEn").isEqualTo("2026-11-25T09:00:00-06:00");
        assertThat(resultado).bodyJson().doesNotHavePath("$.contenido[0].cuerpo");
        assertThat(resultado).bodyJson().doesNotHavePath("$.contenido[0].redactadoPor");
    }

    @Test
    @DisplayName("DEC-277: la página y el tamaño pedidos llegan al repositorio como desplazamiento")
    void comunicadosSegundaPagina() {
        given(repositorio.comunicados(LIGA, 50, 50)).willReturn(List.of());
        given(repositorio.contarComunicados(LIGA)).willReturn(51L);

        assertThat(mvc.get().uri("/api/v1/publico/comunicados?pagina=1&tamano=50"))
                .hasStatusOk().bodyJson().extractingPath("$.totalPaginas").isEqualTo(2);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"tamano=51", "tamano=0", "pagina=-1", "tamano=diez", "pagina=1.5"})
    @DisplayName("DEC-277: una página o un tamaño fuera de rango o mal formados responden 400 VALIDACION")
    void comunicadosFueraDeRango(String consulta) {
        esValidacion(mvc.get().uri("/api/v1/publico/comunicados?" + consulta).exchange());
        then(repositorio).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("RF-086 · DEC-277: GET /publico/comunicados/{id} trae el cuerpo completo; no publicado, 404")
    void comunicado() {
        UUID id = UUID.randomUUID();
        given(repositorio.comunicado(LIGA, id)).willReturn(Optional.of(new ComunicadoPublicoDto(id, "Aviso",
                "Cuerpo completo.", OffsetDateTime.of(2026, 11, 25, 9, 0, 0, 0, MEXICO))));
        given(repositorio.comunicado(LIGA, GRUPO)).willReturn(Optional.empty());

        MvcTestResult resultado = mvc.get().uri("/api/v1/publico/comunicados/{id}", id).exchange();
        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$.cuerpo").isEqualTo("Cuerpo completo.");
        assertThat(resultado).bodyJson().doesNotHavePath("$.aprobadoPor");

        MvcTestResult noPublicado = mvc.get().uri("/api/v1/publico/comunicados/{id}", GRUPO).exchange();
        assertThat(noPublicado).hasStatus(HttpStatus.NOT_FOUND).hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    }

    // ── Sanciones y equipos (B-26.1, DEC-278, DEC-279) ───────────────────────────────────────

    @Test
    @DisplayName("RF-087 · DEC-278: las sanciones traen sujeto, equipo, artículo y cumplimiento, sin monto, folio ni CURP")
    void formaDeLasSanciones() {
        given(repositorio.sanciones(LIGA, CATEGORIA, EQUIPO)).willReturn(List.of(new SancionPublicaDto(UUID.randomUUID(),
                mx.tecnm.morelia.siglim.disciplina.TipoSancion.SUSPENSION_PARTIDOS,
                mx.tecnm.morelia.siglim.disciplina.SujetoSancion.JUGADOR, "Jugador (dato reservado)",
                new ReferenciaPublicaDto(EQUIPO, "Halcones"), new ReferenciaPublicaDto(CATEGORIA, "Libre"), 3, 1,
                LocalDate.of(2026, 11, 20), null, new ArticuloPublicoDto("12", "Juego brusco grave"))));

        MvcTestResult resultado = mvc.get()
                .uri("/api/v1/publico/sanciones?categoriaId={c}&equipoId={e}", CATEGORIA, EQUIPO).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$[0].tipo").isEqualTo("SUSPENSION_PARTIDOS");
        assertThat(resultado).bodyJson().extractingPath("$[0].sujeto").isEqualTo("JUGADOR");
        assertThat(resultado).bodyJson().extractingPath("$[0].equipo.nombre").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$[0].partidosCumplidos").isEqualTo(1);
        assertThat(resultado).bodyJson().extractingPath("$[0].vigenteDesde").isEqualTo("2026-11-20");
        assertThat(resultado).bodyJson().hasPathSatisfying("$[0].vigenteHasta", valor -> assertThat(valor).isNull());
        assertThat(resultado).bodyJson().extractingPath("$[0].articulo.descripcion").isEqualTo("Juego brusco grave");
        for (String campo : List.of("monto", "folio", "curp", "personaId", "expedienteId")) {
            assertThat(resultado).bodyJson().doesNotHavePath("$[0]." + campo);
        }
    }

    @Test
    @DisplayName("RF-088 · DEC-279: los equipos traen club, categoría y grupo; los filtros llegan al repositorio")
    void formaDeLosEquipos() {
        given(repositorio.equipos(LIGA, CATEGORIA, GRUPO)).willReturn(List.of(new EquipoPublicoDto(EQUIPO, "Halcones",
                new ReferenciaPublicaDto(UUID.randomUUID(), "Club Halcones"), new ReferenciaPublicaDto(CATEGORIA, "Libre"),
                new ReferenciaPublicaDto(GRUPO, "A"))));
        given(repositorio.equipos(LIGA, null, null)).willReturn(List.of());

        MvcTestResult resultado = mvc.get()
                .uri("/api/v1/publico/equipos?categoriaId={c}&grupoId={g}", CATEGORIA, GRUPO).exchange();

        assertThat(resultado).hasStatusOk().hasHeader(HttpHeaders.CACHE_CONTROL, CACHE_PUBLICA);
        assertThat(resultado).bodyJson().extractingPath("$[0].nombre").isEqualTo("Halcones");
        assertThat(resultado).bodyJson().extractingPath("$[0].club.nombre").isEqualTo("Club Halcones");
        assertThat(resultado).bodyJson().extractingPath("$[0].grupo.id").isEqualTo(GRUPO.toString());
        assertThat(mvc.get().uri("/api/v1/publico/equipos")).hasStatusOk().bodyJson().extractingPath("$").asArray().isEmpty();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            "/api/v1/publico/calendario?grupoId=no-es-uuid",
            "/api/v1/publico/comunicados/123",
            "/api/v1/publico/sanciones?categoriaId=xyz",
            "/api/v1/publico/sanciones?equipoId=abc",
            "/api/v1/publico/equipos?categoriaId=1",
            "/api/v1/publico/equipos?grupoId=dos"})
    @DisplayName("B-26.1: un UUID mal formado en los endpoints nuevos responde 400 VALIDACION con no-store")
    void uuidMalFormadoEnLosNuevos(String ruta) {
        esValidacion(mvc.get().uri(ruta).exchange());
        then(repositorio).shouldHaveNoInteractions();
    }

    // ── Seguridad (DEC-246) ─────────────────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/api/v1/publico/calendario", "/api/v1/publico/comunicados",
            "/api/v1/publico/comunicados/33333333-3333-4333-8333-333333333333", "/api/v1/publico/sanciones",
            "/api/v1/publico/equipos"})
    @DisplayName("DEC-246: un POST a los endpoints de B-26.1 responde 405 con Allow: GET")
    void postEnLosNuevos(String ruta) {
        MvcTestResult resultado = mvc.post().uri(ruta).contentType(MediaType.APPLICATION_JSON).content("{}").exchange();

        assertThat(resultado).hasStatus(HttpStatus.METHOD_NOT_ALLOWED).hasHeader(HttpHeaders.ALLOW, "GET")
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        then(repositorio).shouldHaveNoInteractions();
    }

    @Test
    @DisplayName("DEC-246: en los endpoints de B-26.1 un token inválido se ignora y responde 200")
    void tokenIgnoradoEnLosNuevos() {
        given(repositorio.sanciones(LIGA, null, null)).willReturn(List.of());
        given(repositorio.comunicados(LIGA, 0, 10)).willReturn(List.of());

        assertThat(mvc.get().uri("/api/v1/publico/sanciones")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SeguridadPrueba.tokenFirmadoConLlaveAjena())).hasStatusOk();
        assertThat(mvc.get().uri("/api/v1/publico/comunicados").header(HttpHeaders.AUTHORIZATION, "Bearer no.es.jwt"))
                .hasStatusOk();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    @DisplayName("DEC-246: el portal solo admite GET; otro método responde 405 con Allow: GET y no-store")
    void soloGet(String metodo) {
        MvcTestResult resultado = mvc.method(org.springframework.http.HttpMethod.valueOf(metodo))
                .uri("/api/v1/publico/programacion")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SeguridadPrueba.tokenValido())
                .contentType(MediaType.APPLICATION_JSON).content("{}").exchange();

        assertThat(resultado).hasStatus(HttpStatus.METHOD_NOT_ALLOWED)
                .hasHeader(HttpHeaders.ALLOW, "GET")
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store")
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON);
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("METODO_NO_PERMITIDO");
        then(repositorio).shouldHaveNoInteractions();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"token-mal-formado", "llave-ajena"})
    @DisplayName("DEC-246: un Authorization inválido se ignora; el portal responde 200, no 401")
    void tokenInvalidoNoDa401(String caso) {
        String token = "llave-ajena".equals(caso) ? SeguridadPrueba.tokenFirmadoConLlaveAjena() : "no.es.jwt";
        given(repositorio.estructuraVigente(LIGA)).willReturn(List.of(
                new FilaEstructura(TEMPORADA, "2026", EstadoTemporada.ACTIVA, LocalDate.of(2026, 8, 1), null, true,
                        null, null, null, null, null, null)));

        assertThat(mvc.get().uri("/api/v1/publico/temporada").header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .hasStatusOk()
                .bodyJson().extractingPath("$.categorias").asArray().isEmpty();
    }

    private static FilaEstructura grupoPublicado() {
        return new FilaEstructura(TEMPORADA, "2026", EstadoTemporada.ACTIVA, LocalDate.of(2026, 8, 1), null, true,
                CATEGORIA, "Libre", TipoCategoria.LIBRE, 1, GRUPO, "A");
    }

    private static void esValidacion(MvcTestResult resultado) {
        assertThat(resultado).hasStatus(HttpStatus.BAD_REQUEST)
                .hasContentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .hasHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        assertThat(resultado).bodyJson().extractingPath("$.codigo").isEqualTo("VALIDACION");
    }
}
