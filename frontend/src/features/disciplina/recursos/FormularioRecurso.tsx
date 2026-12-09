import { useId, useState, type FormEvent } from 'react'
import { Send } from 'lucide-react'
import { AlertaBloqueo } from '@/components/ui/AlertaBloqueo'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { nombrePartido } from '@/features/disciplina/expedientes/etiquetas'
import type { ExpedienteResumen } from '@/features/disciplina/expedientes/tipos'
import { useInterponerRecurso, usePlazoRecurso } from '@/features/disciplina/recursos/api'
import { textoDia } from '@/features/disciplina/recursos/etiquetas'
import { PanelPlazo } from '@/features/disciplina/recursos/PanelPlazo'
import type { Recurso } from '@/features/disciplina/recursos/tipos'
import { ApiError } from '@/lib/api/ApiError'

/** Límites del contrato (§6.9): argumentos de 10 a 2000 caracteres tras recortar. */
export const MINIMO_ARGUMENTOS = 10
export const MAXIMO_ARGUMENTOS = 2000

type Props = {
  /** Expedientes `RESUELTO` del ámbito: los únicos que admiten recurso. */
  expedientes: ExpedienteResumen[]
  onInterpuesto: (recurso: Recurso) => void
}

/** «EXP-2035-0001 · Halcones vs. Toros» o solo el folio en un expediente manual. */
function textoExpediente(expediente: ExpedienteResumen): string {
  return expediente.partido ? `${expediente.folio} · ${nombrePartido(expediente.partido)}` : expediente.folio
}

/**
 * Interponer un recurso (UI-017, RF-067): el club elige el expediente resuelto, ve el plazo restante y
 * escribe sus argumentos. Fuera de plazo no se muestra el formulario y se explica por qué; si el backend
 * responde `409 RF-067` (el plazo venció mientras escribía), se muestra su explicación.
 *
 * Refs: B-21.2, RF-067, UI-017, PEN-041
 */
