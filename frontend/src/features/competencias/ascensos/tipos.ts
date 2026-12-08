/** Tipos de la propuesta de ascensos y descensos (convenciones de API §6.10, B-24.1, DEC-312 a DEC-316). */

export type Referencia = {
  id: string
  /** Nulo si la sesión no puede ver el perfil. */
  nombre: string | null
}

export type EstadoPropuesta = 'PROPUESTA' | 'VALIDADA' | 'OBSERVADA'

export type TipoMovimiento = 'ASCENSO' | 'DESCENSO'

export type DecisionPropuesta = 'VALIDADA' | 'OBSERVADA'

/** Reglas de la versión de parámetros que produjo la propuesta; `esDemo` se rotula «No oficial» (DEC-65). */
export type ReglasMovimiento = {
  version: number
  esDemo: boolean
  equiposAscienden: number
  equiposDescienden: number
}

/** Un equipo que sube o baja, o que no sube por RN-052 (`excluido`). */
export type Movimiento = {
  equipo: Referencia
  tipo: TipoMovimiento
  categoriaOrigen: Referencia
  categoriaDestino: Referencia
  posicionFinal: number
  excluido: boolean
  /** Causas separadas por «; »; nulo si no está excluido. */
  motivoExclusion: string | null
}

/** Categoría que mueve equipos pero no se calculó (DEC-316). */
export type CategoriaOmitida = {
  categoria: Referencia
  /** Código del ERS de la causa (`RF-069`, `RF-070`, `VAL-011`). */
  codigo: string
  motivo: string
}

export type PropuestaMovimiento = {
  id: string
  temporada: Referencia
  estado: EstadoPropuesta
  reglas: ReglasMovimiento
  generadaPor: Referencia
  generadaEn: string
  validadaPor: Referencia | null
  validadaEn: string | null
  observaciones: string | null
  movimientos: Movimiento[]
  categoriasOmitidas: CategoriaOmitida[]
}

export type ResolverPropuestaPeticion = {
  decision: DecisionPropuesta
  motivo: string
}
