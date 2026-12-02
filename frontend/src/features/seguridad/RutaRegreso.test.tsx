import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { createMemoryRouter, RouterProvider } from 'react-router'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { RutaProtegida } from '@/app/RutaProtegida'
import { InicioSesion } from '@/features/seguridad/InicioSesion'
import { useCerrarSesion } from '@/features/seguridad/sesion'

/**
 * Supabase Auth simulado con el mismo orden que el real: `signOut()` borra la
 * sesión y emite `SIGNED_OUT` a los oyentes antes de resolverse.
 */
const autenticacion = vi.hoisted(() => {
  const estado = {
    sesion: null as { access_token: string } | null,
    oyentes: new Set<(evento: string, sesion: unknown) => void>(),
  }

  const notificar = (evento: string) => {
    estado.oyentes.forEach((oyente) => oyente(evento, estado.sesion))
  }

  return {
    estado,
    notificar,
    auth: {
      getSession: () => Promise.resolve({ data: { session: estado.sesion }, error: null }),
      onAuthStateChange: (oyente: (evento: string, sesion: unknown) => void) => {
        estado.oyentes.add(oyente)

        return {
          data: { subscription: { unsubscribe: () => estado.oyentes.delete(oyente) } },
        }
      },
      signOut: () => {
        estado.sesion = null
        notificar('SIGNED_OUT')

        return Promise.resolve({ error: null })
      },
      signInWithPassword: () => {
        estado.sesion = { access_token: 'token-de-prueba' }
        notificar('SIGNED_IN')

        return Promise.resolve({ data: { session: estado.sesion }, error: null })
      },
      resetPasswordForEmail: () => Promise.resolve({ data: {}, error: null }),
    },
  }
})

vi.mock('@/lib/supabase', () => ({ supabase: { auth: autenticacion.auth } }))

function PantallaInterna({ titulo }: { titulo: string }) {
  const { cerrar } = useCerrarSesion()

  return (
    <>
      <h1>{titulo}</h1>
      <button type="button" onClick={() => void cerrar()}>
        Cerrar sesión
      </button>
    </>
  )
}

function montar(rutaInicial: string) {
  const enrutador = createMemoryRouter(
    [
      { path: '/login', element: <InicioSesion /> },
      {
        element: <RutaProtegida />,
        children: [
          { path: '/app', element: <PantallaInterna titulo="Panel de inicio" /> },
          {
            path: '/app/programacion/designaciones',
            element: <PantallaInterna titulo="Designaciones" />,
          },
        ],
      },
    ],
    { initialEntries: [rutaInicial] },
  )
  const clienteConsultas = new QueryClient({
    defaultOptions: { queries: { retry: false } },
  })

  render(
    <QueryClientProvider client={clienteConsultas}>
      {/* Igual que App.tsx: las navegaciones van en transición. */}
      <RouterProvider router={enrutador} useTransitions />
    </QueryClientProvider>,
  )

  return enrutador
}

async function iniciarSesion(usuario: ReturnType<typeof userEvent.setup>, correo: string) {
  await usuario.type(await screen.findByLabelText(/correo electrónico/i), correo)
  await usuario.type(screen.getByLabelText(/^contraseña/i), 'frase secreta larga')
  await usuario.click(screen.getByRole('button', { name: 'Iniciar sesión' }))
}

describe('Ruta de regreso al iniciar sesión (DEF-11)', () => {
  beforeEach(() => {
    autenticacion.estado.sesion = null
    autenticacion.estado.oyentes.clear()
  })

  it('DEF-11: tras cerrar sesión en una ruta interna, otra cuenta entra a /app', async () => {
    const usuario = userEvent.setup()
    autenticacion.estado.sesion = { access_token: 'token-comision' }
    const enrutador = montar('/app/programacion/designaciones')

    expect(await screen.findByRole('heading', { name: 'Designaciones' })).toBeInTheDocument()

    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()
    expect(enrutador.state.location.state).toBeNull()

    await iniciarSesion(usuario, 'arbitra@ejemplo.mx')

    expect(await screen.findByRole('heading', { name: 'Panel de inicio' })).toBeInTheDocument()
    expect(enrutador.state.location.pathname).toBe('/app')
  })

  it('DEF-11: tras una sesión vencida (SIGNED_OUT) la siguiente cuenta entra a /app', async () => {
    const usuario = userEvent.setup()
    autenticacion.estado.sesion = { access_token: 'token-comision' }
    const enrutador = montar('/app/programacion/designaciones')

    expect(await screen.findByRole('heading', { name: 'Designaciones' })).toBeInTheDocument()

    act(() => {
      autenticacion.estado.sesion = null
      autenticacion.notificar('SIGNED_OUT')
    })

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()

    await iniciarSesion(usuario, 'arbitra@ejemplo.mx')

    expect(await screen.findByRole('heading', { name: 'Panel de inicio' })).toBeInTheDocument()
    expect(enrutador.state.location.pathname).toBe('/app')
  })

  it('H-01.2: sin sesión, vuelve a la ruta protegida una sola vez y conserva la consulta', async () => {
    const usuario = userEvent.setup()
    const enrutador = montar('/app/programacion/designaciones?semana=2')

    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()

    await iniciarSesion(usuario, 'comision@ejemplo.mx')

    expect(await screen.findByRole('heading', { name: 'Designaciones' })).toBeInTheDocument()
    expect(enrutador.state.location.search).toBe('?semana=2')

    await usuario.click(screen.getByRole('button', { name: 'Cerrar sesión' }))
    expect(await screen.findByRole('heading', { name: 'Iniciar sesión' })).toBeInTheDocument()

    await iniciarSesion(usuario, 'arbitra@ejemplo.mx')

    expect(await screen.findByRole('heading', { name: 'Panel de inicio' })).toBeInTheDocument()
    expect(enrutador.state.location.pathname).toBe('/app')
  })
})
