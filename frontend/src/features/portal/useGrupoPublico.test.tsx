import { QueryClient, QueryClientProvider, useQuery } from '@tanstack/react-query'
import { act, renderHook, waitFor } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter, useLocation } from 'react-router'
import { describe, expect, it } from 'vitest'
import type { TemporadaPublica } from '@/features/portal/tipos'
import { useGrupoPublico } from '@/features/portal/useGrupoPublico'
import { ApiError } from '@/lib/api/ApiError'

const PRIMERA = '11111111-1111-4111-8111-111111111111'
const VETERANOS = '22222222-2222-4222-8222-222222222222'
const GRUPO_A = '33333333-3333-4333-8333-333333333333'
const GRUPO_B = '44444444-4444-4444-8444-444444444444'
const AJENO = '99999999-9999-4999-8999-999999999999'

const TEMPORADA: TemporadaPublica = {
  id: '77777777-7777-4777-8777-777777777777',
  nombre: '2026',
  estado: 'ACTIVA',
  fechaInicio: '2026-08-01',
  parametrosDemo: false,
  categorias: [
    {
      id: PRIMERA,
      nombre: 'Primera Fuerza',
      tipo: 'LIBRE',
      orden: 1,
      grupos: [
        { id: GRUPO_A, nombre: 'A' },
        { id: GRUPO_B, nombre: 'B' },
      ],
    },
    { id: VETERANOS, nombre: 'Veteranos', tipo: 'VETERANOS', orden: 2, grupos: [] },
  ],
}

const pedidos: string[] = []

/** Consulta de prueba: responde el id del grupo y 404 para GRUPO_B. */
function useConsultaPrueba(grupoId: string | undefined, { enabled = true }: { enabled?: boolean }) {
  return useQuery({
    queryKey: ['prueba', grupoId],
    queryFn: async () => {
      pedidos.push(grupoId ?? '')
      if (grupoId === GRUPO_B) {
        throw new ApiError({
          title: 'No encontrado',
          status: 404,
          detail: 'No es público.',
          codigo: 'NO_ENCONTRADO',
        })
      }
      return grupoId
    },
    retry: false,
    enabled: Boolean(grupoId) && enabled,
  })
}

function montar(ruta: string, { temporada }: { temporada?: TemporadaPublica } = { temporada: TEMPORADA }) {
  pedidos.length = 0
  const cliente = new QueryClient()
  const envoltura = ({ children }: { children: ReactNode }) => (
    <QueryClientProvider client={cliente}>
      <MemoryRouter initialEntries={[ruta]}>{children}</MemoryRouter>
    </QueryClientProvider>
  )

  return renderHook(
    () => ({ seleccion: useGrupoPublico(temporada, useConsultaPrueba), ubicacion: useLocation() }),
    { wrapper: envoltura },
  ).result
}

describe('useGrupoPublico', () => {
  it('B-26.2 · DEC-256: por omisión, la primera categoría y su primer grupo', async () => {
    const resultado = montar('/calendario')

    await waitFor(() => expect(resultado.current.seleccion.consulta.data).toBe(GRUPO_A))
    expect(resultado.current.seleccion.categoria?.id).toBe(PRIMERA)
    expect(resultado.current.seleccion.avisoGrupo).toBe(false)
  })

  it('B-26.2 · DEC-252: respeta ?grupo= y elegir otro grupo lo reemplaza en la URL', async () => {
    const resultado = montar(`/calendario?grupo=${GRUPO_A}&otro=1`)
    await waitFor(() => expect(resultado.current.seleccion.consulta.isSuccess).toBe(true))

    act(() => resultado.current.seleccion.alCambiarGrupo(GRUPO_B))

    expect(resultado.current.ubicacion.search).toBe(`?grupo=${GRUPO_B}&otro=1`)
  })

  it('B-26.2 · DEC-256: un grupo con 404 se descarta, se elige el primero y se avisa', async () => {
    const resultado = montar(`/calendario?grupo=${GRUPO_B}`)

    await waitFor(() => expect(resultado.current.seleccion.consulta.data).toBe(GRUPO_A))
    expect(pedidos).toEqual([GRUPO_B, GRUPO_A])
    expect(resultado.current.seleccion.avisoGrupo).toBe(true)
    expect(resultado.current.ubicacion.search).toBe(`?grupo=${GRUPO_A}`)
  })

  it('B-26.2 · DEC-256: un grupo que no está en la temporada se cambia sin consultarlo', async () => {
    const resultado = montar(`/calendario?grupo=${AJENO}`)

    await waitFor(() => expect(resultado.current.ubicacion.search).toBe(`?grupo=${GRUPO_A}`))
    expect(resultado.current.seleccion.avisoGrupo).toBe(true)
    expect(pedidos).not.toContain(AJENO)
  })

  it('B-26.2: una categoría sin grupos queda sin grupo y sin consulta', async () => {
    const resultado = montar('/calendario')
    await waitFor(() => expect(resultado.current.seleccion.consulta.isSuccess).toBe(true))

    act(() => resultado.current.seleccion.alCambiarCategoria(VETERANOS))

    expect(resultado.current.seleccion.categoria?.id).toBe(VETERANOS)
    expect(resultado.current.seleccion.grupoId).toBeUndefined()
    expect(resultado.current.ubicacion.search).toBe('')
  })

  it('B-26.2 · DEC-257: sin temporada no consulta', () => {
    const resultado = montar('/calendario', { temporada: undefined })

    expect(resultado.current.seleccion.grupoId).toBeUndefined()
    expect(pedidos).toEqual([])
  })
})
