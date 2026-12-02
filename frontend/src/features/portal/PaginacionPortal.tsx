import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Button } from '@/components/ui/Button'

type Props = {
  /** Página que se muestra, empezando en 1. */
  pagina: number
  totalPaginas: number
  onCambiar: (pagina: number) => void
}

/**
 * Controles Anterior/Siguiente con «Página X de Y» (DEC-282). Con una sola página no se muestran.
 *
 * Refs: B-26.2, RF-086, DEC-282
 */
export function PaginacionPortal({ pagina, totalPaginas, onCambiar }: Props) {
  if (totalPaginas <= 1) {
    return null
  }

  return (
    <nav
      aria-label="Paginación"
      className="mt-6 flex flex-wrap items-center justify-between gap-3"
    >
      <Button
        variante="secundario"
        icono={ChevronLeft}
        disabled={pagina <= 1}
        onClick={() => onCambiar(pagina - 1)}
      >
        Anterior
      </Button>
      <p aria-live="polite" className="font-mono text-mono-data text-text-muted">
        Página {pagina} de {totalPaginas}
      </p>
      <Button
        variante="secundario"
        disabled={pagina >= totalPaginas}
        onClick={() => onCambiar(pagina + 1)}
      >
        Siguiente
        <ChevronRight aria-hidden="true" className="size-4" />
      </Button>
    </nav>
  )
}
