import { CalendarX2 } from 'lucide-react'
import { EstadoVacio } from '@/components/ui/EstadoVacio'

/**
 * Estado del portal cuando la Liga no tiene una temporada publicada (`404` de
 * `GET /publico/temporada`): lo dice sin mostrar un error y la página no hace más consultas.
 *
 * Refs: H-19.2, F-01, F-03, F-04, UI-020, DEC-247, DEC-257
 */
export function SinTemporada() {
  return (
    <EstadoVacio
      titulo="Aún no hay una temporada publicada"
      descripcion="El portal muestra la programación, los resultados y las tablas de posiciones cuando la Liga publica la temporada."
      icono={CalendarX2}
    />
  )
}
