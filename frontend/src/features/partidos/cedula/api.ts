import { useMutation, useQuery, useQueryClient, type QueryClient } from '@tanstack/react-query'
import { clavesDesignaciones } from '@/features/arbitraje/designaciones/api'
import { clavesPartidos } from '@/features/partidos/api'
import type {
  Cedula,
  CedulaBandeja,
  FiltroBandeja,
  GuardarAlineacionesPeticion,
  GuardarMarcadorPeticion,
  JugadorDisponible,
  RegistrarEventoPeticion,
  RegistrarIncidenciaPeticion,
  TipoIncidencia,
} from '@/features/partidos/cedula/tipos'
import { api } from '@/lib/api/cliente'
import { reintentarConsulta } from '@/lib/api/errores'
import type { Pagina } from '@/lib/api/tipos'

export const clavesCedula = {
  /** Prefijo de todas las páginas de la bandeja `GET /cedulas`. */
  bandejas: ['partidos', 'cedulas'] as const,
  bandeja: (filtro: FiltroBandeja) => ['partidos', 'cedulas', filtro] as const,
  dePartido: (partidoId: string) => ['partidos', 'cedula', partidoId] as const,
  jugadores: (cedulaId: string) => ['partidos', 'cedula', cedulaId, 'jugadores'] as const,
  tiposIncidencia: (cedulaId: string) => ['partidos', 'cedula', cedulaId, 'tipos-incidencia'] as const,
}

/** `GET /partidos/{id}/cedula`; `404` mientras el partido no tiene cédula. */
export function useCedula(partidoId: string) {
  return useQuery({
    queryKey: clavesCedula.dePartido(partidoId),
    queryFn: () => api.get<Cedula>(`partidos/${encodeURIComponent(partidoId)}/cedula`),
    enabled: Boolean(partidoId),
  })
}

/** `GET /cedulas/{id}/jugadores` (DEC-172): candidatos a la alineación con su elegibilidad. */
export function useJugadoresDisponibles(cedulaId?: string) {
  return useQuery({
    queryKey: clavesCedula.jugadores(cedulaId ?? ''),
    queryFn: () => api.get<JugadorDisponible[]>(`cedulas/${encodeURIComponent(cedulaId ?? '')}/jugadores`),
    enabled: Boolean(cedulaId),
  })
}

/** `GET /cedulas/{id}/tipos-incidencia` (DEC-172): tipos activos del catálogo. */
export function useTiposIncidencia(cedulaId?: string) {
  return useQuery({
    queryKey: clavesCedula.tiposIncidencia(cedulaId ?? ''),
    queryFn: () => api.get<TipoIncidencia[]>(`cedulas/${encodeURIComponent(cedulaId ?? '')}/tipos-incidencia`),
    enabled: Boolean(cedulaId),
  })
}

/**
 * `GET /cedulas` (DEC-222): bandeja del árbitro (`PROPIO`) o de la Comisión (`LIGA`) con las
 * `acciones` de la sesión, ordenada por `plazoVenceEn` ascendente. Un 4xx no se reintenta.
 */
export function useBandejaCedulas(filtro: FiltroBandeja, opciones: { enabled?: boolean } = {}) {
  return useQuery({
    queryKey: clavesCedula.bandeja(filtro),
    queryFn: () => {
      const parametros = new URLSearchParams()
      for (const [clave, valor] of Object.entries(filtro)) {
        if (valor !== undefined) {
          parametros.set(clave, String(valor))
        }
      }
      return api.get<Pagina<CedulaBandeja>>(`cedulas?${parametros.toString()}`)
    },
    enabled: opciones.enabled ?? true,
    retry: reintentarConsulta,
  })
}

/**
 * Lo que puede cambiar al moverse la cédula: el detalle del partido (F-25), la bandeja (F-28) y «Mis
 * designaciones», que muestra el estado de la cédula (DEC-212).
 */
export function invalidarDependientesDeCedula(cliente: QueryClient, partidoId: string) {
  void cliente.invalidateQueries({ queryKey: clavesPartidos.detalle(partidoId) })
  void cliente.invalidateQueries({ queryKey: clavesCedula.bandejas })
  void cliente.invalidateQueries({ queryKey: [...clavesDesignaciones.todas, 'mias'] })
}

