import { useQuery } from '@tanstack/react-query'
import type {
  EstadisticasJugadorPublicas,
  FiltroConsultaPortal,
  ProgramacionPublica,
  ResultadosPublicos,
  TablaPublica,
  TemporadaPublica,
} from '@/features/portal/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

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
}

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
