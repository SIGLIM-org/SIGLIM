package mx.tecnm.morelia.siglim.reportes;

import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion;
import mx.tecnm.morelia.siglim.seguridad.Autorizacion.AlcanceAutorizacion;
import mx.tecnm.morelia.siglim.seguridad.ObjetivoAutorizacion;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reportes REP-001 a REP-014 con sus filtros y su exportación (B-28.1, RF-091, RF-092).
 *
 * <p><b>Orden de validación</b> de {@code GET /reportes/{rep}} (DEC-222, DEC-223):
 * <ol>
 *   <li>{@code 404} si {@code rep} no es un reporte del catálogo.</li>
 *   <li>{@code 403 VAL-015} sin {@code reportes.reporte:CONSULTAR} (vista) o
 *       {@code reportes.reporte:EXPORTAR} (PDF o Excel) en ningún ámbito. REP-010 exige además
 *       {@code auditoria.registro:CONSULTAR} con ámbito {@code LIGA}.</li>
 *   <li>{@code 400 VALIDACION} por un filtro que el reporte no acepta, un identificador o fecha mal
 *       formados, un valor fuera de su lista, {@code desde} posterior a {@code hasta} o una paginación
 *       fuera de rango (página desde 0, de 1 a 100 filas).</li>
 *   <li>{@code 422 VALIDACION} [PROPUESTA] (DEC-224) si la exportación pasa de {@value #MAXIMO_EXPORTACION}
 *       filas: hay que acotar los filtros (RNF-016).</li>
 * </ol>
 *
 * <p>El ámbito viene de {@link Autorizacion#alcance} del permiso usado y va en el {@code WHERE} y en el
 * total ({@link ReporteRepository}). Un usuario con solo ámbito propio no obtiene filas.
 *
 * <p>Refs: B-28.1, RF-091, RF-092, RNF-012, RNF-016, VAL-015, DEC-222, DEC-223, DEC-224, ADR-0007
 */
@Service
public class ReporteService {

    static final String CONSULTAR = "reportes.reporte:CONSULTAR";
    static final String EXPORTAR = "reportes.reporte:EXPORTAR";
    static final String CONSULTAR_AUDITORIA = "auditoria.registro:CONSULTAR";
    /** [PROPUESTA] Filas por página de la vista. */
    static final int TAMANO_MAXIMO = 100;
    /** [PROPUESTA] Filas máximas de una exportación (RNF-016: un reporte en menos de 10 s). */
    static final int MAXIMO_EXPORTACION = 10_000;
    private static final int TEXTO_MAXIMO = 60;
    private static final ZoneId ZONA = ZoneId.of("America/Mexico_City");

    private final ReporteRepository reportes;
    private final Autorizacion autorizacion;
    private final Clock reloj;
    private final UUID ligaId;

    ReporteService(ReporteRepository reportes, Autorizacion autorizacion, Clock reloj, SiglimPropiedades propiedades) {
        this.reportes = reportes;
        this.autorizacion = autorizacion;
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * Una página del reporte para la vista (RF-091). El orden de validación está en la descripción de
     * la clase.
     *
     * @param parametros parámetros de la URL: los filtros del reporte, {@code pagina} y {@code tamano}
     */
    @Transactional(readOnly = true)
    public ReporteDto consultar(String ruta, Map<String, String> parametros) {
        Reporte reporte = reporte(ruta);
        AlcanceAutorizacion alcance = alcance(reporte, CONSULTAR);
        Map<String, String> filtros = new LinkedHashMap<>(parametros);
        int pagina = entero(filtros.remove("pagina"), 0, "pagina");
        int tamano = entero(filtros.remove("tamano"), 20, "tamano");
        if (pagina < 0 || tamano < 1 || tamano > TAMANO_MAXIMO) {
            throw invalida("La página empieza en 0 y el tamaño va de 1 a " + TAMANO_MAXIMO + " filas.");
        }
        Map<String, Object> valores = validar(reporte, filtros);
        List<Map<String, Object>> filas = reportes.listar(reporte, ligaId, valores, alcance, tamano,
                (long) pagina * tamano);
        return dto(reporte, filtros, filas, reportes.contar(reporte, ligaId, valores, alcance), pagina, tamano);
    }

    /**
     * Todas las filas del reporte para exportarlo a PDF o Excel (RF-092), hasta
     * {@value #MAXIMO_EXPORTACION}.
     *
     * @param parametros parámetros de la URL; {@code pagina} y {@code tamano} se ignoran
     */
    @Transactional(readOnly = true)
    public ReporteDto exportar(String ruta, Map<String, String> parametros) {
        Reporte reporte = reporte(ruta);
        AlcanceAutorizacion alcance = alcance(reporte, EXPORTAR);
        Map<String, String> filtros = new LinkedHashMap<>(parametros);
        filtros.remove("pagina");
        filtros.remove("tamano");
        Map<String, Object> valores = validar(reporte, filtros);
        List<Map<String, Object>> filas = reportes.listar(reporte, ligaId, valores, alcance,
                MAXIMO_EXPORTACION + 1, 0);
        if (filas.size() > MAXIMO_EXPORTACION) {
            throw ReglaNegocioException.noProcesable(ErroresTecnicos.VALIDACION,
                    "El reporte pasa de " + MAXIMO_EXPORTACION + " filas; acota los filtros para exportarlo.");
        }
        return dto(reporte, filtros, filas, filas.size(), 0, filas.size());
    }

    private static Reporte reporte(String ruta) {
        return Reporte.deRuta(ruta).orElseThrow(() -> new RecursoNoEncontradoException("Reporte " + ruta));
    }

    /** DEC-223: REP-010 exige además ver la auditoría de toda la liga. */
    private AlcanceAutorizacion alcance(Reporte reporte, String permiso) {
        AlcanceAutorizacion alcance = autorizacion.alcance(permiso);
        if (reporte == Reporte.AUDITORIA) {
            autorizacion.exigir(CONSULTAR_AUDITORIA, ObjetivoAutorizacion.deLiga());
        }
        return alcance;
    }

    /** Convierte cada filtro a su tipo; los que no llegan quedan en {@code null} (no filtran). */
    private static Map<String, Object> validar(Reporte reporte, Map<String, String> filtros) {
        for (String nombre : filtros.keySet()) {
            if (!reporte.filtros().containsKey(nombre)) {
                throw invalida("El reporte " + reporte.codigo() + " no acepta el filtro «" + nombre
                        + "». Acepta: " + String.join(", ", reporte.filtros().keySet()) + ".");
            }
        }
        Map<String, Object> valores = new LinkedHashMap<>();
        reporte.filtros().forEach((nombre, filtro) -> {
            String texto = filtros.get(nombre);
            valores.put(nombre, texto == null || texto.isBlank() ? null : convertir(nombre, filtro, texto.strip()));
        });
        if (valores.get("desde") instanceof LocalDate desde && valores.get("hasta") instanceof LocalDate hasta
                && desde.isAfter(hasta)) {
            throw invalida("«desde» no puede ser posterior a «hasta».");
        }
        return valores;
    }

    private static Object convertir(String nombre, Reporte.Filtro filtro, String texto) {
        try {
            return switch (filtro.tipo()) {
                case "ID" -> UUID.fromString(texto);
                case "FECHA" -> LocalDate.parse(texto);
                case "VALOR" -> {
                    if (!filtro.valores().contains(texto)) {
                        throw invalida("«" + nombre + "» acepta: " + String.join(", ",
                                filtro.valores().stream().sorted().toList()) + ".");
                    }
                    yield texto;
                }
                default -> {
                    if (texto.length() > TEXTO_MAXIMO) {
                        throw invalida("«" + nombre + "» admite hasta " + TEXTO_MAXIMO + " caracteres.");
                    }
                    yield texto;
                }
            };
        } catch (IllegalArgumentException | DateTimeParseException e) {
            throw invalida("«" + nombre + "» no tiene un formato válido"
                    + ("FECHA".equals(filtro.tipo()) ? " (AAAA-MM-DD)." : "."));
        }
    }

    private static int entero(String texto, int porDefecto, String nombre) {
        if (texto == null || texto.isBlank()) {
            return porDefecto;
        }
        try {
            return Integer.parseInt(texto.strip());
        } catch (NumberFormatException e) {
            throw invalida("«" + nombre + "» debe ser un número entero.");
        }
    }

    private ReporteDto dto(Reporte reporte, Map<String, String> filtros, List<Map<String, Object>> filas,
            long total, int pagina, int tamano) {
        return new ReporteDto(reporte.codigo(), reporte.titulo(), filtros,
                reporte.columnas().stream().map(c -> new ReporteDto.ColumnaDto(c.clave(), c.titulo())).toList(),
                filas, total, pagina, tamano, OffsetDateTime.now(reloj).atZoneSameInstant(ZONA).toOffsetDateTime());
    }

    private static ReglaNegocioException invalida(String mensaje) {
        return ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, mensaje);
    }
}
