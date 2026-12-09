import { ArrowDown, ArrowRight, ArrowUp } from 'lucide-react'
import { ColumnaMovimientos } from '@/features/competencias/ascensos/ColumnaMovimientos'
import { nombre, type BloqueCategoria } from '@/features/competencias/ascensos/etiquetas'
import type { PropuestaMovimiento } from '@/features/competencias/ascensos/tipos'

type Props = {
  bloque: BloqueCategoria
  propuesta: PropuestaMovimiento
}

/** Ascensos y descensos de una categoría, cada equipo con el criterio aplicado (B-04, RF-070 a RF-072). */
export function BloqueMovimientos({ bloque, propuesta }: Props) {
  const excluidos = bloque.ascensos.filter((movimiento) => movimiento.excluido)
  const titulo = nombre(bloque.categoria)

  return (
    <section aria-labelledby={`bloque-${bloque.categoria.id}`} className="rounded-lg border border-border bg-surface">
      <header className="flex flex-wrap items-center justify-between gap-x-4 gap-y-2 border-b border-border px-4 py-3 sm:px-5">
        <h3 id={`bloque-${bloque.categoria.id}`} className="text-headline-md text-text-main">
          {titulo}
        </h3>
        <p className="flex flex-wrap items-center gap-x-2 gap-y-1 text-body-sm text-text-muted">
          {bloque.superior && (
            <span className="inline-flex items-center gap-1">
              Sube a <strong className="font-semibold text-text-main">{nombre(bloque.superior)}</strong>
            </span>
          )}
          {bloque.superior && bloque.inferior && <ArrowRight aria-hidden="true" className="size-3.5" />}
          {bloque.inferior && (
            <span className="inline-flex items-center gap-1">
              Baja a <strong className="font-semibold text-text-main">{nombre(bloque.inferior)}</strong>
            </span>
          )}
        </p>
      </header>
      {/*
        Solo las columnas que aplican (la categoría más alta no asciende y la más baja no desciende), pero en
        escritorio los descensos van siempre a la derecha para que los bloques se lean alineados.
      */}
      <div className="grid gap-5 p-4 sm:p-5 lg:grid-cols-2 lg:gap-6">
        {bloque.superior && (
          <ColumnaMovimientos
            titulo={`Ascienden a ${nombre(bloque.superior)}`}
            icono={ArrowUp}
            movimientos={bloque.ascensos}
            propuesta={propuesta}
            excluidos={excluidos}
          />
        )}
        {bloque.inferior && (
          <ColumnaMovimientos
            className="lg:col-start-2"
            titulo={`Descienden a ${nombre(bloque.inferior)}`}
            icono={ArrowDown}
            movimientos={bloque.descensos}
            propuesta={propuesta}
            excluidos={excluidos}
          />
        )}
      </div>
    </section>
  )
}
