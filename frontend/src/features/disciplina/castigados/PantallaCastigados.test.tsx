import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider, useLocation } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { PantallaCastigados } from '@/features/disciplina/castigados/PantallaCastigados'
import { pagina, permisos, sancion } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import type { Sancion } from '@/features/disciplina/expedientes/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'
import type { Pagina } from '@/lib/api/tipos'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-comision', nombreMostrado: 'Comisión', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

type Respuesta = Pagina<Sancion> | ApiError
type Respuestas = { lista?: Respuesta; opciones?: Respuesta; vigentes?: Respuesta; publicadas?: Respuesta }

/** Responde según `tamano`: 1 son los contadores, 100 las opciones de los filtros y 20 la lista. */
function responder({ lista = pagina([]), opciones = pagina([]), vigentes = pagina([]), publicadas = pagina([]) }: Respuestas) {
  get.mockImplementation((ruta: string) => {
    const parametros = new URLSearchParams(ruta.split('?')[1])
    const tamano = parametros.get('tamano')
    const respuesta =
      tamano === '1' ? (parametros.get('publicada') ? publicadas : vigentes) : tamano === '100' ? opciones : lista
    return respuesta instanceof ApiError ? Promise.reject(respuesta) : Promise.resolve(respuesta)
  })
}

function Ubicacion() {
  const { search } = useLocation()
  return <span data-testid="ubicacion">{search}</span>
}

function montar(ruta = '/app/disciplina/castigados') {
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  const router = createMemoryRouter(
    [{ path: '/app/disciplina/castigados', element: <><PantallaCastigados /><Ubicacion /></> }],
    { initialEntries: [ruta] },
  )
  return render(
    <QueryClientProvider client={cliente}>
      <RouterProvider router={router} />
    </QueryClientProvider>,
  )
}

const equipo = sancion({
  id: 's2',
  sujeto: 'EQUIPO',
  tipo: 'PERDIDA_PUNTOS',
  persona: null,
  equipo: { id: 'e2', nombre: 'Toros Primera' },
  partidos: null,
  partidosCumplidos: 0,
  puntos: 3,
  expediente: { id: 'x2', folio: 'EXP-2035-0002' },
  contexto: { equipo: { id: 'e2', nombre: 'Toros Primera' }, club: { id: 'c2', nombre: 'Club Toros' }, categoria: { id: 'k2', nombre: 'Juvenil' } },
})

beforeEach(() => {
  vi.resetAllMocks()
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.sancion:PUBLICAR')
})

