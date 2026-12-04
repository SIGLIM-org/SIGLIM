import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { Liguilla } from '@/features/competencias/liguilla/tipos'
import { clavesProgramacion } from '@/features/programacion/api'
import type { CrearPartidoPeticion, Partido } from '@/features/programacion/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'

export const clavesLiguilla = {
  grupo: (grupoId: string) => ['liguilla', grupoId] as const,
}

/**
 * Liguilla del grupo (convenciones de API §6.10, RF-076 a RF-081): la fase guardada o, sin ella, la vista
 * previa y lo que impide generarla. El backend responde `no-store`: se pide al montar la pantalla y
 * después de cada acción, sin conservarla como fresca.
 */
export function useLiguilla(grupoId: string) {
  return useQuery({
    queryKey: clavesLiguilla.grupo(grupoId),
    queryFn: () => api.get<Liguilla>(`grupos/${encodeURIComponent(grupoId)}/liguilla`),
    enabled: Boolean(grupoId),
    staleTime: 0,
    retry: reintentarConsulta,
  })
}

/** Vuelve a pedir la liguilla del grupo, p. ej. después de crear una jornada de la fase. */
export function useInvalidarLiguilla(grupoId: string) {
  const clienteConsultas = useQueryClient()

  return () => clienteConsultas.invalidateQueries({ queryKey: clavesLiguilla.grupo(grupoId) })
}

/**
 * `POST /grupos/{id}/liguilla` sin cuerpo (DEC-291): clasifica a los N primeros de la tabla y crea todas
 * las llaves. Responde con el mismo cuerpo del `GET`, que reemplaza el de la caché.
 */
export function useGenerarLiguilla(grupoId: string) {
  const clienteConsultas = useQueryClient()

  return useMutation({
    mutationFn: () => api.post<Liguilla>(`grupos/${encodeURIComponent(grupoId)}/liguilla`),
    onSuccess: (liguilla) => {
      clienteConsultas.setQueryData(clavesLiguilla.grupo(grupoId), liguilla)
    },
    onSettled: () => clienteConsultas.invalidateQueries({ queryKey: clavesLiguilla.grupo(grupoId) }),
  })
}

/**
 * `POST /jornadas/{id}/partidos` con `llaveId` (§6.7, DEC-296) desde B-05. A diferencia de `useCrearPartido`,
 * la jornada va en la llamada y no en el hook: el modal puede crear la jornada nueva de la fase y registrar el
 * partido en ella enseguida. Refresca la programación y la liguilla del grupo.
 */
export function useCrearPartidoDeLlave(grupoId: string) {
  const clienteConsultas = useQueryClient()

  return useMutation({
    mutationFn: ({ jornadaId, peticion }: { jornadaId: string; peticion: CrearPartidoPeticion }) =>
      api.post<Partido>(`jornadas/${encodeURIComponent(jornadaId)}/partidos`, peticion),
    onSuccess: () =>
      Promise.all([
        clienteConsultas.invalidateQueries({ queryKey: clavesProgramacion.todas }),
        clienteConsultas.invalidateQueries({ queryKey: clavesLiguilla.grupo(grupoId) }),
      ]),
  })
}
