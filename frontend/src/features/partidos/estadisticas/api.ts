import { useQuery } from '@tanstack/react-query'
import type { EstadisticaJugador } from '@/features/partidos/estadisticas/tipos'
import { api, type Pagina } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesEstadisticasJugador = {
  grupo: (grupoId: string, pagina: number) => ['estadisticas-jugador', grupoId, pagina] as const,
}

/**
 * Estadísticas de los jugadores del grupo (B-17.1, DEC-272). Las filas ya vienen acotadas al ámbito
 * de la sesión y en el orden del backend (goles, partidos y nombre): aquí no se reordena. La
 * respuesta es `no-store`, así que se pide de nuevo al volver a la pestaña.
 *
 * Refs: B-17.2, RF-054, RNF-012, DEC-272, ADR-0007
 */
export function useEstadisticasJugador(grupoId: string, pagina: number, { enabled = true } = {}) {
  return useQuery({
    queryKey: clavesEstadisticasJugador.grupo(grupoId, pagina),
    queryFn: () =>
      api.get<Pagina<EstadisticaJugador>>(
        `grupos/${encodeURIComponent(grupoId)}/estadisticas-jugador?pagina=${pagina}`,
      ),
    enabled: Boolean(grupoId) && enabled,
    retry: reintentarConsulta,
  })
}
