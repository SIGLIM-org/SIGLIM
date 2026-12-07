import { fechaEnZona } from '@/features/canchas/fechas'
import type {
  JornadaCalendario,
  JornadaPublica,
  PartidoPublico,
  ReferenciaPublica,
} from '@/features/portal/tipos'

/**
 * Textos y agrupaciones de la programación, los resultados y la tabla del portal (DEC-255, DEC-256).
 *
 * Refs: H-19.2, B-26.2, UI-020, DEC-255, DEC-256, DEC-281 a DEC-283
 */

/* Las fechas sin hora se representan en UTC para que la zona de la máquina no las mueva. */
const formatoDia = new Intl.DateTimeFormat('es-MX', { timeZone: 'UTC', day: 'numeric' })
const formatoMes = new Intl.DateTimeFormat('es-MX', { timeZone: 'UTC', month: 'short' })
const formatoAnio = new Intl.DateTimeFormat('es-MX', { timeZone: 'UTC', year: 'numeric' })

function fechaUtc(fecha: string): Date {
  return new Date(`${fecha}T00:00:00Z`)
}

function mes(fecha: string): string {
  return formatoMes.format(fechaUtc(fecha)).replace('.', '')
}

/** «A» → «Grupo A»; un nombre que ya dice «Grupo» se deja igual. */
export function nombreGrupo(nombre: string): string {
  return /^grupo\b/i.test(nombre.trim()) ? nombre : `Grupo ${nombre}`
}

/** «2026» → «Temporada 2026»; un nombre que ya dice «Temporada» se deja igual. */
export function nombreTemporada(nombre: string): string {
  return /^temporada\b/i.test(nombre.trim()) ? nombre : `Temporada ${nombre}`
}

/** «Primera Fuerza · Grupo A». */
export function etiquetaCategoriaGrupo(
  categoria: ReferenciaPublica,
  grupo: ReferenciaPublica,
): string {
  return `${categoria.nombre} · ${nombreGrupo(grupo.nombre)}`
}

/** «Jornada 3» o «Fase final» (liguilla). */
export function etiquetaJornada(jornada: JornadaPublica): string {
  return jornada.faseFinal ? 'Fase final' : `Jornada ${jornada.numero}`
}

/** «1 partido», «3 partidos». */
export function conCantidad(cantidad: number, singular: string, plural: string): string {
  return `${cantidad} ${cantidad === 1 ? singular : plural}`
}

/**
 * Rango corto para el navegador de semanas: «23 – 29 nov 2026», «30 nov – 6 dic 2026» o
 * «29 dic 2026 – 4 ene 2027».
 */
export function formatearRangoCorto(desde: string, hasta: string): string {
  const anioDesde = formatoAnio.format(fechaUtc(desde))
  const anioHasta = formatoAnio.format(fechaUtc(hasta))
  const diaDesde = formatoDia.format(fechaUtc(desde))
  const finHasta = `${formatoDia.format(fechaUtc(hasta))} ${mes(hasta)} ${anioHasta}`

  if (anioDesde !== anioHasta) {
    return `${diaDesde} ${mes(desde)} ${anioDesde} – ${finHasta}`
  }

  if (mes(desde) !== mes(hasta)) {
    return `${diaDesde} ${mes(desde)} – ${finHasta}`
  }

  return `${diaDesde} – ${finHasta}`
}

/** Fecha `AAAA-MM-DD` corta con año: «20 nov 2026» (B-26.2). */
export function formatearFecha(fecha: string): string {
  return `${formatoDia.format(fechaUtc(fecha))} ${mes(fecha)} ${formatoAnio.format(fechaUtc(fecha))}`
}

/** Fecha corta con año de un instante ISO 8601, en la zona de la liga: «25 nov 2026». */
export function formatearFechaDeInstante(instante: string): string {
  return formatearFecha(fechaEnZona(instante))
}

