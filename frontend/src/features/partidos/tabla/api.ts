import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { FotoTabla, RegistrarSorteo, TablaGuardada, TablaPosiciones } from '@/features/partidos/tabla/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesTabla = {
  grupo: (grupoId: string) => ['tabla-posiciones', grupoId] as const,
  historial: (grupoId: string) => ['tabla-posiciones', grupoId, 'historial'] as const,
  guardada: (jornadaId: string) => ['tabla-posiciones', 'guardada', jornadaId] as const,
}

/**
 * Tabla calculada del grupo (RF-049, RN-022): se pide cada vez, el backend no la guarda. `enabled`
 * permite no pedirla mientras la pantalla muestra otra pestaña (B-17.2).
 */
export function useTablaGrupo(grupoId: string, { enabled = true } = {}) {
  return useQuery({
    queryKey: clavesTabla.grupo(grupoId),
    queryFn: () => api.get<TablaPosiciones>(`grupos/${encodeURIComponent(grupoId)}/tabla`),
    enabled: Boolean(grupoId) && enabled,
    retry: reintentarConsulta,
  })
}

/**
 * Jornadas del grupo que ya tienen su tabla guardada (B-16.2, RF-051), por número. Solo se piden
 * cuando F-29 está en la vista histórica.
 */
export function useTablasGuardadas(grupoId: string, { enabled = true } = {}) {
  return useQuery({
    queryKey: clavesTabla.historial(grupoId),
    queryFn: () => api.get<FotoTabla[]>(`grupos/${encodeURIComponent(grupoId)}/tabla/historial`),
    enabled: Boolean(grupoId) && enabled,
    retry: reintentarConsulta,
  })
}

/** Tabla congelada al cerrar la jornada (RF-051): no cambia si después se corrige un resultado. */
export function useTablaGuardada(jornadaId: string) {
  return useQuery({
    queryKey: clavesTabla.guardada(jornadaId),
    queryFn: () => api.get<TablaGuardada>(`jornadas/${encodeURIComponent(jornadaId)}/tabla`),
    enabled: Boolean(jornadaId),
    retry: reintentarConsulta,
  })
}

/**
 * Registra el sorteo de un empate persistente (DEC-27). La respuesta es la tabla que ya lo aplica y
 * reemplaza la de la caché.
 */
export function useRegistrarSorteo(grupoId: string) {
  const clienteConsultas = useQueryClient()

  return useMutation({
    mutationFn: (peticion: RegistrarSorteo) =>
      api.post<TablaPosiciones>(`grupos/${encodeURIComponent(grupoId)}/sorteos`, peticion),
    onSuccess: (tabla) => {
      clienteConsultas.setQueryData(clavesTabla.grupo(grupoId), tabla)
    },
  })
}
