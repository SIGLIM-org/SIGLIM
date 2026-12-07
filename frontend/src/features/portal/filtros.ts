import { useCallback } from 'react'
import { useSearchParams } from 'react-router'
import type { TemporadaPublica } from '@/features/portal/tipos'

/**
 * Filtros del portal en la URL (DEC-252): un enlace compartido abre la misma consulta. Lo que no
 * tiene el formato que acepta el backend se ignora aquí, en lugar de mandar una petición que
 * termine en `400 VALIDACION` (convenciones de API §8).
 *
 * Parámetros: `semana` (lunes de la programación), `desde` y `hasta` (rango de resultados),
 * `categoria`, `grupo` y `equipo`.
 *
 * Refs: H-19.2, RF-089, DEC-252, DEC-254
 */

/** Rango máximo que acepta el backend, en días (DEC-248, [PROPUESTA] en convenciones §8). */
export const DIAS_MAXIMOS_RANGO = 31

const PATRON_FECHA = /^\d{4}-\d{2}-\d{2}$/
const PATRON_UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i
const MS_POR_DIA = 86_400_000

/** `AAAA-MM-DD` de un día que existe: «2026-02-30» no lo es. */
export function esFechaValida(valor: string | null | undefined): valor is string {
  if (!valor || !PATRON_FECHA.test(valor)) {
    return false
  }

  const fecha = new Date(`${valor}T00:00:00Z`)

  return !Number.isNaN(fecha.getTime()) && fecha.toISOString().slice(0, 10) === valor
}

/** Identificador con formato UUID, el único que aceptan los filtros y `{id}` del portal. */
export function esUuid(valor: string | null | undefined): valor is string {
  return Boolean(valor) && PATRON_UUID.test(valor ?? '')
}

/** Días entre dos fechas `AAAA-MM-DD` (0 si son la misma). */
export function diasEntre(desde: string, hasta: string): number {
  return Math.round(
    (Date.parse(`${hasta}T00:00:00Z`) - Date.parse(`${desde}T00:00:00Z`)) / MS_POR_DIA,
  )
}

/** Categoría, grupo y equipo elegidos; los tres se envían como `categoriaId`, `grupoId` y `equipoId`. */
export type FiltrosEquipo = {
  categoriaId?: string
  grupoId?: string
  equipoId?: string
}

export type FiltrosPortal = FiltrosEquipo & {
  /** Fecha de la semana de la programación; la página toma el lunes de esa semana. */
  semana?: string
  /** Rango de resultados; solo vienen los dos juntos y con un rango que el backend acepta. */
  desde?: string
  hasta?: string
}

/** Nombre de cada filtro en la URL. */
export type ParametroPortal = 'semana' | 'desde' | 'hasta' | 'categoria' | 'grupo' | 'equipo'

/**
 * Lee y valida los filtros de la URL. Lo inválido se ignora (DEC-252): una fecha que no existe, un
 * id sin formato UUID, un rango invertido o de más de 31 días, o un grupo sin categoría (el grupo
 * siempre se elige dentro de una categoría, DEC-254).
 */
export function leerFiltros(parametros: URLSearchParams): FiltrosPortal {
  const filtros: FiltrosPortal = {}

  const semana = parametros.get('semana')
  if (esFechaValida(semana)) {
    filtros.semana = semana
  }

  const desde = parametros.get('desde')
  const hasta = parametros.get('hasta')
  if (esFechaValida(desde) && esFechaValida(hasta)) {
    const dias = diasEntre(desde, hasta)
    if (dias >= 0 && dias < DIAS_MAXIMOS_RANGO) {
      filtros.desde = desde
      filtros.hasta = hasta
    }
  }

  const categoria = parametros.get('categoria')
  if (esUuid(categoria)) {
    filtros.categoriaId = categoria

    const grupo = parametros.get('grupo')
    if (esUuid(grupo)) {
      filtros.grupoId = grupo
    }
  }

  const equipo = parametros.get('equipo')
  if (esUuid(equipo)) {
    filtros.equipoId = equipo
  }

  return filtros
}

/**
 * Descarta la categoría que no está en la temporada publicada y el grupo que no pertenece a la
 * categoría elegida (p. ej. un enlace viejo). El equipo se conserva: sus opciones salen de la propia
 * consulta (DEC-254).
 */
export function ajustarATemporada(
  filtros: FiltrosEquipo,
  temporada: TemporadaPublica | undefined,
): FiltrosEquipo {
  const categoria = temporada?.categorias?.find(({ id }) => id === filtros.categoriaId)
  const grupo = categoria?.grupos.find(({ id }) => id === filtros.grupoId)

  return {
    categoriaId: categoria?.id,
    grupoId: grupo?.id,
    equipoId: filtros.equipoId,
  }
}

/** Número de filtros activos, para el botón «Filtros» en pantallas pequeñas. */
export function contarFiltros(filtros: FiltrosEquipo): number {
  return [filtros.categoriaId, filtros.grupoId, filtros.equipoId].filter(Boolean).length
}

/** Copia de los parámetros con los cambios aplicados; `undefined` o vacío quita el parámetro. */
export function escribirFiltros(
  parametros: URLSearchParams,
  cambios: Partial<Record<ParametroPortal, string | undefined>>,
): URLSearchParams {
  const nuevos = new URLSearchParams(parametros)

  for (const [clave, valor] of Object.entries(cambios)) {
    if (valor) {
      nuevos.set(clave, valor)
    } else {
      nuevos.delete(clave)
    }
  }

  return nuevos
}

/** Cambios de la URL al elegir un filtro: cambiar la categoría limpia grupo y equipo (DEC-254). */
export function cambiosDeFiltro(
  filtro: keyof FiltrosEquipo,
  valor: string | undefined,
): Partial<Record<ParametroPortal, string | undefined>> {
  if (filtro === 'categoriaId') {
    return { categoria: valor, grupo: undefined, equipo: undefined }
  }

  return filtro === 'grupoId' ? { grupo: valor } : { equipo: valor }
}

/**
 * Filtros validados de la URL y la forma de cambiarlos. Se escribe con `replace` para no llenar el
 * historial con cada selección; la URL siempre refleja la consulta que se muestra.
 */
export function useFiltrosPortal() {
  const [parametros, setParametros] = useSearchParams()

  const actualizar = useCallback(
    (cambios: Partial<Record<ParametroPortal, string | undefined>>) => {
      setParametros((actuales) => escribirFiltros(actuales, cambios), { replace: true })
    },
    [setParametros],
  )

  return { filtros: leerFiltros(parametros), actualizar }
}

/** Mayor página que acepta el backend: `pagina` es un `int` de Java. */
export const PAGINA_MAXIMA = 2_147_483_647

/**
 * `?pagina=` de los comunicados, empezando en 1 (DEC-282): lo que no es un entero de 1 a
 * `PAGINA_MAXIMA` es la página 1.
 */
export function leerPagina(valor: string | null): number {
  const numero = valor && /^\d+$/.test(valor) ? Number(valor) : 1

  return Number.isSafeInteger(numero) && numero >= 1 && numero <= PAGINA_MAXIMA ? numero : 1
}
