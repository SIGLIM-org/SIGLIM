import { useQuery } from '@tanstack/react-query'
import type {
  CalendarioPublico,
  ComunicadoPublico,
  ComunicadoResumen,
  EquipoPublico,
  EstadisticasJugadorPublicas,
  FiltroConsultaPortal,
  ProgramacionPublica,
  ResultadosPublicos,
  SancionPublica,
  TablaPublica,
  TemporadaPublica,
} from '@/features/portal/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

/**
 * Vigencia de las consultas del portal: la misma que `Cache-Control: max-age=60` (DEC-251). Consultar
 * más seguido no aporta porque el portal no es en tiempo real (D-09, DEC-252).
 */
const VIGENCIA_PORTAL = 60_000

/** Orden fijo de los filtros en la URL de la petición, para que la misma consulta dé la misma URL. */
const CLAVES_FILTRO = ['desde', 'hasta', 'categoriaId', 'grupoId', 'equipoId'] as const

/** El filtro sin valores vacíos: así dos filtros equivalentes comparten la entrada de la caché. */
function filtroLimpio(filtro: FiltroConsultaPortal): FiltroConsultaPortal {
  const limpio: FiltroConsultaPortal = {}

  for (const clave of CLAVES_FILTRO) {
    const valor = filtro[clave]
    if (valor) {
      limpio[clave] = valor
    }
  }

  return limpio
}

/** `publico/<recurso>` con los filtros que tienen valor, como `publico/programacion?desde=…`. */
export function rutaPortal(recurso: string, filtro: FiltroConsultaPortal = {}): string {
  const parametros = new URLSearchParams()
  const limpio = filtroLimpio(filtro)

  for (const clave of CLAVES_FILTRO) {
    const valor = limpio[clave]
    if (valor) {
      parametros.set(clave, valor)
    }
  }

  const consulta = parametros.toString()

  return consulta ? `publico/${recurso}?${consulta}` : `publico/${recurso}`
}

export const clavesPortal = {
  todas: ['portal'] as const,
  temporada: ['portal', 'temporada'] as const,
  programacion: (filtro: FiltroConsultaPortal) =>
    ['portal', 'programacion', filtroLimpio(filtro)] as const,
  resultados: (filtro: FiltroConsultaPortal) =>
    ['portal', 'resultados', filtroLimpio(filtro)] as const,
  tabla: (grupoId: string) => ['portal', 'tabla', grupoId] as const,
  estadisticasJugador: (grupoId: string) => ['portal', 'estadisticas-jugador', grupoId] as const,
  calendario: (grupoId: string) => ['portal', 'calendario', grupoId] as const,
  comunicados: (pagina: number) => ['portal', 'comunicados', pagina] as const,
  comunicado: (id: string) => ['portal', 'comunicado', id] as const,
  sanciones: (filtro: FiltroSancionesPublicas) =>
    ['portal', 'sanciones', filtroLimpio(filtro)] as const,
  equipos: (filtro: FiltroEquiposPublicos) => ['portal', 'equipos', filtroLimpio(filtro)] as const,
}

/** Filtros de `GET /publico/sanciones` (DEC-278); `categoriaId` es la categoría del catálogo. */
export type FiltroSancionesPublicas = Pick<FiltroConsultaPortal, 'categoriaId' | 'equipoId'>

/** Filtros de `GET /publico/equipos` (DEC-279). */
export type FiltroEquiposPublicos = Pick<FiltroConsultaPortal, 'categoriaId' | 'grupoId'>

type OpcionesConsulta = { enabled?: boolean }

/**
 * Temporada publicada con sus categorías y grupos (DEC-247). Un 404 significa que no hay temporada
 * publicada (DEC-257) y no se reintenta.
 *
 * Refs: H-19.2, RF-089, DEC-247, DEC-252
 */
export function useTemporadaPublica() {
  return useQuery({
    queryKey: clavesPortal.temporada,
    queryFn: () => api.get<TemporadaPublica>('publico/temporada'),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
  })
}

/**
 * Programación publicada del rango (DEC-248). Sin `desde` ni `hasta`, el backend usa la semana actual.
 *
 * Refs: H-19.2, RF-082, RF-089, DEC-252
 */
export function useProgramacionPublica(
  filtro: FiltroConsultaPortal,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.programacion(filtro),
    queryFn: () => api.get<ProgramacionPublica>(rutaPortal('programacion', filtro)),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled,
  })
}

