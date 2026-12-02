package mx.tecnm.morelia.siglim.portal;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import mx.tecnm.morelia.siglim.compartido.config.SiglimPropiedades;
import mx.tecnm.morelia.siglim.compartido.error.ErroresTecnicos;
import mx.tecnm.morelia.siglim.compartido.error.RecursoNoEncontradoException;
import mx.tecnm.morelia.siglim.compartido.error.ReglaNegocioException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consultas del portal público (M-11): la estructura de la temporada, la programación, los
 * resultados y la tabla de posiciones, solo con lo publicado y sin datos personales (RF-056,
 * VAL-014, RNF-012).
 *
 * <ul>
 *   <li><b>Sin autorización por permiso.</b> El portal es para el Usuario público, sin cuenta: no hay
 *       permiso que exigir. La protección la da la base de datos: la cadena de seguridad del portal
 *       ignora el token (DEC-246), así que la transacción corre siempre como {@code siglim_publico},
 *       que solo lee las vistas {@code v_publica_*} y {@code calcular_tabla()} (ADR-0014).</li>
 *   <li><b>Liga activa</b> ({@code SIGLIM_LIGA_ID}, ADR-0011): toda consulta filtra por ella.</li>
 *   <li><b>Rango de fechas</b> (DEC-248, DEC-249): {@code desde} y {@code hasta} son días inclusive en
 *       {@code America/Mexico_City}. Sin ninguno, la programación usa de lunes a domingo de la semana
 *       actual y los resultados los últimos 7 días (hoy incluido) <b>[PROPUESTA]</b>; con uno solo, el
 *       otro queda 6 días después o antes. {@code hasta} anterior a {@code desde} o un rango de más de
 *       31 días <b>[PROPUESTA]</b> responden {@code 400 VALIDACION} con el campo en {@code errores}.</li>
 *   <li><b>Sin {@code CANCELADO}</b> en la programación (DEC-248) <b>[PROPUESTA]</b>: «Regenerar»
 *       cancela partidos sin borrarlos (DEC-181).</li>
 *   <li><b>Tabla</b> (DEC-250): {@code 404} si el grupo no pertenece a una temporada publicada, igual
 *       que si no existe (VAL-024).</li>
 *   <li><b>Estadísticas de jugador</b> (B-17.1, DEC-273): el mismo {@code 404}; solo los jugadores con
 *       consentimiento no revocado de difusión, con nombre y primer apellido (RF-145).</li>
 * </ul>
 *
 * <p>Refs: H-19.1, RF-056, RF-082, RF-083, RF-084, RF-089, VAL-014, RNF-002, RNF-012, DEC-246 a
 * DEC-251, DEC-273, RF-145, ADR-0014
 */
@Service
@Transactional(readOnly = true)
public class PortalService {

    /** Zona de la liga: define «hoy», la semana y los límites de cada día (convenciones de API §1). */
    static final ZoneId ZONA_DE_NEGOCIO = ZoneId.of("America/Mexico_City");

    /** [PROPUESTA] DEC-248: rango máximo, en días inclusive; cubre la vista mensual. */
    static final int DIAS_MAXIMOS = 31;

    /** Días de un rango con un solo extremo y de los resultados por defecto (DEC-248, DEC-249). */
    static final int DIAS_SEMANA = 7;

    private final PortalRepository repositorio;
    private final Clock reloj;
    private final UUID ligaId;

    public PortalService(PortalRepository repositorio, Clock reloj, SiglimPropiedades propiedades) {
        this.repositorio = repositorio;
        this.reloj = reloj;
        this.ligaId = propiedades.ligaId();
    }

    /**
     * La temporada {@code ACTIVA} o, si no hay, la {@code CERRADA} más reciente, con sus categorías
     * por orden y sus grupos por nombre (DEC-247).
     *
     * @throws RecursoNoEncontradoException si la liga no tiene ninguna temporada publicada
     */
    public TemporadaPublicaDto temporada() {
        List<FilaEstructura> filas = repositorio.estructuraVigente(ligaId);
        if (filas.isEmpty()) {
            throw new RecursoNoEncontradoException("temporada publicada de la liga");
        }
        FilaEstructura primera = filas.getFirst();
        Map<UUID, List<GrupoPublicoDto>> grupos = new LinkedHashMap<>();
        Map<UUID, FilaEstructura> categorias = new LinkedHashMap<>();
        for (FilaEstructura fila : filas) {
            if (fila.categoriaId() == null) {
                continue;
            }
            categorias.putIfAbsent(fila.categoriaId(), fila);
            List<GrupoPublicoDto> deLaCategoria = grupos.computeIfAbsent(fila.categoriaId(), id -> new ArrayList<>());
            if (fila.grupoId() != null) {
                deLaCategoria.add(new GrupoPublicoDto(fila.grupoId(), fila.grupo()));
            }
        }
        List<CategoriaPublicaDto> lista = categorias.values().stream()
                .map(fila -> new CategoriaPublicaDto(fila.categoriaId(), fila.categoria(), fila.categoriaTipo(),
                        fila.categoriaOrden(), List.copyOf(grupos.get(fila.categoriaId()))))
                .toList();
        return new TemporadaPublicaDto(primera.temporadaId(), primera.temporada(), primera.temporadaEstado(),
                primera.fechaInicio(), primera.fechaFin(), primera.parametrosDemo(), lista);
    }

