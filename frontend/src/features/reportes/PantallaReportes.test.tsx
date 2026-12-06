import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { VistaReporte } from '@/features/reportes/api'
import { PantallaReportes } from '@/features/reportes/PantallaReportes'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get, descargar, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  descargar: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-1', nombreMostrado: 'Ana Pérez', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get }, descargar }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({
  useSesionActual: () => sesion,
}))

const RUTA = '/app/administracion/reportes'
const CONSULTAR = 'reportes.reporte:CONSULTAR'
const EXPORTAR = 'reportes.reporte:EXPORTAR'

const PROGRAMACION: VistaReporte = {
  codigo: 'REP-001',
  titulo: 'Programación',
  filtros: {},
  columnas: [
    { clave: 'inicio', titulo: 'Fecha y hora' },
    { clave: 'local', titulo: 'Local' },
    { clave: 'visitante', titulo: 'Visitante' },
    { clave: 'cancha', titulo: 'Cancha' },
  ],
  filas: [
    { inicio: '2026-11-30T08:00:00-06:00', local: 'Halcones', visitante: 'Toros', cancha: null },
  ],
  totalElementos: 1,
  pagina: 0,
  tamano: 50,
  generadoEn: '2026-11-30T12:00:00-06:00',
}

const CANCHAS = {
  contenido: [{ id: 'cancha-1', nombre: 'Unidad Deportiva 1' }],
  pagina: 0,
  tamano: 100,
  totalElementos: 1,
  totalPaginas: 1,
}

function permisos(...codigos: string[]) {
  sesion.yo.permisos = codigos.map((codigo) => ({ codigo, modulo: 'M-12', ambito: 'LIGA', clubId: null }))
}

function error(status: number, codigo: string, detail: string) {
  return new ApiError({ title: 'Error', status, detail, codigo })
}

function responder(vista: VistaReporte | Error = PROGRAMACION) {
  get.mockImplementation(async (ruta: string) => {
    if (ruta.startsWith('canchas?')) {
      return CANCHAS
    }
    if (vista instanceof Error) {
      throw vista
    }
    return vista
  })
}

function montar(busqueda = '') {
  const enrutador = createMemoryRouter([{ path: RUTA, element: <PantallaReportes /> }], {
    initialEntries: [`${RUTA}${busqueda}`],
  })

  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <RouterProvider router={enrutador} />
    </QueryClientProvider>,
  )

  return enrutador
}

function consultasDeReporte(): string[] {
  return get.mock.calls.map(([ruta]) => String(ruta)).filter((ruta) => ruta.startsWith('reportes/'))
}

