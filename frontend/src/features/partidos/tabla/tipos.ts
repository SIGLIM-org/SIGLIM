import type { CriterioDesempate } from '@/features/temporadas/tipos'

/** DTO de `GET /grupos/{id}/tabla` (convenciones de API §6.8, H-18.1): mismos nombres del contrato. */

export type Referencia = {
  id: string
  nombre: string
}

export type ParametrosTabla = {
  version: number
  /** Valores de demostración que la Liga aún no aprueba: se rotulan «No oficial» (DEC-65, DEC-72). */
  esDemo: boolean
  puntosVictoria: number
  puntosEmpate: number
  puntosDerrota: number
  criteriosDesempate: CriterioDesempate[]
  /** `SORTEO` está entre los criterios vigentes: registrar un sorteo cambia la tabla. */
  admiteSorteo: boolean
}

export type FilaTabla = {
  /** La de `calcular_tabla`; un empate total comparte posición. */
  posicion: number
  equipo: Referencia
  pj: number
  pg: number
  pe: number
  pp: number
  gf: number
  gc: number
  dg: number
  puntos: number
  expulsiones: number
  /** Criterio que separó al equipo de los que tenían sus mismos puntos; `null` si no empató o si persiste. */
  definidoPor: CriterioDesempate | null
  /** Lugar registrado por sorteo (1 = mejor), si lo hay. */
  ordenSorteo: number | null
  /** Indicadores calculados, aparte del dato oficial (RF-055). */
  indicadores: { efectividad: number | null }
}

export type EmpatePendiente = {
  posicion: number
  equipos: Referencia[]
}

export type TablaPosiciones = {
  grupo: Referencia
  temporada: Referencia
  categoria: Referencia
  /** `null` si la temporada no tiene parámetros; entonces `filas` va vacía. */
  parametros: ParametrosTabla | null
  filas: FilaTabla[]
  empatesPendientes: EmpatePendiente[]
}

/** Cuerpo de `POST /grupos/{id}/sorteos`: todos los equipos del empate, del mejor al peor lugar. */
export type RegistrarSorteo = {
  equipos: string[]
  motivo: string
}

/** Foto disponible de la tabla de un grupo (`GET /grupos/{id}/tabla/historial`, B-16.2). */
export type FotoTabla = {
  jornada: { id: string; numero: number }
  /** Fecha y hora en que se guardó la foto, en la zona de la liga. */
  generadaEn: string
}

/** Tabla guardada al cerrar una jornada (`GET /jornadas/{id}/tabla`, B-16.1, RF-051). */
export type TablaGuardada = FotoTabla & {
  tabla: TablaPosiciones
}
