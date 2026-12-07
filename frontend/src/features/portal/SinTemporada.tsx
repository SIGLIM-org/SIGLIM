import { CalendarX2 } from 'lucide-react'
import { EstadoVacio } from '@/components/ui/EstadoVacio'

const DESCRIPCION_POR_OMISION =
  'El portal muestra la programación, los resultados y las tablas de posiciones cuando la Liga publica la temporada.'

type Props = {
  /** Qué muestra la página cuando haya temporada (B-26.2); por omisión, el texto general del portal. */
  descripcion?: string
}

/**
 * Estado del portal cuando la Liga no tiene una temporada publicada (`404` de
 * `GET /publico/temporada`): lo dice sin mostrar un error y la página no hace más consultas.
 *
 * Refs: H-19.2, B-26.2, F-01, F-03, F-04, UI-020, DEC-247, DEC-257
 */
export function SinTemporada({ descripcion = DESCRIPCION_POR_OMISION }: Props) {
  return (
    <EstadoVacio
      titulo="Aún no hay una temporada publicada"
      descripcion={descripcion}
      icono={CalendarX2}
    />
  )
}
