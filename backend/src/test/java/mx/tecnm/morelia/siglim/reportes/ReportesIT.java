package mx.tecnm.morelia.siglim.reportes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;
import mx.tecnm.morelia.siglim.BaseDatosPrueba;
import mx.tecnm.morelia.siglim.compartido.contexto.AutenticacionSiglim;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * B-28.1 contra PostgreSQL real: cada reporte REP-001 a REP-014 con sus filtros y el ámbito de club en
 * el {@code WHERE} y en el total.
 *
 * <p>Escenario propio por prueba (las demás *IT comparten la base): temporada del 6 de enero de 2035,
 * grupo con Halcones (club A) y Toros (club B), un partido en curso el domingo 7 a las 10:00 con su
 * cédula, resultado y árbitro central del club C; un jugador de Halcones con una suspensión vigente;
 * una propuesta de ascenso, un cobro, una afiliación y una fila de auditoría. Cada reporte se aísla con
 * sus filtros. Cuentas: Presidente (ámbito liga, ve la auditoría), Directiva del club A y del club C.
 *
 * <p>Refs: B-28.1, RF-091, RF-092, RNF-012, VAL-015, DEC-243, DEC-244, ADR-0007
 */
class ReportesIT extends BaseDatosPrueba {

    private static final UUID LIGA = UUID.fromString("a0000000-0000-4000-8000-000000000001");
    private static final String DIA = "2035-01-07";

    @Autowired
    private ReporteService reportes;

    private Escenario e;

    @BeforeEach
    void escenario() {
        e = crearEscenario();
    }

    // ── Un reporte por prueba: filtros, filas y ámbito de club ───────────────────────────────────