describe('PantallaReportes', () => {
  beforeEach(() => {
    get.mockReset()
    descargar.mockReset()
    permisos(CONSULTAR)
    responder()
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('VAL-015: sin reportes.reporte:CONSULTAR muestra la página sin permiso y no consulta', () => {
    permisos()
    montar()

    expect(screen.getByRole('heading', { name: 'No tienes permiso para esta acción' })).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })

  it('RF-091: sin reporte elegido invita a elegir uno; REP-010 solo aparece con el permiso de auditoría', async () => {
    montar()

    expect(screen.getByText('Elige un reporte para ver su vista previa')).toBeInTheDocument()
    expect(screen.queryByRole('option', { name: 'REP-010 · Auditoría' })).not.toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'REP-001 · Programación' })).toBeInTheDocument()
    expect(screen.queryByRole('option', { name: /REP-011/ })).not.toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })

  it('RF-091: con el permiso de auditoría también lista REP-010', () => {
    permisos(CONSULTAR, 'auditoria.registro:CONSULTAR')
    montar()

    expect(screen.getByRole('option', { name: 'REP-010 · Auditoría' })).toBeInTheDocument()
  })

  it('RF-091: elegir el reporte muestra la vista previa con las columnas de la API y las celdas legibles', async () => {
    montar()

    await userEvent.selectOptions(screen.getByLabelText('Reporte'), 'programacion')

    const tabla = await screen.findByRole('table', { name: 'Vista previa de Programación' })
    const fila = within(tabla).getAllByRole('row')[1]
    expect(within(tabla).getByRole('columnheader', { name: 'Fecha y hora' })).toBeInTheDocument()
    expect(fila).toHaveTextContent('Halcones')
    expect(fila).toHaveTextContent('08:00')
    expect(fila).toHaveTextContent('—')
    expect(screen.getByText('1 fila', { exact: false })).toBeInTheDocument()
    expect(consultasDeReporte()).toEqual(['reportes/programacion?pagina=0&tamano=50'])
  })

  it('RF-091: los filtros aplicados viajan a la API y vuelven a la primera página', async () => {
    permisos(CONSULTAR, 'canchas.cancha:CONSULTAR')
    const enrutador = montar('?reporte=programacion&pagina=2')
    await screen.findByRole('table')

    await userEvent.type(screen.getByLabelText('Desde'), '2026-11-01')
    await userEvent.selectOptions(await screen.findByRole('combobox', { name: 'Cancha' }), 'cancha-1')
    await userEvent.click(screen.getByRole('button', { name: 'Aplicar filtros' }))

    await vi.waitFor(() =>
      expect(consultasDeReporte().at(-1)).toBe(
        'reportes/programacion?desde=2026-11-01&canchaId=cancha-1&pagina=0&tamano=50',
      ),
    )
    expect(enrutador.state.location.search).toBe('?reporte=programacion&desde=2026-11-01&canchaId=cancha-1')
  })

  it('VAL-015: «Hasta» anterior a «Desde» se explica en el campo y no consulta', async () => {
    montar('?reporte=programacion')
    await screen.findByRole('table')
    const consultas = consultasDeReporte().length

    await userEvent.type(screen.getByLabelText('Desde'), '2026-11-10')
    await userEvent.type(screen.getByLabelText('Hasta'), '2026-11-01')
    await userEvent.click(screen.getByRole('button', { name: 'Aplicar filtros' }))

    expect(screen.getByText('«Hasta» no puede ser anterior a «Desde». Corrige una de las dos fechas.')).toBeInTheDocument()
    expect(consultasDeReporte()).toHaveLength(consultas)
  })

  it('estado vacío: sin filas con filtros ofrece limpiarlos', async () => {
    responder({ ...PROGRAMACION, filas: [], totalElementos: 0 })
    montar('?reporte=programacion&desde=2026-01-01')

    await userEvent.click(await screen.findByRole('button', { name: 'Limpiar filtros' }))

    expect(consultasDeReporte().at(-1)).toBe('reportes/programacion?pagina=0&tamano=50')
  })

  it('estado de error: un 400 de la API se muestra con su explicación', async () => {
    responder(error(400, 'VALIDACION', 'La fecha «desde» no es válida.'))
    montar('?reporte=programacion&desde=2026-13-01')

    expect(await screen.findByText('La fecha «desde» no es válida.')).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('RF-092: sin reportes.reporte:EXPORTAR no hay botones de descarga', async () => {
    montar('?reporte=programacion')
    await screen.findByRole('table')

    expect(screen.queryByRole('button', { name: 'Descargar Excel' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Descargar PDF' })).not.toBeInTheDocument()
  })

  it('RF-092: exporta con los filtros aplicados, sin paginación, y guarda el archivo con el nombre de la API', async () => {
    permisos(CONSULTAR, EXPORTAR)
    const crear = vi.fn(() => 'blob:reporte')
    vi.stubGlobal('URL', { ...URL, createObjectURL: crear, revokeObjectURL: vi.fn() })
    const clic = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {})
    descargar.mockResolvedValue({ contenido: new Blob(['x']), nombre: 'REP-001_2026-11-30.xlsx' })
    montar('?reporte=programacion&canchaId=cancha-1&pagina=1')
    await screen.findByRole('table')

    await userEvent.click(screen.getByRole('button', { name: 'Descargar Excel' }))

    await vi.waitFor(() => expect(clic).toHaveBeenCalled())
    expect(descargar).toHaveBeenCalledWith(
      'reportes/programacion?canchaId=cancha-1',
      'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    )
    expect((clic.mock.contexts[0] as HTMLAnchorElement).download).toBe('REP-001_2026-11-30.xlsx')
    clic.mockRestore()
  })

  it('DEF-12 O-1: sin canchas.cancha:CONSULTAR el filtro de cancha no se muestra ni parece un error', async () => {
    get.mockImplementation(async (ruta: string) => {
      if (ruta.startsWith('canchas?')) {
        throw error(403, 'VAL-015', 'No tienes permiso para consultar esto.')
      }
      return PROGRAMACION
    })
    montar('?reporte=programacion')

    expect(await screen.findByRole('table')).toBeInTheDocument()
    expect(screen.queryByRole('combobox', { name: 'Cancha' })).not.toBeInTheDocument()
    expect(screen.queryByText(/No se pudo cargar la lista/)).not.toBeInTheDocument()
    expect(screen.getByLabelText('Desde')).toBeInTheDocument()
  })

  it('DEF-12 O-2: un reporte de la URL que la cuenta no puede consultar no se toma como elegido', async () => {
    montar('?reporte=auditoria')

    expect(screen.getByLabelText('Reporte')).toHaveValue('')
    expect(screen.getByText('No tienes permiso para consultar este reporte')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Aplicar filtros' })).not.toBeInTheDocument()
    expect(screen.queryByLabelText('Módulo')).not.toBeInTheDocument()
    expect(consultasDeReporte()).toEqual([])
  })

  it('DEC-245: si la exportación excede el límite muestra la causa de la API', async () => {
    permisos(CONSULTAR, EXPORTAR)
    descargar.mockRejectedValue(
      error(422, 'VALIDACION', 'El reporte tiene 12,000 filas; filtra para exportar 10,000 o menos.'),
    )
    montar('?reporte=programacion')
    await screen.findByRole('table')

    await userEvent.click(screen.getByRole('button', { name: 'Descargar PDF' }))

    const alerta = await screen.findByRole('alert')
    expect(alerta).toHaveTextContent('No se pudo descargar el archivo')
    expect(alerta).toHaveTextContent('El reporte tiene 12,000 filas; filtra para exportar 10,000 o menos.')
    expect(descargar).toHaveBeenCalledWith('reportes/programacion', 'application/pdf')
  })
})
