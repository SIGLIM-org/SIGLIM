/**
 * DTO de `GET /grupos/{id}/estadisticas-jugador` (convenciones de API §6.8, B-17.1): mismos nombres
 * del contrato. Son indicadores calculados desde las cédulas aprobadas, no dato oficial (RF-055).
 *
 * Refs: B-17.2, RF-054, RF-055, DEC-272
 */

export type ReferenciaEquipo = {
  id: string
  nombre: string
}

export type EstadisticaJugador = {
  registroJugadorId: string
  personaId: string
  /** Nombre completo: la consulta interna es para quienes administran la liga o su club. */
  jugador: string
  /** Equipo con el que se alineó; puede ser el de la categoría superior de su club. */
  equipo: ReferenciaEquipo
  /** Titular, o suplente que entró en una sustitución. */
  partidos: number
  /** Goles anotados; los autogoles van aparte y no suman al goleo. */
  goles: number
  autogoles: number
  tarjetasAmarillas: number
  tarjetasRojas: number
}
