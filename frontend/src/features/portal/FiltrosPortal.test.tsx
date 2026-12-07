import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { FiltrosPortal } from '@/features/portal/FiltrosPortal'
import type { FiltrosEquipo } from '@/features/portal/filtros'
import type { CategoriaPublica } from '@/features/portal/tipos'

const CATEGORIAS: CategoriaPublica[] = [
  {
    id: 'cat-primera',
    nombre: 'Primera Fuerza',
    tipo: 'LIBRE',
    orden: 1,
    grupos: [
      { id: 'grupo-a', nombre: 'A' },
      { id: 'grupo-b', nombre: 'B' },
    ],
  },
  { id: 'cat-veteranos', nombre: 'Veteranos', tipo: 'VETERANOS', orden: 2, grupos: [] },
]

const EQUIPOS = [
  { id: 'eq-halcones', nombre: 'Halcones' },
  { id: 'eq-toros', nombre: 'Toros' },
]

function montar(filtros: FiltrosEquipo = {}) {
  const onCambiar = vi.fn()
  const onLimpiar = vi.fn()

  render(
    <FiltrosPortal
      categorias={CATEGORIAS}
      equipos={EQUIPOS}
      filtros={filtros}
      onCambiar={onCambiar}
      onLimpiar={onLimpiar}
    />,
  )

  return { onCambiar, onLimpiar }
}

describe('FiltrosPortal', () => {
  it('H-19.2 · RF-089: categoría, grupo y equipo con etiquetas visibles; grupo sin categoría deshabilitado', () => {
    montar()

    expect(screen.getByRole('combobox', { name: 'Categoría' })).toBeEnabled()
    expect(screen.getByRole('combobox', { name: 'Grupo' })).toBeDisabled()
    expect(screen.getByText('Elige una categoría para ver sus grupos.')).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Halcones' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Limpiar filtros' })).toBeDisabled()
  })

  it('H-19.2 · DEC-254: se aplican al cambiar', async () => {
    const { onCambiar } = montar({ categoriaId: 'cat-primera' })

    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Grupo' }), 'Grupo B')
    await userEvent.selectOptions(screen.getByRole('combobox', { name: 'Equipo' }), 'Toros')
    await userEvent.selectOptions(
      screen.getByRole('combobox', { name: 'Categoría' }),
      'Todas las categorías',
    )

    expect(onCambiar).toHaveBeenNthCalledWith(1, 'grupoId', 'grupo-b')
    expect(onCambiar).toHaveBeenNthCalledWith(2, 'equipoId', 'eq-toros')
    expect(onCambiar).toHaveBeenNthCalledWith(3, 'categoriaId', undefined)
  })

  it('H-19.2 · DEC-254: el botón «Filtros» cuenta los activos y abre el panel', async () => {
    montar({ categoriaId: 'cat-primera', grupoId: 'grupo-a', equipoId: 'eq-halcones' })

    const boton = screen.getByRole('button', { name: /Filtros/ })
    expect(boton).toHaveTextContent('3')
    expect(boton).toHaveAttribute('aria-expanded', 'false')

    await userEvent.click(boton)

    expect(boton).toHaveAttribute('aria-expanded', 'true')
  })

  it('H-19.2 · DEC-254: los chips quitan su filtro y «Limpiar filtros» los quita todos', async () => {
    const { onCambiar, onLimpiar } = montar({
      categoriaId: 'cat-primera',
      grupoId: 'grupo-a',
      equipoId: 'eq-halcones',
    })

    await userEvent.click(screen.getByRole('button', { name: 'Quitar filtro Grupo A' }))
    await userEvent.click(screen.getByRole('button', { name: 'Quitar filtro Halcones' }))
    await userEvent.click(screen.getByRole('button', { name: 'Quitar filtro Primera Fuerza' }))
    await userEvent.click(screen.getByRole('button', { name: 'Limpiar filtros' }))

    expect(onCambiar).toHaveBeenNthCalledWith(1, 'grupoId', undefined)
    expect(onCambiar).toHaveBeenNthCalledWith(2, 'equipoId', undefined)
    expect(onCambiar).toHaveBeenNthCalledWith(3, 'categoriaId', undefined)
    expect(onLimpiar).toHaveBeenCalledOnce()
  })

  it('H-19.2 · DEC-254: sin filtros activos no hay chips ni contador', () => {
    montar()

    expect(screen.queryByRole('list', { name: 'Filtros activos' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Filtros/ })).toHaveTextContent(/^Filtros$/)
  })
})
