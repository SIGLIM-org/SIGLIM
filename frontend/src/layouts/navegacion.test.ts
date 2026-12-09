import { describe, expect, it } from 'vitest'
import type { Ambito } from '@/features/seguridad/tipos'
import {
  PERMISOS_CONSULTA_PROPIA,
  seccionDeRuta,
  seccionesApp,
  seccionesPermitidas,
} from '@/layouts/navegacion'

describe('subsecciones', () => {
  it('H-07.2: Programación ofrece Canchas con su permiso y la ruta queda en la sección', () => {
    const programacion = seccionesApp.find(({ nombre }) => nombre === 'Programación')

    expect(programacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Canchas',
        ruta: '/app/programacion/canchas',
        permiso: 'canchas.cancha:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/programacion/canchas/c1')?.nombre).toBe('Programación')
  })

  it('H-12.4: Programación ofrece Jornadas con su permiso y la ruta queda en la sección', () => {
    const programacion = seccionesApp.find(({ nombre }) => nombre === 'Programación')

    expect(programacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Jornadas',
        ruta: '/app/programacion/jornadas',
        permiso: 'programacion.jornada:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/programacion/jornadas')?.nombre).toBe('Programación')
  })

  it('H-11.2: Programación ofrece Árbitros con su permiso y la ruta queda en la sección', () => {
    const programacion = seccionesApp.find(({ nombre }) => nombre === 'Programación')

    expect(programacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Árbitros',
        ruta: '/app/programacion/arbitros',
        permiso: 'arbitraje.arbitro:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/programacion/arbitros')?.nombre).toBe('Programación')
  })

  it('H-14.2 · DEC-209: Programación ofrece Designaciones después de Árbitros con sus tres permisos', () => {
    const programacion = seccionesApp.find(({ nombre }) => nombre === 'Programación')
    const nombres = programacion?.subsecciones?.map(({ nombre }) => nombre) ?? []

    expect(programacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Designaciones',
        ruta: '/app/programacion/designaciones',
        permiso: [
          'arbitraje.designacion:CONSULTAR',
          'arbitraje.arbitro:CONSULTAR',
          'partidos.partido:CONSULTAR',
        ],
        requiereTodos: true,
        descripcion: 'Árbitros de cada partido de la jornada.',
      }),
    )
    expect(nombres.indexOf('Designaciones')).toBe(nombres.indexOf('Árbitros') + 1)
    expect(seccionDeRuta('/app/programacion/designaciones')?.nombre).toBe('Programación')
  })

  it('H-06.2: Organización ofrece Clubes con su permiso y la ruta queda en la sección', () => {
    const organizacion = seccionesApp.find(({ nombre }) => nombre === 'Organización')

    expect(organizacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Clubes',
        ruta: '/app/organizacion/clubes',
        permiso: 'organizacion.club:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/organizacion/clubes/c1')?.nombre).toBe('Organización')
  })

  it('H-08.2: Organización ofrece Afiliaciones con sus dos permisos', () => {
    const organizacion = seccionesApp.find(({ nombre }) => nombre === 'Organización')

    expect(organizacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Afiliaciones',
        ruta: '/app/organizacion/afiliaciones',
        permiso: [
          'organizacion.afiliacion:CAPTURAR',
          'organizacion.afiliacion:APROBAR',
        ],
      }),
    )
    expect(seccionDeRuta('/app/organizacion/afiliaciones/af-1')?.nombre).toBe('Organización')
  })

  it('H-09.4 · DEC-116: Organización ofrece Jugadores con los tres permisos (requiereTodos)', () => {
    const organizacion = seccionesApp.find(({ nombre }) => nombre === 'Organización')

    expect(organizacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Jugadores',
        ruta: '/app/organizacion/jugadores',
        permiso: [
          'registros.registro:CONSULTAR',
          'organizacion.equipo:CONSULTAR',
          'organizacion.club:CONSULTAR',
        ],
        requiereTodos: true,
      }),
    )
    expect(seccionDeRuta('/app/organizacion/jugadores')?.nombre).toBe('Organización')
    expect(seccionDeRuta('/app/organizacion/jugadores/alta')?.nombre).toBe('Organización')
    // El alta ya no va en el menú: se abre desde la plantilla (DEC-116).
    expect(organizacion?.subsecciones?.some(({ ruta }) => ruta.endsWith('/alta'))).toBe(false)
  })

  it('H-10.3 · DEC-111: Organización ofrece Validación de registros con VALIDAR y las rutas quedan en la sección', () => {
    const organizacion = seccionesApp.find(({ nombre }) => nombre === 'Organización')

    expect(organizacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Validación de registros',
        ruta: '/app/organizacion/registros',
        permiso: 'registros.registro:VALIDAR',
      }),
    )
    expect(seccionDeRuta('/app/organizacion/registros/reg-1')?.nombre).toBe('Organización')
    expect(seccionDeRuta('/app/organizacion/jugadores/reg-1/documentos')?.nombre).toBe('Organización')
    // La página de documentos no va en el menú (DEC-111).
    expect(organizacion?.subsecciones?.some(({ ruta }) => ruta.includes('/documentos'))).toBe(false)
  })

  it('H-21.2: Administración ofrece Auditoría con su permiso y la ruta queda en la sección', () => {
    const administracion = seccionesApp.find(({ nombre }) => nombre === 'Administración')

    expect(administracion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Auditoría',
        ruta: '/app/administracion/auditoria',
        permiso: 'auditoria.registro:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/administracion/auditoria')?.nombre).toBe('Administración')
  })

  it('H-03.2: Administración ofrece Usuarios con su permiso y la ruta queda en la sección', () => {
    const administracion = seccionesApp.find(({ nombre }) => nombre === 'Administración')

    expect(administracion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Usuarios',
        ruta: '/app/administracion/usuarios',
        permiso: 'seguridad.usuario:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/administracion/usuarios')?.nombre).toBe('Administración')
  })

  it('H-04.2: Administración ofrece Temporadas con su permiso y la ruta queda en la sección', () => {
    const administracion = seccionesApp.find(({ nombre }) => nombre === 'Administración')

    expect(administracion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Temporadas',
        ruta: '/app/administracion/temporadas',
        permiso: 'temporadas.temporada:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/administracion/temporadas')?.nombre).toBe('Administración')
  })

  it('H-29.2: Tesorería es una sección propia de M-13 y su ruta queda en ella', () => {
    const tesoreria = seccionesApp.find(({ nombre }) => nombre === 'Tesorería')
    const administracion = seccionesApp.find(({ nombre }) => nombre === 'Administración')

    expect(tesoreria).toEqual(
      expect.objectContaining({
        ruta: '/app/tesoreria',
        modulos: ['M-13'],
      }),
    )
    expect(administracion?.modulos).not.toContain('M-13')
    expect(seccionDeRuta('/app/tesoreria')?.nombre).toBe('Tesorería')
  })

  it('H-17.3 · DEC-234: Partidos ofrece «Cédulas por validar» y /app/cedulas queda en la sección', () => {
    const partidos = seccionesApp.find(({ nombre }) => nombre === 'Partidos')

    expect(partidos?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Cédulas por validar',
        ruta: '/app/cedulas',
        permiso: ['partidos.cedula:APROBAR', 'partidos.cedula:APROBAR_VENCIDA'],
      }),
    )
    expect(seccionDeRuta('/app/cedulas')?.nombre).toBe('Partidos')
    expect(seccionDeRuta('/app/partidos/p1/validacion')?.nombre).toBe('Partidos')
    expect(seccionDeRuta('/app/cedulasx')).toBeUndefined()
  })

  it('B-25.3 · DEC-303: Partidos ofrece «Liguilla» después de la tabla, con los dos permisos de F-29', () => {
    const partidos = seccionesApp.find(({ nombre }) => nombre === 'Partidos')
    const nombres = partidos?.subsecciones?.map(({ nombre }) => nombre) ?? []

    expect(partidos?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Liguilla',
        ruta: '/app/partidos/liguilla',
        permiso: ['partidos.partido:CONSULTAR', 'temporadas.temporada:CONSULTAR'],
        requiereTodos: true,
      }),
    )
    expect(nombres.indexOf('Liguilla')).toBe(nombres.indexOf('Tabla de posiciones') + 1)
    expect(seccionDeRuta('/app/partidos/liguilla')?.nombre).toBe('Partidos')
  })

  it('B-24.2 · DEC-315: Programación ofrece «Ascensos y descensos» con generar o aprobar la propuesta', () => {
    const programacion = seccionesApp.find(({ nombre }) => nombre === 'Programación')

    expect(programacion?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Ascensos y descensos',
        ruta: '/app/programacion/ascensos-descensos',
        permiso: ['competencias.propuesta:GENERAR', 'competencias.propuesta:APROBAR'],
      }),
    )
    expect(seccionDeRuta('/app/programacion/ascensos-descensos')?.nombre).toBe('Programación')
  })

  it('H-27.3: Disciplina ofrece «Expedientes» con CONSULTAR y sus pantallas quedan en la sección', () => {
    const disciplina = seccionesApp.find(({ nombre }) => nombre === 'Disciplina')

    expect(disciplina?.subsecciones).toContainEqual(
      expect.objectContaining({
        nombre: 'Expedientes',
        ruta: '/app/disciplina/expedientes',
        permiso: 'disciplina.expediente:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/disciplina/expedientes/x1/resolucion')?.nombre).toBe('Disciplina')
  })

  it('B-20.2: «Castigados» es la primera subsección de Disciplina, con CONSULTAR', () => {
    const disciplina = seccionesApp.find(({ nombre }) => nombre === 'Disciplina')

    expect(disciplina?.subsecciones?.[0]).toEqual(
      expect.objectContaining({
        nombre: 'Castigados',
        ruta: '/app/disciplina/castigados',
        permiso: 'disciplina.expediente:CONSULTAR',
      }),
    )
    expect(seccionDeRuta('/app/disciplina/castigados')?.nombre).toBe('Disciplina')
  })
})

