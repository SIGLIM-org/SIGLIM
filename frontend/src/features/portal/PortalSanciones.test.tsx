import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalSanciones } from '@/features/portal/PortalSanciones'
import type { EquipoPublico, SancionPublica, TemporadaPublica } from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const VETERANOS = '22222222-2222-4222-8222-222222222222'
const HALCONES = '55555555-5555-4555-8555-555555555555'
const TOROS = '66666666-6666-4666-8666-666666666666'
const OTRO_EQUIPO = '99999999-9999-4999-8999-999999999999'

const TEMPORADA: TemporadaPublica = {
  id: '77777777-7777-4777-8777-777777777777',
  nombre: '2026',
  estado: 'ACTIVA',
  fechaInicio: '2026-08-01',
  parametrosDemo: true,
  categorias: [
    { id: PRIMERA, nombre: 'Primera Fuerza', tipo: 'LIBRE', orden: 1, grupos: [] },
    { id: VETERANOS, nombre: 'Veteranos', tipo: 'VETERANOS', orden: 2, grupos: [] },
  ],
}

function equipo(id: string, nombre: string, categoriaId: string): EquipoPublico {
  return {
    id,
    nombre,
    club: { id: `club-${nombre}`, nombre: `Club ${nombre}` },
    categoria: {
      id: categoriaId,
      nombre: categoriaId === PRIMERA ? 'Primera Fuerza' : 'Veteranos',
    },
    grupo: { id: `grupo-${nombre}`, nombre: 'A' },
  }
}

const EQUIPOS = [equipo(HALCONES, 'Halcones', PRIMERA), equipo(TOROS, 'Toros', VETERANOS)]

const SANCIONES: SancionPublica[] = [
  {
    id: 's1',
    tipo: 'SUSPENSION_PARTIDOS',
    sujeto: 'JUGADOR',
    sancionado: 'Jugador (dato reservado)',
    equipo: { id: HALCONES, nombre: 'Halcones' },
    categoria: { id: PRIMERA, nombre: 'Primera Fuerza' },
    partidos: 3,
    partidosCumplidos: 1,
    vigenteDesde: '2026-11-20',
    vigenteHasta: null,
    articulo: { numero: '12', descripcion: 'Juego brusco grave' },
  },
  {
    id: 's2',
    tipo: 'MULTA',
    sujeto: 'CLUB',
    sancionado: 'Deportivo Morelos',
    equipo: null,
    categoria: null,
    partidos: null,
    partidosCumplidos: null,
    vigenteDesde: '2026-11-18',
    vigenteHasta: '2026-12-05',
    articulo: null,
  },
  {
    id: 's3',
    tipo: 'PERDIDA_PUNTOS',
    sujeto: 'EQUIPO',
    sancionado: 'Toros',
    equipo: { id: TOROS, nombre: 'Toros' },
    categoria: { id: VETERANOS, nombre: 'Veteranos' },
    partidos: null,
    partidosCumplidos: null,
    vigenteDesde: '2026-11-15',
    vigenteHasta: null,
    articulo: { numero: '30', descripcion: 'Alineación indebida' },
  },
]

let sanciones = SANCIONES
let temporadaPublicada = true

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    if (ruta === 'publico/temporada') {
      if (!temporadaPublicada) {
        throw new ApiError({
          title: 'No encontrado',
          status: 404,
          detail: 'Sin temporada.',
          codigo: 'NO_ENCONTRADO',
        })
      }
      return TEMPORADA
    }
    if (ruta.startsWith('publico/equipos')) {
      const categoriaId = new URLSearchParams(ruta.split('?')[1] ?? '').get('categoriaId')
      return EQUIPOS.filter(({ categoria }) => !categoriaId || categoria.id === categoriaId)
    }
    if (ruta.startsWith('publico/sanciones')) {
      return sanciones
    }
    throw new Error(`Ruta no simulada: ${ruta}`)
  })
}

function Ubicacion() {
  const { search } = useLocation()

  return <output aria-label="Ubicación">{search}</output>
}

