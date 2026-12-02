import { ConsultaTablaPosiciones } from '@/features/partidos/tabla/ConsultaTablaPosiciones'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/** Permisos de F-29: la tabla del grupo y la lista de temporadas y grupos para elegirlo (DEC-270). */
export const PERMISOS_TABLA = ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR'] as const

/**
 * Página de la tabla de posiciones interna (F-29, H-18.2). `RutaConPermiso` solo mira el módulo, así que
 * aquí se exigen los dos permisos antes de montar la consulta.
 */
export function PantallaTablaPosiciones() {
  return (
    <ConPermiso permiso={PERMISOS_TABLA} todos alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <ConsultaTablaPosiciones />
    </ConPermiso>
  )
}
