import { Insignia } from '@/components/ui/Insignia'
import type { Veredicto } from '@/features/competencias/ascensos/etiquetas'
import { nombre, ordinal } from '@/features/competencias/ascensos/etiquetas'
import type { Movimiento } from '@/features/competencias/ascensos/tipos'

type Props = {
  movimiento: Movimiento
  veredicto: Veredicto
}

/** Un equipo de la propuesta: su lugar en la tabla final, lo que le toca y el criterio aplicado (RF-071, RF-072). */
export function FilaMovimiento({ movimiento, veredicto }: Props) {
  return (
    <li
      className={[
        'flex gap-3 rounded-md border p-3',
        movimiento.excluido ? 'border-error/30 bg-error/5' : 'border-border bg-surface',
      ].join(' ')}
    >
      <span
        className="w-10 shrink-0 pt-0.5 text-right font-mono text-mono-data text-text-muted tabular-nums"
        aria-label={`Lugar ${movimiento.posicionFinal}`}
      >
        {ordinal(movimiento.posicionFinal)}
      </span>
      <div className="flex min-w-0 flex-1 flex-col gap-1.5">
        <div className="flex flex-wrap items-center justify-between gap-x-3 gap-y-1">
          <p className="min-w-0 text-headline-sm break-words text-text-main">{nombre(movimiento.equipo)}</p>
          <Insignia variante={veredicto.variante} icono={veredicto.icono}>
            {veredicto.etiqueta}
          </Insignia>
        </div>
        {veredicto.causas.length > 0 && (
          <ul className="flex list-disc flex-col gap-0.5 pl-4 text-body-sm text-error-strong marker:text-error/60">
            {veredicto.causas.map((causa) => (
              <li key={causa}>{causa}</li>
            ))}
          </ul>
        )}
        <p className="text-body-sm text-text-muted">{veredicto.criterio}</p>
      </div>
    </li>
  )
}
