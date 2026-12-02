import { useEffect, useId, useRef, useState, type FormEvent } from 'react'
import { ArrowDown, ArrowUp, Dices } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import type { EmpatePendiente, Referencia } from '@/features/partidos/tabla/tipos'

/** Largo del motivo del sorteo que acepta el backend (convenciones §6.8, RN-021). */
export const MINIMO_MOTIVO = 10
export const MAXIMO_MOTIVO = 500

type Props = {
  empate: EmpatePendiente
  procesando: boolean
  /** Error del backend sobre el motivo (`400`); se muestra en el campo. */
  errorMotivo: string | null
  /** Sin respuesta del servidor: el modal sigue abierto para reintentar. */
  error: string | null
  onCambiarMotivo: () => void
  onConfirmar: (equipos: string[], motivo: string) => void
  onCancelar: () => void
}

/**
 * Registro del sorteo de un empate que persiste después de todos los criterios (F-29, H-18.2, DEC-27,
 * DEC-271). El contrato pide el orden de **todos** los equipos del empate, del mejor al peor lugar: la
 * lista empieza en el orden de la tabla y se ajusta con «Subir» y «Bajar», que se anuncian en una región
 * `aria-live`. El motivo queda en la auditoría.
 */
export function ModalSorteo({ empate, procesando, errorMotivo, error, onCambiarMotivo, onConfirmar, onCancelar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()
  const listaRef = useRef<HTMLOListElement>(null)
  const [orden, setOrden] = useState<Referencia[]>(empate.equipos)
  const [motivo, setMotivo] = useState('')
  const [errorLocal, setErrorLocal] = useState<string | null>(null)
  const [anuncio, setAnuncio] = useState('')
  const errorCampo = errorLocal ?? errorMotivo

  useEffect(() => {
    dialogoRef.current?.querySelector<HTMLButtonElement>('button[data-accion]')?.focus()
  }, [dialogoRef])

  const mover = (indice: number, delta: number) => {
    const destino = indice + delta
    const nueva = [...orden]
    const [equipo] = nueva.splice(indice, 1)
    nueva.splice(destino, 0, equipo)
    setOrden(nueva)
    setAnuncio(`${equipo.nombre}, lugar ${empate.posicion + destino} de la tabla`)
    window.requestAnimationFrame(() => {
      const preferido = delta < 0 ? 'subir' : 'bajar'
      const otro = delta < 0 ? 'bajar' : 'subir'
      ;(
        listaRef.current?.querySelector<HTMLButtonElement>(
          `[data-equipo="${equipo.id}"][data-accion="${preferido}"]:not(:disabled)`,
        ) ??
        listaRef.current?.querySelector<HTMLButtonElement>(`[data-equipo="${equipo.id}"][data-accion="${otro}"]`)
      )?.focus()
    })
  }

  const enviar = (evento: FormEvent) => {
    evento.preventDefault()
    const texto = motivo.trim()

    if (texto.length < MINIMO_MOTIVO) {
      setErrorLocal(`Escribe el motivo con al menos ${MINIMO_MOTIVO} caracteres: queda en la auditoría.`)
      return
    }

    onConfirmar(
      orden.map((equipo) => equipo.id),
      texto,
    )
  }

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
      <form noValidate onSubmit={enviar} className="flex flex-col gap-5 p-6">
        <div className="flex flex-col gap-2">
          <h2 id={`${id}-titulo`} className="text-balance text-headline-md">
            Registrar sorteo del {empate.posicion}.º lugar
          </h2>
          <p id={`${id}-descripcion`} className="text-body-md text-text-muted">
            Estos equipos siguen empatados después de todos los criterios de desempate. Ordénalos como salieron del
            sorteo: el primero queda arriba. La tabla aplicará el orden en cuanto lo registres.
          </p>
        </div>

        <fieldset className="flex flex-col gap-2">
          <legend className="mb-2 text-label-md text-text-main">Resultado del sorteo</legend>
          <ol ref={listaRef} className="flex flex-col gap-2">
            {orden.map((equipo, indice) => (
              <li
                key={equipo.id}
                className="flex items-center gap-3 rounded-md border border-border bg-surface py-1.5 pr-1.5 pl-3"
              >
                <span
                  aria-hidden="true"
                  className="flex size-8 shrink-0 items-center justify-center rounded-sm bg-background font-mono text-mono-data text-text-main"
                >
                  {empate.posicion + indice}
                </span>
                <span className="min-w-0 flex-1 truncate text-label-md">{equipo.nombre}</span>
                <span className="sr-only">, lugar {empate.posicion + indice}</span>
                <button
                  type="button"
                  data-equipo={equipo.id}
                  data-accion="subir"
                  disabled={indice === 0 || procesando}
                  aria-label={`Subir a ${equipo.nombre}`}
                  onClick={() => mover(indice, -1)}
                  className="flex size-11 items-center justify-center rounded-md text-text-main transition-colors hover:bg-background disabled:opacity-30"
                >
                  <ArrowUp aria-hidden="true" className="size-4" />
                </button>
                <button
                  type="button"
                  data-equipo={equipo.id}
                  data-accion="bajar"
                  disabled={indice === orden.length - 1 || procesando}
                  aria-label={`Bajar a ${equipo.nombre}`}
                  onClick={() => mover(indice, 1)}
                  className="flex size-11 items-center justify-center rounded-md text-text-main transition-colors hover:bg-background disabled:opacity-30"
                >
                  <ArrowDown aria-hidden="true" className="size-4" />
                </button>
              </li>
            ))}
          </ol>
          <p aria-live="polite" className="sr-only">
            {anuncio}
          </p>
        </fieldset>

        <div className="flex flex-col gap-1.5">
          <label htmlFor={`${id}-motivo`} className="text-label-md text-text-main">
            Motivo <span aria-hidden="true">*</span>
          </label>
          <textarea
            id={`${id}-motivo`}
            value={motivo}
            required
            rows={4}
            maxLength={MAXIMO_MOTIVO}
            aria-invalid={Boolean(errorCampo)}
            aria-describedby={errorCampo ? `${id}-error ${id}-ayuda` : `${id}-ayuda`}
            disabled={procesando}
            onChange={(evento) => {
              setMotivo(evento.target.value)
              setErrorLocal(null)
              onCambiarMotivo()
            }}
            placeholder="Por ejemplo: sorteo con moneda ante los delegados de los dos clubes"
            className="min-h-11 rounded-md border border-border bg-surface px-3 py-2 text-body-md aria-invalid:border-error"
          />
          {errorCampo && (
            <p id={`${id}-error`} role="alert" className="text-body-sm text-error-strong">
              {errorCampo}
            </p>
          )}
          <p id={`${id}-ayuda`} className="flex justify-between gap-2 text-body-sm text-text-muted">
            <span>Cómo, cuándo y ante quién se hizo el sorteo. Queda en la auditoría.</span>
            <span className="shrink-0 font-mono tabular-nums">
              {motivo.length}/{MAXIMO_MOTIVO}
            </span>
          </p>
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
          <Button type="submit" icono={Dices} cargando={procesando}>
            Registrar sorteo
          </Button>
        </div>
      </form>
    </dialog>
  )
}
