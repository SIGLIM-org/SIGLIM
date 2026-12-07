import type { VarianteInsignia } from '@/components/ui/Insignia'
import type { EstadoSancion, Sancion } from '@/features/disciplina/expedientes/tipos'
import { formatearFecha } from '@/features/temporadas/fechas'

/** Textos de una sanción que comparten el expediente (F-31) y la lista de castigados (B-20.2). */

const formatoMoneda = new Intl.NumberFormat('es-MX', { style: 'currency', currency: 'MXN' })

export const estadoSancion: Record<EstadoSancion, { texto: string; variante: VarianteInsignia }> = {
  VIGENTE: { texto: 'Vigente', variante: 'error' },
  CUMPLIDA: { texto: 'Cumplida', variante: 'exito' },
  REVOCADA: { texto: 'Revocada', variante: 'neutra' },
}

/** Nombre del sancionado; el de una persona llega `null` si la sesión no puede verlo (RNF-012). */
export function sancionado(sancion: Sancion): string {
  const referencia = sancion.persona ?? sancion.equipo ?? sancion.club
  return referencia?.nombre ?? 'Persona sin acceso a sus datos'
}

export function cantidad(sancion: Sancion): string | null {
  if (sancion.partidos !== null) {
    return `${sancion.partidosCumplidos} de ${sancion.partidos} ${sancion.partidos === 1 ? 'partido' : 'partidos'}`
  }
  if (sancion.puntos !== null) {
    return `${sancion.puntos} ${sancion.puntos === 1 ? 'punto' : 'puntos'}`
  }
  return sancion.monto !== null ? formatoMoneda.format(sancion.monto) : null
}

export function vigencia(sancion: Sancion): string {
  const desde = formatearFecha(sancion.vigenteDesde)
  if (sancion.partidos !== null) {
    return `Desde ${desde}, por partidos`
  }
  return sancion.vigenteHasta ? `${desde} – ${formatearFecha(sancion.vigenteHasta)}` : `Desde ${desde}`
}
