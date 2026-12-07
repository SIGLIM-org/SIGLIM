import { useEffect, useId } from 'react'
import { Globe } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { etiquetaTipoSancion } from '@/features/disciplina/etiquetas'
import { sancionado } from '@/features/disciplina/expedientes/formatoSancion'
import type { Sancion } from '@/features/disciplina/expedientes/tipos'

type Props = {
  sancion: Sancion
  procesando: boolean
  /** Mensaje del API (o de la conexión); el modal sigue abierto para cancelar o reintentar. */
  error: string | null
  onConfirmar: () => void
  onCancelar: () => void
}

/**
 * Confirmación de la publicación en el portal (B-20.2, RF-068, RF-145): publicar también autoriza la
 * difusión y no se retira (DEC-288), por eso se pide confirmar. El foco inicial está en «Cancelar».
 */
export function ModalPublicarSancion({ sancion, procesando, error, onConfirmar, onCancelar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()

  useEffect(() => {
    dialogoRef.current?.querySelector<HTMLButtonElement>('button')?.focus()
  }, [dialogoRef])

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={`${id}-titulo`}
      aria-describedby={`${id}-aviso`}
      onCancel={(evento) => {
        evento.preventDefault()
        if (!procesando) {
          onCancelar()
        }
      }}
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg overflow-y-auto rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <div className="flex flex-col gap-4 p-6">
        <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
          ¿Publicar esta sanción en el portal?
        </h2>

        <dl className="grid grid-cols-[auto_1fr] gap-x-4 gap-y-1 rounded-md bg-background p-3 text-body-md">
          <dt className="text-text-muted">Sancionado</dt>
          <dd className="min-w-0 break-words font-semibold">{sancionado(sancion)}</dd>
          <dt className="text-text-muted">Sanción</dt>
          <dd>{etiquetaTipoSancion[sancion.tipo]}</dd>
          <dt className="text-text-muted">Expediente</dt>
          <dd className="font-mono tabular-nums">{sancion.expediente.folio}</dd>
        </dl>

        <div id={`${id}-aviso`} className="flex flex-col gap-2 text-body-md text-text-muted">
          <p>Aparecerá en la lista pública de sanciones mientras siga vigente. La publicación no se puede retirar.</p>
          {sancion.sujeto === 'JUGADOR' && (
            <p>En el portal el nombre aparece como dato reservado si el jugador no autorizó la difusión.</p>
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
          <Button icono={Globe} cargando={procesando} onClick={onConfirmar}>
            Publicar
          </Button>
        </div>
      </div>
    </dialog>
  )
}
