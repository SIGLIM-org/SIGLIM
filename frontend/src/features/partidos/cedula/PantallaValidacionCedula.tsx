import { useParams } from 'react-router'
import { ValidacionCedula } from '@/features/partidos/cedula/ValidacionCedula'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/**
 * Página de la ruta `/app/partidos/:partidoId/validacion` (F-27, H-17.3, DEC-234). Exige consultar
 * cédulas; el backend decide el alcance (LIGA o PROPIO, VAL-024) y vuelve a autorizar cada acción
 * (VAL-015, VAL-021).
 */
export function PantallaValidacionCedula() {
  const { partidoId = '' } = useParams()

  return (
    <ConPermiso permiso="partidos.cedula:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <ValidacionCedula key={partidoId} partidoId={partidoId} />
    </ConPermiso>
  )
}
