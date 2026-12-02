import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { RegistrarSorteo, TablaPosiciones } from '@/features/partidos/tabla/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesTabla = {
  grupo: (grupoId: string) => ['tabla-posiciones', grupoId] as const,
}

/**
 * Tabla calculada del grupo (RF-049, RN-022): se pide cada vez, el backend no la guarda. `enabled`
 * permite no pedirla mientras la pantalla muestra la otra pestaña (B-17.2).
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