/** Rango de una jornada: «28 – 29 nov 2026», o un solo día si empieza y termina el mismo. */
export function formatearRangoFechas(desde: string, hasta: string): string {
  return desde === hasta ? formatearFecha(desde) : formatearRangoCorto(desde, hasta)
}

/** Encabezado de una jornada del calendario: «Jornada 3» o «Fase final · Jornada 1» (DEC-281). */
export function etiquetaJornadaCalendario({
  numero,
  faseFinal,
}: Pick<JornadaCalendario, 'numero' | 'faseFinal'>): string {
  return faseFinal ? `Fase final · Jornada ${numero}` : `Jornada ${numero}`
}

/** Ancla de una jornada en el calendario, para «Ir a la jornada actual» (DEC-281). */
export function anclaJornada(id: string): string {
  return `jornada-${id}`
}

/**
 * Jornada actual del calendario [PROPUESTA] (DEC-281): la primera, en el orden del backend, cuyo
 * último día es hoy o posterior en la zona de la liga. Las que no tienen fechas no cuentan.
 */
export function jornadaActual(
  jornadas: Pick<JornadaCalendario, 'id' | 'fechaFin'>[],
  hoy: string = fechaEnZona(Date.now()),
): string | undefined {
  return jornadas.find(({ fechaFin }) => fechaFin !== null && fechaFin >= hoy)?.id
}

/** «3 partidos (1 cumplido)» de una suspensión; sin partidos cumplidos conocidos, solo «3 partidos». */
export function textoPartidosSuspension(partidos: number, cumplidos: number | null): string {
  const total = conCantidad(partidos, 'partido', 'partidos')

  return cumplidos === null ? total : `${total} (${conCantidad(cumplidos, 'cumplido', 'cumplidos')})`
}

/** «Desde 20 nov 2026» o «Desde 20 nov 2026 hasta 5 dic 2026» (DEC-283). */
export function textoVigencia(desde: string, hasta: string | null): string {
  const inicio = `Desde ${formatearFecha(desde)}`

  return hasta ? `${inicio} hasta ${formatearFecha(hasta)}` : inicio
}

/** Diferencia de goles con signo: «+5», «-3», «0». */
export function formatearDiferencia(diferencia: number): string {
  return diferencia > 0 ? `+${diferencia}` : String(diferencia)
}

export type GrupoPorDia<T> = { fecha: string; elementos: T[] }

/** Agrupa por día en la zona de la liga, en el orden en que vienen (el backend ya ordena). */
export function agruparPorDia<T extends { inicio: string }>(elementos: T[]): GrupoPorDia<T>[] {
  const grupos: GrupoPorDia<T>[] = []

  for (const elemento of elementos) {
    const fecha = fechaEnZona(elemento.inicio)
    const existente = grupos.find((grupo) => grupo.fecha === fecha)

    if (existente) {
      existente.elementos.push(elemento)
    } else {
      grupos.push({ fecha, elementos: [elemento] })
    }
  }

  return grupos
}

export type PartidosPorCancha = {
  cancha: string
  sede?: string
  partidos: PartidoPublico[]
}

/**
 * Partidos de un día agrupados por cancha (F-01). Las canchas aparecen en el orden de su primer
 * partido y, dentro, los partidos conservan el orden por hora.
 */
export function agruparPorCancha(partidos: PartidoPublico[]): PartidosPorCancha[] {
  const grupos: PartidosPorCancha[] = []

  for (const partido of partidos) {
    const clave = `${partido.cancha.nombre}|${partido.sede ?? ''}`
    const existente = grupos.find(
      (grupo) => `${grupo.cancha}|${grupo.sede ?? ''}` === clave,
    )

    if (existente) {
      existente.partidos.push(partido)
    } else {
      grupos.push({ cancha: partido.cancha.nombre, sede: partido.sede, partidos: [partido] })
    }
  }

  return grupos
}
