package mx.tecnm.morelia.siglim.portal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * B-26.1 contra PostgreSQL real y el Tomcat real, sin token: el calendario por grupo con sus jornadas
 * publicadas y sus descansos (RF-085, DEC-276), los comunicados publicados (RF-086, DEC-277), las sanciones
 * vigentes y publicables (RF-087, DEC-278) y los equipos de temporadas publicadas (RF-088, DEC-279), sin
 * CURP, folio ni montos (RNF-012), siempre como {@code siglim_publico} (ADR-0014).
 *
 * <p>Como {@link PortalIT}, los datos se siembran sin triggers en una temporada {@code CERRADA} propia y
 * cada consulta se acota con la categoría o el grupo de esta prueba; los comunicados llevan una fecha de
 * publicación lejana para quedar al principio de la lista que comparten todas las {@code *IT}.
 *
 * <p>Refs: B-26.1, RF-037, RF-085, RF-086, RF-087, RF-088, RF-145, VAL-014, RNF-012, DEC-276 a DEC-279,
 * ADR-0014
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
class PortalCalendarioSancionesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String NOMBRE = "Eustaquio";
    private static final String APELLIDO = "Sancionadísimo";
    private static final String CURP = "SAEU880202HMNNST07";
    private static final String MONTO = "4321.98";

    /**
     * Comunicado {@code PUBLICADO} sin {@code publicado_en}: el esquema no lo impide (no hay CHECK; solo el
     * trigger de publicación lo fija al pasar a {@code PUBLICADO} por {@code UPDATE}).
     */
    private static final UUID COMUNICADO_SIN_FECHA = UUID.randomUUID();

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

    /** Lo que se sembró. */
    record Mundo(UUID temporada, UUID categoria, UUID grupo, UUID grupoOculto, UUID e1, UUID e2, UUID e3, UUID baja,
                 UUID j1, UUID j3, UUID jugado, UUID cancelado, UUID borrador, UUID descanso,
                 UUID comunicadoViejo, UUID comunicadoNuevo, UUID comunicadoBorrador, UUID comunicadoRevision,
                 UUID sancionJugador, UUID multa, UUID noPublicable, UUID cumplida, String folio) {
    }

    @BeforeEach
    void sembrar() {
        if (mundo == null) {
            mundo = sembrarMundo();
        }
    }

    // ── Calendario (RF-085, DEC-276) ─────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-085 · DEC-276: el calendario solo trae jornadas PUBLICADO, sin CANCELADO, con resultado y el descanso")
    void calendario() throws Exception {
        Respuesta respuesta = get("/api/v1/publico/calendario?grupoId=" + mundo.grupo());

        assertThat(respuesta.estado()).isEqualTo(200);
        assertThat(respuesta.cacheControl()).isEqualTo("max-age=60, public");
        JsonNode cuerpo = respuesta.cuerpo();
        assertThat(cuerpo.get("grupo").get("id").asString()).isEqualTo(mundo.grupo().toString());
        assertThat(cuerpo.get("grupo").get("categoria").get("id").asString()).isEqualTo(mundo.categoria().toString());
        assertThat(ids(cuerpo.get("jornadas"), "id")).as("la BORRADOR no aparece; por número")
                .containsExactly(mundo.j1().toString(), mundo.j3().toString());

        JsonNode j1 = cuerpo.get("jornadas").get(0);
        assertThat(j1.get("numero").asInt()).isEqualTo(1);
        assertThat(j1.get("fechaInicio").asString()).isEqualTo("2020-03-07");
        assertThat(j1.get("fechaFin").asString()).isEqualTo("2020-03-08");
        assertThat(ids(j1.get("partidos"), "id")).as("sin el CANCELADO; el descanso al final")
                .containsExactly(mundo.jugado().toString(), mundo.descanso().toString());
        JsonNode jugado = j1.get("partidos").get(0);
        assertThat(jugado.get("descanso").asBoolean()).isFalse();
        assertThat(jugado.get("estado").asString()).isEqualTo("FINALIZADO");
        assertThat(jugado.get("cancha").get("nombre").asString()).startsWith("Cancha B26");
        assertThat(jugado.get("equipoVisitante").get("id").asString()).isEqualTo(mundo.e2().toString());
        assertThat(jugado.get("resultado").get("golesLocal").asInt()).isEqualTo(3);
        assertThat(jugado.get("resultado").get("golesVisitante").asInt()).isEqualTo(1);
        assertThat(jugado.get("resultado").get("penalesLocal").isNull()).isTrue();
        JsonNode descanso = j1.get("partidos").get(1);
        assertThat(descanso.get("descanso").asBoolean()).isTrue();
        assertThat(descanso.get("equipoLocal").get("id").asString()).isEqualTo(mundo.e3().toString());
        assertThat(descanso.get("equipoVisitante").isNull()).isTrue();
        assertThat(descanso.get("inicio").isNull()).isTrue();
        assertThat(descanso.get("cancha").isNull()).isTrue();

        JsonNode j3 = cuerpo.get("jornadas").get(1);
        assertThat(j3.get("partidos").isEmpty()).isTrue();
        assertThat(j3.get("fechaInicio").isNull()).as("sin fecha de programación ni partidos").isTrue();

        for (String grupo : List.of(mundo.grupoOculto().toString(), UUID.randomUUID().toString())) {
            Respuesta noPublicado = get("/api/v1/publico/calendario?grupoId=" + grupo);
            assertThat(noPublicado.estado()).as("temporada en CONFIGURACION o grupo inexistente").isEqualTo(404);
            assertThat(noPublicado.cacheControl()).isEqualTo("no-store");
        }
        assertThat(get("/api/v1/publico/calendario").estado()).isEqualTo(400);
    }

    // ── Comunicados (RF-086, DEC-277) ────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-086 · DEC-277: solo los comunicados PUBLICADO, del más reciente al más antiguo, con resumen; los demás, 404")
    void comunicados() throws Exception {
        Respuesta lista = get("/api/v1/publico/comunicados?tamano=50");
        assertThat(lista.estado()).isEqualTo(200);
        JsonNode contenido = lista.cuerpo().get("contenido");
        List<String> ids = ids(contenido, "id");
        assertThat(ids).startsWith(mundo.comunicadoNuevo().toString(), mundo.comunicadoViejo().toString())
                .doesNotContain(mundo.comunicadoBorrador().toString(), mundo.comunicadoRevision().toString());
        assertThat(lista.cuerpo().get("tamano").asInt()).isEqualTo(50);
        assertThat(lista.cuerpo().get("totalElementos").asLong()).isGreaterThanOrEqualTo(2);

        String resumen = contenido.get(0).get("resumen").asString();
        assertThat(resumen).hasSizeLessThanOrEqualTo(200).endsWith("palabra…");
        assertThat(contenido.get(0).has("cuerpo")).isFalse();
        assertThat(contenido.get(1).get("resumen").asString()).isEqualTo("Comunicado corto.");

        Respuesta primeraPagina = get("/api/v1/publico/comunicados?tamano=1");
        assertThat(ids(primeraPagina.cuerpo().get("contenido"), "id")).containsExactly(mundo.comunicadoNuevo().toString());

        Respuesta completo = get("/api/v1/publico/comunicados/" + mundo.comunicadoNuevo());
        assertThat(completo.estado()).isEqualTo(200);
        assertThat(completo.cuerpo().get("cuerpo").asString()).hasSizeGreaterThan(200);
        for (UUID oculto : List.of(mundo.comunicadoBorrador(), mundo.comunicadoRevision(), UUID.randomUUID())) {
            assertThat(get("/api/v1/publico/comunicados/" + oculto).estado()).as("no publicado o inexistente")
                    .isEqualTo(404);
        }
        assertThat(get("/api/v1/publico/comunicados?tamano=51").estado()).isEqualTo(400);
    }

    @Test
    @DisplayName("DEC-277: un comunicado PUBLICADO sin publicado_en responde 200 con publicadoEn null, no 500")
    void comunicadoPublicadoSinFecha() throws Exception {
        Respuesta respuesta = get("/api/v1/publico/comunicados/" + COMUNICADO_SIN_FECHA);

        assertThat(respuesta.estado()).isEqualTo(200);
        assertThat(respuesta.cuerpo().get("cuerpo").asString()).isEqualTo("Publicado sin fecha.");
        assertThat(respuesta.cuerpo().get("publicadoEn").isNull()).isTrue();
        assertThat(get("/api/v1/publico/comunicados?tamano=50").estado()).as("la lista tampoco falla").isEqualTo(200);
    }

    // ── Sanciones (RF-087, DEC-278) ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-087 · DEC-278: solo sanciones VIGENTE y publicadas; ni la no publicable ni la CUMPLIDA; por vigenteDesde")
    void sanciones() throws Exception {
        JsonNode lista = get("/api/v1/publico/sanciones?categoriaId=" + mundo.categoria()).cuerpo();

        assertThat(ids(lista, "id")).as("de la más reciente a la más antigua")
                .containsExactly(mundo.sancionJugador().toString(), mundo.multa().toString());

        JsonNode jugador = lista.get(0);
        assertThat(jugador.get("sujeto").asString()).isEqualTo("JUGADOR");
        assertThat(jugador.get("sancionado").asString()).as("sin consentimiento de difusión")
                .isEqualTo("Jugador (dato reservado)");
        assertThat(jugador.get("equipo").get("id").asString()).as("el equipo de su registro").isEqualTo(mundo.e1().toString());
        assertThat(jugador.get("categoria").get("id").asString()).isEqualTo(mundo.categoria().toString());
        assertThat(jugador.get("partidos").asInt()).isEqualTo(3);
        assertThat(jugador.get("partidosCumplidos").asInt()).isEqualTo(1);
        assertThat(jugador.get("articulo").get("descripcion").asString()).isEqualTo("Conducta antideportiva B26");

        JsonNode multa = lista.get(1);
        assertThat(multa.get("tipo").asString()).isEqualTo("MULTA");
        assertThat(multa.get("sancionado").asString()).isEqualTo("E2");
        assertThat(multa.get("partidos").isNull()).isTrue();
        assertThat(multa.get("partidosCumplidos").isNull()).isTrue();

        assertThat(ids(get("/api/v1/publico/sanciones?equipoId=" + mundo.e1()).cuerpo(), "id"))
                .containsExactly(mundo.sancionJugador().toString());
    }

    @Test
    @DisplayName("RF-145: con consentimiento de difusión, la sanción del jugador lleva su nombre y primer apellido")
    void sancionConConsentimiento() {
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            comoDueno("""
                    INSERT INTO siglim.consentimientos (persona_id, otorgado_por_id, aviso_id, finalidades)
                      SELECT persona_id, persona_id, gen_random_uuid(), ARRAY['DIFUSION']
                        FROM siglim.sanciones WHERE id = '%s';
                    """.formatted(mundo.sancionJugador()));
            assertThat(servicio.sanciones(mundo.categoria(), null).getFirst().sancionado())
                    .isEqualTo(NOMBRE + " " + APELLIDO);
        });
    }

    // ── Equipos (RF-088, DEC-279) ────────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-088 · DEC-279: los equipos del grupo con su club, sin la BAJA; un grupo en CONFIGURACION no trae ninguno")
    void equipos() throws Exception {
        JsonNode lista = get("/api/v1/publico/equipos?grupoId=" + mundo.grupo()).cuerpo();

        assertThat(ids(lista, "id")).as("por nombre y sin la BAJA")
                .containsExactly(mundo.e1().toString(), mundo.e2().toString(), mundo.e3().toString());
        assertThat(lista.get(0).get("club").get("nombre").asString()).startsWith("Club B26");
        assertThat(lista.get(0).get("categoria").get("id").asString()).isEqualTo(mundo.categoria().toString());
        assertThat(lista.get(0).get("grupo").get("id").asString()).isEqualTo(mundo.grupo().toString());

        assertThat(get("/api/v1/publico/equipos?grupoId=" + mundo.grupoOculto()).cuerpo().isEmpty())
                .as("temporada en CONFIGURACION").isTrue();
    }

    @Test
    @DisplayName("DEC-279: sin grupoId, los equipos son los de la temporada vigente, filtrados por categoría")
    void equiposDeLaTemporadaVigente() {
        new TransactionTemplate(transacciones).executeWithoutResult(estado -> {
            estado.setRollbackOnly();
            comoDueno("""
                    UPDATE siglim.temporadas SET estado = 'CERRADA' WHERE liga_id = '%1$s' AND estado = 'ACTIVA';
                    UPDATE siglim.temporadas SET estado = 'ACTIVA' WHERE id = '%2$s';
                    """.formatted(LIGA, mundo.temporada()));

            assertThat(servicio.equipos(mundo.categoria(), null)).extracting(EquipoPublicoDto::id)
                    .containsExactly(mundo.e1(), mundo.e2(), mundo.e3());
            assertThat(servicio.equipos(UUID.randomUUID(), null)).isEmpty();
        });
    }

    // ── Sin datos personales (RNF-012) ───────────────────────────────────────────────────────

    @Test
    @DisplayName("RNF-012: ninguna respuesta de B-26.1 trae CURP, nombre de la persona, folio ni montos")
    void sinDatosPersonalesNiMontos() throws Exception {
        List<Respuesta> respuestas = List.of(
                get("/api/v1/publico/calendario?grupoId=" + mundo.grupo()),
                get("/api/v1/publico/comunicados?tamano=50"),
                get("/api/v1/publico/comunicados/" + mundo.comunicadoNuevo()),
                get("/api/v1/publico/sanciones?categoriaId=" + mundo.categoria()),
                get("/api/v1/publico/equipos?grupoId=" + mundo.grupo()));

        Set<String> prohibidas = Set.of("curp", "correo", "telefono", "fechanacimiento", "personaid", "monto",
                "folio", "expedienteid", "redactadopor", "aprobadopor", "apellidopaterno");
        for (Respuesta respuesta : respuestas) {
            assertThat(respuesta.estado()).isEqualTo(200);
            Set<String> claves = new HashSet<>();
            recolectarClaves(respuesta.cuerpo(), claves);
            assertThat(claves).as("claves de %s", respuesta.texto()).noneMatch(prohibidas::contains);
            assertThat(respuesta.texto()).doesNotContain(CURP, NOMBRE, APELLIDO, mundo.folio(), MONTO, "4321.9");
        }
    }

    // ── Apoyo ───────────────────────────────────────────────────────────────────────────────

    record Respuesta(int estado, String texto, JsonNode cuerpo, String cacheControl) {
    }

    private Respuesta get(String ruta) throws IOException, InterruptedException {
        HttpRequest peticion = HttpRequest.newBuilder(URI.create("http://localhost:" + puerto + ruta)).GET().build();
        HttpResponse<String> respuesta;
        try (HttpClient cliente = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()) {
            respuesta = cliente.send(peticion, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        }
        return new Respuesta(respuesta.statusCode(), respuesta.body(), json.readTree(respuesta.body()),
                respuesta.headers().firstValue("Cache-Control").orElse(null));
    }

    private static List<String> ids(JsonNode lista, String campo) {
        List<String> ids = new ArrayList<>();
        for (JsonNode elemento : lista) {
            ids.add(elemento.get(campo).asString());
        }
        return ids;
    }

    private static void recolectarClaves(JsonNode nodo, Set<String> claves) {
        if (nodo.isObject()) {
            for (String nombre : nodo.propertyNames()) {
                claves.add(nombre.toLowerCase(Locale.ROOT));
                recolectarClaves(nodo.get(nombre), claves);
            }
        } else if (nodo.isArray()) {
            for (JsonNode elemento : nodo) {
                recolectarClaves(elemento, claves);
            }
        }
    }

    /**
     * Dentro de la transacción de la prueba (que empezó como {@code siglim_publico}): vuelve al dueño del
     * esquema, ejecuta sin triggers y regresa a {@code siglim_publico}, como en {@link PortalIT}.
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
     * Siembra, sin triggers: una temporada {@code CERRADA} con la categoría y el grupo (E1, E2, E3 y uno de
     * BAJA) y otra en {@code CONFIGURACION} con un grupo; una fecha de programación del 7 y 8 de marzo de
     * 2020 con la jornada 1 {@code PUBLICADO} (un partido jugado con resultado, uno {@code CANCELADO} y el
     * descanso de E3), la 2 en {@code BORRADOR} y la 3 {@code PUBLICADO} sin partidos; cuatro comunicados
     * (dos publicados, uno en borrador y otro en revisión) y cuatro sanciones (suspensión de un jugador
     * registrado en E1 sin consentimiento, multa a E2, una no publicable y una {@code CUMPLIDA}).
     */
    private Mundo sembrarMundo() {
        UUID temporadaOculta = UUID.randomUUID();
        UUID ct = UUID.randomUUID();
        UUID ctOculta = UUID.randomUUID();
        UUID club = UUID.randomUUID();
        UUID cancha = UUID.randomUUID();
        UUID fecha = UUID.randomUUID();
        UUID j2 = UUID.randomUUID();
        UUID persona = UUID.randomUUID();
        UUID articulo = UUID.randomUUID();
        UUID expediente = UUID.randomUUID();
        UUID resolucion = UUID.randomUUID();
        String folio = "EXP-B26-" + UUID.randomUUID().toString().substring(0, 8);
        Mundo m = new Mundo(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), folio);
        String cuerpoLargo = "palabra ".repeat(60).strip();

        String sql = """
                SET session_replication_role = replica;
                INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, fecha_fin, estado) VALUES
                  ('%1$s', '%2$s', 'B26 %1$s', DATE '2020-01-01', DATE '2020-12-31', 'CERRADA'),
                  ('%3$s', '%2$s', 'B26 oculta %3$s', DATE '2020-01-01', NULL, 'CONFIGURACION');
                INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
                  SELECT '%4$s', '%2$s', 'Categoría B26 %4$s', 'LIBRE', coalesce(max(orden), 0) + 1
                    FROM siglim.categorias WHERE liga_id = '%2$s';
                INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
                  ('%5$s', '%1$s', '%4$s', '{6,7}'), ('%6$s', '%3$s', '%4$s', '{7}');
                INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES
                  ('%7$s', '%5$s', 'A'), ('%8$s', '%6$s', 'Oculto');
                INSERT INTO siglim.clubes (id, liga_id, nombre) VALUES ('%9$s', '%2$s', 'Club B26 %9$s');
                INSERT INTO siglim.canchas (id, liga_id, nombre, ubicacion, propietario) VALUES
                  ('%10$s', '%2$s', 'Cancha B26 %10$s', 'UNIDAD_DEPORTIVA', 'LIGA');
                INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre, estado, baja_en, motivo_baja) VALUES
                  ('%11$s', '%9$s', '%7$s', 'E1', 'ACTIVO', NULL, NULL),
                  ('%12$s', '%9$s', '%7$s', 'E2', 'ACTIVO', NULL, NULL),
                  ('%13$s', '%9$s', '%7$s', 'E3', 'ACTIVO', NULL, NULL),
                  ('%14$s', '%9$s', '%7$s', 'E0 baja', 'BAJA', DATE '2020-02-01', 'Se retiró'),
                  (gen_random_uuid(), '%9$s', '%8$s', 'E oculto', 'ACTIVO', NULL, NULL);
                INSERT INTO siglim.fechas_programacion (id, temporada_id, numero, dias) VALUES
                  ('%15$s', '%1$s', 1, '{2020-03-08,2020-03-07}');
                INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion, fecha_id) VALUES
                  ('%16$s', '%7$s', 1, 'PUBLICADO', '%15$s'),
                  ('%17$s', '%7$s', 2, 'BORRADOR', NULL),
                  ('%18$s', '%7$s', 3, 'PUBLICADO', NULL);
                INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado) VALUES
                  ('%19$s', '%16$s', '%11$s', '%12$s', '%10$s', TIMESTAMPTZ '2020-03-07 10:00-06',
                   TIMESTAMPTZ '2020-03-07 12:00-06', 'FINALIZADO'),
                  ('%20$s', '%16$s', '%12$s', '%11$s', '%10$s', TIMESTAMPTZ '2020-03-07 08:00-06',
                   TIMESTAMPTZ '2020-03-07 09:30-06', 'CANCELADO'),
                  ('%21$s', '%17$s', '%11$s', '%13$s', '%10$s', TIMESTAMPTZ '2020-03-14 10:00-06',
                   TIMESTAMPTZ '2020-03-14 12:00-06', 'PROGRAMADO');
                INSERT INTO siglim.resultados (partido_id, version, goles_local, goles_visitante, por_default, vigente,
                                               origen, resolucion_id, motivo)
                  VALUES ('%19$s', 1, 3, 1, false, true, 'RESOLUCION', gen_random_uuid(), 'prueba');
                INSERT INTO siglim.emparejamientos (id, grupo_id, vuelta, numero_fecha, equipo_local_id) VALUES
                  ('%22$s', '%7$s', 1, 1, '%13$s');
                """.formatted(m.temporada(), LIGA, temporadaOculta, m.categoria(), ct, ctOculta, m.grupo(),
                m.grupoOculto(), club, cancha, m.e1(), m.e2(), m.e3(), m.baja(), fecha, m.j1(), j2, m.j3(),
                m.jugado(), m.cancelado(), m.borrador(), m.descanso());
        sql += """
                INSERT INTO siglim.comunicados (id, liga_id, titulo, cuerpo, estado_publicacion, redactado_por,
                                                publicado_en) VALUES
                  ('%1$s', '%5$s', 'Viejo', 'Comunicado corto.', 'PUBLICADO', gen_random_uuid(),
                   TIMESTAMPTZ '2999-01-01 10:00-06'),
                  ('%2$s', '%5$s', 'Nuevo', '%6$s', 'PUBLICADO', gen_random_uuid(), TIMESTAMPTZ '2999-01-02 10:00-06'),
                  ('%3$s', '%5$s', 'Borrador', 'No publicado.', 'BORRADOR', gen_random_uuid(), NULL),
                  ('%4$s', '%5$s', 'Revisión', 'En revisión.', 'REVISION', gen_random_uuid(),
                   TIMESTAMPTZ '2999-01-03 10:00-06'),
                  ('%7$s', '%5$s', 'Sin fecha', 'Publicado sin fecha.', 'PUBLICADO', gen_random_uuid(), NULL);
                """.formatted(m.comunicadoViejo(), m.comunicadoNuevo(), m.comunicadoBorrador(),
                m.comunicadoRevision(), LIGA, cuerpoLargo, COMUNICADO_SIN_FECHA);
        sql += """
                INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, fecha_nacimiento, correo)
                  VALUES ('%1$s', '%2$s', '%3$s', '%4$s', DATE '1988-02-02', 'sancionado@portal.mx');
                INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, estado)
                  VALUES ('%1$s', '%5$s', '%6$s', 'ACTIVO');
                INSERT INTO siglim.articulos (id, liga_id, numero, descripcion, tipo_sancion, sujeto, partidos_suspension)
                  VALUES ('%7$s', '%8$s', 'B26-' || left('%7$s', 8), 'Conducta antideportiva B26', 'SUSPENSION_PARTIDOS', 'JUGADOR', 3);
                INSERT INTO siglim.expedientes (id, liga_id, temporada_id, folio, origen, estado)
                  VALUES ('%9$s', '%8$s', '%6$s', '%10$s', 'MANUAL', 'RESUELTO');
                INSERT INTO siglim.resoluciones (id, expediente_id, articulo_id, fundamentos, resuelta_por)
                  VALUES ('%11$s', '%9$s', '%7$s', 'Fundamentos de prueba', gen_random_uuid());
                INSERT INTO siglim.sanciones (id, resolucion_id, tipo, sujeto, efecto, persona_id, equipo_id, temporada_id,
                                              partidos, partidos_cumplidos, monto, vigente_desde, estado, publicable,
                                              publicada_en) VALUES
                  ('%12$s', '%11$s', 'SUSPENSION_PARTIDOS', 'JUGADOR', 'HACIA_ADELANTE', '%1$s', NULL, '%6$s', 3, 1, NULL,
                   DATE '2020-03-10', 'VIGENTE', true, now()),
                  ('%13$s', '%11$s', 'MULTA', 'EQUIPO', 'HACIA_ADELANTE', NULL, '%14$s', '%6$s', NULL, 0, %15$s,
                   DATE '2020-03-09', 'VIGENTE', true, now()),
                  ('%16$s', '%11$s', 'SUSPENSION_PARTIDOS', 'EQUIPO', 'HACIA_ADELANTE', NULL, '%5$s', '%6$s', 1, 0, NULL,
                   DATE '2020-03-11', 'VIGENTE', false, NULL),
                  ('%17$s', '%11$s', 'SUSPENSION_PARTIDOS', 'EQUIPO', 'HACIA_ADELANTE', NULL, '%18$s', '%6$s', 1, 1, NULL,
                   DATE '2020-03-12', 'CUMPLIDA', true, now());
                SET session_replication_role = origin;
                """.formatted(persona, CURP, NOMBRE, APELLIDO, m.e1(), m.temporada(), articulo, LIGA, expediente, folio,
                resolucion, m.sancionJugador(), m.multa(), m.e2(), MONTO, m.noPublicable(), m.cumplida(), m.e3());
        psql("-c", sql);
        return m;
    }
}
