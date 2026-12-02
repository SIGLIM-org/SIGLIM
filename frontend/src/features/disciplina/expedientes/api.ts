import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type {
  EnlaceEvidencia,
  Evidencia,
  Expediente,
  ExpedienteResumen,
  FiltroExpedientes,
  FiltroSanciones,
  ResolverExpedientePeticion,
  Sancion,
} from '@/features/disciplina/expedientes/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

export const clavesExpedientes = {
  /** Prefijo de todas las páginas de `GET /expedientes`. */
  listas: ['disciplina', 'expedientes'] as const,
  lista: (filtro: FiltroExpedientes) => ['disciplina', 'expedientes', filtro] as const,
  detalle: (id: string) => ['disciplina', 'expediente', id] as const,
  evidencias: (id: string) => ['disciplina', 'expediente', id, 'evidencias'] as const,
}

export const clavesSanciones = {
  /** Prefijo de todas las páginas de `GET /sanciones`. */
  listas: ['disciplina', 'sanciones'] as const,
  lista: (filtro: FiltroSanciones) => ['disciplina', 'sanciones', filtro] as const,
}

/** Cadena de consulta con los filtros definidos, en el orden en que se dan. */
function aParametros(filtro: FiltroExpedientes | FiltroSanciones): string {
  const parametros = new URLSearchParams()
  for (const [clave, valor] of Object.entries(filtro)) {
    if (valor !== undefined) {
      parametros.set(clave, String(valor))
    }
  }
  return parametros.toString()
}

/** `GET /expedientes` (F-30): página del ámbito de la sesión; un 4xx no se reintenta. */
export function useExpedientes(filtro: FiltroExpedientes) {
  return useQuery({
    queryKey: clavesExpedientes.lista(filtro),
    queryFn: () => api.get<Pagina<ExpedienteResumen>>(`expedientes?${aParametros(filtro)}`),
    retry: reintentarConsulta,
  })
}

/**
 * `GET /sanciones` (B-20.2, RF-066): página del ámbito de la sesión, de la más reciente a la más antigua;
 * con `vigente=true` es la lista de castigados de todos los sujetos (DEC-288).
 */
export function useSanciones(filtro: FiltroSanciones, opciones: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: clavesSanciones.lista(filtro),
    queryFn: () => api.get<Pagina<Sancion>>(`sanciones?${aParametros(filtro)}`),
    retry: reintentarConsulta,
    ...opciones,
  })
}

/**
 * `POST /sanciones/{id}/publicacion` sin cuerpo (RF-068, DEC-288): publica y autoriza la difusión en un
 * solo paso, sin vuelta atrás. Refresca la lista de castigados y el detalle de los expedientes.
 */
export function usePublicarSancion() {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: (id: string) => api.post<Sancion>(`sanciones/${encodeURIComponent(id)}/publicacion`, {}),
    onSuccess: () => {
      void cliente.invalidateQueries({ queryKey: clavesSanciones.listas })
      void cliente.invalidateQueries({ queryKey: ['disciplina', 'expediente'] })
    },
  })
}

/** `GET /expedientes/{id}`: detalle con resoluciones y acciones; `404` fuera de ámbito (VAL-024). */
export function useExpediente(id: string) {
  return useQuery({
    queryKey: clavesExpedientes.detalle(id),
    queryFn: () => api.get<Expediente>(`expedientes/${encodeURIComponent(id)}`),
    enabled: Boolean(id),
    retry: reintentarConsulta,
  })
}

function useAlCambiarExpediente() {
  const cliente = useQueryClient()

  return (expediente: Expediente) => {
    cliente.setQueryData(clavesExpedientes.detalle(expediente.id), expediente)
    void cliente.invalidateQueries({ queryKey: clavesExpedientes.listas })
  }
}

/** `POST /expedientes/{id}/revision`: `ABIERTO → EN_REVISION` (RF-062). Sin cuerpo. */
export function useIniciarRevision(id: string) {
  const alCambiar = useAlCambiarExpediente()

  return useMutation({
    mutationFn: () => api.post<Expediente>(`expedientes/${encodeURIComponent(id)}/revision`, {}),
    onSuccess: alCambiar,
  })
}

/** `POST /expedientes/{id}/resoluciones`: `EN_REVISION → RESUELTO` con sanciones (RF-062, RF-063). */
export function useResolverExpediente(id: string) {
  const alCambiar = useAlCambiarExpediente()

  return useMutation({
    mutationFn: (peticion: ResolverExpedientePeticion) =>
      api.post<Expediente>(`expedientes/${encodeURIComponent(id)}/resoluciones`, peticion),
    onSuccess: alCambiar,
  })
}

// ── Evidencias (B-18.1, B-18.2, RF-059) ─────────────────────────────────────────────────────────

/** `GET /expedientes/{id}/evidencias`: de la más antigua a la más reciente; `404` fuera de ámbito. */
export function useEvidencias(expedienteId: string) {
  return useQuery({
    queryKey: clavesExpedientes.evidencias(expedienteId),
    queryFn: () => api.get<Evidencia[]>(`expedientes/${encodeURIComponent(expedienteId)}/evidencias`),
    enabled: Boolean(expedienteId),
    retry: reintentarConsulta,
  })
}

/** `POST /expedientes/{id}/evidencias` (`multipart/form-data`, parte `archivo`); responde `201`. */
export function useCargarEvidencia(expedienteId: string) {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: (archivo: File) => {
      const formulario = new FormData()
      formulario.append('archivo', archivo)
      return api.post<Evidencia>(`expedientes/${encodeURIComponent(expedienteId)}/evidencias`, formulario)
    },
    onSuccess: () => void cliente.invalidateQueries({ queryKey: clavesExpedientes.evidencias(expedienteId) }),
  })
}

/**
 * Enlace prefirmado de 60 s (como DEC-113). Es una mutación con `gcTime: 0` para que la URL viva solo
 * en el estado del visor: nunca entra a la caché de consultas ni a otro almacenamiento (RNF-018).
 * Cada petición se audita como `CONSULTAR_EVIDENCIA`.
 */
export function useEnlaceEvidencia(expedienteId: string) {
  return useMutation({
    mutationFn: (evidenciaId: string) =>
      api.get<EnlaceEvidencia>(
        `expedientes/${encodeURIComponent(expedienteId)}/evidencias/${encodeURIComponent(evidenciaId)}/enlace`,
      ),
    gcTime: 0,
  })
}
