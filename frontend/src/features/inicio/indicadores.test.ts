import { describe, expect, it, vi } from 'vitest'
import { consultaDeConteo } from '@/features/inicio/api'
import {
  clubesDeSesion,
  cumpleRequisito,
  indicadoresVisibles,
  rutaDe,
  type PermisoInicio,
} from '@/features/inicio/indicadores'

// `api.ts` importa el cliente HTTP, que exige las variables de Supabase.
vi.mock('@/lib/api/cliente', () => ({ api: {} }))

function permiso(
  codigo: string,
  ambito: PermisoInicio['ambito'] = 'LIGA',
  clubId: string | null = null,
): PermisoInicio {
  return { codigo, ambito, clubId }
}

const PRESIDENTE = [
  permiso('programacion.jornada:APROBAR'),
  permiso('publicacion.comunicado:APROBAR'),
  permiso('organizacion.afiliacion:APROBAR'),
  permiso('seguridad.permisos:APROBAR_INCOMPATIBLE'),
  permiso('disciplina.recurso:RESOLVER'),
  permiso('disciplina.expediente:CONSULTAR'),
]

describe('indicadores de Inicio', () => {
  it('UI-002 · F-07: el Presidente ve jornadas, afiliaciones, permisos y recursos por aprobar', () => {
    expect(indicadoresVisibles(PRESIDENTE).map(({ id }) => id)).toEqual([
      'publicaciones',
      'afiliaciones',
      'permisos',
      'recursos',
    ])
  })

  it('ADR-0007: un permiso de liga en ámbito CLUB no muestra la bandeja de la liga', () => {
    const directiva = [
      permiso('organizacion.afiliacion:CAPTURAR', 'CLUB', 'c-1'),
      permiso('registros.registro:CONSULTAR', 'CLUB', 'c-1'),
      permiso('tesoreria.cobro:CONSULTAR', 'CLUB', 'c-1'),
    ]

    expect(indicadoresVisibles(directiva)).toEqual([])
  })

  it('exige todos los permisos de `todos`: sin consultar expedientes no hay recursos', () => {
    expect(
      cumpleRequisito([permiso('disciplina.recurso:RESOLVER')], {
        todos: ['disciplina.recurso:RESOLVER', 'disciplina.expediente:CONSULTAR'],
      }),
    ).toBe(false)
  })

  it('VAL-015: un requisito sin permisos no concede nada (denegación por defecto)', () => {
    expect(cumpleRequisito(PRESIDENTE, {})).toBe(false)
  })

  it('DEC-222: el árbitro con APROBAR propio ve sus cédulas por validar', () => {
    const arbitro = [
      permiso('partidos.cedula:APROBAR', 'PROPIO'),
      permiso('partidos.cedula:CONSULTAR', 'PROPIO'),
    ]

    expect(indicadoresVisibles(arbitro).map(({ id }) => id)).toEqual(['cedulas-por-validar'])
  })

  it('las publicaciones llevan a comunicados si la sesión solo aprueba comunicados', () => {
    const permisos = [permiso('publicacion.comunicado:APROBAR')]
    const [publicaciones] = indicadoresVisibles(permisos)

    expect(rutaDe(publicaciones, permisos)).toBe('/app/administracion/comunicados')
    expect(rutaDe(publicaciones, PRESIDENTE)).toBe('/app/programacion/jornadas')
  })

  it('clubesDeSesion devuelve cada club de ámbito CLUB una sola vez', () => {
    expect(
      clubesDeSesion([
        permiso('registros.registro:CONSULTAR', 'CLUB', 'c-1'),
        permiso('organizacion.equipo:CONSULTAR', 'CLUB', 'c-1'),
        permiso('organizacion.equipo:CONSULTAR', 'CLUB', 'c-2'),
        permiso('organizacion.equipo:CONSULTAR'),
      ]),
    ).toEqual(['c-1', 'c-2'])
  })

  it('consultaDeConteo pide una sola fila con o sin filtros', () => {
    expect(consultaDeConteo('publicaciones/pendientes')).toBe(
      'publicaciones/pendientes?pagina=0&tamano=1',
    )
    expect(consultaDeConteo('arbitros?estado=PROPUESTO')).toBe(
      'arbitros?estado=PROPUESTO&pagina=0&tamano=1',
    )
  })
})
