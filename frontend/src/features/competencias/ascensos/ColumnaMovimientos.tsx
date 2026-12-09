import type { LucideIcon } from 'lucide-react'
import { FilaMovimiento } from '@/features/competencias/ascensos/FilaMovimiento'
import { veredicto } from '@/features/competencias/ascensos/etiquetas'
import type { Movimiento, PropuestaMovimiento } from '@/features/competencias/ascensos/tipos'

type Props = {
  titulo: string
  icono: LucideIcon
  movimientos: Movimiento[]
  propuesta: PropuestaMovimiento
  /** Excluidos de la categoría, para explicar quién ocupa su lugar. */
  excluidos: Movimiento[]
  className?: string
}

/** Ascensos o descensos de una categoría, en el orden de la tabla final. */
export function ColumnaMovimientos({ titulo, icono: Icono, movimientos, propuesta, excluidos, className }: Props) {
  return (
    <div className={['flex min-w-0 flex-col gap-3', className].filter(Boolean).join(' ')}>
      <h4 className="flex items-center gap-2 text-label-md text-text-main">
        <Icono aria-hidden="true" className="size-4 text-text-muted" />
        {titulo}
      </h4>
      <ol className="flex flex-col gap-2">
        {movimientos.map((movimiento) => (
          <FilaMovimiento
            key={`${movimiento.tipo}-${movimiento.equipo.id}`}
            movimiento={movimiento}
            veredicto={veredicto(movimiento, propuesta, excluidos)}
          />
        ))}
      </ol>
    </div>
  )
}
