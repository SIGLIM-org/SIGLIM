import { useState } from 'react'
import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import { ModalMotivo } from '@/components/ui/ModalMotivo'

function Escenario({ onConfirmar = vi.fn() }: { onConfirmar?: (motivo: string) => void }) {
  const [abierto, setAbierto] = useState(false)

  return (
    <>
      <button type="button" onClick={() => setAbierto(true)}>
        Suspender partido
      </button>
      <ModalMotivo
        abierto={abierto}
        titulo="Suspender partido"
        descripcion="El partido pasará a Suspendido y no contará en la tabla."
        onConfirmar={(motivo) => {
          onConfirmar(motivo)
          setAbierto(false)
        }}
        onCancelar={() => setAbierto(false)}
      />
    </>
  )
}

async function abrir() {
  await userEvent.click(screen.getByRole('button', { name: 'Suspender partido' }))
  return screen.getByRole('dialog', { name: 'Suspender partido' })
}

describe('ModalMotivo', () => {
  it('muestra título, efecto y el campo «Motivo» obligatorio', async () => {
    render(<Escenario />)

    const dialogo = await abrir()

    expect(dialogo).toHaveAccessibleDescription(
      'El partido pasará a Suspendido y no contará en la tabla.',
    )
    expect(screen.getByLabelText(/Motivo/)).toBeRequired()
  })

  it('RN-021: no confirma con menos de 10 caracteres', async () => {
    const onConfirmar = vi.fn()
    render(<Escenario onConfirmar={onConfirmar} />)
    await abrir()

    await userEvent.type(screen.getByLabelText(/Motivo/), 'Lluvia')
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }))

    expect(onConfirmar).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toHaveTextContent(
      'Escribe un motivo de al menos 10 caracteres.',
    )
    expect(screen.getByLabelText(/Motivo/)).toHaveAttribute('aria-invalid', 'true')
  })

  it('RN-021: no confirma si el motivo son solo espacios', async () => {
    const onConfirmar = vi.fn()
    render(<Escenario onConfirmar={onConfirmar} />)
    await abrir()

    await userEvent.type(screen.getByLabelText(/Motivo/), '               ')
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }))

    expect(onConfirmar).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toBeInTheDocument()
  })

  it('RN-021: confirma con el motivo recortado y devuelve el foco', async () => {
    const onConfirmar = vi.fn()
    render(<Escenario onConfirmar={onConfirmar} />)
    await abrir()

    await userEvent.type(screen.getByLabelText(/Motivo/), '  Cancha inundada por lluvia  ')
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }))

    expect(onConfirmar).toHaveBeenCalledWith('Cancha inundada por lluvia')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Suspender partido' })).toHaveFocus()
  })

  it('RNF-008: Cancelar y Esc cierran sin confirmar', async () => {
    const onConfirmar = vi.fn()
    render(<Escenario onConfirmar={onConfirmar} />)

    await abrir()
    await userEvent.click(screen.getByRole('button', { name: 'Cancelar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    const dialogo = await abrir()
    fireEvent(dialogo, new Event('cancel', { cancelable: true }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    expect(onConfirmar).not.toHaveBeenCalled()
  })

  it('cuenta los caracteres del motivo sin los espacios de los extremos', async () => {
    render(<Escenario />)
    await abrir()

    await userEvent.type(screen.getByLabelText(/Motivo/), '   corto   ')

    expect(screen.getByText('5/500')).toBeInTheDocument()
  })

  it('H-07: pinta el aviso entre la descripción y el motivo, y conserva lo escrito', () => {
    const { rerender } = render(
      <ModalMotivo
        abierto
        titulo="Desactivar cancha"
        descripcion="Efecto"
        onConfirmar={vi.fn()}
        onCancelar={vi.fn()}
      />,
    )
    fireEvent.change(screen.getByLabelText(/Motivo/), { target: { value: 'Motivo escrito antes' } })

    rerender(
      <ModalMotivo
        abierto
        titulo="Desactivar cancha"
        descripcion="Efecto"
        aviso={<p>Dos partidos afectados</p>}
        onConfirmar={vi.fn()}
        onCancelar={vi.fn()}
      />,
    )

    expect(screen.getByText('Dos partidos afectados')).toBeInTheDocument()
    expect(screen.getByLabelText(/Motivo/)).toHaveValue('Motivo escrito antes')
  })

  it('limita el motivo a 500 caracteres', async () => {
    render(<Escenario />)
    await abrir()

    expect(screen.getByLabelText(/Motivo/)).toHaveAttribute('maxlength', '500')
  })

  it('H-17.3: avisa al cambiar el texto para que se borre el error del backend', async () => {
    const onCambiar = vi.fn()
    render(
      <ModalMotivo
        abierto
        titulo="Devolver la cédula"
        descripcion="Efecto"
        error="Las observaciones deben tener de 10 a 1000 caracteres."
        onCambiar={onCambiar}
        onConfirmar={vi.fn()}
        onCancelar={vi.fn()}
      />,
    )

    await userEvent.type(screen.getByLabelText(/Motivo/), 'a')

    expect(onCambiar).toHaveBeenCalledTimes(1)
  })

  it('H-17.3: acepta otro máximo y otra etiqueta del campo', async () => {
    const onConfirmar = vi.fn()
    render(
      <ModalMotivo
        abierto
        titulo="Devolver la cédula"
        descripcion="La cédula vuelve al capturista."
        etiquetaCampo="Observaciones para el capturista"
        maximo={1000}
        onConfirmar={onConfirmar}
        onCancelar={vi.fn()}
      />,
    )

    const campo = screen.getByLabelText(/Observaciones para el capturista/)
    expect(campo).toHaveAttribute('maxlength', '1000')
    expect(screen.getByText('0/1000')).toBeInTheDocument()

    await userEvent.type(campo, 'corto')
    await userEvent.click(screen.getByRole('button', { name: 'Confirmar' }))
    expect(onConfirmar).not.toHaveBeenCalled()
    expect(screen.getByRole('alert')).toHaveTextContent('Escribe al menos 10 caracteres.')
  })

  it('H-17.3 · DEC-239: muestra el error del backend en el campo', () => {
    render(
      <ModalMotivo
        abierto
        titulo="Devolver la cédula"
        descripcion="Efecto"
        error="Las observaciones deben tener de 10 a 1000 caracteres."
        onConfirmar={vi.fn()}
        onCancelar={vi.fn()}
      />,
    )

    expect(screen.getByRole('alert')).toHaveTextContent('Las observaciones deben tener de 10 a 1000 caracteres.')
    expect(screen.getByLabelText(/Motivo/)).toHaveAttribute('aria-invalid', 'true')
    expect(screen.getByLabelText(/Motivo/)).toHaveAccessibleDescription(/Las observaciones deben tener/)
  })
})
