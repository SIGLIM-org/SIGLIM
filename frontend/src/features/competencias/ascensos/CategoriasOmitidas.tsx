import { TriangleAlert } from 'lucide-react'
import type { CategoriaOmitida } from '@/features/competencias/ascensos/tipos'

type Props = {
  omitidas: readonly CategoriaOmitida[]
  /** Qué hacer para incluirlas; cambia si la propuesta ya está validada. */
  accion: string
}

/** Categorías que mueven equipos pero quedaron fuera de la propuesta, con su causa (DEC-316). */
export function CategoriasOmitidas({ omitidas, accion }: Props) {
  if (omitidas.length === 0) {
    return null
  }

  return (
    <section
      aria-labelledby="categorias-omitidas"
      className="flex gap-3 rounded-lg border border-warning/30 bg-warning/8 p-4"
    >
      <TriangleAlert aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-warning-strong" />
      <div className="flex min-w-0 flex-col gap-2">
        <h3 id="categorias-omitidas" className="text-headline-sm text-warning-strong">
          {omitidas.length === 1
            ? 'Una categoría no se calculó'
            : `${omitidas.length} categorías no se calcularon`}
        </h3>
        <ul className="flex flex-col gap-1.5 text-body-md text-text-main">
          {omitidas.map((omitida) => (
            <li key={omitida.categoria.id} className="max-w-prose">
              {omitida.motivo}
            </li>
          ))}
        </ul>
        <p className="text-body-sm text-text-muted">{accion}</p>
      </div>
    </section>
  )
}
