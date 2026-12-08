import { Insignia } from '@/components/ui/Insignia'
import { ESTADOS, nombre } from '@/features/competencias/ascensos/etiquetas'
import type { PropuestaMovimiento } from '@/features/competencias/ascensos/tipos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

type Props = {
  propuestas: readonly PropuestaMovimiento[]
}

/** Propuestas anteriores de la temporada (observadas), con quién la resolvió y su motivo (DEC-313). */
export function HistorialPropuestas({ propuestas }: Props) {
  return (
    <section aria-labelledby="historial-propuestas" className="flex flex-col gap-3">
      <h2 id="historial-propuestas" className="text-headline-md text-text-main">
        Propuestas anteriores
      </h2>
      <ul className="flex flex-col divide-y divide-border rounded-lg border border-border bg-surface">
        {propuestas.map((propuesta) => {
          const estado = ESTADOS[propuesta.estado]

          return (
            <li key={propuesta.id} className="flex flex-col gap-1.5 p-4">
              <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                <Insignia variante={estado.variante} icono={estado.icono}>
                  {estado.etiqueta}
                </Insignia>
                <span className="text-body-sm text-text-muted">
                  Generada por {nombre(propuesta.generadaPor)} ·{' '}
                  <span className="font-mono text-mono-data">{formatearFechaHora(propuesta.generadaEn)}</span>
                </span>
              </div>
              {propuesta.validadaPor && propuesta.validadaEn && (
                <p className="text-body-sm text-text-muted">
                  {propuesta.estado === 'VALIDADA' ? 'Validada' : 'Observada'} por {nombre(propuesta.validadaPor)} ·{' '}
                  <span className="font-mono text-mono-data">{formatearFechaHora(propuesta.validadaEn)}</span>
                </p>
              )}
              {propuesta.observaciones && (
                <p className="max-w-prose text-body-md text-text-main">{propuesta.observaciones}</p>
              )}
            </li>
          )
        })}
      </ul>
    </section>
  )
}
