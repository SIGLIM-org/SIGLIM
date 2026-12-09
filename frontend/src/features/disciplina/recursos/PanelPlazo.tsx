import { Hourglass } from 'lucide-react'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { textoDia, textoRestantes } from '@/features/disciplina/recursos/etiquetas'
import type { PlazoRecursoExpediente } from '@/features/disciplina/recursos/tipos'

type Props = { plazo: PlazoRecursoExpediente }

/**
 * Plazo restante para interponer (UI-017, RF-067): días hábiles que quedan y último día. El número de días
 * es un parámetro [DEMO] de la temporada (PEN-041): mientras lo sea se rotula «No oficial».
 */
export function PanelPlazo({ plazo }: Props) {
  const { diasHabiles, fechaLimite, noOficial } = plazo.plazo

  return (
    <div className="flex gap-3 rounded-lg border border-border bg-background p-4">
      <Hourglass aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-primary" />
      <div className="flex min-w-0 flex-col gap-1">
        <p className="flex flex-wrap items-center gap-2 text-headline-sm text-text-main">
          {textoRestantes(plazo.diasHabilesRestantes)}
          {noOficial && <InsigniaNoOficial />}
        </p>
        <p className="text-body-md text-text-muted">
          Se admite hasta el <span className="text-text-main">{textoDia(fechaLimite)}</span>. El plazo es de{' '}
          {diasHabiles} {diasHabiles === 1 ? 'día hábil' : 'días hábiles'} (lunes a viernes) desde el día siguiente a la
          resolución.
        </p>
      </div>
    </div>
  )
}
