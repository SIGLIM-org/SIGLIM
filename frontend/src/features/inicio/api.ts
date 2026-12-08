import { useQuery } from '@tanstack/react-query'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

export const clavesInicio = {
  todas: ['inicio'] as const,
  conteo: (consulta: string) => ['inicio', 'conteo', consulta] as const,
}

/** Agrega `pagina=0&tamano=1` a la ruta, tenga o no otros filtros. */
export function consultaDeConteo(consulta: string): string {
  const separador = consulta.includes('?') ? '&' : '?'

  return `${consulta}${separador}pagina=0&tamano=1`
}

/**
 * Total de un listado paginado para un pendiente de Inicio (UI-002). Pide una sola fila y usa
 * `totalElementos`, que el backend ya calcula con el ámbito de la sesión (ADR-0007), así que no
 * hace falta un endpoint de resumen. Un 4xx no se reintenta.
 */
export function useConteo(consulta: string, { habilitada = true }: { habilitada?: boolean } = {}) {
  return useQuery({
    queryKey: clavesInicio.conteo(consulta),
    queryFn: () => api.get<Pagina<unknown>>(consultaDeConteo(consulta)),
    select: (pagina) => pagina.totalElementos,
    retry: reintentarConsulta,
    enabled: habilitada,
  })
}
