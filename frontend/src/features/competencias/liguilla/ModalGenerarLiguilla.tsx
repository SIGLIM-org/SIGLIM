import { useId } from 'react'
import { CircleAlert, Trophy, TriangleAlert } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { useDialogoModal } from '@/components/ui/useDialogoModal'

type Props = {
  /** «Libre Primera · Grupo A». */
  grupo: string
  clasificados: number
  procesando: boolean
  error: string | null
  onConfirmar: () => void
  onCancelar: () => void
}

/**
 * Confirmación de «Generar liguilla» (DEC-291, DEC-304, D-12): un modal del sistema de diseño, no un
 * `confirm()` del navegador, que avisa que no se puede deshacer ni volver a generar.
 */
export function ModalGenerarLiguilla({ grupo, clasificados, procesando, error, onConfirmar, onCancelar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()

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
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-lg overflow-y-auto rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <div className="flex flex-col gap-4 p-5 sm:p-6">
        <div>
          <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
            ¿Generar la liguilla de {grupo}?
          </h2>
          <div id={`${id}-descripcion`} className="mt-2 flex flex-col gap-2 text-body-md text-text-main">
            <p>
              Clasifican los {clasificados} primeros de la tabla actual del grupo, con la siembra de su posición. Se
              crean todas las llaves, de la primera ronda a la final.
            </p>
            <p className="flex items-start gap-2 rounded-md border border-warning/30 bg-warning/8 p-3 text-warning-strong">
              <TriangleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
              <span>
                No se puede deshacer ni volver a generar: corregir después un resultado de la fase regular no cambia
                la liguilla.
              </span>
            </p>
          </div>
        </div>

        {error && (
          <p
            role="alert"
            className="flex items-start gap-2 rounded-md border border-error/30 bg-error/8 p-3 text-body-md text-error-strong"
          >
            <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
            <span>{error}</span>
          </p>
        )}

        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variante="secundario" onClick={onCancelar} disabled={procesando} autoFocus>
            Cancelar
          </Button>
          <Button icono={Trophy} onClick={onConfirmar} cargando={procesando}>
            Generar liguilla
          </Button>
        </div>
      </div>
    </dialog>
  )
}