const permiso = (codigo: string, modulo: string, ambito: Ambito = 'LIGA') => ({
  codigo,
  modulo,
  ambito,
})

describe('seccionesPermitidas', () => {
  it('H-01.3: el Capturista solo ve Inicio y Partidos', () => {
    const secciones = seccionesPermitidas([
      permiso('partidos.partido:CONSULTAR', 'M-08'),
      permiso('partidos.cedula:CONSULTAR', 'M-08'),
      permiso('partidos.cedula:CAPTURAR', 'M-08'),
      permiso('notificaciones.aviso:CONSULTAR', 'M-14'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual([
      'Inicio',
      'Partidos',
    ])
  })

  it('H-01.3: un segundo rol ve las secciones de sus módulos', () => {
    const secciones = seccionesPermitidas([
      permiso('seguridad.rol:CONSULTAR', 'M-01'),
      permiso('temporadas.temporada:CONSULTAR', 'M-02'),
      permiso('organizacion.club:CONSULTAR', 'M-03'),
      permiso('canchas.cancha:CONSULTAR', 'M-06'),
      permiso('programacion.jornada:CONSULTAR', 'M-07'),
      permiso('partidos.partido:CONSULTAR', 'M-08'),
      permiso('disciplina.expediente:CONSULTAR', 'M-09'),
      permiso('competencias.propuesta:APROBAR', 'M-10'),
      permiso('publicacion.comunicado:APROBAR', 'M-11'),
      permiso('reportes.reporte:CONSULTAR', 'M-12'),
      permiso('tesoreria.cobro:CONSULTAR', 'M-13'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual([
      'Inicio',
      'Organización',
      'Programación',
      'Partidos',
      'Disciplina',
      'Tesorería',
      'Administración',
    ])
  })

  it('H-29.2: un permiso de M-13 muestra Inicio y Tesorería', () => {
    const secciones = seccionesPermitidas([
      permiso('tesoreria.cobro:CONSULTAR', 'M-13'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual([
      'Inicio',
      'Tesorería',
    ])
  })

  it('H-01.3: las notificaciones no crean una sección aunque el módulo esté mapeado', () => {
    // M-08 pertenece a Partidos; el prefijo `notificaciones.` debe excluirse igual.
    const secciones = seccionesPermitidas([
      permiso('notificaciones.aviso:CONSULTAR', 'M-08'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio'])
  })

  it('H-24.2 · DEC-147: el jugador o tutor con sus 4 permisos PROPIO ve solo Inicio y Mi información', () => {
    const modulos: Record<string, string> = {
      registros: 'M-04',
      partidos: 'M-08',
      disciplina: 'M-09',
    }
    const secciones = seccionesPermitidas(
      PERMISOS_CONSULTA_PROPIA.filter((codigo) => !codigo.startsWith('arbitraje.')).map(
        (codigo) => permiso(codigo, modulos[codigo.split('.')[0]], 'PROPIO'),
      ),
    )

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio', 'Mi información'])
  })

  it('H-14.2 · DEC-212: el Árbitro con sus permisos del seed ve Inicio, Mis designaciones y Partidos', () => {
    const secciones = seccionesPermitidas([
      permiso('arbitraje.designacion:CONSULTAR', 'M-05', 'PROPIO'),
      permiso('arbitraje.disponibilidad:EDITAR', 'M-05', 'PROPIO'),
      permiso('partidos.partido:CONSULTAR', 'M-08', 'PROPIO'),
      permiso('partidos.cedula:CONSULTAR', 'M-08', 'PROPIO'),
      permiso('partidos.cedula:APROBAR', 'M-08', 'PROPIO'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual([
      'Inicio',
      'Mis designaciones',
      'Partidos',
    ])
  })

  it('H-17.3 · DEC-234: el Árbitro con sus permisos PROPIO del seed sigue viendo Inicio, Mis designaciones y Partidos', () => {
    const secciones = seccionesPermitidas([
      permiso('arbitraje.designacion:CONSULTAR', 'M-05', 'PROPIO'),
      permiso('arbitraje.disponibilidad:EDITAR', 'M-05', 'PROPIO'),
      permiso('partidos.partido:CONSULTAR', 'M-08', 'PROPIO'),
      permiso('partidos.cedula:CONSULTAR', 'M-08', 'PROPIO'),
      permiso('partidos.cedula:APROBAR', 'M-08', 'PROPIO'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio', 'Mis designaciones', 'Partidos'])
    expect(seccionDeRuta('/app/cedulas')?.modulos).toEqual(['M-08'])
  })

  it('H-14.2 · DEC-212: la Comisión de Arbitraje ve Programación y no Mis designaciones', () => {
    const secciones = seccionesPermitidas([
      permiso('arbitraje.designacion:CONSULTAR', 'M-05'),
      permiso('arbitraje.designacion:EDITAR', 'M-05'),
      permiso('arbitraje.arbitro:CONSULTAR', 'M-05'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio', 'Programación'])
  })

  it('H-14.2 · DEC-212: la ruta de Mis designaciones queda en su sección', () => {
    expect(seccionDeRuta('/app/mis-designaciones')?.nombre).toBe('Mis designaciones')
  })

  it('H-24.2 · DEC-147: el administrador con registros.registro:CONSULTAR en LIGA no ve Mi información', () => {
    const secciones = seccionesPermitidas([permiso('registros.registro:CONSULTAR', 'M-04')])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio', 'Organización'])
  })

  it('H-24.2 · DEC-147: el Árbitro PROPIO conserva Partidos por la cédula y no ve Mi información', () => {
    const secciones = seccionesPermitidas([
      permiso('partidos.partido:CONSULTAR', 'M-08', 'PROPIO'),
      permiso('partidos.cedula:APROBAR', 'M-08', 'PROPIO'),
    ])

    expect(secciones.map((seccion) => seccion.nombre)).toEqual(['Inicio', 'Partidos'])
  })

  it('H-24.2 · DEC-147: la ruta de Mi información queda en su sección', () => {
    expect(seccionDeRuta('/app/mi-informacion')?.nombre).toBe('Mi información')
  })

  it('H-01.3: Inicio siempre está y un módulo desconocido no agrega secciones', () => {
    expect(seccionesPermitidas([]).map((seccion) => seccion.nombre)).toEqual([
      'Inicio',
    ])
    expect(
      seccionesPermitidas([permiso('otro.recurso:CONSULTAR', 'M-99')]).map(
        (seccion) => seccion.nombre,
      ),
    ).toEqual(['Inicio'])
  })
})
