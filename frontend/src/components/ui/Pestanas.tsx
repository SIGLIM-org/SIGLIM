import { useRef, type KeyboardEvent } from 'react'
import type { LucideIcon } from 'lucide-react'

export type Pestana = {
  valor: string
  etiqueta: string
  icono?: LucideIcon
}

type Props = {
  /** Nombre accesible del grupo de pestañas, p. ej. «Vista de las estadísticas». */
  etiqueta: string
  pestanas: readonly Pestana[]
  activa: string
  onCambiar: (valor: string) => void
}

/**
 * Barra de pestañas con el patrón de WAI-ARIA: `role="tablist"`, un solo `tab` en el orden de
 * tabulación y flechas, Inicio y Fin para cambiar. Los paneles los dibuja quien la usa con
 * `role="tabpanel"`, `id={`panel-${valor}`}` y `aria-labelledby={`pestana-${valor}`}`.
 */
export function Pestanas({ etiqueta, pestanas, activa, onCambiar }: Props) {
  const botones = useRef<(HTMLButtonElement | null)[]>([])

  const mover = (indice: number) => {
    const siguiente = (indice + pestanas.length) % pestanas.length
    onCambiar(pestanas[siguiente].valor)
    botones.current[siguiente]?.focus()
  }

  const navegar = (evento: KeyboardEvent<HTMLDivElement>) => {
    const actual = pestanas.findIndex(({ valor }) => valor === activa)

    switch (evento.key) {
      case 'ArrowRight':
        evento.preventDefault()
        mover(actual + 1)
        break
      case 'ArrowLeft':
        evento.preventDefault()
        mover(actual - 1)
        break
      case 'Home':
        evento.preventDefault()
        mover(0)
        break
      case 'End':
        evento.preventDefault()
        mover(pestanas.length - 1)
        break
    }
  }

  return (
    <div
      role="tablist"
      aria-label={etiqueta}
      onKeyDown={navegar}
      // La línea base es una sombra interior y no un borde, como en `EstructuraTemporada`: queda
      // dentro de la caja y la línea activa se encima sin desbordar (sin barra vertical en Windows).
      className="flex min-w-0 overflow-x-auto overflow-y-hidden shadow-[inset_0_-2px_0_var(--color-border)]"
    >
      {pestanas.map(({ valor, etiqueta: texto, icono: Icono }, indice) => {
        const seleccionada = valor === activa

        return (
          <button
            key={valor}
            ref={(elemento) => {
              botones.current[indice] = elemento
            }}
            type="button"
            role="tab"
            id={`pestana-${valor}`}
            aria-selected={seleccionada}
            aria-controls={`panel-${valor}`}
            tabIndex={seleccionada ? 0 : -1}
            onClick={() => onCambiar(valor)}
            className={[
              'flex min-h-11 shrink-0 items-center gap-2 border-b-2 px-3 text-label-md transition-colors sm:px-4',
              seleccionada
                ? 'border-primary text-primary'
                : 'border-transparent text-text-muted hover:text-text-main',
            ].join(' ')}
          >
            {Icono && <Icono aria-hidden="true" className="size-4 shrink-0" />}
            {texto}
          </button>
        )
      })}
    </div>
  )
}
