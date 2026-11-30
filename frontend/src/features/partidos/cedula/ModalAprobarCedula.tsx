import { useEffect, useId } from 'react'
import { CheckCircle2 } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { MarcadorValidacion, type DatosMarcador } from '@/features/partidos/cedula/MarcadorValidacion'

type Props = {
  /** Equipos y marcador, de la cédula (F-27) o de la fila de la bandeja (F-28). */
  datos: DatosMarcador
  /** La aprueba la Comisión por plazo vencido (acción `APROBAR_VENCIDA`). */
  porComision: boolean
  procesando: boolean
  /** Mensaje cuando no hubo respuesta; el modal sigue abierto para reintentar (DEC-239). */
  error: string | null
  onConfirmar: () => void
  onCancelar: () => void
}

/**
 * Confirmación de la aprobación de la cédula (F-27, F-28, H-17.3, RF-048, RF-125, DEC-237): muestra el
 * marcador y lo que pasará (partido finalizado, resultado oficial y publicado), sin motivo ni texto que
 * escribir, porque el contrato es `{}` y el motivo lo fija el backend (DEC-226). El foco inicial está
 * en «Cancelar». Se monta solo mientras está abierto.
 */
export function ModalAprobarCedula({ datos, porComision, procesando, error, onConfirmar, onCancelar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()

  // Después de `showModal()` (el efecto de useDialogoModal ya guardó quién abrió el modal), el foco va a
  // «Cancelar», el primer botón: aprobar no se deshace (DEC-237).
  useEffect(() => {
    dialogoRef.current?.querySelector<HTMLButtonElement>('button')?.focus()
  }, [dialogoRef])

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={`${id}-titulo`}
      aria-describedby={`${id}-descripcion`}
      onCancel={(evento) => {
        evento.preventDefault()
        if (!procesando) {
          onCancelar()
        }
      }}
      className="m-auto w-[calc(100%-2rem)] max-w-lg rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <div className="flex flex-col gap-4 p-6">
        <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
          ¿Aprobar la cédula?
        </h2>
        <MarcadorValidacion {...datos} compacto />
        <div id={`${id}-descripcion`} className="flex flex-col gap-2 text-body-md text-text-muted">
          <p>
            El partido quedará finalizado y este resultado será oficial: se publicará en el portal y contará para la
            tabla. No se puede deshacer desde aquí.
          </p>
          {porComision && (
            <p className="text-text-main">
              Se registrará como aprobada por la Comisión de Arbitraje porque venció el plazo del árbitro.
            </p>
          )}
        </div>

        {error && (
          <p role="alert" className="rounded-md bg-error/8 p-3 text-body-md text-error-strong">
            {error}
          </p>
        )}

        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variante="secundario" onClick={onCancelar} disabled={procesando}>
            Cancelar
          </Button>
          <Button icono={CheckCircle2} cargando={procesando} onClick={onConfirmar}>
            Aprobar y oficializar
          </Button>
        </div>
      </div>
    </dialog>
  )
}
