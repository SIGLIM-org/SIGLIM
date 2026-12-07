import { useId, useState, type ReactNode } from 'react'
import { ChevronDown, RotateCcw, SlidersHorizontal, X } from 'lucide-react'
import { Button } from '@/components/ui/Button'

export type ChipFiltro = {
  clave: string
  texto: string
  onQuitar: () => void
}

type Props = {
  /** Filtros activos como chips que se pueden quitar (solo en pantallas pequeñas). */
  chips: ChipFiltro[]
  onLimpiar: () => void
  /**
   * Columnas del panel en `lg`, con la última para «Limpiar filtros», p. ej.
   * `lg:grid-cols-[1fr_1fr_auto]`.
   */
  columnasLg: string
  /** Los campos de filtro (`CampoSeleccion`). */
  children: ReactNode
}

/**
 * Panel de filtros del portal (DEC-254): en `lg` los campos y «Limpiar filtros» en una fila; en
 * pantallas pequeñas el panel se abre con el botón «Filtros», que cuenta los activos, y los activos se
 * muestran como chips que se pueden quitar, sin hoja inferior (F-02). Lo comparten la programación,
 * los resultados, las sanciones y los equipos.
 *
 * Refs: H-19.2, B-26.2, F-02, UI-020, RF-087 a RF-089, DEC-254, DEC-283
 */
export function PanelFiltros({ chips, onLimpiar, columnasLg, children }: Props) {
  const id = useId()
  const [abierto, setAbierto] = useState(false)
  const activos = chips.length
  const idPanel = `${id}-panel`

  return (
    <section aria-label="Filtros de consulta" className="mt-6">
      <div className="flex flex-wrap items-center gap-2 lg:hidden">
        <button
          type="button"
          aria-expanded={abierto}
          aria-controls={idPanel}
          onClick={() => setAbierto((actual) => !actual)}
          className="inline-flex min-h-11 items-center gap-2 rounded-md border border-border bg-surface px-4 text-label-md text-text-main transition-colors hover:bg-background"
        >
          <SlidersHorizontal aria-hidden="true" className="size-4" />
          Filtros
          {activos > 0 && (
            <span className="grid min-w-5 place-items-center rounded-md bg-primary px-1.5 font-mono text-label-sm text-on-primary">
              {activos}
              <span className="sr-only"> activos</span>
            </span>
          )}
          <ChevronDown
            aria-hidden="true"
            className={`size-4 transition-transform motion-reduce:transition-none ${abierto ? 'rotate-180' : ''}`}
          />
        </button>

        {chips.length > 0 && (
          <ul aria-label="Filtros activos" className="flex flex-wrap gap-2">
            {chips.map((chip) => (
              <li key={chip.clave}>
                <button
                  type="button"
                  aria-label={`Quitar filtro ${chip.texto}`}
                  onClick={chip.onQuitar}
                  className="inline-flex min-h-11 items-center gap-1.5 rounded-md border border-border bg-surface px-3 text-label-md text-text-main transition-colors hover:bg-background"
                >
                  {chip.texto}
                  <X aria-hidden="true" className="size-4 text-text-muted" />
                </button>
              </li>
            ))}
          </ul>
        )}
      </div>

      <div
        id={idPanel}
        className={`${abierto ? 'grid' : 'hidden'} mt-3 gap-4 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2 lg:mt-0 lg:grid ${columnasLg} lg:items-start`}
      >
        {children}

        <Button
          variante="secundario"
          icono={RotateCcw}
          onClick={onLimpiar}
          disabled={activos === 0}
          /* El margen alinea el botón con los campos, debajo de sus etiquetas. */
          className="sm:col-span-2 lg:col-span-1 lg:mt-[1.625rem]"
        >
          Limpiar filtros
        </Button>
      </div>
    </section>
  )
}
