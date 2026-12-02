import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PortalComunicado } from '@/features/portal/PortalComunicado'
import { PortalComunicados } from '@/features/portal/PortalComunicados'
import type { ComunicadoPublico, ComunicadoResumen } from '@/features/portal/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const ID_1 = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'
const ID_2 = 'bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb'
const ID_NO_PUBLICADO = 'cccccccc-cccc-4ccc-8ccc-cccccccccccc'

/** Tres páginas: la 0 con dos comunicados, la 1 y la 2 con uno cada una. */
const PAGINAS: ComunicadoResumen[][] = [
  [
    {
      id: ID_1,
      titulo: 'Suspensión de la jornada 5',
      resumen: 'Por lluvia, los partidos del sábado se reprograman.',
      publicadoEn: '2026-11-25T09:00:00-06:00',
    },
    {
      id: ID_2,
      titulo: 'Junta de delegados',
      resumen: 'Se convoca a los delegados de los clubes.',
      publicadoEn: null,
    },
  ],
  [{ id: 'p2', titulo: 'Comunicado de la página 2', resumen: 'Resumen.', publicadoEn: null }],
  [{ id: 'p3', titulo: 'Comunicado de la página 3', resumen: 'Resumen.', publicadoEn: null }],
]

const DETALLE: ComunicadoPublico = {
  id: ID_1,
  titulo: 'Suspensión de la jornada 5',
  cuerpo: 'Primer párrafo.\nSegunda línea con <b>negritas</b>.\n\nÚltimo párrafo.',
  publicadoEn: '2026-11-25T09:00:00-06:00',
}

function noEncontrado() {
  return new ApiError({
    title: 'No encontrado',
    status: 404,
    detail: 'El comunicado no existe.',
    codigo: 'NO_ENCONTRADO',
  })
}

function simularApi() {
  get.mockImplementation(async (ruta: string) => {
    const lista = /^publico\/comunicados\?pagina=(\d+)$/.exec(ruta)
    if (lista) {
      const pagina = Number(lista[1])
      const respuesta: Pagina<ComunicadoResumen> = {
        contenido: PAGINAS[pagina] ?? [],
        pagina,
        tamano: 10,
        totalElementos: 4,
        totalPaginas: PAGINAS.length,
      }
      return respuesta
    }
    if (ruta === `publico/comunicados/${ID_1}`) {
      return DETALLE
    }
    if (ruta.startsWith('publico/comunicados/')) {
      throw noEncontrado()
    }
    throw new Error(`Ruta no simulada: ${ruta}`)
  })
}

function Ubicacion() {
  const { pathname, search } = useLocation()

  return <output aria-label="Ubicación">{`${pathname}${search}`}</output>
}

function montar(ruta: string) {
  render(
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retryDelay: 0 } } })}>
      <MemoryRouter initialEntries={[ruta]}>
        <Routes>
          <Route path="/comunicados" element={<PortalComunicados />} />
          <Route path="/comunicados/:id" element={<PortalComunicado />} />
        </Routes>
        <Ubicacion />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

const ubicacion = () => screen.getByRole('status', { name: 'Ubicación' })
const peticionesLista = () =>
  get.mock.calls.map(([ruta]) => ruta as string).filter((ruta) => ruta.includes('?pagina='))

