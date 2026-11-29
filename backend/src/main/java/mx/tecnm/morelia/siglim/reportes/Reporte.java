package mx.tecnm.morelia.siglim.reportes;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Catálogo de reportes del ERS §3.2.16 (REP-001 a REP-014, RF-091). REP-011 «Exportación PDF/Excel»
 * no es un reporte: es la exportación de cualquiera de estos (RF-092, DEC-222).
 *
 * <p>Cada reporte fija su ruta en {@code GET /reportes/{ruta}}, sus columnas en el orden en que se
 * muestran y exportan, y los filtros del ERS que acepta, con su tipo. Un filtro que no está aquí
 * responde {@code 400 VALIDACION}.
 *
 * <p>Refs: B-28.1, RF-091, RF-092, DEC-222
 */
enum Reporte {

    PROGRAMACION("programacion", "REP-001", "Programación",
            columnas("inicio", "Fecha y hora", "categoria", "Categoría", "grupo", "Grupo", "jornada", "Jornada",
                    "local", "Local", "visitante", "Visitante", "cancha", "Cancha", "estado", "Estado"),
            filtros("desde", Filtro.FECHA, "hasta", Filtro.FECHA, "categoriaId", Filtro.ID, "canchaId", Filtro.ID)),
    RESULTADOS("resultados", "REP-002", "Resultados",
            columnas("jornada", "Jornada", "inicio", "Fecha y hora", "categoria", "Categoría", "grupo", "Grupo",
                    "local", "Local", "golesLocal", "Goles local", "golesVisitante", "Goles visitante",
                    "visitante", "Visitante", "penales", "Penales", "origen", "Origen", "porDefault", "Por default"),
            filtros("temporadaId", Filtro.ID, "categoriaId", Filtro.ID, "grupoId", Filtro.ID, "jornadaId", Filtro.ID)),
    TABLA("tabla", "REP-003", "Tabla de posiciones",
            columnas("temporada", "Temporada", "categoria", "Categoría", "grupo", "Grupo", "posicion", "Pos.",
                    "equipo", "Equipo", "pj", "PJ", "pg", "PG", "pe", "PE", "pp", "PP", "gf", "GF", "gc", "GC",
                    "dg", "DG", "puntos", "Pts."),
            filtros("temporadaId", Filtro.ID, "categoriaId", Filtro.ID, "grupoId", Filtro.ID)),
    CASTIGADOS("castigados", "REP-004", "Castigados",
            columnas("jugador", "Jugador", "club", "Club", "equipo", "Equipo", "categoria", "Categoría",
                    "tipo", "Sanción", "partidos", "Partidos", "partidosCumplidos", "Cumplidos",
                    "vigenteDesde", "Desde", "vigenteHasta", "Hasta", "articulo", "Artículo"),
            filtros("vigenteEn", Filtro.FECHA, "categoriaId", Filtro.ID, "clubId", Filtro.ID)),
    SANCIONES("sanciones", "REP-005", "Sanciones",
            columnas("folio", "Expediente", "sujeto", "Sujeto", "nombre", "Nombre", "club", "Club",
                    "tipo", "Sanción", "estado", "Estado", "vigenteDesde", "Desde", "vigenteHasta", "Hasta",
                    "articulo", "Artículo"),
            filtros("estado", Filtro.texto("VIGENTE", "CUMPLIDA", "REVOCADA"), "vigenteEn", Filtro.FECHA,
                    "articuloId", Filtro.ID)),
    CEDULAS("cedulas", "REP-006", "Cédulas",
            columnas("inicio", "Fecha y hora", "partido", "Partido", "categoria", "Categoría", "estado", "Estado",
                    "arbitroCentral", "Árbitro central", "enviadaEn", "Enviada", "plazoVenceEn", "Plazo",
                    "plazoVencido", "Plazo vencido", "aprobadaEn", "Aprobada"),
            filtros("partidoId", Filtro.ID, "arbitroId", Filtro.ID, "desde", Filtro.FECHA, "hasta", Filtro.FECHA,
                    "estado", Filtro.texto("EN_CAPTURA", "PENDIENTE_VALIDACION", "DEVUELTA", "APROBADA"))),
    HISTORIAL("historial", "REP-007", "Historial de equipo o jugador",
            columnas("fecha", "Fecha", "sujeto", "Sujeto", "nombre", "Nombre", "equipo", "Equipo", "club", "Club",
                    "cambio", "Cambio", "motivo", "Motivo"),
            filtros("temporadaId", Filtro.ID, "clubId", Filtro.ID)),
    ASCENSOS("ascensos", "REP-008", "Ascensos y descensos propuestos",
            columnas("temporada", "Temporada", "equipo", "Equipo", "club", "Club", "tipo", "Movimiento",
                    "categoriaOrigen", "Categoría actual", "categoriaDestino", "Categoría destino",
                    "posicionFinal", "Posición final", "excluido", "Excluido", "estadoPropuesta", "Propuesta"),
            filtros("temporadaId", Filtro.ID)),
    USO_CANCHAS("uso-canchas", "REP-009", "Uso de canchas",
            columnas("cancha", "Cancha", "dia", "Día", "partidos", "Partidos", "minutosOcupados", "Minutos ocupados",
                    "primerInicio", "Primer inicio", "ultimoFin", "Último fin"),
            filtros("desde", Filtro.FECHA, "hasta", Filtro.FECHA, "canchaId", Filtro.ID)),
    AUDITORIA("auditoria", "REP-010", "Auditoría",
            columnas("fecha", "Fecha", "usuario", "Usuario", "modulo", "Módulo", "accion", "Operación",
                    "entidad", "Entidad", "entidadId", "Registro", "motivo", "Motivo"),
            filtros("perfilId", Filtro.ID, "accion", Filtro.TEXTO_LIBRE, "modulo", Filtro.TEXTO_LIBRE,
                    "desde", Filtro.FECHA, "hasta", Filtro.FECHA)),
    ADEUDOS("adeudos", "REP-012", "Adeudos y pagos",
            columnas("club", "Club", "equipo", "Equipo", "tipo", "Tipo", "concepto", "Concepto", "monto", "Monto",
                    "periodoInicio", "Periodo", "fechaLimite", "Fecha límite", "estado", "Estado",
                    "pagadoEn", "Pagado", "medio", "Medio"),
            filtros("clubId", Filtro.ID, "equipoId", Filtro.ID,
                    "estado", Filtro.texto("PENDIENTE", "PAGADO", "RECHAZADO", "VENCIDO"),
                    "desde", Filtro.FECHA, "hasta", Filtro.FECHA)),
    ARBITROS("arbitros", "REP-013", "Árbitros y designaciones",
            columnas("arbitro", "Árbitro", "clubArbitro", "Club del árbitro", "inicio", "Fecha y hora",
                    "partido", "Partido", "cancha", "Cancha", "funcion", "Función", "automatica", "Automática"),
            filtros("arbitroId", Filtro.ID, "clubId", Filtro.ID, "desde", Filtro.FECHA, "hasta", Filtro.FECHA)),
    AFILIACIONES("afiliaciones", "REP-014", "Afiliaciones de la temporada",
            columnas("temporada", "Temporada", "club", "Club", "folio", "Folio", "estado", "Estado",
                    "categorias", "Categorías", "capturadaEn", "Capturada", "resueltaEn", "Resuelta"),
            filtros("temporadaId", Filtro.ID, "estado", Filtro.texto("SOLICITADA", "APROBADA", "RECHAZADA"),
                    "categoriaId", Filtro.ID));

