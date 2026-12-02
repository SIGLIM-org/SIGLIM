import { Coffee, Gavel, MapPin } from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { formatearFechaCorta, formatearHora } from '@/features/canchas/fechas'
import { InsigniaEstadoPartido } from '@/features/portal/InsigniaEstadoPartido'
import {
  anclaJornada,
  conCantidad,
  etiquetaJornadaCalendario,
  formatearRangoFechas,
} from '@/features/portal/formato'
import type {
  DescansoCalendario,
  JornadaCalendario,
  PartidoJugadoCalendario,
} from '@/features/portal/tipos'

type Props = {
  jornadas: JornadaCalendario[]
  /** Id de la jornada actual (`jornadaActual`), que se rotula y sirve de ancla. */
  actualId?: string
}

/** «Halcones 2, Toros 1, penales 4 a 3, por default»: lo que se lee en lugar del marcador visual. */
function marcadorAccesible({ equipoLocal, equipoVisitante, resultado }: PartidoJugadoCalendario) {
  if (!resultado) {
    return ''
  }
  const penales =
    resultado.penalesLocal !== null && resultado.penalesVisitante !== null
      ? `, penales ${resultado.penalesLocal} a ${resultado.penalesVisitante}`
      : ''

  return `Resultado: ${equipoLocal.nombre} ${resultado.golesLocal}, ${equipoVisitante.nombre} ${resultado.golesVisitante}${penales}${resultado.porDefault ? ', por default' : ''}`
}

function Partido({ partido }: { partido: PartidoJugadoCalendario }) {
  const { resultado } = partido
  const hayPenales =
    resultado !== null && resultado.penalesLocal !== null && resultado.penalesVisitante !== null

  return (
    <li className="grid grid-cols-[1fr_auto] gap-x-4 gap-y-2 p-4 lg:grid-cols-[8.5rem_1fr_auto] lg:items-center">
      <p className="col-start-1 row-start-1 font-mono text-mono-data whitespace-nowrap text-text-main">
        <time dateTime={partido.inicio}>
          <span className="text-text-muted">{formatearFechaCorta(partido.inicio)}</span>{' '}
          {formatearHora(partido.inicio)}
        </time>
      </p>

      <div className="col-start-2 row-start-1 justify-self-end self-start lg:col-start-3">
        <InsigniaEstadoPartido estado={partido.estado} />
      </div>

      <div className="col-span-2 row-start-2 flex min-w-0 flex-col gap-1.5 lg:col-span-1 lg:col-start-2 lg:row-start-1">
        <p className="flex min-w-0 flex-wrap items-baseline gap-x-2 text-headline-sm text-text-main">
          <span className="break-words">{partido.equipoLocal.nombre}</span>
          {resultado ? (
            <>
              <span className="sr-only">{marcadorAccesible(partido)}</span>
              <span
                aria-hidden="true"
                className="rounded-md bg-surface-dark px-2 py-0.5 font-mono text-mono-data whitespace-nowrap tabular-nums text-on-surface-dark"
              >
                {resultado.golesLocal} – {resultado.golesVisitante}
              </span>
            </>
          ) : (
            <span className="text-body-sm text-text-muted">vs.</span>
          )}
          <span className="break-words">{partido.equipoVisitante.nombre}</span>
        </p>
        {(hayPenales || resultado?.porDefault) && (
          <div className="flex flex-wrap items-center gap-2">
            {hayPenales && (
              <p
                aria-hidden="true"
                className="rounded-md bg-background px-2 py-0.5 font-mono text-mono-data tabular-nums text-text-muted"
              >
                Penales {resultado.penalesLocal} – {resultado.penalesVisitante}
              </p>
            )}
            {resultado?.porDefault && (
              <Insignia variante="advertencia" icono={Gavel}>
                Por default
              </Insignia>
            )}
          </div>
        )}
        <p className="flex items-start gap-1.5 text-body-sm text-text-muted">
          <MapPin aria-hidden="true" className="mt-px size-4 shrink-0" />
          <span className="min-w-0 break-words">
            {partido.sede ? `${partido.cancha.nombre} · ${partido.sede}` : partido.cancha.nombre}
          </span>
        </p>
      </div>
    </li>
  )
}

function Jornada({ jornada, actual }: { jornada: JornadaCalendario; actual: boolean }) {
  const partidos = jornada.partidos.filter(
    (partido): partido is PartidoJugadoCalendario => !partido.descanso,
  )
  const descansos = jornada.partidos.filter(
    (partido): partido is DescansoCalendario => partido.descanso,
  )
  const idTitulo = `titulo-${anclaJornada(jornada.id)}`

  return (
    <li>
      <section
        id={anclaJornada(jornada.id)}
        aria-labelledby={idTitulo}
        className={`scroll-mt-20 overflow-hidden rounded-lg border bg-surface ${actual ? 'border-primary ring-1 ring-primary' : 'border-border'}`}
      >
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b border-border bg-background px-4 py-3">
          <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
            <h3 id={idTitulo} className="text-headline-sm text-text-main">
              {etiquetaJornadaCalendario(jornada)}
            </h3>
            {jornada.fechaInicio && jornada.fechaFin && (
              <p className="font-mono text-mono-data text-text-muted">
                {formatearRangoFechas(jornada.fechaInicio, jornada.fechaFin)}
              </p>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {actual && <Insignia variante="exito">Jornada actual</Insignia>}
            <span className="font-mono text-mono-data text-text-muted">
              {conCantidad(partidos.length, 'partido', 'partidos')}
            </span>
          </div>
        </div>

        {partidos.length === 0 ? (
          <p className="px-4 py-5 text-body-md text-text-muted">
            Esta jornada aún no tiene partidos publicados.
          </p>
        ) : (
          <ul aria-label={`Partidos de ${etiquetaJornadaCalendario(jornada)}`} className="divide-y divide-border">
            {partidos.map((partido) => (
              <Partido key={partido.id} partido={partido} />
            ))}
          </ul>
        )}

        {descansos.length > 0 && (
          <ul className="flex flex-col gap-1 border-t border-border px-4 py-3">
            {descansos.map((descanso) => (
              <li key={descanso.id} className="flex items-center gap-2 text-body-md text-text-muted">
                <Coffee aria-hidden="true" className="size-4 shrink-0" />
                <span>
                  Descansa: <span className="font-medium text-text-main">{descanso.equipoLocal.nombre}</span>
                </span>
              </li>
            ))}
          </ul>
        )}
      </section>
    </li>
  )
}

/**
 * Calendario del grupo por jornada [PROPUESTA] (DEC-281), no en cuadrícula mensual: cada jornada con
 * su rango de fechas, sus partidos por hora (fecha, hora, equipos, cancha y sede, estado y, si ya hay
 * resultado oficial, el marcador con penales y «Por default») y al final los descansos (RF-037). La
 * jornada actual se resalta con borde y rótulo, no solo con color.
 *
 * Refs: B-26.2, B-10, UI-020, RF-085, RF-037, DEC-276, DEC-281
 */
export function ListaCalendario({ jornadas, actualId }: Props) {
  return (
    <ol aria-label="Jornadas del calendario" className="flex flex-col gap-4">
      {jornadas.map((jornada) => (
        <Jornada key={jornada.id} jornada={jornada} actual={jornada.id === actualId} />
      ))}
    </ol>
  )
}
