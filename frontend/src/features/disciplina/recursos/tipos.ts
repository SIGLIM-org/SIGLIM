import type { Referencia } from '@/features/disciplina/expedientes/tipos'

/** DTO de los recursos de inconformidad: los mismos nombres del contrato (convenciones de API §6.9, B-21.1). */

export type EstadoRecurso = 'INTERPUESTO' | 'RESUELTO'

/**
 * Plazo para interponer: días hábiles desde el día siguiente a la resolución (RF-067). Sale de los
 * parámetros de la temporada (3 [DEMO], PEN-041); con `noOficial` la interfaz lo rotula «No oficial».
 */
export type PlazoRecurso = {
  diasHabiles: number
  /** Último día en que se admite, `AAAA-MM-DD`. */
  fechaLimite: string
  noOficial: boolean
}

export type Recurso = {
  id: string
  expediente: { id: string; folio: string }
  resolucionId: string
  club: Referencia
  /** Argumentos del club. */
  motivo: string
  estado: EstadoRecurso
  interpuestoEn: string
  plazo: PlazoRecurso
  /** Resolución de segunda instancia; no viene mientras el recurso está interpuesto. */
  resolucionFinalId?: string
}

/** `GET /expedientes/{id}/plazo-recurso` (B-21.2): lo que queda del plazo y por qué clubes se puede interponer. */
export type PlazoRecursoExpediente = {
  expediente: { id: string; folio: string }
  resolucionId: string
  plazo: PlazoRecurso
  /** Días hábiles que quedan contando hoy; `0` si venció. */
  diasHabilesRestantes: number
  vencido: boolean
  clubes: Referencia[]
}

/** Filtros de `GET /recursos`; `tamano` de 1 a 100. */
export type FiltroRecursos = {
  estado?: EstadoRecurso
  pagina?: number
  tamano?: number
}

export type InterponerRecursoPeticion = { clubId?: string; motivo: string }

export type ResolverRecursoPeticion = { fundamentos: string }