export function FormularioRecurso({ expedientes, onInterpuesto }: Props) {
  const id = useId()
  const [expedienteId, setExpedienteId] = useState('')
  const [clubId, setClubId] = useState('')
  const [argumentos, setArgumentos] = useState('')
  const [mostrarErrores, setMostrarErrores] = useState(false)
  const plazo = usePlazoRecurso(expedienteId)
  const interponer = useInterponerRecurso()

  const datos = plazo.data
  const clubes = datos?.clubes ?? []
  const variosClubes = clubes.length > 1
  const longitud = argumentos.trim().length
  const errorBackend = interponer.error instanceof ApiError ? interponer.error : null
  const errorArgumentos =
    mostrarErrores && longitud < MINIMO_ARGUMENTOS
      ? `Escribe los argumentos del recurso; al menos ${MINIMO_ARGUMENTOS} caracteres.`
      : errorBackend?.mensajeDe('motivo')
  const errorClub =
    mostrarErrores && variosClubes && !clubId ? 'Elige el club que interpone el recurso.' : errorBackend?.mensajeDe('clubId')
  const errorGeneral =
    interponer.error && !errorBackend?.errores.length
      ? (errorBackend?.message ?? 'No se pudo interponer el recurso. Revisa tu conexión e intenta de nuevo.')
      : null

  const elegirExpediente = (nuevo: string) => {
    setExpedienteId(nuevo)
    setClubId('')
    setMostrarErrores(false)
    interponer.reset()
  }

  const enviar = (evento: FormEvent<HTMLFormElement>) => {
    evento.preventDefault()
    if (!datos || longitud < MINIMO_ARGUMENTOS || (variosClubes && !clubId)) {
      setMostrarErrores(true)
      return
    }
    interponer.mutate(
      {
        expedienteId,
        peticion: { motivo: argumentos.trim(), ...(variosClubes ? { clubId } : {}) },
      },
      {
        onSuccess: (recurso) => {
          setExpedienteId('')
          setClubId('')
          setArgumentos('')
          setMostrarErrores(false)
          onInterpuesto(recurso)
        },
        onError: (error) => {
          if (error instanceof ApiError && error.codigo === 'RF-067') {
            void plazo.refetch()
          }
        },
      },
    )
  }

  return (
    <form onSubmit={enviar} noValidate className="flex flex-col gap-4">
      <CampoSeleccion
        id={`${id}-expediente`}
        etiqueta="Expediente resuelto"
        ayuda={
          expedientes.length === 0
            ? 'No tienes expedientes resueltos que admitan recurso.'
            : 'Solo se impugna la resolución de primera instancia más reciente.'
        }
        value={expedienteId}
        disabled={expedientes.length === 0}
        onChange={(evento) => elegirExpediente(evento.target.value)}
      >
        <option value="">Elige un expediente</option>
        {expedientes.map((expediente) => (
          <option key={expediente.id} value={expediente.id}>
            {textoExpediente(expediente)}
          </option>
        ))}
      </CampoSeleccion>

      {expedienteId &&
        (plazo.isPending ? (
          <p role="status" className="text-body-md text-text-muted">
            Consultando el plazo…
          </p>
        ) : plazo.isError ? (
          <ErrorConsulta error={plazo.error} onReintentar={() => void plazo.refetch()} />
        ) : datos?.vencido ? (
          <AlertaBloqueo
            causa="El plazo para interponer el recurso ya venció"
            conflicto={`Se admitía hasta el ${textoDia(datos.plazo.fechaLimite)}.`}
            accion="La resolución queda firme. Si crees que hay un error en las fechas, comunícate con la Liga."
            codigo="RF-067"
          />
        ) : datos ? (
          <>
            <PanelPlazo plazo={datos} />

            {variosClubes && (
              <CampoSeleccion
                id={`${id}-club`}
                etiqueta="Club que interpone"
                required
                value={clubId}
                error={errorClub}
                onChange={(evento) => setClubId(evento.target.value)}
              >
                <option value="">Elige el club</option>
                {clubes.map((club) => (
                  <option key={club.id} value={club.id}>
                    {club.nombre}
                  </option>
                ))}
              </CampoSeleccion>
            )}

            <div className="flex flex-col gap-1.5">
              <label htmlFor={`${id}-argumentos`} className="text-label-md text-text-main">
                Argumentos del recurso
                <span aria-hidden="true" className="ml-0.5 text-error">
                  *
                </span>
              </label>
              <textarea
                id={`${id}-argumentos`}
                value={argumentos}
                required
                rows={6}
                maxLength={MAXIMO_ARGUMENTOS}
                aria-invalid={errorArgumentos ? true : undefined}
                aria-describedby={`${id}-argumentos-ayuda${errorArgumentos ? ` ${id}-argumentos-error` : ''}`}
                onChange={(evento) => {
                  setArgumentos(evento.target.value)
                  if (interponer.error) {
                    interponer.reset()
                  }
                }}
                className="min-h-11 rounded-md border border-border bg-surface px-3 py-2 text-body-md text-text-main aria-invalid:border-error"
              />
              <p id={`${id}-argumentos-ayuda`} className="flex justify-between gap-2 text-body-sm text-text-muted">
                <span>Explica qué parte de la resolución impugnas y por qué. La Presidencia resuelve en segunda instancia.</span>
                <span className="shrink-0 font-mono tabular-nums">
                  {longitud}/{MAXIMO_ARGUMENTOS}
                </span>
              </p>
              {errorArgumentos && (
                <p id={`${id}-argumentos-error`} role="alert" className="text-body-sm text-error-strong">
                  {errorArgumentos}
                </p>
              )}
            </div>

            {errorGeneral && (
              <p role="alert" className="text-body-md text-error-strong">
                {errorGeneral}
              </p>
            )}

            <div className="flex justify-end">
              <Button type="submit" icono={Send} cargando={interponer.isPending}>
                Interponer recurso
              </Button>
            </div>
          </>
        ) : null)}
    </form>
  )
}