    private final String ruta;
    private final String codigo;
    private final String titulo;
    private final List<Columna> columnas;
    private final Map<String, Filtro> filtros;

    Reporte(String ruta, String codigo, String titulo, List<Columna> columnas, Map<String, Filtro> filtros) {
        this.ruta = ruta;
        this.codigo = codigo;
        this.titulo = titulo;
        this.columnas = columnas;
        this.filtros = filtros;
    }

    /** El reporte de una ruta, o vacío si no existe (404). */
    static Optional<Reporte> deRuta(String ruta) {
        return Arrays.stream(values()).filter(reporte -> reporte.ruta.equals(ruta)).findFirst();
    }

    String ruta() {
        return ruta;
    }

    String codigo() {
        return codigo;
    }

    String titulo() {
        return titulo;
    }

    List<Columna> columnas() {
        return columnas;
    }

    /** Filtros que acepta, en el orden del ERS. */
    Map<String, Filtro> filtros() {
        return filtros;
    }

    private static List<Columna> columnas(String... clavesYTitulos) {
        Columna[] columnas = new Columna[clavesYTitulos.length / 2];
        for (int i = 0; i < columnas.length; i++) {
            columnas[i] = new Columna(clavesYTitulos[2 * i], clavesYTitulos[2 * i + 1]);
        }
        return List.of(columnas);
    }

    private static Map<String, Filtro> filtros(Object... nombresYTipos) {
        Map<String, Filtro> filtros = new LinkedHashMap<>();
        for (int i = 0; i < nombresYTipos.length; i += 2) {
            filtros.put((String) nombresYTipos[i], (Filtro) nombresYTipos[i + 1]);
        }
        return Collections.unmodifiableMap(filtros);
    }

    /** Columna del reporte: la clave de cada fila y el encabezado que se muestra y exporta. */
    record Columna(String clave, String titulo) {
    }

    /**
     * Tipo de un filtro: identificador, fecha ({@code AAAA-MM-DD}, día de la zona de la liga), un valor
     * de una lista cerrada o texto libre (exacto, hasta 60 caracteres).
     */
    record Filtro(String tipo, Set<String> valores) {

        static final Filtro ID = new Filtro("ID", Set.of());
        static final Filtro FECHA = new Filtro("FECHA", Set.of());
        static final Filtro TEXTO_LIBRE = new Filtro("TEXTO", Set.of());

        static Filtro texto(String... valores) {
            return new Filtro("VALOR", Set.of(valores));
        }
    }
}
