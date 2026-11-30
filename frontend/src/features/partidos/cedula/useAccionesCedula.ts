import { useBandejaCedulas } from '@/features/partidos/cedula/api'
import type { AccionCedula, Cedula, FiltroBandeja } from '@/features/partidos/cedula/tipos'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'

const SIN_ACCIONES: readonly AccionCedula[] = []

/**
 * Acciones de la sesión sobre la cédula de F-27 (H-17.3, DEC-235) **[PROPUESTA]**. La cédula no trae
 * acciones: se toman de la fila de su partido en la bandeja `GET /cedulas` (DEC-222), que el backend
 * calcula con las mismas reglas de la aprobación y la devolución (central vigente, VAL-021, RF-124).
 * La pantalla nunca las deduce por su cuenta: sin fila o con la bandeja en error, no hay acciones.
 *
 * Solo se consulta con la cédula `PENDIENTE_VALIDACION` y con `partidos.cedula:APROBAR`, o con
 * `:APROBAR_VENCIDA` y el plazo vencido. Sin `APROBAR` se filtra por `plazoVencido=true`: la Comisión
 * solo actúa sobre las vencidas. 100 filas alcanzan porque el árbitro solo recibe las suyas.
 */
export function useAccionesCedula(cedula: Cedula | undefined) {
  const { yo } = useSesionActual()
  const puedeAprobar = tienePermiso(yo.permisos, 'partidos.cedula:APROBAR')
  const puedeAprobarVencida = tienePermiso(yo.permisos, 'partidos.cedula:APROBAR_VENCIDA')
  const consultar =
    cedula?.estado === 'PENDIENTE_VALIDACION' && (puedeAprobar || (puedeAprobarVencida && cedula.plazoVencido))
  const filtro: FiltroBandeja = puedeAprobar
    ? { estado: 'PENDIENTE_VALIDACION', tamano: 100 }
    : { estado: 'PENDIENTE_VALIDACION', plazoVencido: true, tamano: 100 }
  const bandeja = useBandejaCedulas(filtro, { enabled: consultar })
  const fila = consultar ? bandeja.data?.contenido.find(({ partido }) => partido.id === cedula.partido.id) : undefined

  return {
    /** Mientras carga, la pantalla no pinta botones. */
    cargando: consultar && bandeja.isPending,
    acciones: fila?.acciones ?? SIN_ACCIONES,
  }
}
