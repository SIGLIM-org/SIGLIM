import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { clavesTabla } from '@/features/partidos/tabla/api'
import type {
  CorregirResultadoPeticion,
  PartidoDetalle,
  TransicionPartidoPeticion,
  VersionResultado,
} from '@/features/partidos/tipos'
import { clavesProgramacion } from '@/features/programacion/api'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesPartidos = {
  detalle: (id: string) => ['partidos', 'detalle', id] as const,
  resultados: (id: string) => ['partidos', 'resultados', id] as const,
}

/** `GET /partidos/{id}`: estado, árbitros, cédula, historial y acciones permitidas (UI-010). */
export function usePartido(id: string) {
  return useQuery({
    queryKey: clavesPartidos.detalle(id),
    queryFn: () => api.get<PartidoDetalle>(`partidos/${encodeURIComponent(id)}`),
    enabled: Boolean(id),
  })
}

/**
 * `POST /partidos/{id}/transiciones` (RF-043, RN-021). La respuesta ya es el detalle actualizado,
 * así que se guarda tal cual; la jornada del partido se invalida porque su lista muestra el estado.
 */
export function useTransicionarPartido(id: string) {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: (peticion: TransicionPartidoPeticion) =>
      api.post<PartidoDetalle>(`partidos/${encodeURIComponent(id)}/transiciones`, peticion),
    onSuccess: (partido) => {
      cliente.setQueryData(clavesPartidos.detalle(id), partido)
      void cliente.invalidateQueries({ queryKey: clavesProgramacion.jornada(partido.jornada.id) })
    },
  })
}

/**
 * `GET /partidos/{id}/resultados` (RF-052): versiones del resultado oficial, de la más reciente a la
 * más antigua. `enabled` permite no pedirlas mientras el detalle muestra otra pestaña.
 */
export function useResultadosPartido(id: string, enabled = true) {
  return useQuery({
    queryKey: clavesPartidos.resultados(id),
    queryFn: () => api.get<VersionResultado[]>(`partidos/${encodeURIComponent(id)}/resultados`),
    enabled: enabled && Boolean(id),
    retry: reintentarConsulta,
  })
}

/**
 * `POST /partidos/{id}/resultados` (RF-052, VAL-010): corrige el resultado por resolución. La
 * respuesta ya trae las versiones; la tabla del grupo se vuelve a pedir porque cuenta la vigente
 * (RN-022).
 */
export function useCorregirResultado(partido: Pick<PartidoDetalle, 'id' | 'grupo'>) {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: (peticion: CorregirResultadoPeticion) =>
      api.post<VersionResultado[]>(`partidos/${encodeURIComponent(partido.id)}/resultados`, peticion),
    onSuccess: (versiones) => {
      cliente.setQueryData(clavesPartidos.resultados(partido.id), versiones)
      void cliente.invalidateQueries({ queryKey: clavesPartidos.detalle(partido.id) })
      void cliente.invalidateQueries({ queryKey: clavesTabla.grupo(partido.grupo.id) })
    },
  })
}
