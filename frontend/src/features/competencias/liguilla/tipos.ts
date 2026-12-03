import type { EstadoPartido } from '@/features/programacion/tipos'
import type { EstadoTemporada, Referencia } from '@/features/temporadas/tipos'

/**
 * DTO de `GET /grupos/{id}/liguilla` (convenciones de API §6.10, B-25.1, B-25.2): mismos nombres que
 * `LiguillaDto` del backend.
 */

/** `CONFIGURACION` no se usa: la liguilla nace `EN_JUEGO` (DEC-291). */
export type EstadoFase = 'CONFIGURACION' | 'EN_JUEGO' | 'CONCLUIDA'

/** Valores de la liguilla en una versión de los parámetros de la temporada. */
export type ParametrosLiguilla = {
  version: number
  /** Valores de demostración que la Liga aún no aprueba: se rotulan «No oficial» (DEC-65, DEC-72). */
  esDemo: boolean
  clasificados: number
  /** Solo se genera `PARTIDO_UNICO` (DEC-294). */
  formato: 'PARTIDO_UNICO' | 'IDA_Y_VUELTA'
  empatePorPenales: boolean
}

export type FaseLiguilla = {
  id: string
  estado: EstadoFase
  parametrosVersion: number
  /** `nombre` es `null` si la sesión no puede ver ese perfil. */
  configuradaPor: { id: string; nombre: string | null }
  creadaEn: string
  /** Se llenan al aprobar la final (RF-081). */
  campeon: Referencia | null
  subcampeon: Referencia | null
}

export type Clasificado = {
  /** Lugar en la llave (1 = mejor); es la posición en la tabla (DEC-293). */
  siembra: number
  posicionTabla: number
  equipo: Referencia
  puntos: number
}

export type EquipoLlave = {
  id: string
  nombre: string
  siembra: number | null
}

/** Partido no cancelado de la llave con su resultado oficial vigente (DEC-299). */
export type PartidoLlave = {
  id: string
  jornadaId: string
  jornadaNumero: number
  /** ISO 8601 con desplazamiento, en la zona de negocio. */
  inicio: string
  cancha: Referencia
  estado: EstadoPartido
  /** El local es siempre el equipo A (DEC-293). Nulos sin resultado oficial. */
  golesLocal: number | null
  golesVisitante: number | null
  /** Nulos si no hubo penales. */
  penalesLocal: number | null
  penalesVisitante: number | null
  oficial: boolean
}

export type Llave = {
  /** `null` en la vista previa. */
  id: string | null
  ronda: number
  orden: number
  /** El mejor sembrado; juega de local. */
  equipoA: EquipoLlave | null
  equipoB: EquipoLlave | null
  ganador: Referencia | null
  /** `null` en la final y en la vista previa. */
  siguienteLlaveId: string | null
  partido: PartidoLlave | null
  /** Tiene sus dos equipos, sin partido activo ni ganador: se puede programar (DEC-296). */
  programable: boolean
}

/** Condición no cumplida para generar; `mensaje` ya viene en español y sin códigos internos. */
export type BloqueoLiguilla = {
  codigo: string
  mensaje: string
}

export type Liguilla = {
  grupo: Referencia
  temporada: Referencia & { estado: EstadoTemporada }
  categoria: Referencia
  /** Sin fase, la versión vigente; con fase, la versión con que se generó; `null` sin parámetros. */
  parametros: ParametrosLiguilla | null
  fase: FaseLiguilla | null
  /** En orden de siembra; sin fase, la vista previa (vacía si no se puede calcular). */
  clasificados: Clasificado[]
  /** log2(clasificados); 0 sin parámetros. */
  rondas: number
  /** Por ronda y orden; sin fase, solo la ronda 1 de la vista previa. */
  llaves: Llave[]
  bloqueos: BloqueoLiguilla[]
}