/**
 * Las operaciones de la cédula responden la cédula completa: se guarda tal cual y se invalida lo que
 * muestra su estado (F-25, F-28 y «Mis designaciones»).
 */
function useMutacionCedula<P>(partidoId: string, operacion: (peticion: P) => Promise<Cedula>) {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: operacion,
    onSuccess: (cedula) => {
      cliente.setQueryData(clavesCedula.dePartido(partidoId), cedula)
      invalidarDependientesDeCedula(cliente, partidoId)
    },
  })
}

const ruta = (cedulaId: string, sufijo: string) => `cedulas/${encodeURIComponent(cedulaId)}/${sufijo}`

/** `POST /partidos/{id}/cedula` (RF-025): abre la cédula del partido en curso. */
export function useAbrirCedula(partidoId: string) {
  return useMutacionCedula(partidoId, () => api.post<Cedula>(`partidos/${encodeURIComponent(partidoId)}/cedula`))
}

export function useGuardarAlineaciones(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, (peticion: GuardarAlineacionesPeticion) =>
    api.put<Cedula>(ruta(cedulaId, 'alineaciones'), peticion))
}

export function useGuardarMarcador(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, (peticion: GuardarMarcadorPeticion) =>
    api.put<Cedula>(ruta(cedulaId, 'marcador'), peticion))
}

export function useRegistrarEvento(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, (peticion: RegistrarEventoPeticion) =>
    api.post<Cedula>(ruta(cedulaId, 'eventos'), peticion))
}

/** `DELETE /cedulas/{id}/eventos/{eventoId}` responde `204`: se vuelve a pedir la cédula. */
export function useEliminarEvento(partidoId: string, cedulaId: string) {
  const cliente = useQueryClient()

  return useMutation({
    mutationFn: (eventoId: string) => api.delete<void>(ruta(cedulaId, `eventos/${encodeURIComponent(eventoId)}`)),
    onSuccess: () => cliente.invalidateQueries({ queryKey: clavesCedula.dePartido(partidoId) }),
  })
}

export function useRegistrarIncidencia(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, (peticion: RegistrarIncidenciaPeticion) =>
    api.post<Cedula>(ruta(cedulaId, 'incidencias'), peticion))
}

export function useGuardarObservaciones(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, (observaciones: string) =>
    api.put<Cedula>(ruta(cedulaId, 'observaciones'), { observaciones }))
}

/** `POST /cedulas/{id}/envio` (RF-122): `422 VAL-020` con `faltantes` si está incompleta. */
export function useEnviarCedula(partidoId: string, cedulaId: string) {
  return useMutacionCedula(partidoId, () => api.post<Cedula>(ruta(cedulaId, 'envio')))
}

/**
 * `POST /cedulas/{id}/aprobacion` con `{}` (RF-048, RF-124, RF-125, DEC-223): el central vigente o, con
 * el plazo vencido, la Comisión. Oficializa el resultado. Recibe el id de la cédula en `mutate`.
 */
export function useAprobarCedula(partidoId: string) {
  return useMutacionCedula(partidoId, (cedulaId: string) => api.post<Cedula>(ruta(cedulaId, 'aprobacion'), {}))
}

/** `POST /cedulas/{id}/devolucion` (RF-123, DEC-225): observaciones de 10 a 1000 caracteres. */
export function useDevolverCedula(partidoId: string) {
  return useMutacionCedula(partidoId, ({ cedulaId, observaciones }: { cedulaId: string; observaciones: string }) =>
    api.post<Cedula>(ruta(cedulaId, 'devolucion'), { observaciones }))
}

/** `POST /cedulas/{id}/reapertura` (DEC-225): una cédula devuelta vuelve a `EN_CAPTURA`. */
export function useReabrirCedula(partidoId: string) {
  return useMutacionCedula(partidoId, (cedulaId: string) => api.post<Cedula>(ruta(cedulaId, 'reapertura'), {}))
}
