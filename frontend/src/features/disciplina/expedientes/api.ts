import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type {
  Expediente,
  ExpedienteResumen,
  FiltroExpedientes,
  ResolverExpedientePeticion,
} from '@/features/disciplina/expedientes/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

export const clavesExpedientes = {
  /** Prefijo de todas las páginas de `GET /expedientes`. */
  listas: ['disciplina', 'expedientes'] as const,
  lista: (filtro: FiltroExpedientes) => ['disciplina', 'expedientes', filtro] as const,
  detalle: (id: string) => ['disciplina', 'expediente', id] as const,
}

/** `GET /expedientes` (F-30): página del ámbito de la sesión; un 4xx no se reintenta. */
export function useExpedientes(filtro: FiltroExpedientes) {
  return useQuery({
    queryKey: clavesExpedientes.lista(filtro),
    queryFn: () => {
      const parametros = new URLSearchParams()
      for (const [clave, valor] of Object.entries(filtro)) {
        if (valor !== undefined) {
          parametros.set(clave, String(valor))
        }
      }
      return api.get<Pagina<ExpedienteResumen>>(`expedientes?${parametros.toString()}`)
    },
    retry: reintentarConsulta,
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
