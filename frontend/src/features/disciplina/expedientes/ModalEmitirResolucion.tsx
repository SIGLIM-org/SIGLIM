import { useEffect, useId } from 'react'
import { Gavel } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import type { VistaPreviaSancion } from '@/features/disciplina/expedientes/efectos'
import { VistaPreviaEfectos } from '@/features/disciplina/expedientes/VistaPreviaEfectos'
import type { Articulo } from '@/features/disciplina/tipos'

type Props = {
  folio: string
  sinSancion: boolean
  articulo: Articulo | null
  sanciones: VistaPreviaSancion[]
  procesando: boolean
  /** Mensaje cuando no hubo respuesta; el modal sigue abierto para reintentar. */
  error: string | null
  onConfirmar: () => void
  onCancelar: () => void
}

/**
 * Confirmación antes de emitir la resolución (F-31, RF-065): repite la vista previa de efectos porque la
 * resolución no se modifica. El foco inicial está en «Cancelar». Se monta solo mientras está abierto.
 */
export function ModalEmitirResolucion({
  folio,
  sinSancion,
  articulo,
  sanciones,
  procesando,
  error,
  onConfirmar,
  onCancelar,
}: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()

  useEffect(() => {
    dialogoRef.current?.querySelector<HTMLButtonElement>('button')?.focus()
  }, [dialogoRef])

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={`${id}-titulo`}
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
          ¿Emitir la resolución del expediente <span className="whitespace-nowrap font-mono tabular-nums">{folio}</span>?
        </h2>
        <VistaPreviaEfectos sinSancion={sinSancion} articulo={articulo} sanciones={sanciones} compacta />

        {error && (
          <p role="alert" className="rounded-md bg-error/8 p-3 text-body-md text-error-strong">
            {error}
          </p>
        )}

        <div className="flex flex-col-reverse gap-2 sm:flex-row sm:justify-end">
          <Button variante="secundario" onClick={onCancelar} disabled={procesando}>
            Cancelar
          </Button>
          <Button icono={Gavel} cargando={procesando} onClick={onConfirmar}>
            Emitir resolución
          </Button>
        </div>
      </div>
    </dialog>
  )
}
