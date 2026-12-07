import type { VarianteInsignia } from '@/components/ui/Insignia'
import type { FaseLiguilla, Llave } from '@/features/competencias/liguilla/tipos'

/** Permisos de B-05 (DEC-303): la liguilla del grupo y la lista de temporadas y grupos, como F-29. */
export const PERMISOS_LIGUILLA = ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR'] as const

/** Generar la liguilla (DEC-291, DEC-303): el Programador, sobre la liga. */
export const GENERAR_LIGUILLA = 'competencias.fase:EDITAR'

/** Con este permiso se editan hoy los parámetros en F-11 (DEC-308). */
export const EDITAR_PARAMETROS = 'temporadas.parametros:EDITAR'

/**
 * Nombre de la ronda por las que faltan para la final (DEC-305): 0 → «Final», 1 → «Semifinal»,
 * 2 → «Cuartos de final», 3 → «Octavos de final»; más lejos, «Ronda N».
 */
export function nombreRonda(ronda: number, rondas: number): string {
  switch (rondas - ronda) {
    case 0:
      return 'Final'
    case 1:
      return 'Semifinal'
    case 2:
      return 'Cuartos de final'
    case 3:
      return 'Octavos de final'
    default:
      return `Ronda ${ronda}`
  }
}

/** «Llave 1-2»: ronda y orden, como la nombra la auditoría. */
export function nombreLlave(llave: Pick<Llave, 'ronda' | 'orden'>): string {
  return `Llave ${llave.ronda}-${llave.orden}`
}

/** Estado visible de la liguilla: sin fase todavía no se genera. */
export function estadoLiguilla(fase: FaseLiguilla | null): { texto: string; variante: VarianteInsignia } {
  if (!fase) {
    return { texto: 'Sin generar', variante: 'neutra' }
  }

  return fase.estado === 'CONCLUIDA'
    ? { texto: 'Concluida', variante: 'exito' }
    : { texto: 'En juego', variante: 'informacion' }
}

/**
 * De dónde saldrán los equipos que le faltan a una llave: las llaves que avanzan a ella y aún no tienen
 * ganador, por orden. El primer ganador queda en A y el segundo se ordena por siembra (DEC-297), así que
 * si A ya está, el lugar de B es el de la única llave pendiente.
 */
export function origenesPendientes(llave: Llave, llaves: readonly Llave[]): { a?: Llave; b?: Llave } {
  if (!llave.id) {
    return {}
  }

  const pendientes = llaves
    .filter(({ siguienteLlaveId, ganador }) => siguienteLlaveId === llave.id && !ganador)
    .sort((primera, segunda) => primera.orden - segunda.orden)

  if (llave.equipoA) {
    return { b: pendientes[0] }
  }

  return { a: pendientes[0], b: pendientes[1] }
}
