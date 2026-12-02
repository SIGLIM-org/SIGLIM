import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { EquipoPublico } from '@/features/portal/tipos'
import { useOpcionesEquipo } from '@/features/portal/useOpcionesEquipo'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const CATEGORIA = '11111111-1111-4111-8111-111111111111'
const GRUPO = '33333333-3333-4333-8333-333333333333'

function equipo(id: string, nombre: string): EquipoPublico {
  return {
    id,
    nombre,
    club: { id: `club-${id}`, nombre: `Club ${nombre}` },
    categoria: { id: CATEGORIA, nombre: 'Primera Fuerza' },
    grupo: { id: GRUPO, nombre: 'A' },
  }
}

function envoltura({ children }: { children: ReactNode }) {
  return (
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      {children}
    </QueryClientProvider>
  )
}

describe('useOpcionesEquipo', () => {
  beforeEach(() => {
    get.mockReset()
    get.mockResolvedValue([
      equipo('e2', 'Toros'),
      equipo('e1', 'águilas'),
      equipo('e3', 'Halcones'),
      equipo('e2', 'Toros'),
    ])
  })

  it('B-26.2 · DEC-284: salen de /publico/equipos acotados por categoría y grupo, por nombre y sin repetir', async () => {
    const { result } = renderHook(() => useOpcionesEquipo(CATEGORIA, GRUPO), {
      wrapper: envoltura,
    })

    await waitFor(() => expect(result.current.cargando).toBe(false))
    expect(get).toHaveBeenCalledWith(`publico/equipos?categoriaId=${CATEGORIA}&grupoId=${GRUPO}`)
    expect(result.current.equipos).toEqual([
      { id: 'e1', nombre: 'águilas' },
      { id: 'e3', nombre: 'Halcones' },
      { id: 'e2', nombre: 'Toros' },
    ])
    expect(get).toHaveBeenCalledTimes(1)
  })

  it('B-26.2 · DEC-284: sin categoría pide los de la temporada vigente', async () => {
    const { result } = renderHook(() => useOpcionesEquipo(undefined, undefined), {
      wrapper: envoltura,
    })

    await waitFor(() => expect(result.current.cargando).toBe(false))
    expect(get).toHaveBeenCalledWith('publico/equipos')
  })

  it('B-26.2 · DEC-257: deshabilitado no consulta', () => {
    const { result } = renderHook(
      () => useOpcionesEquipo(CATEGORIA, undefined, { enabled: false }),
      { wrapper: envoltura },
    )

    expect(result.current.equipos).toEqual([])
    expect(get).not.toHaveBeenCalled()
  })
})
