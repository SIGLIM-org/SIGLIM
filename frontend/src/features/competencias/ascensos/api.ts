import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { PropuestaMovimiento, ResolverPropuestaPeticion } from '@/features/competencias/ascensos/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesAscensos = {
  temporada: (temporadaId: string) => ['propuestas-movimiento', temporadaId] as const,
}

/**
 * Propuestas de ascensos y descensos de la temporada, de la más reciente a la más antigua (DEC-315). El backend
 * responde `no-store`: se piden al montar la pantalla y después de cada acción.
 */
export function usePropuestasMovimiento(temporadaId: string) {
  return useQuery({
    queryKey: clavesAscensos.temporada(temporadaId),
    queryFn: () =>
      api.get<PropuestaMovimiento[]>(`temporadas/${encodeURIComponent(temporadaId)}/propuestas-movimiento`),
    enabled: Boolean(temporadaId),
    staleTime: 0,
    retry: reintentarConsulta,
  })
}

/** `POST /temporadas/{id}/propuestas-movimiento` sin cuerpo (RF-073): calcula con la tabla final. */
export function useGenerarPropuesta(temporadaId: string) {
  const clienteConsultas = useQueryClient()

  return useMutation({
    mutationFn: () =>
      api.post<PropuestaMovimiento>(`temporadas/${encodeURIComponent(temporadaId)}/propuestas-movimiento`),
    onSettled: () => clienteConsultas.invalidateQueries({ queryKey: clavesAscensos.temporada(temporadaId) }),
  })
}

/** `POST /propuestas-movimiento/{id}/resolucion` (RF-074): validar u observar con motivo. */
export function useResolverPropuesta(temporadaId: string) {
  const clienteConsultas = useQueryClient()

  return useMutation({
    mutationFn: ({ propuestaId, peticion }: { propuestaId: string; peticion: ResolverPropuestaPeticion }) =>
      api.post<PropuestaMovimiento>(
        `propuestas-movimiento/${encodeURIComponent(propuestaId)}/resolucion`,
        peticion,
      ),
    onSettled: () => clienteConsultas.invalidateQueries({ queryKey: clavesAscensos.temporada(temporadaId) }),
  })
}
