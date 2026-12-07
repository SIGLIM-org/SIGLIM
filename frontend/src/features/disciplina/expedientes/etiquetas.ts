import { CircleCheck, FileSearch, FolderOpen, Scale, Lock, type LucideIcon } from 'lucide-react'
import type { VarianteInsignia } from '@/components/ui/Insignia'
import type { EstadoExpediente, OrigenExpediente } from '@/features/disciplina/expedientes/tipos'

/** Estado del expediente con su insignia: ícono y texto, nunca solo color (RNF-008). */
export const estadoExpediente: Record<
  EstadoExpediente,
  { texto: string; variante: VarianteInsignia; icono: LucideIcon }
> = {
  ABIERTO: { texto: 'Abierto', variante: 'informacion', icono: FolderOpen },
  EN_REVISION: { texto: 'En revisión', variante: 'advertencia', icono: FileSearch },
  RESUELTO: { texto: 'Resuelto', variante: 'exito', icono: CircleCheck },
  EN_RECURSO: { texto: 'En recurso', variante: 'advertencia', icono: Scale },
  CERRADO: { texto: 'Cerrado', variante: 'neutra', icono: Lock },
}

export const origenExpediente: Record<OrigenExpediente, string> = {
  INCIDENCIA: 'Cédula',
  AUTOMATICO: 'Automático',
  MANUAL: 'Manual',
}

/** «Minuto 75» o nada si la incidencia no tiene minuto. */
export function textoMinuto(minuto: number | null): string | null {
  return minuto === null ? null : `Minuto ${minuto}`
}

/** «Halcones vs. Toros». */
export function nombrePartido(partido: { local: { nombre: string | null }; visitante: { nombre: string | null } }) {
  return `${partido.local.nombre ?? 'Local'} vs. ${partido.visitante.nombre ?? 'Visitante'}`
}

/** Nombre del involucrado; el de una persona que la sesión no puede ver no se muestra (RNF-012). */
export function nombreInvolucrado(involucrado: { personaId: string | null; nombre: string | null }) {
  return involucrado.nombre ?? (involucrado.personaId ? 'Persona sin acceso a sus datos' : 'Equipo')
}
