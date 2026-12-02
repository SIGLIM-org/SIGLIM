import { etiquetaCriterio } from '@/features/temporadas/etiquetas'
import type { CriterioDesempate } from '@/features/temporadas/tipos'

type Props = {
  criterios: readonly CriterioDesempate[]
  /** Explica cómo leer los datos; cambia entre la tabla vigente y la foto guardada. */
  nota: string
}

/**
 * Orden de desempate vigente y nota de lectura de la tabla (F-29, RF-050, RF-055). Se comparte entre
 * la tabla actual y la histórica para que ambas expliquen el orden con las mismas palabras.
 */
export function OrdenDesempate({ criterios, nota }: Props) {
  return (
    <div className="flex flex-col gap-3 rounded-lg border border-border bg-surface p-4 text-body-sm text-text-muted">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-baseline sm:gap-3">
        <h3 className="shrink-0 text-label-md text-text-main">Orden de desempate</h3>
        <ol className="flex flex-wrap gap-x-3 gap-y-1">
          {criterios.map((criterio, indice) => (
            <li key={criterio} className="flex items-center gap-1.5">
              <span className="font-mono tabular-nums text-text-main">{indice + 1}</span>
              {etiquetaCriterio[criterio].texto}
            </li>
          ))}
        </ol>
      </div>
      <p>{nota}</p>
    </div>
  )
}