describe('PantallaCastigados (B-20.2, UI-016)', () => {
  it('RF-066: por omisión pide las vigentes y muestra contexto, cumplimiento, artículo y contadores «X de Y»', async () => {
    responder({ lista: pagina([sancion()]), vigentes: pagina([], 14), publicadas: pagina([], 11) })
    montar()

    expect(await screen.findByRole('heading', { level: 1, name: 'Lista de castigados' })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('sanciones?vigente=true&pagina=0&tamano=20')
    expect(get).toHaveBeenCalledWith('sanciones?vigente=true&tamano=100')
    expect(get).toHaveBeenCalledWith('sanciones?vigente=true&publicada=true&tamano=1')

    const fila = await screen.findByRole('row', { name: /Miguel Pantoja/ })
    expect(within(fila).getByText('Jugador · Halcones Primera · Club Halcones')).toBeInTheDocument()
    expect(within(fila).getByRole('link', { name: 'Ver el expediente EXP-2035-0001' }))
      .toHaveAttribute('href', '/app/disciplina/expedientes/x1')
    expect(within(fila).getByRole('progressbar', { name: 'Partidos cumplidos' })).toHaveAttribute('aria-valuenow', '1')
    expect(within(fila).getByText('Art. 48')).toBeInTheDocument()
    expect(within(fila).getByText('Sin publicar')).toBeInTheDocument()
    expect(screen.getByText('Mostrando 1–1 de 1')).toBeInTheDocument()

    const publicadas = screen.getByText('Publicadas en el portal').nextElementSibling
    await waitFor(() => expect(publicadas).toHaveTextContent('11 de 14'))
    expect(screen.getByRole('link', { name: /Ver en el portal/ })).toHaveAttribute('target', '_blank')
  })

  it('lee los filtros de la URL y cambiar uno quita la página', async () => {
    const usuario = userEvent.setup()
    responder({ lista: pagina([equipo], 25) })
    montar('/app/disciplina/castigados?estado=todas&publicacion=sin-publicar&sujeto=EQUIPO&categoria=k2&club=c2&pagina=2')

    expect(await screen.findByRole('row', { name: /Toros Primera/ })).toBeInTheDocument()
    expect(get).toHaveBeenCalledWith('sanciones?sujeto=EQUIPO&publicada=false&categoriaId=k2&clubId=c2&pagina=1&tamano=20')
    expect(get).toHaveBeenCalledWith('sanciones?sujeto=EQUIPO&publicada=false&tamano=100')

    await usuario.selectOptions(screen.getByLabelText('Sujeto'), 'CLUB')
    expect(screen.getByTestId('ubicacion').textContent).not.toContain('pagina')
    expect(screen.getByTestId('ubicacion')).toHaveTextContent('sujeto=CLUB')
  })

  it('DEC-289: las opciones de categoría y club salen del contexto, sin duplicados ni null y por nombre', async () => {
    const club = sancion({ id: 's3', sujeto: 'CLUB', contexto: { equipo: null, club: { id: 'c1', nombre: 'Club Halcones' }, categoria: null } })
    responder({ opciones: pagina([equipo, sancion(), club]) })
    montar()

    await waitFor(() =>
      expect(within(screen.getByLabelText('Categoría')).getAllByRole('option').map((o) => o.textContent))
        .toEqual(['Todas las categorías', 'Juvenil', 'Libre Primera']),
    )
    expect(within(screen.getByLabelText('Club')).getAllByRole('option').map((o) => o.textContent))
      .toEqual(['Todos los clubes', 'Club Halcones', 'Club Toros'])
  })

  it('si fallan las opciones, categoría y club se deshabilitan con una ayuda', async () => {
    responder({ opciones: new ApiError({ title: 'Error', status: 400, codigo: 'VALIDACION', detail: 'Parámetro inválido.' }) })
    montar()

    await waitFor(() => expect(screen.getByLabelText('Categoría')).toBeDisabled())
    expect(screen.getByLabelText('Club')).toBeDisabled()
    expect(screen.getAllByText('No se pudieron cargar las opciones.')).toHaveLength(2)
  })

  it('RF-068: «Publicar» solo aparece con la acción y una sanción publicada muestra su insignia', async () => {
    responder({ lista: pagina([sancion({ acciones: [] , publicadaEn: '2035-09-10T12:00:00-06:00' }), equipo]) })
    montar()

    const publicada = await screen.findByRole('row', { name: /Miguel Pantoja/ })
    expect(within(publicada).getByText('Publicada')).toBeInTheDocument()
    expect(within(publicada).queryByRole('button', { name: /Publicar/ })).not.toBeInTheDocument()
    expect(within(screen.getByRole('row', { name: /Toros Primera/ })).getByRole('button', { name: /Publicar/ }))
      .toBeInTheDocument()
  })

  it('RF-145: el modal de un jugador avisa del dato reservado; publica, cierra y anuncia', async () => {
    const usuario = userEvent.setup()
    responder({ lista: pagina([sancion()]) })
    post.mockResolvedValue(sancion({ publicadaEn: '2035-09-10T12:00:00-06:00', acciones: [] }))
    montar()

    await usuario.click(await screen.findByRole('button', { name: /Publicar la sanción de Miguel Pantoja/ }))
    const dialogo = screen.getByRole('dialog', { name: '¿Publicar esta sanción en el portal?' })
    expect(within(dialogo).getByText(/no se puede retirar/)).toBeInTheDocument()
    expect(within(dialogo).getByText(/dato reservado/)).toBeInTheDocument()

    await usuario.click(within(dialogo).getByRole('button', { name: 'Publicar' }))

    expect(post).toHaveBeenCalledWith('sanciones/s1/publicacion', {})
    const aviso = await screen.findByText('Sanción EXP-2035-0001 publicada en el portal.')
    expect(aviso).toHaveAttribute('role', 'status')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(aviso).toHaveFocus()
  })

  it('el modal de un equipo no habla del dato reservado; un 409 muestra el mensaje del API', async () => {
    const usuario = userEvent.setup()
    responder({ lista: pagina([equipo]) })
    post.mockRejectedValue(new ApiError({ title: 'Conflicto', status: 409, codigo: 'RF-068', detail: 'La sanción ya está publicada.' }))
    montar()

    await usuario.click(await screen.findByRole('button', { name: /Publicar la sanción de Toros Primera/ }))
    const dialogo = screen.getByRole('dialog')
    expect(within(dialogo).queryByText(/dato reservado/)).not.toBeInTheDocument()
    const llamadas = get.mock.calls.length

    await usuario.click(within(dialogo).getByRole('button', { name: 'Publicar' }))

    expect(await within(dialogo).findByRole('alert')).toHaveTextContent('La sanción ya está publicada.')
    await waitFor(() => expect(get.mock.calls.length).toBeGreaterThan(llamadas))
  })

  it('vacío sin filtros y con filtros (con «Restablecer»)', async () => {
    const usuario = userEvent.setup()
    responder({})
    montar('/app/disciplina/castigados?publicacion=publicadas')

    expect(await screen.findByText('No hay sanciones con estos filtros')).toBeInTheDocument()
    const vacio = screen.getByText('No hay sanciones con estos filtros').parentElement as HTMLElement
    await usuario.click(within(vacio).getByRole('button', { name: 'Restablecer' }))

    expect(await screen.findByText('No hay sanciones vigentes')).toBeInTheDocument()
    expect(screen.getByTestId('ubicacion')).toHaveTextContent('')
  })

  it('un error de la lista se puede reintentar y un contador que falla muestra «—»', async () => {
    const usuario = userEvent.setup()
    const falla = new ApiError({ title: 'Error', status: 400, codigo: 'VALIDACION', detail: 'Parámetro inválido.' })
    responder({ lista: falla, vigentes: falla })
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Reintentar' }))
    expect(get.mock.calls.filter(([ruta]) => ruta === 'sanciones?vigente=true&pagina=0&tamano=20')).toHaveLength(2)
    expect(screen.getByText('Sanciones vigentes').nextElementSibling).toHaveTextContent('—')
  })

  it('sin disciplina.expediente:CONSULTAR no consulta', () => {
    sesion.yo.permisos = permisos('disciplina.catalogo:EDITAR')
    montar()

    expect(get).not.toHaveBeenCalled()
  })
})
