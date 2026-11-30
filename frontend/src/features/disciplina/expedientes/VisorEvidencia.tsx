import { useEffect, useId, useRef, useState } from 'react'
import { ExternalLink, RotateCw, Timer, TriangleAlert, X } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { useDialogoModal } from '@/components/ui/useDialogoModal'
import { useEnlaceEvidencia } from '@/features/disciplina/expedientes/api'
import type { Evidencia } from '@/features/disciplina/expedientes/tipos'
import { esMimeImagen, tamanoLegible } from '@/features/registros/documentos/archivoDocumento'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import { ApiError } from '@/lib/api/ApiError'

type Props = {
  evidencia: Evidencia
  /** «Evidencia 2»: el backend no guarda el nombre original del archivo. */
  titulo: string
  /** «Fotografía» o «PDF». */
  tipo: string
  onCerrar: () => void
}

const ERROR_ENLACE = 'No se pudo abrir la evidencia. Revisa tu conexión e intenta de nuevo.'

/** «0:45». */
function cuentaRegresiva(milisegundos: number): string {
  const segundos = Math.ceil(milisegundos / 1000)

  return `${Math.floor(segundos / 60)}:${String(segundos % 60).padStart(2, '0')}`
}

/**
 * Visor seguro de una evidencia, como el de documentos de H-10.3 (DEC-113). Al abrirse pide
 * `GET /expedientes/{id}/evidencias/{evidenciaId}/enlace`, una URL prefirmada de 60 s que vive solo en
 * el estado de este modal y se descarta al cerrarlo: nunca va a la caché de consultas, al
 * almacenamiento del navegador ni a la consola (RNF-018). No se renueva sola, porque cada enlace se
 * audita como `CONSULTAR_EVIDENCIA`: al vencer queda a la vista lo ya cargado y se ofrece «Ver de nuevo».
 *
 * Refs: B-18.2, RF-059, RNF-018, DEC-113
 */