describe('PortalComunicados', () => {
  beforeEach(() => {
    get.mockReset()
    simularApi()
  })

  it('B-26.2 · RF-086 · DEC-282: tarjetas con título, fecha, resumen y enlace; sin fecha si publicadoEn es null', async () => {
    montar('/comunicados')

    const tarjeta = (await screen.findByRole('heading', { name: 'Suspensión de la jornada 5' }))
      .closest('article') as HTMLElement
    expect(peticionesLista()).toEqual(['publico/comunicados?pagina=0'])
    expect(within(tarjeta).getByText('25 nov 2026')).toBeInTheDocument()
    expect(
      within(tarjeta).getByText('Por lluvia, los partidos del sábado se reprograman.'),
    ).toBeInTheDocument()
    expect(within(tarjeta).getByRole('link', { name: /Leer comunicado/ })).toHaveAttribute(
      'href',
      `/comunicados/${ID_1}`,
    )

    const sinFecha = screen
      .getByRole('heading', { name: 'Junta de delegados' })
      .closest('article') as HTMLElement
    expect(within(sinFecha).queryByText(/\d{4}$/)).not.toBeInTheDocument()
    expect(sinFecha.querySelector('time')).toBeNull()
  })

  it('B-26.2 · DEC-282: la paginación va en ?pagina= (1 en la URL = 0 en el API)', async () => {
    montar('/comunicados?pagina=2')

    expect(await screen.findByText('Comunicado de la página 2')).toBeInTheDocument()
    expect(peticionesLista()).toEqual(['publico/comunicados?pagina=1'])
    expect(screen.getByText('Página 2 de 3')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Siguiente' }))
    await waitFor(() => expect(ubicacion()).toHaveTextContent('/comunicados?pagina=3'))
    expect(await screen.findByText('Comunicado de la página 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Siguiente' })).toBeDisabled()

    await userEvent.click(screen.getByRole('button', { name: 'Anterior' }))
    await userEvent.click(await screen.findByRole('button', { name: 'Anterior' }))
    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^\/comunicados$/))
    expect(await screen.findByText('Página 1 de 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Anterior' })).toBeDisabled()
  })

  it('B-26.2 · DEC-282: una página inválida vuelve a la página 1', async () => {
    montar('/comunicados?pagina=abc')

    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^\/comunicados$/))
    expect(await screen.findByText('Suspensión de la jornada 5')).toBeInTheDocument()
    expect(peticionesLista()).toEqual(['publico/comunicados?pagina=0'])
  })

  it('B-26.2 · DEC-282: fuera de rango se reemplaza por la página 1', async () => {
    montar('/comunicados?pagina=9')

    await waitFor(() => expect(ubicacion()).toHaveTextContent(/^\/comunicados$/))
    expect(await screen.findByText('Suspensión de la jornada 5')).toBeInTheDocument()
    expect(peticionesLista()).toEqual(['publico/comunicados?pagina=8', 'publico/comunicados?pagina=0'])
  })

  it('B-26.2: sin comunicados lo dice', async () => {
    get.mockResolvedValue({ contenido: [], pagina: 0, tamano: 10, totalElementos: 0, totalPaginas: 0 })
    montar('/comunicados')

    expect(await screen.findByText('Aún no hay comunicados publicados')).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: 'Paginación' })).not.toBeInTheDocument()
  })
})

describe('PortalComunicado', () => {
  beforeEach(() => {
    get.mockReset()
    simularApi()
  })

  it('B-26.2 · RF-086 · DEC-282: título, fecha y cuerpo como texto plano con sus saltos de línea', async () => {
    montar(`/comunicados/${ID_1}`)

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Suspensión de la jornada 5' }),
    ).toBeInTheDocument()
    expect(screen.getByText('25 nov 2026')).toBeInTheDocument()

    const cuerpo = screen.getByText(/Primer párrafo\./)
    expect(cuerpo).toHaveClass('whitespace-pre-line')
    expect(cuerpo.textContent).toBe(DETALLE.cuerpo)
    expect(cuerpo.querySelector('b')).toBeNull()
    expect(cuerpo).toHaveTextContent('Segunda línea con <b>negritas</b>.')
    expect(screen.getByRole('link', { name: 'Volver a comunicados' })).toHaveAttribute(
      'href',
      '/comunicados',
    )
  })

  it('B-26.2 · DEC-282: un comunicado no publicado (404) no está disponible', async () => {
    montar(`/comunicados/${ID_NO_PUBLICADO}`)

    expect(await screen.findByText('Este comunicado no está disponible')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Ver todos los comunicados' })).toHaveAttribute(
      'href',
      '/comunicados',
    )
  })

  it('B-26.2: un id sin formato UUID no se consulta', async () => {
    montar('/comunicados/no-existe')

    expect(await screen.findByText('Este comunicado no está disponible')).toBeInTheDocument()
    expect(get).not.toHaveBeenCalled()
  })
})
