import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import {
  useCalendarioPublico,
  useComunicadoPublico,
  useComunicadosPublicos,
  useEquiposPublicos,
  useSancionesPublicas,
} from '@/features/portal/api'

const { get } = vi.hoisted(() => ({ get: vi.fn() }))

vi.mock('@/lib/api/cliente', () => ({ api: { get } }))

const GRUPO = '33333333-3333-4333-8333-333333333333'
const CATEGORIA = '11111111-1111-4111-8111-111111111111'
const EQUIPO = '55555555-5555-4555-8555-555555555555'
const COMUNICADO = 'aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa'

function envoltura({ children }: { children: ReactNode }) {
  return (
    <QueryClientProvider client={new QueryClient({ defaultOptions: { queries: { retry: false } } })}>
      {children}
    </QueryClientProvider>
  )
}

async function rutaPedida(usar: () => { isSuccess: boolean }) {
  const { result } = renderHook(usar, { wrapper: envoltura })
  await waitFor(() => expect(result.current.isSuccess).toBe(true))

  return get.mock.calls.at(-1)?.[0] as string
}

describe('api del portal (B-26.2)', () => {
  beforeEach(() => {
    get.mockReset()
    get.mockResolvedValue([])
  })

  it('RF-085 · DEC-276: el calendario pide el grupo y sin grupo no consulta', async () => {
    expect(await rutaPedida(() => useCalendarioPublico(GRUPO))).toBe(
      `publico/calendario?grupoId=${GRUPO}`,
    )

    get.mockClear()
    renderHook(() => useCalendarioPublico(undefined), { wrapper: envoltura })
    expect(get).not.toHaveBeenCalled()
  })

  it('RF-086 · DEC-277: los comunicados mandan la página tal cual (empieza en 0) y el detalle por id', async () => {
    expect(await rutaPedida(() => useComunicadosPublicos(0))).toBe('publico/comunicados?pagina=0')
    expect(await rutaPedida(() => useComunicadosPublicos(2))).toBe('publico/comunicados?pagina=2')
    expect(await rutaPedida(() => useComunicadoPublico(COMUNICADO))).toBe(
      `publico/comunicados/${COMUNICADO}`,
    )
  })

  it('RF-087 · DEC-278: las sanciones omiten los filtros vacíos', async () => {
    expect(await rutaPedida(() => useSancionesPublicas({}))).toBe('publico/sanciones')
    expect(
      await rutaPedida(() => useSancionesPublicas({ categoriaId: CATEGORIA, equipoId: '' })),
    ).toBe(`publico/sanciones?categoriaId=${CATEGORIA}`)
    expect(
      await rutaPedida(() => useSancionesPublicas({ categoriaId: CATEGORIA, equipoId: EQUIPO })),
    ).toBe(`publico/sanciones?categoriaId=${CATEGORIA}&equipoId=${EQUIPO}`)
  })

  it('RF-088 · DEC-279: los equipos omiten los filtros vacíos', async () => {
    expect(await rutaPedida(() => useEquiposPublicos({ grupoId: undefined }))).toBe(
      'publico/equipos',
    )
    expect(
      await rutaPedida(() => useEquiposPublicos({ categoriaId: CATEGORIA, grupoId: GRUPO })),
    ).toBe(`publico/equipos?categoriaId=${CATEGORIA}&grupoId=${GRUPO}`)
  })
})