    @Test
    @DisplayName("REP-001: programación por fecha y cancha; la Directiva de un club ajeno no ve el partido")
    void programacion() {
        Map<String, String> filtros = Map.of("desde", DIA, "hasta", DIA, "canchaId", e.cancha().toString());
        ReporteDto reporte = como(e.presidente(), "programacion", filtros);
        assertThat(reporte.codigo()).isEqualTo("REP-001");
        assertThat(reporte.filas()).singleElement().satisfies(fila -> {
            assertThat(fila).containsEntry("local", "Halcones").containsEntry("visitante", "Toros")
                    .containsEntry("jornada", "Jornada 1").containsEntry("estado", "EN_CURSO");
            assertThat(fila.get("inicio")).isEqualTo(OffsetDateTime.parse(DIA + "T10:00:00-06:00"));
        });
        assertThat(como(e.directivaA(), "programacion", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "programacion", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-002: resultados vigentes de la temporada con goles y origen")
    void resultados() {
        Map<String, String> filtros = Map.of("temporadaId", e.temporada().toString());
        assertThat(como(e.presidente(), "resultados", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("golesLocal", 2).containsEntry("golesVisitante", 1)
                        .containsEntry("origen", "RESOLUCION").containsEntry("porDefault", false));
        assertThat(como(e.directivaA(), "resultados", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "resultados", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-003: tabla de posiciones calculada del grupo (RN-022); solo grupos con equipos del club")
    void tabla() {
        Map<String, String> filtros = Map.of("temporadaId", e.temporada().toString());
        ReporteDto reporte = como(e.presidente(), "tabla", filtros);
        assertThat(reporte.filas()).extracting(fila -> fila.get("equipo")).containsExactlyInAnyOrder("Halcones", "Toros");
        // El partido sigue EN_CURSO: la tabla solo cuenta partidos finalizados, así que todos van en 0.
        assertThat(reporte.filas()).allSatisfy(fila -> assertThat(fila).containsEntry("pj", 0).containsEntry("puntos", 0));
        assertThat(como(e.directivaA(), "tabla", filtros).totalElementos()).isEqualTo(2);
        assertThat(como(e.directivaC(), "tabla", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-004: castigados vigentes en la fecha, con su club y sin CURP (RNF-012)")
    void castigados() {
        Map<String, String> filtros = Map.of("vigenteEn", DIA, "clubId", e.clubA().toString());
        ReporteDto reporte = como(e.presidente(), "castigados", filtros);
        assertThat(reporte.filas()).singleElement().satisfies(fila -> {
            assertThat(fila).containsEntry("jugador", "Samuel Sancionado Prueba").containsEntry("equipo", "Halcones")
                    .containsEntry("tipo", "SUSPENSION_PARTIDOS").containsEntry("partidos", 2);
            assertThat(fila.values()).doesNotContain(e.curp());
        });
        assertThat(como(e.presidente(), "castigados", Map.of("vigenteEn", "2034-12-31",
                "clubId", e.clubA().toString())).totalElementos()).as("antes de su vigencia").isZero();
        assertThat(como(e.directivaA(), "castigados", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "castigados", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-005: sanciones por estado y artículo, con el folio del expediente")
    void sanciones() {
        Map<String, String> filtros = Map.of("articuloId", e.articulo().toString(), "estado", "VIGENTE");
        assertThat(como(e.presidente(), "sanciones", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("folio", e.folio()).containsEntry("sujeto", "JUGADOR")
                        .containsEntry("club", "Club Halcones " + e.sufijo()));
        assertThat(como(e.presidente(), "sanciones", Map.of("articuloId", e.articulo().toString(),
                "estado", "CUMPLIDA")).totalElementos()).isZero();
        assertThat(como(e.directivaA(), "sanciones", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "sanciones", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-006: cédulas por fecha y árbitro, con el central vigente")
    void cedulas() {
        Map<String, String> filtros = Map.of("desde", DIA, "hasta", DIA, "arbitroId", e.arbitro().toString());
        assertThat(como(e.presidente(), "cedulas", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("partido", "Halcones vs Toros").containsEntry("estado", "EN_CAPTURA")
                        .containsEntry("arbitroCentral", "Raúl Mora Prueba"));
        assertThat(como(e.directivaA(), "cedulas", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "cedulas", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-007: historial del registro del jugador en la temporada")
    void historial() {
        Map<String, String> filtros = Map.of("temporadaId", e.temporada().toString());
        assertThat(como(e.presidente(), "historial", filtros).filas()).isNotEmpty().allSatisfy(fila ->
                assertThat(fila).containsEntry("sujeto", "JUGADOR").containsEntry("equipo", "Halcones"));
        assertThat(como(e.directivaA(), "historial", filtros).totalElementos()).isPositive();
        assertThat(como(e.directivaC(), "historial", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-008: ascensos y descensos propuestos de la temporada")
    void ascensos() {
        Map<String, String> filtros = Map.of("temporadaId", e.temporada().toString());
        assertThat(como(e.presidente(), "ascensos", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("equipo", "Halcones").containsEntry("tipo", "ASCENSO")
                        .containsEntry("estadoPropuesta", "PROPUESTA"));
        assertThat(como(e.directivaA(), "ascensos", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "ascensos", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-009: uso de la cancha por día, con partidos y minutos ocupados")
    void usoDeCanchas() {
        Map<String, String> filtros = Map.of("canchaId", e.cancha().toString());
        assertThat(como(e.presidente(), "uso-canchas", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("dia", LocalDate.parse(DIA)).containsEntry("partidos", 1L)
                        .containsEntry("minutosOcupados", 120));
        assertThat(como(e.directivaA(), "uso-canchas", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "uso-canchas", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-010 · DEC-244: la auditoría por usuario exige además auditoria.registro:CONSULTAR")
    void auditoria() {
        Map<String, String> filtros = Map.of("perfilId", e.presidente().toString(), "modulo", "M-12");
        assertThat(como(e.presidente(), "auditoria", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("accion", "PRUEBA_REPORTES").containsEntry("usuario", "Presidente H-28"));
        iniciarSesion(e.directivaA());
        assertThatThrownBy(() -> reportes.consultar("auditoria", filtros))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error(HttpStatus.FORBIDDEN, "VAL-015"));
    }

    @Test
    @DisplayName("REP-012: adeudos y pagos del club por estado")
    void adeudos() {
        Map<String, String> filtros = Map.of("clubId", e.clubA().toString(), "estado", "PENDIENTE");
        assertThat(como(e.presidente(), "adeudos", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("concepto", "Arbitraje jornada 1").containsEntry("equipo", "Halcones")
                        .containsEntry("monto", new BigDecimal("350.00")));
        assertThat(como(e.directivaA(), "adeudos", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "adeudos", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-013: designaciones del árbitro; el ámbito es el club que lo presenta")
    void arbitros() {
        Map<String, String> filtros = Map.of("arbitroId", e.arbitro().toString());
        assertThat(como(e.presidente(), "arbitros", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("arbitro", "Raúl Mora Prueba").containsEntry("funcion", "CENTRAL")
                        .containsEntry("partido", "Halcones vs Toros"));
        assertThat(como(e.directivaC(), "arbitros", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaA(), "arbitros", filtros).totalElementos()).isZero();
    }

    @Test
    @DisplayName("REP-014: afiliaciones de la temporada por estado y categoría")
    void afiliaciones() {
        Map<String, String> filtros = Map.of("temporadaId", e.temporada().toString(), "estado", "SOLICITADA",
                "categoriaId", e.categoria().toString());
        assertThat(como(e.presidente(), "afiliaciones", filtros).filas()).singleElement().satisfies(fila ->
                assertThat(fila).containsEntry("folio", e.folio()).containsEntry("categorias", "Libre H-28 " + e.sufijo()));
        assertThat(como(e.directivaA(), "afiliaciones", filtros).totalElementos()).isEqualTo(1);
        assertThat(como(e.directivaC(), "afiliaciones", filtros).totalElementos()).isZero();
    }

    // ── Exportación, filtros y errores ──────────────────────────────────────────────────────────

    @Test
    @DisplayName("RF-092: la exportación trae todas las filas del reporte con el mismo ámbito")
    void exportar() {
        Map<String, String> filtros = Map.of("desde", DIA, "hasta", DIA, "canchaId", e.cancha().toString(),
                "pagina", "3", "tamano", "1");
        iniciarSesion(e.presidente());
        ReporteDto reporte = reportes.exportar("programacion", filtros);
        assertThat(reporte.filas()).hasSize(1);
        assertThat(reporte.filtros()).doesNotContainKeys("pagina", "tamano");
        assertThat(ExportadorReportes.excel(reporte)).startsWith((byte) 'P', (byte) 'K');
        assertThat(new String(ExportadorReportes.pdf(reporte), 0, 5)).isEqualTo("%PDF-");
        iniciarSesion(e.directivaC());
        assertThat(reportes.exportar("programacion", filtros).filas()).isEmpty();
    }

    @Test
    @DisplayName("DEC-242: en Excel los decimales y los enteros quedan como celdas numéricas")
    void exportarNumeros() {
        iniciarSesion(e.presidente());
        // REP-012: la primera fila de datos (5) y «Monto», columna E (índice 4) de la tabla.
        ReporteDto adeudos = reportes.exportar("adeudos",
                Map.of("clubId", e.clubA().toString(), "estado", "PENDIENTE"));
        assertThat(adeudos.filas()).hasSize(1);
        assertThat(celda(ExportadorReportes.excel(adeudos), "E5"))
                .as("Monto (decimal)").isEqualTo(new Celda("n", "350.00"));
        // REP-003: «Pts.», columna M (índice 12), entero de la primera fila de datos.
        ReporteDto tabla = reportes.exportar("tabla", Map.of("temporadaId", e.temporada().toString()));
        assertThat(tabla.filas()).isNotEmpty();
        assertThat(celda(ExportadorReportes.excel(tabla), "M5"))
                .as("Pts. (entero)").isEqualTo(new Celda("n", "0"));
    }

    /** Tipo (`"n"`, `"s"`, `"sin t"`…) y valor crudo de una celda de la primera hoja del libro. */
    private record Celda(String tipo, String valor) {
    }

    private static Celda celda(byte[] excel, String referencia) {
        java.nio.file.Path archivo = null;
        try {
            archivo = java.nio.file.Files.createTempFile("reporte-", ".xlsx");
            java.nio.file.Files.write(archivo, excel);
            try (java.util.zip.ZipFile libro = new java.util.zip.ZipFile(archivo.toFile())) {
                java.util.zip.ZipEntry hoja = libro.getEntry("xl/worksheets/sheet1.xml");
                assertThat(hoja).as("la hoja del reporte en el libro").isNotNull();
                String xml = new String(libro.getInputStream(hoja).readAllBytes(),
                        java.nio.charset.StandardCharsets.UTF_8);
                java.util.regex.Matcher inicio = java.util.regex.Pattern
                        .compile("<c r=\"" + referencia + "\"[^>]*>")
                        .matcher(xml);
                assertThat(inicio.find()).as("la celda %s existe en la hoja", referencia).isTrue();
                String etiqueta = inicio.group();
                String contenido = xml.substring(inicio.end(), xml.indexOf("</c>", inicio.end()));
                java.util.regex.Matcher tipo = java.util.regex.Pattern.compile("t=\"([a-zA-Z]+)\"").matcher(etiqueta);
                java.util.regex.Matcher valor = java.util.regex.Pattern.compile("<v>([^<]*)</v>").matcher(contenido);
                return new Celda(tipo.find() ? tipo.group(1) : "sin t", valor.find() ? valor.group(1) : "");
            }
        } catch (java.io.IOException e) {
            throw new AssertionError("No se pudo leer el libro de Excel.", e);
        } finally {
            if (archivo != null) {
                try {
                    java.nio.file.Files.deleteIfExists(archivo);
                } catch (java.io.IOException ignorada) {
                    // El archivo temporal lo limpia el sistema.
                }
            }
        }
    }

    @Test
    @DisplayName("DEC-243: reporte desconocido 404; filtro ajeno, fecha mal formada o desde > hasta 400")
    void errores() {
        iniciarSesion(e.presidente());
        assertThatThrownBy(() -> reportes.consultar("estadisticas", Map.of()))
                .isInstanceOf(RecursoNoEncontradoException.class);
        assertThatThrownBy(() -> reportes.consultar("programacion", Map.of("clubId", e.clubA().toString())))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error(HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION));
        assertThatThrownBy(() -> reportes.consultar("programacion", Map.of("desde", "07/01/2035")))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error(HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION));
        assertThatThrownBy(() -> reportes.consultar("programacion", Map.of("desde", "2035-01-08", "hasta", DIA)))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error(HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION));
        assertThatThrownBy(() -> reportes.consultar("adeudos", Map.of("estado", "ABONADO")))
                .isInstanceOfSatisfying(ReglaNegocioException.class,
                        error(HttpStatus.BAD_REQUEST, ErroresTecnicos.VALIDACION));
    }

    @Test
    @DisplayName("VAL-015: una cuenta sin reportes.reporte:CONSULTAR recibe 403")
    void sinPermiso() {
        iniciarSesion(perfil("Programador H-28", "PROGRAMADOR", null));
        assertThatThrownBy(() -> reportes.consultar("programacion", Map.of()))
                .isInstanceOfSatisfying(ReglaNegocioException.class, error(HttpStatus.FORBIDDEN, "VAL-015"));
    }

    // ── Escenario ───────────────────────────────────────────────────────────────────────────────

    private record Escenario(String sufijo, UUID temporada, UUID categoria, UUID clubA, UUID cancha, UUID arbitro,
                             UUID articulo, String folio, String curp, UUID presidente, UUID directivaA,
                             UUID directivaC) {
    }

    private Escenario crearEscenario() {
        String sufijo = UUID.randomUUID().toString().substring(0, 8);
        UUID presidente = perfil("Presidente H-28", "PRESIDENTE", null);
        UUID temporada = uuid("INSERT INTO siglim.temporadas (liga_id, nombre, fecha_inicio) VALUES (:liga, :nombre, "
                + "DATE '2035-01-06') RETURNING id", Map.of("nombre", "Temporada H-28 " + sufijo));
        UUID parametros = uuid("INSERT INTO siglim.parametros_temporada (temporada_id, version, motivo) "
                + "VALUES (:t, 1, 'Parámetros de prueba') RETURNING id", Map.of("t", temporada));
        UUID categoria = categoria("Libre H-28 " + sufijo);
        UUID superior = categoria("Primera H-28 " + sufijo);
        UUID ct = uuid("INSERT INTO siglim.categorias_temporada (temporada_id, categoria_id) VALUES (:t, :c) RETURNING id",
                Map.of("t", temporada, "c", categoria));
        UUID grupo = uuid("INSERT INTO siglim.grupos (categoria_temporada_id, nombre) VALUES (:ct, 'A') RETURNING id",
                Map.of("ct", ct));
        UUID clubA = club("Club Halcones " + sufijo);
        UUID clubB = club("Club Toros " + sufijo);
        UUID clubC = club("Club Pumas " + sufijo);
        UUID halcones = uuid("INSERT INTO siglim.equipos (club_id, grupo_id, nombre) VALUES (:c, :g, 'Halcones') RETURNING id",
                Map.of("c", clubA, "g", grupo));
        UUID toros = uuid("INSERT INTO siglim.equipos (club_id, grupo_id, nombre) VALUES (:c, :g, 'Toros') RETURNING id",
                Map.of("c", clubB, "g", grupo));
        UUID cancha = uuid("INSERT INTO siglim.canchas (liga_id, nombre, ubicacion, propietario) VALUES (:liga, :n, "
                + "'UNIDAD_DEPORTIVA', 'LIGA') RETURNING id", Map.of("n", "Cancha H-28 " + sufijo));
        UUID jornada = uuid("INSERT INTO siglim.jornadas (grupo_id, numero) VALUES (:g, 1) RETURNING id",
                Map.of("g", grupo));
        UUID partido = uuid("""
                INSERT INTO siglim.partidos (jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio,
                                             fin_bloque, estado)
                VALUES (:j, :l, :v, :k, TIMESTAMPTZ '2035-01-07 10:00-06', TIMESTAMPTZ '2035-01-07 10:00-06', 'EN_CURSO')
                RETURNING id""", Map.of("j", jornada, "l", halcones, "v", toros, "k", cancha));

        // Disciplina: artículo, expediente y resolución; suspensión de un jugador de Halcones y resultado 2-1.
        UUID articulo = uuid("""
                INSERT INTO siglim.articulos (liga_id, numero, descripcion, tipo_sancion, sujeto, partidos_suspension)
                VALUES (:liga, :n, 'Artículo de prueba', 'SUSPENSION_PARTIDOS', 'JUGADOR', 2) RETURNING id""",
                Map.of("n", "ART-" + sufijo));
        String folio = "H28-" + sufijo;
        UUID expediente = uuid("INSERT INTO siglim.expedientes (liga_id, temporada_id, folio, origen, descripcion) "
                + "VALUES (:liga, :t, :f, 'MANUAL', 'Expediente de prueba H-28') RETURNING id",
                Map.of("t", temporada, "f", folio));
        UUID resolucion = uuid("INSERT INTO siglim.resoluciones (expediente_id, articulo_id, fundamentos, resuelta_por) "
                + "VALUES (:e, :a, 'Fundamentos de prueba', :p) RETURNING id",
                Map.of("e", expediente, "a", articulo, "p", presidente));
        String curp = "XEXS" + ThreadLocalRandom.current().nextInt(100000, 999999) + "HMNXXX"
                + ThreadLocalRandom.current().nextInt(10, 99);
        UUID jugador = persona(curp, "Samuel", "Sancionado");
        jdbc.sql("INSERT INTO siglim.registros_jugador (persona_id, equipo_id, temporada_id, estado, alta_en) "
                        + "VALUES (:p, :e, :t, 'ACTIVO', DATE '2035-01-06')")
                .param("p", jugador).param("e", halcones).param("t", temporada).update();
        jdbc.sql("""
                        INSERT INTO siglim.sanciones (resolucion_id, tipo, sujeto, efecto, persona_id, temporada_id,
                                                      partidos, vigente_desde)
                        VALUES (:r, 'SUSPENSION_PARTIDOS', 'JUGADOR', 'HACIA_ADELANTE', :p, :t, 2, DATE '2035-01-01')""")
                .param("r", resolucion).param("p", jugador).param("t", temporada).update();
        jdbc.sql("INSERT INTO siglim.resultados (partido_id, goles_local, goles_visitante, origen, resolucion_id, motivo) "
                        + "VALUES (:p, 2, 1, 'RESOLUCION', :r, 'Resultado de prueba')")
                .param("p", partido).param("r", resolucion).update();

        // Árbitro del club C designado como central, y la cédula del partido.
        UUID arbitro = uuid("INSERT INTO siglim.arbitros (persona_id, club_id, estado) VALUES (:p, :c, 'VALIDADO') RETURNING id",
                Map.of("p", persona("XEXR" + ThreadLocalRandom.current().nextInt(100000, 999999) + "HMNXXX"
                        + ThreadLocalRandom.current().nextInt(10, 99), "Raúl", "Mora"), "c", clubC));
        jdbc.sql("INSERT INTO siglim.designaciones (partido_id, arbitro_id, funcion, designado_por) "
                        + "VALUES (:p, :a, 'CENTRAL', :u)")
                .param("p", partido).param("a", arbitro).param("u", presidente).update();
        jdbc.sql("INSERT INTO siglim.cedulas (partido_id, capturista_id) VALUES (:p, :u)")
                .param("p", partido).param("u", presidente).update();

        // Ascenso propuesto, cobro, afiliación y auditoría.
        UUID propuesta = uuid("INSERT INTO siglim.propuestas_movimiento (temporada_id, parametros_id, generada_por) "
                        + "VALUES (:t, :p, :u) RETURNING id",
                Map.of("t", temporada, "p", parametros, "u", presidente));
        jdbc.sql("""
                        INSERT INTO siglim.propuesta_movimiento_detalle (propuesta_id, equipo_id, tipo, categoria_origen_id,
                                                                        categoria_destino_id, posicion_final)
                        VALUES (:pm, :e, 'ASCENSO', :o, :d, 1)""")
                .param("pm", propuesta).param("e", halcones).param("o", categoria).param("d", superior).update();
        jdbc.sql("""
                        INSERT INTO siglim.cobros (liga_id, club_id, equipo_id, tipo, concepto, monto, periodo_inicio, fecha_limite)
                        VALUES (:liga, :c, :e, 'MANUAL', 'Arbitraje jornada 1', 350.00, DATE '2035-01-07', DATE '2035-01-14')""")
                .param("liga", LIGA).param("c", clubA).param("e", halcones).update();
        UUID afiliacion = uuid("INSERT INTO siglim.afiliaciones (club_id, temporada_id, folio, colores_uniforme, capturada_por) "
                + "VALUES (:c, :t, :f, 'Rojo y negro', :u) RETURNING id",
                Map.of("c", clubA, "t", temporada, "f", folio, "u", presidente));
        jdbc.sql("INSERT INTO siglim.afiliacion_categorias (afiliacion_id, categoria_id) VALUES (:a, :c)")
                .param("a", afiliacion).param("c", categoria).update();
        jdbc.sql("INSERT INTO siglim.auditoria (liga_id, perfil_id, modulo, accion, entidad, entidad_id) "
                        + "VALUES (:liga, :p, 'M-12', 'PRUEBA_REPORTES', 'reportes', :t)")
                .param("liga", LIGA).param("p", presidente).param("t", temporada.toString()).update();

        return new Escenario(sufijo, temporada, categoria, clubA, cancha, arbitro, articulo, folio, curp, presidente,
                perfil("Directiva A H-28", "DIRECTIVA_CLUB", clubA), perfil("Directiva C H-28", "DIRECTIVA_CLUB", clubC));
    }

    private ReporteDto como(UUID perfil, String reporte, Map<String, String> filtros) {
        iniciarSesion(perfil);
        return reportes.consultar(reporte, filtros);
    }

    private UUID categoria(String nombre) {
        return uuid("""
                INSERT INTO siglim.categorias (liga_id, nombre, tipo, orden)
                SELECT :liga, :n, 'LIBRE', coalesce(max(orden), 0) + 1 FROM siglim.categorias RETURNING id""",
                Map.of("n", nombre));
    }

    private UUID club(String nombre) {
        return uuid("INSERT INTO siglim.clubes (liga_id, nombre) VALUES (:liga, :n) RETURNING id", Map.of("n", nombre));
    }

    private UUID persona(String curp, String nombre, String apellido) {
        return uuid("""
                INSERT INTO siglim.personas (curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento)
                VALUES (:curp, :n, :a, 'Prueba', DATE '1995-05-05') RETURNING id""",
                Map.of("curp", curp, "n", nombre, "a", apellido));
    }

    /** Perfil con un rol; con {@code club}, la asignación es de ámbito CLUB. */
    private UUID perfil(String nombre, String rol, UUID club) {
        UUID usuario = UUID.randomUUID();
        jdbc.sql("INSERT INTO auth.users (id, email, aud, role) VALUES (:id, :correo, 'authenticated', 'authenticated')")
                .param("id", usuario).param("correo", usuario + "@prueba.mx").update();
        UUID perfil = uuid("INSERT INTO siglim.perfiles (usuario_auth_id, nombre_mostrado, correo) VALUES (:u, :n, :c) RETURNING id",
                Map.of("u", usuario, "n", nombre, "c", usuario + "@prueba.mx"));
        jdbc.sql("""
                        INSERT INTO siglim.asignaciones_rol (perfil_id, rol_id, liga_id, ambito, club_id)
                        SELECT :p, r.id, r.liga_id, CAST(:ambito AS siglim.ambito), CAST(:club AS uuid)
                          FROM siglim.roles r WHERE r.codigo = :rol""")
                .param("p", perfil).param("ambito", club == null ? "LIGA" : "CLUB").param("club", club)
                .param("rol", rol).update();
        return perfil;
    }

    private UUID uuid(String sql, Map<String, Object> parametros) {
        var spec = jdbc.sql(sql);
        if (sql.contains(":liga")) {
            spec = spec.param("liga", LIGA);
        }
        for (Map.Entry<String, Object> parametro : parametros.entrySet()) {
            spec = spec.param(parametro.getKey(), parametro.getValue());
        }
        return spec.query(UUID.class).single();
    }

    private void iniciarSesion(UUID perfil) {
        Jwt token = Jwt.withTokenValue("token-de-prueba").header("alg", "ES256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(3600)).build();
        SecurityContextHolder.getContext().setAuthentication(new AutenticacionSiglim(token, perfil));
    }

    private static Consumer<ReglaNegocioException> error(HttpStatus estado, String codigo) {
        return excepcion -> {
            assertThat(excepcion.estado()).isEqualTo(estado);
            assertThat(excepcion.codigo()).isEqualTo(codigo);
        };
    }
}
