import { useMisDesignaciones } from '@/features/arbitraje/designaciones/api'
import { etiquetaFuncion, nombrePartido } from '@/features/arbitraje/designaciones/etiquetas'
import { inicioDeHoy } from '@/features/arbitraje/designaciones/fechas'
import { formatearFechaCorta, formatearHora } from '@/features/canchas/fechas'
import { FilasCargando, MarcoSeccion, MensajeSeccion } from '@/features/inicio/MarcoSeccion'

/** Designaciones que muestra Inicio; el resto, en «Mis designaciones». */
export const DESIGNACIONES_EN_INICIO = 3

/**
 * Próximas designaciones del árbitro de la sesión desde hoy (DEC-205, DEC-212, [PROPUESTA]): las
 * de jornadas publicadas, por inicio del partido.
 */
export function ProximasDesignaciones() {
  const consulta = useMisDesignaciones({ desde: inicioDeHoy(), pagina: 0 })
  const designaciones = consulta.data?.contenido.slice(0, DESIGNACIONES_EN_INICIO) ?? []

  return (
    <MarcoSeccion
      id="titulo-proximas-designaciones"
      titulo="Mis próximas designaciones"
      enlace={{ texto: 'Ver todas', ruta: '/app/mis-designaciones' }}
    >
      {consulta.isPending && <FilasCargando etiqueta="Cargando designaciones…" />}
      {consulta.isError && (
        <MensajeSeccion tono="error">No se pudieron cargar tus designaciones.</MensajeSeccion>
      )}
      {consulta.isSuccess && designaciones.length === 0 && (
        <MensajeSeccion>
          No tienes partidos desde hoy. Cuando la Comisión te designe y publique la jornada, aparecerá
          aquí.
        </MensajeSeccion>
      )}
      {designaciones.length > 0 && (
        <ul className="divide-y divide-border">
          {designaciones.map(({ designacionId, funcion, partido }) => (
            <li
              key={designacionId}
              className="grid gap-x-4 gap-y-1 px-4 py-3 sm:grid-cols-[9.5rem_minmax(0,1fr)]"
            >
              <p className="whitespace-nowrap font-mono text-mono-data tabular-nums text-text-main">
                <time dateTime={partido.inicio}>
                  {formatearFechaCorta(partido.inicio)} · {formatearHora(partido.inicio)}
                </time>
              </p>
              <div className="min-w-0">
                <p className="text-label-md text-text-main">{nombrePartido(partido)}</p>
                <p className="text-body-sm text-text-muted">
                  {etiquetaFuncion[funcion]} · {partido.cancha.nombre} · {partido.categoria.nombre}
                </p>
              </div>
            </li>
          ))}
        </ul>
      )}
    </MarcoSeccion>
  )
}
