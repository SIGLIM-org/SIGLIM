package mx.tecnm.morelia.siglim.portal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.doAnswer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.temporadas.EstadoTemporada;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * H-19.1 contra PostgreSQL real y el Tomcat real, sin token salvo donde se indica: el portal solo
 * muestra lo publicado (VAL-014), los resultados oficiales vigentes (RF-083), los filtros y rangos
 * de fechas (RF-089, DEC-248, DEC-249), la tabla de {@code calcular_tabla()} (RF-084, DEC-250), la
 * temporada vigente (DEC-247), sin datos personales (RNF-012) y siempre como {@code siglim_publico},
 * con o sin token (DEC-246, ADR-0014).
 *
 * <p>Los datos se siembran como dueño del esquema con {@code session_replication_role = replica}
 * (sin triggers, como {@code supabase/pruebas/prueba_tabla.sql}), en una temporada {@code CERRADA}
 * propia: la liga admite una sola temporada {@code ACTIVA} (RN-058) y la base la comparten todas las
 * {@code *IT}. Por eso cada consulta se acota con la categoría o el grupo de esta prueba, y el caso
 * de la temporada vigente corre en una transacción que se deshace.
 *
 * <p>Refs: H-19.1, RF-056, RF-082, RF-083, RF-084, RF-089, VAL-014, RNF-012, DEC-246 a DEC-251, ADR-0014
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "SUPABASE_URL=https://proyecto-prueba.supabase.co",
        "SUPABASE_SECRET_KEY=clave-secreta-de-prueba",
        "SIGLIM_FRONTEND_ORIGEN=http://localhost:5173",
        "SIGLIM_LIGA_ID=a0000000-0000-4000-8000-000000000001",
        "SIGLIM_S3_BUCKET=siglim-documentos-prueba",
        "AWS_REGION=us-east-2",
        "SIGLIM_CORS_ORIGEN=http://localhost:5173",
        "spring.datasource.hikari.maximum-pool-size=1"
})
class PortalIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");
    private static final String PERSONA_NOMBRE = "Zacarías";
    private static final String PERSONA_APELLIDO = "Reservadísimo";
    private static final String PERSONA_CURP = "RERZ900101HMNSSC09";

    /** Datos sembrados una sola vez para todas las pruebas de la clase. */
    private static Mundo mundo;

    @Value("${local.server.port}")
    private int puerto;

    @MockitoBean
    private JwtDecoder decodificador;

    @MockitoSpyBean
    private PortalRepository repositorio;

    @Autowired
    private PortalService servicio;

    @Autowired
    private PlatformTransactionManager transacciones;

    @Autowired
    private JsonMapper json;

    /** Lo que se sembró: identificadores y fechas de referencia. */
    record Mundo(LocalDate hoy, UUID temporada, UUID categoria, UUID grupoA, UUID grupoB, UUID grupoOculto,
                 UUID e1, UUID e2, UUID e3, UUID e4, UUID e5,
                 UUID publicado, UUID borrador, UUID revision, UUID cancelado, UUID otroGrupo, UUID futuro,
                 UUID finalizado, UUID porDefault, UUID corregido, UUID antiguo) {
    }

    @BeforeEach
    void sembrar() {
        if (mundo == null) {
            mundo = sembrarMundo();
        }
    }

    // ── 1. Solo lo publicado (VAL-014, criterio 1) ───────────────────────────────────────────

    @Test
    @DisplayName("VAL-014: las jornadas en BORRADOR y REVISION no aparecen; la PUBLICADO sí; un CANCELADO tampoco (DEC-248)")
    void soloJornadasPublicadas() throws Exception {
        JsonNode cuerpo = get("/api/v1/publico/programacion?desde=" + mundo.hoy() + "&hasta=" + mundo.hoy()
                + "&grupoId=" + mundo.grupoA()).cuerpo();

        List<String> partidos = ids(cuerpo.get("partidos"), "id");
        assertThat(partidos).contains(mundo.publicado().toString())
                .doesNotContain(mundo.borrador().toString(), mundo.revision().toString(), mundo.cancelado().toString());
        JsonNode publicado = buscar(cuerpo.get("partidos"), "id", mundo.publicado());
        assertThat(publicado.get("estado").asString()).isEqualTo("PROGRAMADO");
        assertThat(publicado.get("equipoLocal").get("id").asString()).isEqualTo(mundo.e1().toString());
        assertThat(publicado.get("cancha").get("nombre").asString()).startsWith("Cancha portal");
        assertThat(publicado.get("jornada").get("numero").asInt()).isEqualTo(1);
        assertThat(publicado.get("jornada").get("faseFinal").asBoolean()).isFalse();
        assertThat(OffsetDateTime.parse(publicado.get("inicio").asString()).getOffset())
                .as("inicio en la zona de la liga").isEqualTo(ZONA.getRules().getOffset(OffsetDateTime.now().toInstant()));
    }

    // ── 2. Resultados oficiales (RF-083, criterio 2) ─────────────────────────────────────────

    @Test
    @DisplayName("RF-083: resultado vigente con marcador, por default con porDefault y corregido con versión 2 sin la 1")
    void resultadosOficiales() throws Exception {
        JsonNode cuerpo = get("/api/v1/publico/resultados?categoriaId=" + mundo.categoria()).cuerpo();
        JsonNode resultados = cuerpo.get("resultados");

        JsonNode finalizado = buscar(resultados, "partidoId", mundo.finalizado());
        assertThat(finalizado.get("marcador").get("golesLocal").asInt()).isEqualTo(2);
        assertThat(finalizado.get("marcador").get("golesVisitante").asInt()).isEqualTo(1);
        assertThat(finalizado.get("marcador").get("porDefault").asBoolean()).isFalse();
        assertThat(finalizado.get("marcador").has("penalesLocal")).as("sin penales se omiten").isFalse();
        assertThat(finalizado.get("version").asInt()).isEqualTo(1);
        assertThat(finalizado.get("corregido").asBoolean()).isFalse();
        assertThat(finalizado.has("oficialDesde")).isTrue();
        assertThat(finalizado.has("origen")).as("DEC-249: sin origen").isFalse();

        JsonNode porDefault = buscar(resultados, "partidoId", mundo.porDefault());
        assertThat(porDefault.get("marcador").get("porDefault").asBoolean()).isTrue();

        assertThat(ids(resultados, "partidoId")).as("una sola fila por partido: la vigente")
                .containsOnlyOnce(mundo.corregido().toString());
        JsonNode corregido = buscar(resultados, "partidoId", mundo.corregido());
        assertThat(corregido.get("version").asInt()).isEqualTo(2);
        assertThat(corregido.get("corregido").asBoolean()).isTrue();
        assertThat(corregido.get("marcador").get("golesLocal").asInt()).as("la versión 2, no la 1 (0-0)").isEqualTo(1);
        assertThat(corregido.get("marcador").get("penalesLocal").asInt()).isEqualTo(4);

        assertThat(ids(resultados, "partidoId")).as("del más reciente al más antiguo").containsSubsequence(
                mundo.finalizado().toString(), mundo.porDefault().toString(), mundo.corregido().toString());
    }

    // ── 3. Filtros y rangos (RF-089, criterio 3) ─────────────────────────────────────────────

    @Test
    @DisplayName("RF-089: grupoId y equipoId (como local y como visitante) acotan la lista; categoriaId, en DEF-16")
    void filtros() throws Exception {
        String rango = "desde=" + mundo.hoy().minusDays(14) + "&hasta=" + mundo.hoy().plusDays(15);

        List<String> grupo = ids(get("/api/v1/publico/programacion?" + rango + "&grupoId=" + mundo.grupoA())
                .cuerpo().get("partidos"), "id");
        assertThat(grupo).doesNotContain(mundo.otroGrupo().toString()).contains(mundo.publicado().toString());

        List<String> equipo = ids(get("/api/v1/publico/programacion?" + rango + "&equipoId=" + mundo.e2())
                .cuerpo().get("partidos"), "id");
        assertThat(equipo).as("E2 de visitante (publicado, futuro, finalizado) y de local (por default)")
                .containsExactlyInAnyOrder(texto(mundo.publicado(), mundo.futuro(), mundo.finalizado(),
                        mundo.porDefault()));

        List<String> resultados = ids(get("/api/v1/publico/resultados?" + rango + "&equipoId=" + mundo.e1()
                + "&grupoId=" + mundo.grupoA()).cuerpo().get("resultados"), "partidoId");
        assertThat(resultados).containsExactlyInAnyOrder(texto(mundo.finalizado(), mundo.corregido(), mundo.antiguo()));
    }

    @Test
    @DisplayName("RF-089: por defecto, la programación es la semana actual y los resultados los últimos 7 días; 32 días → 400")
    void rangosPorDefecto() throws Exception {
        LocalDate lunes = mundo.hoy().with(TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));

        JsonNode programacion = get("/api/v1/publico/programacion?grupoId=" + mundo.grupoA()).cuerpo();
        assertThat(programacion.get("desde").asString()).isEqualTo(lunes.toString());
        assertThat(programacion.get("hasta").asString()).isEqualTo(lunes.plusDays(6).toString());
        List<String> semana = ids(programacion.get("partidos"), "id");
        assertThat(semana).contains(mundo.publicado().toString()).doesNotContain(mundo.futuro().toString());
        for (JsonNode partido : programacion.get("partidos")) {
            LocalDate dia = OffsetDateTime.parse(partido.get("inicio").asString()).atZoneSameInstant(ZONA).toLocalDate();
            assertThat(dia).isBetween(lunes, lunes.plusDays(6));
        }

        JsonNode resultados = get("/api/v1/publico/resultados?categoriaId=" + mundo.categoria()).cuerpo();
        assertThat(resultados.get("desde").asString()).isEqualTo(mundo.hoy().minusDays(6).toString());
        assertThat(resultados.get("hasta").asString()).isEqualTo(mundo.hoy().toString());
        assertThat(ids(resultados.get("resultados"), "partidoId"))
                .containsExactlyInAnyOrder(texto(mundo.finalizado(), mundo.porDefault(), mundo.corregido()));

        Respuesta largo = get("/api/v1/publico/resultados?desde=" + mundo.hoy().minusDays(31) + "&hasta=" + mundo.hoy());
        assertThat(largo.estado()).isEqualTo(400);
        assertThat(largo.cuerpo().get("codigo").asString()).isEqualTo("VALIDACION");
        assertThat(largo.cacheControl()).isEqualTo("no-store");
    }

    @Test
    @DisplayName("DEF-16 · RF-082 · RF-089: sin grupo ni equipo solo sale la temporada vigente; un EN_CURSO de una temporada cerrada no, aunque se filtre por su categoría")
    void programacionDeLaTemporadaVigente() {
        TransactionTemplate plantilla = new TransactionTemplate(transacciones);
        plantilla.executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            UUID cerrada = UUID.randomUUID();
            UUID categoriaCerrada = UUID.randomUUID();
            UUID grupoCerrado = UUID.randomUUID();
            UUID local = UUID.randomUUID();
            UUID visitante = UUID.randomUUID();
            UUID jornada = UUID.randomUUID();
            UUID sobrante = UUID.randomUUID();
            StringBuilder sql = new StringBuilder("""
                    UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE liga_id = '%1$s' AND estado = 'ACTIVA';
                    UPDATE siglim.temporadas SET estado = 'ACTIVA' WHERE id = '%2$s';
                    INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, fecha_fin, estado)
                      VALUES ('%3$s', '%1$s', 'Portal cerrada %3$s', DATE '2019-01-01', DATE '2019-12-31', 'CERRADA');
                    INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
                      VALUES ('%4$s', '%3$s', '%5$s', '{7}');
                    INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES ('%6$s', '%4$s', 'Z');
                    INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre)
                      SELECT x.id::uuid, e.club_id, '%6$s', x.nombre
                        FROM siglim.equipos e, (VALUES ('%7$s', 'Viejo 1'), ('%8$s', 'Viejo 2')) AS x(id, nombre)
                       WHERE e.id = '%9$s';
                    INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion) VALUES ('%10$s', '%6$s', 1, 'PUBLICADO');
                    INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                                 fin_bloque, estado)
                      SELECT '%11$s', '%10$s', '%7$s', '%8$s', p.cancha_id, p.inicio + interval '10 hours',
                             p.inicio + interval '12 hours', 'EN_CURSO'
                        FROM siglim.partidos p WHERE p.id = '%12$s';
                    """.formatted(LIGA, mundo.temporada(), cerrada, categoriaCerrada, mundo.categoria(), grupoCerrado,
                    local, visitante, mundo.e1(), jornada, sobrante, mundo.publicado()));
            comoDueno(sql.toString());

            List<UUID> conCategoria = servicio.programacion(mundo.hoy(), mundo.hoy(), mundo.categoria(), null, null)
                    .partidos().stream().map(PartidoPublicoDto::id).toList();
            assertThat(conCategoria).as("la categoría es de la liga: acota, pero solo dentro de la temporada vigente")
                    .contains(mundo.publicado(), mundo.otroGrupo()).doesNotContain(sobrante);
            assertThat(servicio.programacion(mundo.hoy(), mundo.hoy(), null, null, null).partidos())
                    .extracting(PartidoPublicoDto::id).contains(mundo.publicado()).doesNotContain(sobrante);
            assertThat(servicio.programacion(mundo.hoy(), mundo.hoy(), null, grupoCerrado, null).partidos())
                    .as("con el grupo, el portal muestra ese grupo aunque su temporada esté cerrada (como los equipos)")
                    .extracting(PartidoPublicoDto::id).containsExactly(sobrante);
        });
    }

    // ── 4. Tabla (RF-084) ────────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-084: la tabla de un grupo publicado coincide con calcular_tabla y trae parametrosDemo; si no, 404")
    void tabla() throws Exception {
        Respuesta respuesta = get("/api/v1/publico/grupos/" + mundo.grupoA() + "/tabla");
        assertThat(respuesta.estado()).isEqualTo(200);
        assertThat(respuesta.cacheControl()).isEqualTo("max-age=60, public");
        JsonNode cuerpo = respuesta.cuerpo();
        assertThat(cuerpo.get("parametrosDemo").asBoolean()).isTrue();
        assertThat(cuerpo.get("temporada").get("id").asString()).isEqualTo(mundo.temporada().toString());
        assertThat(cuerpo.get("categoria").get("id").asString()).isEqualTo(mundo.categoria().toString());
        assertThat(cuerpo.get("grupo").get("nombre").asString()).isEqualTo("A");

        List<String> esperado = jdbc.sql("""
                        SELECT posicion || ':' || equipo_id || ':' || pj || ':' || pg || ':' || pe || ':' || pp || ':'
                               || gf || ':' || gc || ':' || dg || ':' || puntos
                          FROM siglim.calcular_tabla(:grupo)
                        """).param("grupo", mundo.grupoA()).query(String.class).list();
        List<String> obtenido = new ArrayList<>();
        for (JsonNode fila : cuerpo.get("filas")) {
            obtenido.add(String.join(":", fila.get("posicion").asString(), fila.get("equipo").get("id").asString(),
                    fila.get("pj").asString(), fila.get("pg").asString(), fila.get("pe").asString(),
                    fila.get("pp").asString(), fila.get("gf").asString(), fila.get("gc").asString(),
                    fila.get("dg").asString(), fila.get("puntos").asString()));
            assertThat(fila.has("expulsiones")).as("DEC-250: sin expulsiones").isFalse();
        }
        assertThat(obtenido).isNotEmpty().containsExactlyElementsOf(esperado);

        for (UUID grupo : List.of(mundo.grupoOculto(), UUID.randomUUID())) {
            Respuesta noPublicado = get("/api/v1/publico/grupos/" + grupo + "/tabla");
            assertThat(noPublicado.estado()).as("temporada en CONFIGURACION o grupo inexistente").isEqualTo(404);
            assertThat(noPublicado.cuerpo().get("codigo").asString()).isEqualTo("NO_ENCONTRADO");
            assertThat(noPublicado.cacheControl()).isEqualTo("no-store");
        }
    }

    // ── 5. Temporada vigente (RF-089, DEC-247) ───────────────────────────────────────────────

    @Test
    @DisplayName("RF-089: la temporada es la ACTIVA con categorías por orden y sus grupos; sin ACTIVA, la CERRADA más reciente; sin ninguna, 404")
    void temporadaVigente() {
        TransactionTemplate plantilla = new TransactionTemplate(transacciones);
        plantilla.executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            UUID activa = UUID.randomUUID();
            UUID zulu = UUID.randomUUID();
            UUID alfa = UUID.randomUUID();
            UUID sinGrupos = UUID.randomUUID();
            comoDueno("""
                    UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE liga_id = '%1$s' AND estado = 'ACTIVA';
                    INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado)
                      VALUES ('%2$s', '%1$s', 'Activa portal %2$s', DATE '2031-01-01', 'ACTIVA');
                    INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                      SELECT c.id::uuid, '%1$s', c.nombre, c.tipo::siglim.tipo_categoria,
                             (SELECT coalesce(max(orden), 0) FROM siglim.categorias WHERE liga_id = '%1$s') + c.n
                        FROM (VALUES ('%3$s', 'Zulu %3$s', 'LIBRE', 1), ('%4$s', 'Alfa %4$s', 'LIBRE', 2),
                                     ('%5$s', 'Sin grupos %5$s', 'VETERANOS', 3)) AS c(id, nombre, tipo, n);
                    INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
                      ('%3$s', '%2$s', '%3$s', '{7}'), ('%4$s', '%2$s', '%4$s', '{7}'), ('%5$s', '%2$s', '%5$s', '{6}');
                    INSERT INTO siglim.grupos (categoria_temporada_id, nombre) VALUES
                      ('%3$s', 'B'), ('%3$s', 'A'), ('%4$s', 'Único');
                    """.formatted(LIGA, activa, zulu, alfa, sinGrupos));

            TemporadaPublicaDto vigente = servicio.temporada();
            assertThat(vigente.id()).isEqualTo(activa);
            assertThat(vigente.estado()).isEqualTo(EstadoTemporada.ACTIVA);
            assertThat(vigente.parametrosDemo()).as("sin parámetros cuenta como demostración").isTrue();
            assertThat(vigente.categorias()).extracting(CategoriaPublicaDto::id).containsExactly(zulu, alfa, sinGrupos);
            assertThat(vigente.categorias().getFirst().grupos()).extracting(GrupoPublicoDto::nombre)
                    .containsExactly("A", "B");
            assertThat(vigente.categorias().getLast().grupos()).isEmpty();

            UUID cerradaReciente = UUID.randomUUID();
            comoDueno("""
                    UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE id = '%2$s';
                    INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado)
                      VALUES ('%3$s', '%1$s', 'Cerrada portal %3$s', DATE '2999-01-01', 'CERRADA');
                    """.formatted(LIGA, activa, cerradaReciente));
            assertThat(servicio.temporada().id()).as("sin ACTIVA, la CERRADA con el inicio más reciente")
                    .isEqualTo(cerradaReciente);

            comoDueno("UPDATE siglim.temporadas SET estado = 'CONFIGURACION' WHERE liga_id = '%s';".formatted(LIGA));
            assertThatThrownBy(servicio::temporada).isInstanceOf(RecursoNoEncontradoException.class);
        });
    }

    // ── 6. Sin datos personales (RNF-012, criterio 4) ────────────────────────────────────────

    @Test
    @DisplayName("RNF-012: ninguna respuesta del portal trae curp, correo, telefono, fechaNacimiento ni nombres de personas")
    void sinDatosPersonales() throws Exception {
        String rango = "desde=" + mundo.hoy().minusDays(14) + "&hasta=" + mundo.hoy().plusDays(15);
        List<Respuesta> respuestas = List.of(
                get("/api/v1/publico/temporada"),
                get("/api/v1/publico/programacion?" + rango + "&grupoId=" + mundo.grupoA()),
                get("/api/v1/publico/resultados?" + rango + "&categoriaId=" + mundo.categoria()),
                get("/api/v1/publico/grupos/" + mundo.grupoA() + "/tabla"));

        Set<String> prohibidas = Set.of("curp", "correo", "telefono", "fechanacimiento", "email", "persona",
                "personaid", "apellidopaterno", "apellidomaterno");
        for (Respuesta respuesta : respuestas) {
            assertThat(respuesta.estado()).isEqualTo(200);
            Set<String> claves = new HashSet<>();
            recolectarClaves(respuesta.cuerpo(), claves);
            assertThat(claves).as("claves de %s", respuesta.texto()).noneMatch(prohibidas::contains);
            assertThat(respuesta.texto()).doesNotContain(PERSONA_NOMBRE, PERSONA_APELLIDO, PERSONA_CURP);
        }
    }

    // ── 7. Siempre anónimo (DEC-246, ADR-0014) ───────────────────────────────────────────────

    @Test
    @DisplayName("DEC-246: con un token válido la respuesta es idéntica y corre como siglim_publico; con uno vencido, 200")
    void tokenIgnorado() throws Exception {
        List<String> roles = new CopyOnWriteArrayList<>();
        doAnswer(invocacion -> {
            roles.add(jdbc.sql("SELECT current_user").query(String.class).single());
            return invocacion.callRealMethod();
        }).when(repositorio).estructuraVigente(any());
        String ruta = "/api/v1/publico/resultados?categoriaId=" + mundo.categoria();

        Respuesta anonima = get("/api/v1/publico/temporada");
        Respuesta conToken = get("/api/v1/publico/temporada", "Bearer token-valido-de-la-liga");
        Respuesta vencido = get("/api/v1/publico/temporada", "Bearer token-vencido");

        assertThat(conToken.estado()).isEqualTo(200);
        assertThat(conToken.texto()).isEqualTo(anonima.texto());
        assertThat(vencido.estado()).isEqualTo(200);
        assertThat(roles).as("las tres consultas").containsExactly("siglim_publico", "siglim_publico", "siglim_publico");
        assertThat(get(ruta, "Bearer token-valido-de-la-liga").texto()).isEqualTo(get(ruta).texto());
        // El token ni se valida: la cadena del portal no tiene oauth2ResourceServer.
        then(decodificador).shouldHaveNoInteractions();
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────

    record Respuesta(int estado, String texto, JsonNode cuerpo, String cacheControl) {
    }

    private Respuesta get(String ruta) throws IOException, InterruptedException {
        return get(ruta, null);
    }

    private Respuesta get(String ruta, String autorizacion) throws IOException, InterruptedException {
        HttpRequest.Builder peticion = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta)).GET();
        if (autorizacion != null) {
            peticion.header(HttpHeaders.AUTHORIZATION, autorizacion);
        }
        HttpResponse<String> respuesta;
        try (HttpClient cliente = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            respuesta = cliente.send(peticion.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
        return new Respuesta(respuesta.statusCode(), respuesta.body(), json.readTree(respuesta.body()),
                respuesta.headers().firstValue(HttpHeaders.CACHE_CONTROL).orElse(null));
    }

    private static List<String> ids(JsonNode lista, String campo) {
        List<String> ids = new ArrayList<>();
        for (JsonNode elemento : lista) {
            ids.add(elemento.get(campo).asString());
        }
        return ids;
    }

    private static JsonNode buscar(JsonNode lista, String campo, UUID id) {
        for (JsonNode elemento : lista) {
            if (elemento.get(campo).asString().equals(id.toString())) {
                return elemento;
            }
        }
        throw new AssertionError("No aparece " + id + " en " + lista);
    }

    private static String[] texto(UUID... ids) {
        String[] texto = new String[ids.length];
        for (int i = 0; i < ids.length; i++) {
            texto[i] = ids[i].toString();
        }
        return texto;
    }

    private static void recolectarClaves(JsonNode nodo, Set<String> claves) {
        if (nodo.isObject()) {
            for (String nombre : nodo.propertyNames()) {
                claves.add(nombre.toLowerCase(java.util.Locale.ROOT));
                recolectarClaves(nodo.get(nombre), claves);
            }
        } else if (nodo.isArray()) {
            for (JsonNode elemento : nodo) {
                recolectarClaves(elemento, claves);
            }
        }
    }

    /**
     * Dentro de la transacción de la prueba (que empezó como {@code siglim_publico}): vuelve al dueño
     * del esquema, ejecuta sin triggers y regresa a {@code siglim_publico}, como lo dejaría
     * {@code GestorTransaccionesSiglim} sin sesión.
     */
    private void comoDueno(String sql) {
        jdbc.sql("RESET ROLE").update();
        jdbc.sql("SET LOCAL session_replication_role = replica").update();
        for (String sentencia : sql.split(";\\s*\\n")) {
            if (!sentencia.isBlank()) {
                jdbc.sql(sentencia).update();
            }
        }
        jdbc.sql("SET LOCAL session_replication_role = origin").update();
        jdbc.sql("SET LOCAL ROLE siglim_publico").update();
    }

    /**
     * Siembra, sin triggers, una temporada {@code CERRADA} con parámetros de demostración, la
     * categoría con los grupos A (E1, E2, E3) y B (E4, E5), una cancha propia y partidos de hoy en
     * jornadas {@code PUBLICADO}, {@code BORRADOR} y {@code REVISION}, uno {@code CANCELADO}, uno del
     * grupo B, uno en 14 días y cuatro {@code FINALIZADO} con resultado (uno por default, uno corregido
     * con versión 2 y uno de hace 10 días). Además, un grupo de una temporada en {@code CONFIGURACION}
     * y una persona registrada en E1 cuyos datos nunca deben salir en el portal.
     */
    private Mundo sembrarMundo() {
        LocalDate hoy = LocalDate.now(ZONA);
        UUID temporada = UUID.randomUUID();
        UUID categoria = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID grupoA = UUID.randomUUID();
        UUID grupoB = UUID.randomUUID();
        UUID temporadaOculta = UUID.randomUUID();
        UUID ctOculta = UUID.randomUUID();
        UUID grupoOculto = UUID.randomUUID();
        UUID club = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID[] equipos = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};
        UUID jPublicada = UUID.randomUUID();
        UUID jBorrador = UUID.randomUUID();
        UUID jRevision = UUID.randomUUID();
        UUID jGrupoB = UUID.randomUUID();
        UUID persona = UUID.randomUUID();
        Mundo m = new Mundo(hoy, temporada, categoria, grupoA, grupoB, grupoOculto,
                equipos[0], equipos[1], equipos[2], equipos[3], equipos[4],
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

        StringBuilder sql = new StringBuilder("SET session_replication_role = replica;\n");
        sql.append("""
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, fecha_fin, estado) VALUES
                  ('%1$s', '%2$s', 'Portal %1$s', DATE '2020-01-01', DATE '2020-12-31', 'CERRADA'),
                  ('%3$s', '%2$s', 'Portal oculta %3$s', DATE '2020-01-01', NULL, 'CONFIGURACION');
                INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) VALUES
                  ('%1$s', 1, 'Parámetros de prueba del portal');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%4$s', '%2$s', 'Categoría portal %4$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
                  ('%5$s', '%1$s', '%4$s', '{7}'), ('%6$s', '%3$s', '%4$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES
                  ('%7$s', '%5$s', 'A'), ('%8$s', '%5$s', 'B'), ('%9$s', '%6$s', 'Oculto');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%10$s', '%2$s', 'Club portal %10$s');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%11$s', '%2$s', 'Cancha portal %11$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                """.formatted(temporada, LIGA, temporadaOculta, categoria, ct, ctOculta, grupoA, grupoB,
                grupoOculto, club, cancha));
        for (int i = 0; i < equipos.length; i++) {
            sql.append("INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre) VALUES ('%s', '%s', '%s', 'E%d');\n"
                    .formatted(equipos[i], club, i < 3 ? grupoA : grupoB, i + 1));
        }
        sql.append("""
                INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion) VALUES
                  ('%s', '%s', 1, 'PUBLICADO'), ('%s', '%s', 2, 'BORRADOR'), ('%s', '%s', 3, 'REVISION'),
                  ('%s', '%s', 1, 'PUBLICADO');
                """.formatted(jPublicada, grupoA, jBorrador, grupoA, jRevision, grupoA, jGrupoB, grupoB));
        partido(sql, m.publicado(), jPublicada, m.e1(), m.e2(), cancha, hoy, 6, "PROGRAMADO");
        partido(sql, m.borrador(), jBorrador, m.e2(), m.e3(), cancha, hoy, 8, "PROGRAMADO");
        partido(sql, m.revision(), jRevision, m.e1(), m.e3(), cancha, hoy, 10, "PROGRAMADO");
        partido(sql, m.cancelado(), jPublicada, m.e3(), m.e1(), cancha, hoy, 12, "CANCELADO");
        partido(sql, m.otroGrupo(), jGrupoB, m.e4(), m.e5(), cancha, hoy, 14, "PROGRAMADO");
        partido(sql, m.futuro(), jPublicada, m.e3(), m.e2(), cancha, hoy.plusDays(14), 10, "PROGRAMADO");
        partido(sql, m.finalizado(), jPublicada, m.e1(), m.e2(), cancha, hoy.minusDays(1), 10, "FINALIZADO");
        partido(sql, m.porDefault(), jPublicada, m.e2(), m.e3(), cancha, hoy.minusDays(2), 10, "FINALIZADO");
        partido(sql, m.corregido(), jPublicada, m.e3(), m.e1(), cancha, hoy.minusDays(3), 10, "FINALIZADO");
        partido(sql, m.antiguo(), jPublicada, m.e1(), m.e3(), cancha, hoy.minusDays(10), 10, "FINALIZADO");
        sql.append("""
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, penales_local,
                                               penales_visitante, por_default, vigente, origen, resolucion_id, motivo)
                VALUES ('%1$s', 1, 2, 1, NULL, NULL, false, true, 'RESOLUCION', '%5$s', 'prueba'),
                       ('%2$s', 1, 3, 0, NULL, NULL, true, true, 'RESOLUCION', '%5$s', 'prueba'),
                       ('%3$s', 1, 0, 0, NULL, NULL, false, false, 'RESOLUCION', '%5$s', 'prueba'),
                       ('%3$s', 2, 1, 1, 4, 3, false, true, 'RESOLUCION', '%5$s', 'corrección'),
                       ('%4$s', 1, 1, 1, NULL, NULL, false, true, 'RESOLUCION', '%5$s', 'prueba');
                """.formatted(m.finalizado(), m.porDefault(), m.corregido(), m.antiguo(), UUID.randomUUID()));
        sql.append("""
                INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, fecha_nacimiento, correo, telefono)
                  VALUES ('%1$s', '%2$s', '%3$s', '%4$s', DATE '1990-01-01', 'privado@portal.mx', '4430000000');
                INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, estado)
                  VALUES ('%1$s', '%5$s', '%6$s', 'ACTIVO');
                """.formatted(persona, PERSONA_CURP, PERSONA_NOMBRE, PERSONA_APELLIDO, m.e1(), temporada));
        sql.append("SET session_replication_role = origin;\n");
        psql("-c", sql.toString());
        return m;
    }

    /** Partido de 2 h que empieza a {@code hora} del {@code dia} en la zona de la liga. */
    private static void partido(StringBuilder sql, UUID id, UUID jornada, UUID local, UUID visitante, UUID cancha,
            LocalDate dia, int hora, String estado) {
        OffsetDateTime inicio = dia.atTime(hora, 0).atZone(ZONA).toOffsetDateTime();
        sql.append("""
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                VALUES ('%s', '%s', '%s', '%s', '%s', '%s', '%s', '%s');
                """.formatted(id, jornada, local, visitante, cancha, inicio, inicio.plusHours(2), estado));
    }
}
