import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { clavesExpedientes } from '@/features/disciplina/expedientes/api'
import type {
  FiltroRecursos,
  InterponerRecursoPeticion,
  PlazoRecursoExpediente,
  Recurso,
  ResolverRecursoPeticion,
} from '@/features/disciplina/recursos/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

export const clavesRecursos = {
  /** Prefijo de todas las páginas de `GET /recursos`. */
  listas: ['disciplina', 'recursos'] as const,
  lista: (filtro: FiltroRecursos) => ['disciplina', 'recursos', filtro] as const,
  plazo: (expedienteId: string) => ['disciplina', 'expediente', expedienteId, 'plazo-recurso'] as const,
}

function aParametros(filtro: FiltroRecursos): string {
  const parametros = new URLSearchParams()
  for (const [clave, valor] of Object.entries(filtro)) {
    if (valor !== undefined) {
      parametros.set(clave, String(valor))
    }
  }
  return parametros.toString()
}

/** `GET /recursos` (B-21.2, UI-017): recursos del ámbito, los más recientes primero; un 4xx no se reintenta. */
export function useRecursos(filtro: FiltroRecursos) {
  return useQuery({
    queryKey: clavesRecursos.lista(filtro),
    queryFn: () => api.get<Pagina<Recurso>>(`recursos?${aParametros(filtro)}`),
    retry: reintentarConsulta,
  })
}

/** `GET /expedientes/{id}/plazo-recurso` (B-21.2): plazo restante y clubes de la sesión; sin id no consulta. */
export function usePlazoRecurso(expedienteId: string) {
  return useQuery({
    queryKey: clavesRecursos.plazo(expedienteId),
    queryFn: () => api.get<PlazoRecursoExpediente>(`expedientes/${encodeURIComponent(expedienteId)}/plazo-recurso`),
    enabled: Boolean(expedienteId),
    retry: reintentarConsulta,
  })
}

/** Tras interponer o resolver cambian los recursos, los expedientes y su detalle. */
function useAlCambiarRecurso() {
  const cliente = useQueryClient()

  return () => {
    void cliente.invalidateQueries({ queryKey: clavesRecursos.listas })
    void cliente.invalidateQueries({ queryKey: clavesExpedientes.listas })
    void cliente.invalidateQueries({ queryKey: ['disciplina', 'expediente'] })
  }
}

/** `POST /expedientes/{id}/recursos` (RF-067): `RESUELTO → EN_RECURSO`; fuera de plazo `409 RF-067`. */
export function useInterponerRecurso() {
  const alCambiar = useAlCambiarRecurso()

  return useMutation({
    mutationFn: ({ expedienteId, peticion }: { expedienteId: string; peticion: InterponerRecursoPeticion }) =>
      api.post<Recurso>(`expedientes/${encodeURIComponent(expedienteId)}/recursos`, peticion),
    onSuccess: alCambiar,
  })
}

/** `POST /recursos/{id}/resolucion` (RF-067, DEC-31): segunda instancia, cierra el expediente. */
export function useResolverRecurso() {
  const alCambiar = useAlCambiarRecurso()

  return useMutation({
    mutationFn: ({ id, peticion }: { id: string; peticion: ResolverRecursoPeticion }) =>
      api.post<Recurso>(`recursos/${encodeURIComponent(id)}/resolucion`, peticion),
    onSuccess: alCambiar,
  })
}
