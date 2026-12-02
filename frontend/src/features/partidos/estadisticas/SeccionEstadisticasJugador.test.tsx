import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { SeccionEstadisticasJugador } from '@/features/partidos/estadisticas/SeccionEstadisticasJugador'
import type { EstadisticaJugador } from '@/features/partidos/estadisticas/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

function jugador(
  registro: string,
  nombre: string,
  cambios: Partial<EstadisticaJugador> = {},
): EstadisticaJugador {
  return {
    registroJugadorId: registro,
    personaId: `persona-${registro}`,
    jugador: nombre,
    equipo: { id: 'eq-halcones', nombre: 'Halcones' },
    partidos: 3,
    goles: 2,
    autogoles: 0,
    tarjetasAmarillas: 1,
    tarjetasRojas: 0,
    ...cambios,
  }
}

const PRIMERA_PAGINA = {
  contenido: [
    jugador('r-1', 'Ana Halcón', { goles: 4, autogoles: 1, tarjetasAmarillas: 2 }),
    jugador('r-2', 'Beto Toro', { goles: 2 }),
  ],
  pagina: 0,
  tamano: 20,
  totalElementos: 3,
  totalPaginas: 2,
}

const SEGUNDA_PAGINA = {
  contenido: [jugador('r-3', 'Carla León', { equipo: { id: 'eq-toros', nombre: 'Toros' }, goles: 0 })],
  pagina: 1,
  tamano: 20,
  totalElementos: 3,
  totalPaginas: 2,
}

function responder(respuesta: unknown = PRIMERA_PAGINA) {
  get.mockImplementation((ruta: string) => {
    if (ruta.endsWith('?pagina=1')) {
      return Promise.resolve(SEGUNDA_PAGINA)
    }
    return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
  })
}

function montar() {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      <SeccionEstadisticasJugador grupoId="g-a" />
    </QueryClientProvider>,
  )
}

function celdas(fila: HTMLElement): string[] {
  return within(fila)
    .getAllByRole('cell')
    .map((celda) => celda.textContent ?? '')
}

describe('SeccionEstadisticasJugador (B-17.2)', () => {
  beforeEach(() => {
    get.mockReset()
    responder()
  })

  it('RF-054 · DEC-272: pide la primera página y muestra PJ, goles, autogoles y tarjetas en el orden del backend', async () => {
    montar()

    const tabla = await screen.findByRole('table')

    expect(get).toHaveBeenCalledWith('grupos/g-a/estadisticas-jugador?pagina=0')
    const filas = within(tabla).getAllByRole('rowheader').map((celda) => celda.textContent)
    expect(filas[0]).toContain('Ana Halcón')
    expect(filas[1]).toContain('Beto Toro')

    for (const abreviatura of ['PJ', 'G', 'AG', 'TA', 'TR']) {
      expect(within(tabla).getByRole('columnheader', { name: abreviatura })).toBeInTheDocument()
    }

    /* PJ, goles, autogoles, amarillas y rojas de Ana: «3», «4», «1», «2», «0». */
    expect(celdas(within(tabla).getByRole('row', { name: /Ana Halcón/ }))).toEqual([
      'Halcones',
      '3',
      '4',
      '1',
      '2',
      '0',
    ])
    expect(screen.getByText(/3 jugadores · ordenados por goles y partidos/)).toBeInTheDocument()
    expect(screen.getByText(/Indicadores calculados/)).toBeInTheDocument()
  })

  it('DEC-272: «Siguiente» pide la página 1 y «Anterior» vuelve a la 0', async () => {
    montar()
    await screen.findByRole('table')

    expect(screen.getByText('Página 1 de 2')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))

    await waitFor(() =>
      expect(get).toHaveBeenCalledWith('grupos/g-a/estadisticas-jugador?pagina=1'),
    )
    expect(await screen.findByRole('rowheader', { name: /Carla León/ })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()

    await userEvent.click(screen.getByRole('button', { name: 'Anterior' }))
    await waitFor(() => expect(screen.getByText('Página 1 de 2')).toBeInTheDocument())
    expect(await screen.findByRole('rowheader', { name: /Ana Halcón/ })).toBeInTheDocument()
  })

  it('DEC-272: un grupo sin cédulas aprobadas muestra el estado vacío, no una tabla sin filas', async () => {
    responder({ contenido: [], pagina: 0, tamano: 20, totalElementos: 0, totalPaginas: 0 })
    montar()

    expect(
      await screen.findByText('Este grupo aún no tiene estadísticas de jugadores'),
    ).toBeInTheDocument()
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
  })

  it('VAL-015 · RNF-012: sin el permiso de consulta se explica y no se muestra ningún jugador', async () => {
    responder(
      new ApiError({
        title: 'Prohibido',
        status: 403,
        detail: 'No tienes el permiso partidos.partido:CONSULTAR.',
        codigo: 'VAL-015',
      }),
    )
    montar()

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'No tienes permiso para consultar esto',
    )
    expect(screen.queryByRole('table')).not.toBeInTheDocument()
    expect(screen.queryByText('Ana Halcón')).not.toBeInTheDocument()
  })
})
