import { ConsultaLiguilla } from '@/features/competencias/liguilla/ConsultaLiguilla'
import { PERMISOS_LIGUILLA } from '@/features/competencias/liguilla/etiquetas'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/**
 * Página de la liguilla (B-05, UI-019, DEC-303). `RutaConPermiso` solo mira el módulo, así que aquí se exigen
 * los dos permisos (la liguilla del grupo y la lista de temporadas y grupos) antes de montar la consulta.
 */
export function PantallaLiguilla() {
  return (
    <ConPermiso permiso={PERMISOS_LIGUILLA} todos alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <ConsultaLiguilla />
    </ConPermiso>
  )
}
