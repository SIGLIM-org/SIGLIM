import { CalendarDays, ChevronLeft, ChevronRight } from 'lucide-react'
import { formatearRangoCorto } from '@/features/portal/formato'

type Props = {
  /** Primer día del rango, `AAAA-MM-DD`. */
  desde?: string
  /** Último día del rango, inclusive. */
  hasta?: string
  onAnterior: () => void
  onSiguiente: () => void
  onActual: () => void
  /** Ya se muestra el rango por omisión: «Esta semana» no cambiaría nada. */
  esActual?: boolean
  /** Sin rango todavía (p. ej. mientras llega el de la respuesta): las flechas se deshabilitan. */
  deshabilitado?: boolean
}

const clasesFlecha =
  'inline-flex size-11 shrink-0 items-center justify-center rounded-md border border-on-surface-dark/25 text-on-surface-dark transition-colors hover:bg-on-surface-dark/10 disabled:cursor-not-allowed disabled:opacity-50 disabled:hover:bg-transparent'

/**
 * Rango legible con «Semana anterior», «Semana siguiente» y «Esta semana» (DEC-253). Va sobre el
 * encabezado oscuro del portal. El rango no dice «Jornada N»: una semana junta jornadas de distintos
 * grupos y la jornada se muestra en cada partido.
 *
 * Refs: H-19.2, F-01, F-02, F-03, UI-020, RF-082, RF-083, DEC-253
 */
export function NavegadorSemana({
  desde,
  hasta,
  onAnterior,
  onSiguiente,
  onActual,
  esActual = false,
  deshabilitado = false,
}: Props) {
  const conRango = Boolean(desde && hasta) && !deshabilitado

  return (
    <div className="flex flex-wrap items-center gap-3">
      <div
        role="group"
        aria-label="Rango de fechas"
        className="flex w-full min-w-0 items-center gap-2 rounded-lg border border-on-surface-dark/20 p-1 sm:w-auto"
      >
        <button
          type="button"
          aria-label="Semana anterior"
          onClick={onAnterior}
          disabled={!conRango}
          className={clasesFlecha}
        >
          <ChevronLeft aria-hidden="true" className="size-5" />
        </button>

        <p
          aria-live="polite"
          className="flex min-w-0 flex-1 items-center justify-center gap-2 px-1 text-center font-mono text-mono-data text-balance text-on-surface-dark sm:min-w-44"
        >
          <CalendarDays
            aria-hidden="true"
            className="hidden size-4 shrink-0 text-on-surface-dark/70 min-[400px]:block"
          />
          {desde && hasta ? (
            <time dateTime={`${desde}/${hasta}`}>{formatearRangoCorto(desde, hasta)}</time>
          ) : (
            <span>Cargando fechas…</span>
          )}
        </p>

        <button
          type="button"
          aria-label="Semana siguiente"
          onClick={onSiguiente}
          disabled={!conRango}
          className={clasesFlecha}
        >
          <ChevronRight aria-hidden="true" className="size-5" />
        </button>
      </div>

      <button
        type="button"
        onClick={onActual}
        disabled={esActual}
        className="inline-flex min-h-11 items-center justify-center rounded-md border border-on-surface-dark/25 px-4 text-label-md text-on-surface-dark transition-colors hover:bg-on-surface-dark/10 disabled:cursor-not-allowed disabled:opacity-50 disabled:hover:bg-transparent"
      >
        Esta semana
      </button>
    </div>
  )
}
