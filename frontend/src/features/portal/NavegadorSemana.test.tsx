import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { NavegadorSemana } from '@/features/portal/NavegadorSemana'

function montar(props: Partial<Parameters<typeof NavegadorSemana>[0]> = {}) {
  const acciones = { onAnterior: vi.fn(), onSiguiente: vi.fn(), onActual: vi.fn() }

  render(<NavegadorSemana desde="2026-11-23" hasta="2026-11-29" {...acciones} {...props} />)

  return acciones
}

describe('NavegadorSemana', () => {
  it('H-19.2 · DEC-253: muestra el rango legible y navega por semana', async () => {
    const { onAnterior, onSiguiente, onActual } = montar()

    expect(screen.getByText('23 – 29 nov 2026')).toBeInTheDocument()
    expect(screen.queryByText(/Jornada/)).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Semana anterior' }))
    await userEvent.click(screen.getByRole('button', { name: 'Semana siguiente' }))
    await userEvent.click(screen.getByRole('button', { name: 'Esta semana' }))

    expect(onAnterior).toHaveBeenCalledOnce()
    expect(onSiguiente).toHaveBeenCalledOnce()
    expect(onActual).toHaveBeenCalledOnce()
  })

  it('H-19.2 · DEC-253: «Esta semana» se deshabilita si ya se muestra el rango por omisión', () => {
    montar({ esActual: true })

    expect(screen.getByRole('button', { name: 'Esta semana' })).toBeDisabled()
  })

  it('H-19.2 · DEC-253: sin rango las flechas se deshabilitan', () => {
    montar({ desde: undefined, hasta: undefined })

    expect(screen.getByRole('button', { name: 'Semana anterior' })).toBeDisabled()
    expect(screen.getByRole('button', { name: 'Semana siguiente' })).toBeDisabled()
    expect(screen.getByText('Cargando fechas…')).toBeInTheDocument()
  })
})
