import { ArrowDown, ArrowUp, Ban, CircleCheck, Clock, MessageSquareWarning, type LucideIcon } from 'lucide-react'
import type { VarianteInsignia } from '@/components/ui/Insignia'
import type {
  EstadoPropuesta,
  Movimiento,
  PropuestaMovimiento,
  Referencia,
} from '@/features/competencias/ascensos/tipos'

/** Genera la propuesta el Programador [PROPUESTA] (DEC-312). */
export const GENERAR_PROPUESTA = 'competencias.propuesta:GENERAR'

/** La valida u observa el Presidente (RF-074, DEC-314). */
export const APROBAR_PROPUESTA = 'competencias.propuesta:APROBAR'

/** Cualquiera de los dos permisos consulta las propuestas (DEC-315). */
export const PERMISOS_PROPUESTA = [GENERAR_PROPUESTA, APROBAR_PROPUESTA] as const

/** Para elegir la temporada se lista con este permiso. */
export const CONSULTAR_TEMPORADAS = 'temporadas.temporada:CONSULTAR'

export const ESTADOS: Record<EstadoPropuesta, { etiqueta: string; variante: VarianteInsignia; icono: LucideIcon }> =
  {
    PROPUESTA: { etiqueta: 'Pendiente de validar', variante: 'advertencia', icono: Clock },
    VALIDADA: { etiqueta: 'Validada', variante: 'exito', icono: CircleCheck },
    OBSERVADA: { etiqueta: 'Observada', variante: 'error', icono: MessageSquareWarning },
  }

/** Cómo se ve el resultado de un equipo en la propuesta. */
export type Veredicto = {
  etiqueta: string
  variante: VarianteInsignia
  icono: LucideIcon
  /** El criterio aplicado al equipo, en una frase. */
  criterio: string
  /** Causas de la exclusión por RN-052; vacío si no está excluido. */
  causas: string[]
}

export function nombre(referencia: Referencia | null): string {
  return referencia?.nombre ?? 'Sin nombre visible'
}

/** «1.º», «12.º». */
export function ordinal(posicion: number): string {
  return `${posicion}.º`
}

/**
 * El criterio que la propuesta aplicó al equipo (DEC-312, RN-052). Se deduce de lo guardado: un excluido trae sus
 * causas; un ascenso después de un excluido ocupa su lugar; un descenso está entre los últimos de la tabla.
 */
export function veredicto(movimiento: Movimiento, propuesta: PropuestaMovimiento, excluidos: Movimiento[]): Veredicto {
  const { equiposAscienden, equiposDescienden } = propuesta.reglas

  if (movimiento.tipo === 'DESCENSO') {
    return {
      etiqueta: 'Desciende',
      variante: 'neutra',
      icono: ArrowDown,
      criterio: `Entre los ${equiposDescienden} últimos de la tabla final.`,
      causas: [],
    }
  }

  if (movimiento.excluido) {
    return {
      etiqueta: 'No asciende',
      variante: 'error',
      icono: Ban,
      criterio: 'Su lugar lo toma el siguiente elegible de la tabla.',
      causas: (movimiento.motivoExclusion ?? 'No es elegible')
        .split(';')
        .map((causa) => causa.trim())
        .filter(Boolean),
    }
  }

  // Fuera de los N primeros solo sube porque un excluido de arriba le cedió el lugar (RN-052).
  const excluidosArriba = excluidos.filter((excluido) => excluido.posicionFinal < movimiento.posicionFinal).length

  return {
    etiqueta: 'Asciende',
    variante: 'exito',
    icono: ArrowUp,
    criterio:
      movimiento.posicionFinal > equiposAscienden && excluidosArriba > 0
        ? `Es elegible y sube en lugar de ${excluidosArriba === 1 ? 'un equipo excluido' : 'los equipos excluidos'}.`
        : `Entre los ${equiposAscienden} primeros de la tabla final y elegible: sin adeudos, sin baja y sin otro equipo de su club en ${nombre(movimiento.categoriaDestino)}.`,
    causas: [],
  }
}

/** Movimientos de una categoría de origen, con sus categorías adyacentes. */
export type BloqueCategoria = {
  categoria: Referencia
  superior: Referencia | null
  inferior: Referencia | null
  ascensos: Movimiento[]
  descensos: Movimiento[]
}

/** Agrupa los movimientos por categoría de origen, en el orden en que llegan (el del catálogo). */
export function agruparPorCategoria(movimientos: readonly Movimiento[]): BloqueCategoria[] {
  const bloques = new Map<string, BloqueCategoria>()

  for (const movimiento of movimientos) {
    const bloque = bloques.get(movimiento.categoriaOrigen.id) ?? {
      categoria: movimiento.categoriaOrigen,
      superior: null,
      inferior: null,
      ascensos: [],
      descensos: [],
    }

    if (movimiento.tipo === 'ASCENSO') {
      bloque.superior = movimiento.categoriaDestino
      bloque.ascensos.push(movimiento)
    } else {
      bloque.inferior = movimiento.categoriaDestino
      bloque.descensos.push(movimiento)
    }
    bloques.set(movimiento.categoriaOrigen.id, bloque)
  }

  return [...bloques.values()]
}
