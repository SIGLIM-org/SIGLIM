import { ConsultaReportes } from '@/features/reportes/ConsultaReportes'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/**
 * Página de la ruta de reportes (B-06, B-28.2). `RutaConPermiso` solo mira el módulo M-12, así
 * que aquí se exige `reportes.reporte:CONSULTAR` antes de montar la consulta.
 */
export function PantallaReportes() {
  return (
    <ConPermiso
      permiso="reportes.reporte:CONSULTAR"
      alternativa={<PaginaSinPermiso rutaInicio="/app" />}
    >
      <ConsultaReportes />
    </ConPermiso>
  )
}
