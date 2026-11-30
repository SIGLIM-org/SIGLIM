import {
  CalendarClock,
  CalendarDays,
  CircleAlert,
  CircleCheck,
  CirclePlay,
  CircleX,
  type LucideIcon,
} from 'lucide-react'
import { Insignia } from '@/components/ui/Insignia'
import { estadoPartido } from '@/features/canchas/etiquetas'

const iconos: Record<string, LucideIcon> = {
  PROGRAMADO: CalendarDays,
  EN_CURSO: CirclePlay,
  FINALIZADO: CircleCheck,
  SUSPENDIDO: CircleAlert,
  REPROGRAMADO: CalendarClock,
  CANCELADO: CircleX,
}

type Props = {
  estado: string
}

/**
 * Estado del partido en el portal: Programado, En curso, Finalizado, Suspendido o Reprogramado, con
 * la variante de `canchas/etiquetas` y un ícono propio para no depender del color (RNF-008). El
 * estado es el de la consulta, no en tiempo real (D-09).
 *
 * Refs: H-19.2, F-01, F-02, UI-020, RF-082, DEC-255
 */
export function InsigniaEstadoPartido({ estado }: Props) {
  const { texto, variante } = estadoPartido(estado)

  return (
    <Insignia variante={variante} icono={iconos[estado]}>
      {texto}
    </Insignia>
  )
}
