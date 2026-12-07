import { Insignia } from '@/components/ui/Insignia'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import type { Referencia } from '@/features/temporadas/tipos'

/** Lo que muestra el marcador; sale de la cédula (F-27) o de una fila de la bandeja (F-28). */
export type DatosMarcador = {
  equipoLocal: Referencia
  equipoVisitante: Referencia
  inicio: string
  marcador: {
    golesLocal: number | null
    golesVisitante: number | null
    penalesLocal: number | null
    penalesVisitante: number | null
    porDefault: boolean
    /** Solo viene en la cédula completa; la bandeja no dice qué equipo faltó. */
    noPresentado?: Referencia | null
    /** El marcador por default sale de parámetros de demostración (DEC-72). */
    valorDemo?: boolean
  }
}

type Props = DatosMarcador & {
  /** Versión reducida para el modal de aprobación (DEC-237). */
  compacto?: boolean
}

const goles = (valor: number | null) => (valor === null ? '—' : String(valor))

/**
 * Marcador de la cédula en solo lectura (F-27, F-28, H-17.3, RF-047, RF-126, DEC-236, DEC-237): los dos
 * equipos, los goles en cifras grandes, los penales si hubo y la no presentación con «Por default»,
 * rotulada «No oficial» si sale de parámetros de demostración (DEC-72).
 */
export function MarcadorValidacion({ equipoLocal, equipoVisitante, inicio, marcador, compacto = false }: Props) {
  const conPenales = marcador.penalesLocal !== null && marcador.penalesVisitante !== null

  const equipo = (referencia: Referencia, lado: string) => (
    <div className="flex min-w-0 flex-col items-center gap-0.5 text-center">
      <span className={`line-clamp-2 break-words ${compacto ? 'text-label-md' : 'text-headline-sm'}`}>{referencia.nombre}</span>
      <span className="text-label-sm uppercase tracking-wide text-on-surface-dark/70">{lado}</span>
    </div>
  )

  return (
    <div
      className={[
        'flex flex-col rounded-lg bg-surface-dark text-on-surface-dark',
        compacto ? 'gap-2 p-3' : 'gap-3 p-4 sm:p-5',
      ].join(' ')}
    >
      <div className="grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-center gap-3">
        {equipo(equipoLocal, 'Local')}
        <p
          className={`whitespace-nowrap font-mono tabular-nums ${compacto ? 'text-headline-lg' : 'text-mono-score sm:text-display-lg'}`}
        >
          <span>{goles(marcador.golesLocal)}</span>
          <span aria-hidden="true" className="px-2 text-on-surface-dark/60">
            –
          </span>
          <span className="sr-only"> a </span>
          <span>{goles(marcador.golesVisitante)}</span>
        </p>
        {equipo(equipoVisitante, 'Visita')}
      </div>

      {conPenales && (
        <p className="text-center text-body-md text-on-surface-dark/80">
          Penales{' '}
          <span className="font-mono tabular-nums text-on-surface-dark">
            {marcador.penalesLocal} – {marcador.penalesVisitante}
          </span>
        </p>
      )}

      {marcador.porDefault && (
        <div className="flex flex-wrap items-center justify-center gap-2 text-body-sm text-on-surface-dark/80">
          <Insignia variante="advertencia">Por default</Insignia>
          {marcador.noPresentado && <span>No se presentó {marcador.noPresentado.nombre}</span>}
          {marcador.valorDemo && <InsigniaNoOficial />}
        </div>
      )}

      <p className="text-center font-mono text-body-sm tabular-nums text-on-surface-dark/70">
        {formatearFechaHora(inicio)}
      </p>
    </div>
  )
}