    /**
     * Partidos de las jornadas publicadas en el rango, sin los {@code CANCELADO} (RF-082, DEC-248).
     * Por defecto, de lunes a domingo de la semana actual.
     *
     * @param equipoId filtra al equipo como local o como visitante
     */
    public ProgramacionPublicaDto programacion(LocalDate desde, LocalDate hasta, UUID categoriaId, UUID grupoId,
            UUID equipoId) {
        LocalDate lunes = hoy().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        Rango rango = rango(desde, hasta, lunes, lunes.plusDays(DIAS_SEMANA - 1L));
        return new ProgramacionPublicaDto(rango.desde(), rango.hasta(),
                repositorio.programacion(ligaId, consulta(rango, categoriaId, grupoId, equipoId)));
    }

    /**
     * Resultados oficiales vigentes de los partidos del rango, del más reciente al más antiguo
     * (RF-083, DEC-249). Por defecto, los últimos 7 días con hoy incluido.
     */
    public ResultadosPublicosDto resultados(LocalDate desde, LocalDate hasta, UUID categoriaId, UUID grupoId,
            UUID equipoId) {
        LocalDate hoy = hoy();
        Rango rango = rango(desde, hasta, hoy.minusDays(DIAS_SEMANA - 1L), hoy);
        return new ResultadosPublicosDto(rango.desde(), rango.hasta(),
                repositorio.resultados(ligaId, consulta(rango, categoriaId, grupoId, equipoId)));
    }

    /**
     * Tabla de posiciones del grupo con {@code calcular_tabla()} (RF-084, RN-022, DEC-250).
     *
     * @throws RecursoNoEncontradoException si el grupo no existe o su temporada no está publicada
     */
    public TablaPublicaDto tabla(UUID grupoId) {
        FilaEstructura grupo = repositorio.grupoPublicado(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("grupo publicado " + grupoId));
        return new TablaPublicaDto(
                new ReferenciaPublicaDto(grupo.temporadaId(), grupo.temporada()),
                new ReferenciaPublicaDto(grupo.categoriaId(), grupo.categoria()),
                new ReferenciaPublicaDto(grupo.grupoId(), grupo.grupo()),
                grupo.parametrosDemo(),
                repositorio.tabla(grupoId));
    }

    /**
     * Estadísticas de jugador del grupo publicado, solo de quien dio consentimiento de difusión (RF-054,
     * RF-145, DEC-273).
     *
     * @throws RecursoNoEncontradoException si el grupo no existe o su temporada no está publicada
     */
    public EstadisticasJugadorPublicasDto estadisticasJugador(UUID grupoId) {
        FilaEstructura grupo = repositorio.grupoPublicado(ligaId, grupoId)
                .orElseThrow(() -> new RecursoNoEncontradoException("grupo publicado " + grupoId));
        return new EstadisticasJugadorPublicasDto(
                new ReferenciaPublicaDto(grupo.temporadaId(), grupo.temporada()),
                new ReferenciaPublicaDto(grupo.categoriaId(), grupo.categoria()),
                new ReferenciaPublicaDto(grupo.grupoId(), grupo.grupo()),
                repositorio.estadisticasJugador(ligaId, grupoId));
    }

    // ── Rango de fechas ─────────────────────────────────────────────────────────────────────

    /** Días inclusive ya validados. */
    record Rango(LocalDate desde, LocalDate hasta) {
    }

    /**
     * Completa y valida el rango (DEC-248): sin extremos usa el predeterminado; con uno solo, el otro
     * queda a 6 días; {@code hasta} no puede ser anterior a {@code desde} ni el rango pasar de
     * {@value #DIAS_MAXIMOS} días.
     */
    static Rango rango(LocalDate desde, LocalDate hasta, LocalDate desdePredeterminado,
            LocalDate hastaPredeterminado) {
        LocalDate inicio = desde;
        LocalDate fin = hasta;
        if (inicio == null && fin == null) {
            inicio = desdePredeterminado;
            fin = hastaPredeterminado;
        } else if (fin == null) {
            fin = inicio.plusDays(DIAS_SEMANA - 1L);
        } else if (inicio == null) {
            inicio = fin.minusDays(DIAS_SEMANA - 1L);
        }
        if (fin.isBefore(inicio)) {
            throw invalida("hasta", "La fecha final no puede ser anterior a la inicial.");
        }
        if (ChronoUnit.DAYS.between(inicio, fin) + 1 > DIAS_MAXIMOS) {
            throw invalida("hasta", "Consulta un rango de " + DIAS_MAXIMOS + " días como máximo.");
        }
        return new Rango(inicio, fin);
    }

    /** El rango como instantes: desde las 00:00 de {@code desde} hasta las 00:00 del día siguiente a {@code hasta}. */
    private static ConsultaPortal consulta(Rango rango, UUID categoriaId, UUID grupoId, UUID equipoId) {
        OffsetDateTime desde = rango.desde().atStartOfDay(ZONA_DE_NEGOCIO).toOffsetDateTime();
        OffsetDateTime hasta = rango.hasta().plusDays(1).atStartOfDay(ZONA_DE_NEGOCIO).toOffsetDateTime();
        return new ConsultaPortal(desde, hasta, categoriaId, grupoId, equipoId);
    }

    private LocalDate hoy() {
        return LocalDate.now(reloj.withZone(ZONA_DE_NEGOCIO));
    }

    private static ReglaNegocioException invalida(String campo, String mensaje) {
        return ReglaNegocioException.invalida(ErroresTecnicos.VALIDACION, mensaje)
                .con("errores", List.of(Map.of("campo", campo, "mensaje", mensaje)));
    }
}
