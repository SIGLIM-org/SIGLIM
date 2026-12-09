import { CircleCheck, Scale, type LucideIcon } from 'lucide-react'
import type { VarianteInsignia } from '@/components/ui/Insignia'
import type { EstadoRecurso } from '@/features/disciplina/recursos/tipos'
import { ZONA_NEGOCIO } from '@/lib/zonaHoraria'

/** Estado del recurso con su insignia: ícono y texto, nunca solo color (RNF-008). */
export const estadoRecurso: Record<EstadoRecurso, { texto: string; variante: VarianteInsignia; icono: LucideIcon }> = {
  INTERPUESTO: { texto: 'En trámite', variante: 'advertencia', icono: Scale },
  RESUELTO: { texto: 'Resuelto', variante: 'exito', icono: CircleCheck },
}

const formatoDia = new Intl.DateTimeFormat('es-MX', {
  weekday: 'long',
  day: 'numeric',
  month: 'long',
  year: 'numeric',
  timeZone: 'UTC',
})

const formatoInstante = new Intl.DateTimeFormat('es-MX', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
  timeZone: ZONA_NEGOCIO,
})

/** «miércoles, 12 de septiembre de 2035» para un día `AAAA-MM-DD` (sin zona: es un día de calendario). */
export function textoDia(dia: string): string {
  const [anio, mes, diaMes] = dia.split('-').map(Number)
  return formatoDia.format(new Date(Date.UTC(anio, mes - 1, diaMes)))
}

/** Fecha y hora en la zona de la Liga. */
export function textoInstante(instante: string): string {
  return formatoInstante.format(new Date(instante))
}

/** «Queda 1 día hábil» o «Quedan 3 días hábiles». */
export function textoRestantes(dias: number): string {
  return dias === 1 ? 'Queda 1 día hábil' : `Quedan ${dias} días hábiles`
}
