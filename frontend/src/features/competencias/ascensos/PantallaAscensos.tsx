import { ConsultaAscensos } from '@/features/competencias/ascensos/ConsultaAscensos'
import { CONSULTAR_TEMPORADAS, PERMISOS_PROPUESTA } from '@/features/competencias/ascensos/etiquetas'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/**
 * Página de ascensos y descensos (B-04, UI-018). `RutaConPermiso` solo mira el módulo; aquí se exige generar o
 * aprobar la propuesta (DEC-315) y consultar temporadas para elegirla.
 */
export function PantallaAscensos() {
  const sinPermiso = <PaginaSinPermiso rutaInicio="/app" />

  return (
    <ConPermiso permiso={PERMISOS_PROPUESTA} alternativa={sinPermiso}>
      <ConPermiso permiso={CONSULTAR_TEMPORADAS} alternativa={sinPermiso}>
        <ConsultaAscensos />
      </ConPermiso>
    </ConPermiso>
  )
}