/**
 * Resultados oficiales del rango (DEC-249). Sin `desde` ni `hasta`, el backend usa los últimos 7 días
 * y devuelve el rango que aplicó.
 *
 * Refs: H-19.2, RF-083, RF-089, DEC-252
 */
export function useResultadosPublicos(
  filtro: FiltroConsultaPortal,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.resultados(filtro),
    queryFn: () => api.get<ResultadosPublicos>(rutaPortal('resultados', filtro)),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled,
  })
}

/**
 * Tabla de posiciones del grupo (DEC-250). Un 404 indica un grupo que no es público.
 *
 * Refs: H-19.2, RF-084, DEC-252
 */
export function useTablaPublica(grupoId: string | undefined, { enabled = true }: OpcionesConsulta = {}) {
  return useQuery({
    queryKey: clavesPortal.tabla(grupoId ?? ''),
    queryFn: () => api.get<TablaPublica>(`publico/grupos/${encodeURIComponent(grupoId ?? '')}/tabla`),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled: Boolean(grupoId) && enabled,
  })
}

/**
 * Goleo y disciplina del grupo (B-17.1, DEC-273). El backend solo incluye a los jugadores que
 * autorizaron la difusión de sus datos (RF-145): quien no la dio no aparece. Un 404 indica un grupo
 * que no es público.
 *
 * Refs: B-17.2, RF-054, RF-145, DEC-273
 */
export function useEstadisticasJugadorPublicas(
  grupoId: string | undefined,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.estadisticasJugador(grupoId ?? ''),
    queryFn: () =>
      api.get<EstadisticasJugadorPublicas>(
        `publico/grupos/${encodeURIComponent(grupoId ?? '')}/estadisticas-jugador`,
      ),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled: Boolean(grupoId) && enabled,
  })
}

/**
 * Calendario de toda la temporada del grupo, por jornada publicada (DEC-276). Un 404 indica un grupo
 * que no es público, como en la tabla.
 *
 * Refs: B-26.2, RF-085, DEC-276
 */
export function useCalendarioPublico(
  grupoId: string | undefined,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.calendario(grupoId ?? ''),
    queryFn: () =>
      api.get<CalendarioPublico>(`publico/calendario?grupoId=${encodeURIComponent(grupoId ?? '')}`),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled: Boolean(grupoId) && enabled,
  })
}

/**
 * Comunicados publicados, del más reciente al más antiguo (DEC-277). `pagina` empieza en 0, como en
 * el API; el tamaño es el de omisión del backend (10).
 *
 * Refs: B-26.2, RF-086, DEC-277
 */
export function useComunicadosPublicos(pagina: number) {
  return useQuery({
    queryKey: clavesPortal.comunicados(pagina),
    queryFn: () => api.get<Pagina<ComunicadoResumen>>(`publico/comunicados?pagina=${pagina}`),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
  })
}

/**
 * Comunicado publicado con su cuerpo completo (DEC-277). Un 404 indica que no existe o que no está
 * publicado.
 *
 * Refs: B-26.2, RF-086, DEC-277
 */
export function useComunicadoPublico(id: string | undefined, { enabled = true }: OpcionesConsulta = {}) {
  return useQuery({
    queryKey: clavesPortal.comunicado(id ?? ''),
    queryFn: () => api.get<ComunicadoPublico>(`publico/comunicados/${encodeURIComponent(id ?? '')}`),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled: Boolean(id) && enabled,
  })
}

/**
 * Sanciones vigentes y publicadas (DEC-278), por `vigenteDesde` descendente.
 *
 * Refs: B-26.2, RF-087, DEC-278
 */
export function useSancionesPublicas(
  filtro: FiltroSancionesPublicas,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.sanciones(filtro),
    queryFn: () => api.get<SancionPublica[]>(rutaPortal('sanciones', filtro)),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled,
  })
}

/**
 * Equipos de la temporada vigente o del grupo (DEC-279), en el orden de la categoría, el nombre del
 * equipo y el grupo.
 *
 * Refs: B-26.2, RF-088, DEC-279, DEC-284
 */
export function useEquiposPublicos(
  filtro: FiltroEquiposPublicos,
  { enabled = true }: OpcionesConsulta = {},
) {
  return useQuery({
    queryKey: clavesPortal.equipos(filtro),
    queryFn: () => api.get<EquipoPublico[]>(rutaPortal('equipos', filtro)),
    staleTime: VIGENCIA_PORTAL,
    retry: reintentarConsulta,
    enabled,
  })
}