function montar(ruta = '/sanciones') {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <PortalSanciones />
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const tabla = () => screen.findByRole('table', { name: 'Sanciones vigentes publicadas' })
const peticionesSanciones = () =>
  get.mock.calls
    .map(([ruta]) => ruta as string)
    .filter((ruta) => ruta.startsWith('publico/sanciones'))
const fila = (elemento: HTMLElement, texto: string) =>
  within(elemento).getByRole('row', { name: new RegExp(texto) })

describe('PortalSanciones', () => {
  beforeEach(() => {
    get.mockReset()
    sanciones = SANCIONES
    temporadaPublicada = true
    simularApi()
  })

  it('B-26.2 · RF-087 · DEC-283: tipo, sancionado tal como llega, equipo, partidos, vigencia y artículo', async () => {
    montar()
    const elemento = await tabla()

    expect(peticionesSanciones()).toEqual(['publico/sanciones'])

    const suspension = fila(elemento, 'Jugador \\(dato reservado\\)')
    expect(within(suspension).getByText('Suspensión por partidos')).toBeInTheDocument()
    expect(within(suspension).getByText('3 partidos (1 cumplido)')).toBeInTheDocument()
    expect(within(suspension).getByText('Halcones')).toBeInTheDocument()
    expect(within(suspension).getByText('Primera Fuerza')).toBeInTheDocument()
    expect(within(suspension).getByText('Desde 20 nov 2026')).toBeInTheDocument()
    expect(within(suspension).getByText('Art. 12')).toBeInTheDocument()
    expect(within(suspension).getByText(/Juego brusco grave/)).toBeInTheDocument()
    /* El sujeto no se repite cuando el nombre ya lo dice. */
    expect(within(suspension).queryByText(/^Jugador$/)).not.toBeInTheDocument()

    /* Las tarjetas de pantallas pequeñas llevan el mismo contenido. */
    const tarjetas = screen.getByRole('list', { name: 'Sanciones vigentes publicadas' })
    expect(within(tarjetas).getByText('Jugador (dato reservado)')).toBeInTheDocument()
    expect(within(tarjetas).getByText('3 partidos (1 cumplido)')).toBeInTheDocument()
  })

  it('B-26.2 · DEC-283: sanción a un club sin equipo ni categoría; partidos solo en suspensiones', async () => {
    montar()
    const elemento = await tabla()

    const club = fila(elemento, 'Deportivo Morelos')
    expect(within(club).getByText('Multa')).toBeInTheDocument()
    expect(within(club).getAllByText('Club')).toHaveLength(2)
    expect(within(club).getByText('Desde 18 nov 2026 hasta 5 dic 2026')).toBeInTheDocument()
    expect(within(club).getByText('Sin artículo')).toBeInTheDocument()
    expect(within(club).queryByText(/partido/)).not.toBeInTheDocument()
    expect(within(club).queryByText(/\$/)).not.toBeInTheDocument()

    const equipoSancionado = fila(elemento, 'Pérdida de puntos')
    expect(within(equipoSancionado).queryByText(/partido/)).not.toBeInTheDocument()
    expect(within(equipoSancionado).getByText('Equipo')).toBeInTheDocument()
  })

  it('B-26.2 · DEC-283: los filtros van a la URL y cambiar la categoría limpia el equipo', async () => {
    montar()
    await tabla()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Primera Fuerza',
    )
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?categoria=${PRIMERA}`))
    expect(get).toHaveBeenCalledWith(`publico/sanciones?categoriaId=${PRIMERA}`)
    expect(get).toHaveBeenCalledWith(`publico/equipos?categoriaId=${PRIMERA}`)

    const campoEquipo = screen.getByRole('combobox', { name: 'Equipo' })
    await waitFor(() =>
      expect(
        within(campoEquipo)
          .getAllByRole('option')
          .map((opcion) => opcion.textContent),
      ).toEqual(['Todos los equipos', 'Halcones']),
    )
    await userEvent.selectOptions(campoEquipo, 'Halcones')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`equipo=${HALCONES}`))
    expect(get).toHaveBeenCalledWith(
      `publico/sanciones?categoriaId=${PRIMERA}&equipoId=${HALCONES}`,
    )

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Categoría' }), 'Veteranos')
    await waitFor(() => expect(ubicacion()).toHaveTextContent(`?categoria=${VETERANOS}`))
    expect(ubicacion()).not.toHaveTextContent('equipo=')
  })

  it('B-26.2 · DEC-284: un equipo de la URL fuera de las opciones se conserva como «Equipo elegido»', async () => {
    montar(`/sanciones?equipo=${OTRO_EQUIPO}`)
    await tabla()

    expect(get).toHaveBeenCalledWith(`publico/sanciones?equipoId=${OTRO_EQUIPO}`)
    expect(screen.getByRole('combobox', { name: 'Equipo' })).toHaveValue(OTRO_EQUIPO)
    expect(
      screen.getByRole('button', { name: 'Quitar filtro Equipo elegido' }),
    ).toBeInTheDocument()
  })

  it('B-26.2: vacío sin filtros y con filtros, con botón para limpiarlos', async () => {
    sanciones = []
    montar()

    expect(await screen.findByText('No hay sanciones publicadas')).toBeInTheDocument()

    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Primera Fuerza',
    )
    expect(
      await screen.findByText('No hay sanciones publicadas con estos filtros'),
    ).toBeInTheDocument()
    const limpiar = screen.getAllByRole('button', { name: 'Limpiar filtros' })
    await userEvent.click(limpiar[limpiar.length - 1])

    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^$/))
  })

  it('B-26.2 · DEC-257: sin temporada la lista se muestra sin filtros', async () => {
    temporadaPublicada = false
    montar(`/sanciones?categoria=${PRIMERA}&equipo=${HALCONES}`)

    await tabla()
    expect(peticionesSanciones()).toEqual(['publico/sanciones'])
    expect(screen.queryByRole('combobox', { name: 'Categoría' })).not.toBeInTheDocument()
    expect(
      screen.getByText(
        'Aún no hay una temporada publicada, así que la lista se muestra sin filtros.',
      ),
    ).toBeInTheDocument()
    expect(
      screen.getByText(
        'Solo se publican sanciones vigentes autorizadas por la Comisión Disciplinaria.',
      ),
    ).toBeInTheDocument()
  })
})