export function VisorEvidencia({ evidencia, titulo, tipo, onCerrar }: Props) {
  const dialogoRef = useDialogoModal()
  const id = useId()
  const enlace = useEnlaceEvidencia(evidencia.expedienteId)
  const [ahora, setAhora] = useState(() => Date.now())
  const [falloCarga, setFalloCarga] = useState(false)
  const pedido = useRef(false)

  const esImagen = esMimeImagen(evidencia.tipoMime)
  const { mutate: pedirEnlace } = enlace
  const datos = enlace.data
  const restante = datos ? Math.max(0, new Date(datos.expiraEn).getTime() - ahora) : 0
  const vencido = Boolean(datos) && restante === 0

  // Un solo enlace por apertura, aunque React monte dos veces el efecto en desarrollo.
  useEffect(() => {
    if (!pedido.current) {
      pedido.current = true
      pedirEnlace(evidencia.id)
    }
  }, [pedirEnlace, evidencia.id])

  // Cuenta regresiva desde `expiraEn`; se detiene al vencer.
  useEffect(() => {
    if (!datos || vencido) {
      return
    }
    const intervalo = window.setInterval(() => setAhora(Date.now()), 1000)

    return () => window.clearInterval(intervalo)
  }, [datos, vencido])

  const verDeNuevo = () => {
    setFalloCarga(false)
    setAhora(Date.now())
    pedirEnlace(evidencia.id)
  }

  const cerrar = () => {
    // La URL se descarta con el estado del modal (DEC-113).
    enlace.reset()
    onCerrar()
  }

  const errorEnlace =
    enlace.error instanceof ApiError ? enlace.error.problema.detail : enlace.error ? ERROR_ENLACE : null
  const reintentable =
    !(enlace.error instanceof ApiError) || enlace.error.problema.codigo === 'SERVICIO_NO_DISPONIBLE'

  const avisoVencido = (
    <div
      role="alert"
      className="flex flex-col items-start gap-3 rounded-md bg-warning/14 p-3 text-body-md text-warning-strong sm:flex-row sm:items-center sm:justify-between"
    >
      <span className="flex items-start gap-2">
        <Timer aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        El enlace venció. Por seguridad dura un minuto; pide otro para seguir viendo la evidencia.
      </span>
      <Button variante="secundario" icono={RotateCw} onClick={verDeNuevo} className="shrink-0">
        Ver de nuevo
      </Button>
    </div>
  )

  return (
    <dialog
      ref={dialogoRef}
      aria-labelledby={`${id}-titulo`}
      onCancel={(evento) => {
        evento.preventDefault()
        cerrar()
      }}
      className="m-auto max-h-[calc(100dvh-2rem)] w-[calc(100%-2rem)] max-w-3xl overflow-y-auto rounded-lg border border-border bg-surface p-0 text-text-main shadow-overlay backdrop:bg-surface-dark/50"
    >
      <div className="flex items-start justify-between gap-3 border-b border-border p-4 sm:p-5">
        <div className="flex min-w-0 flex-col gap-1.5">
          <h2 id={`${id}-titulo`} className="break-words text-headline-md">
            {titulo}
          </h2>
          <p className="flex flex-wrap items-center gap-x-3 gap-y-1 text-body-sm text-text-muted">
            <span>{tipo}</span>
            <span className="font-mono tabular-nums">{tamanoLegible(evidencia.tamanoBytes)}</span>
            <span>Cargada el {formatearFechaHora(evidencia.cargadoEn)}</span>
          </p>
        </div>
        <button
          type="button"
          aria-label="Cerrar"
          onClick={cerrar}
          className="grid size-11 shrink-0 place-items-center rounded-md text-text-muted transition-colors hover:bg-background hover:text-text-main"
        >
          <X aria-hidden="true" className="size-5" />
        </button>
      </div>

      <div className="flex flex-col gap-4 p-4 sm:p-5">
        {enlace.isPending && (
          <p role="status" className="grid min-h-48 place-items-center rounded-md bg-background text-body-md text-text-muted">
            Abriendo la evidencia…
          </p>
        )}

        {errorEnlace && (
          <div
            role="alert"
            className="flex flex-col items-start gap-3 rounded-md bg-error/8 p-3 text-body-md text-error-strong"
          >
            <span className="flex items-start gap-2">
              <TriangleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
              {errorEnlace}
            </span>
            {reintentable && (
              <Button variante="secundario" icono={RotateCw} onClick={verDeNuevo}>
                Reintentar
              </Button>
            )}
          </div>
        )}

        {datos && falloCarga && avisoVencido}

        {datos && !falloCarga && (
          <>
            <div className="overflow-hidden rounded-md border border-border bg-background">
              {esImagen ? (
                <img
                  src={datos.url}
                  alt={titulo}
                  referrerPolicy="no-referrer"
                  onError={() => setFalloCarga(true)}
                  className="mx-auto max-h-[60dvh] w-auto object-contain"
                />
              ) : (
                // El iframe no dispara onError ante un 403 de S3 (enlace vencido): la cuenta
                // regresiva es la protección. Chrome en Android no muestra PDF aquí; para eso está
                // «Abrir en otra pestaña».
                <iframe
                  src={datos.url}
                  title={titulo}
                  referrerPolicy="no-referrer"
                  className="h-[60dvh] w-full bg-surface"
                />
              )}
            </div>

            <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
              <span className="flex items-center gap-2 text-body-sm text-text-muted">
                <Timer aria-hidden="true" className="size-4" />
                {vencido ? (
                  'Enlace vencido'
                ) : (
                  <>
                    Enlace temporal: vence en{' '}
                    <span className="font-mono tabular-nums text-text-main">{cuentaRegresiva(restante)}</span>
                  </>
                )}
              </span>
              {vencido ? (
                <span aria-disabled="true" className={`${clasesBoton('secundario')} cursor-not-allowed opacity-50`}>
                  <ExternalLink aria-hidden="true" className="size-4 shrink-0" />
                  Abrir en otra pestaña
                </span>
              ) : (
                <a
                  href={datos.url}
                  target="_blank"
                  rel="noopener noreferrer"
                  referrerPolicy="no-referrer"
                  className={clasesBoton('secundario')}
                >
                  <ExternalLink aria-hidden="true" className="size-4 shrink-0" />
                  Abrir en otra pestaña
                </a>
              )}
            </div>

            {vencido && avisoVencido}
          </>
        )}
      </div>
    </dialog>
  )
}
