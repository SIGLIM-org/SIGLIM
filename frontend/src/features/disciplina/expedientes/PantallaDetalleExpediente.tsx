import { useState } from 'react'
import { Link, useLocation, useParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2, CircleAlert, FileSearch, Gavel } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { Insignia } from '@/components/ui/Insignia'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { clavesExpedientes, useExpediente, useIniciarRevision } from '@/features/disciplina/expedientes/api'
import { estadoExpediente, origenExpediente } from '@/features/disciplina/expedientes/etiquetas'
import { HistorialResoluciones } from '@/features/disciplina/expedientes/HistorialResoluciones'
import { ResumenIncidencia } from '@/features/disciplina/expedientes/ResumenIncidencia'
import { SeccionEvidencias } from '@/features/disciplina/expedientes/SeccionEvidencias'
import type { Expediente } from '@/features/disciplina/expedientes/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import { ApiError } from '@/lib/api/ApiError'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

const RUTA_BANDEJA = '/app/disciplina/expedientes'

/** Estado de navegación con el que F-31 regresa después de emitir la resolución. */
export type EstadoNavegacionExpediente = { mensaje?: string } | null

/**
 * Página de la ruta `/app/disciplina/expedientes/:expedienteId` (F-30, «Expediente en estudio», H-27.3).
 * Exige consultar expedientes; fuera de ámbito el backend responde `404` (VAL-024).
 */
export function PantallaDetalleExpediente() {
  return (
    <ConPermiso permiso="disciplina.expediente:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <DetalleExpediente />
    </ConPermiso>
  )
}

function VolverABandeja() {
  return (
    <Link
      to={RUTA_BANDEJA}
      className="inline-flex min-h-11 w-fit items-center gap-1.5 rounded-md text-label-md text-text-muted hover:text-text-main"
    >
      <ArrowLeft aria-hidden="true" className="size-4 shrink-0" />
      Expedientes
    </Link>
  )
}

function DetalleExpediente() {
  const { expedienteId = '' } = useParams()
  const consulta = useExpediente(expedienteId)

  if (consulta.isPending) {
    return (
      <div className="flex flex-col gap-6">
        <VolverABandeja />
        <EstadoCarga etiqueta="Cargando expediente…" filas={4} columnas={2} />
      </div>
    )
  }
  if (consulta.isError) {
    return (
      <div className="flex flex-col gap-6">
        <VolverABandeja />
        <ErrorConsulta
          error={consulta.error}
          onReintentar={() => void consulta.refetch()}
          accion={
            <Link to={RUTA_BANDEJA} className={clasesBoton('secundario')}>
              Volver a expedientes
            </Link>
          }
        />
      </div>
    )
  }
  return <ContenidoExpediente expediente={consulta.data} />
}

/**
 * Expediente con su origen, involucrados, resoluciones y evidencias (B-18.2), y la acción que su estado y la sesión permiten
 * (RF-062): «Iniciar revisión» en un expediente abierto, «Resolver» en uno en revisión (va a F-31).
 */
function ContenidoExpediente({ expediente }: { expediente: Expediente }) {
  const cliente = useQueryClient()
  const { state } = useLocation() as { state: EstadoNavegacionExpediente }
  const iniciar = useIniciarRevision(expediente.id)
  const [mensaje, setMensaje] = useState<string | null>(state?.mensaje ?? null)
  const [alerta, setAlerta] = useState<string | null>(null)
  const estado = estadoExpediente[expediente.estado]
  const puedeIniciar = expediente.acciones.includes('INICIAR_REVISION')
  const puedeResolver = expediente.acciones.includes('RESOLVER')

  const iniciarRevision = () => {
    setMensaje(null)
    setAlerta(null)
    iniciar.mutate(undefined, {
      onSuccess: () => setMensaje('Revisión iniciada. Ya puedes resolver el expediente.'),
      onError: (error) => {
        setAlerta(
          error instanceof ApiError
            ? error.problema.detail
            : 'No se pudo iniciar la revisión. Revisa tu conexión e intenta de nuevo.',
        )
        // Otro integrante pudo moverlo antes (409 RF-062): se muestra su estado actual.
        void cliente.invalidateQueries({ queryKey: clavesExpedientes.detalle(expediente.id) })
      },
    })
  }

  return (
    <div className="flex min-w-0 flex-col gap-6">
      <VolverABandeja />

      <header className="flex flex-col gap-3 lg:flex-row lg:items-end lg:justify-between">
        <div className="flex min-w-0 flex-col gap-2">
          <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">
            Expediente <span className="whitespace-nowrap font-mono tabular-nums">{expediente.folio}</span>
          </h1>
          <div className="flex flex-wrap items-center gap-x-3 gap-y-2 text-body-md text-text-muted">
            <Insignia variante={estado.variante} icono={estado.icono}>
              {estado.texto}
            </Insignia>
            <span>Origen: {origenExpediente[expediente.origen]}</span>
            <span>
              Abierto el <span className="font-mono tabular-nums">{formatearFechaHora(expediente.abiertoEn)}</span>
            </span>
            {expediente.temporada.nombre && <span>{expediente.temporada.nombre}</span>}
          </div>
        </div>

        <ConPermiso permiso="disciplina.expediente:RESOLVER">
          {puedeIniciar && (
            <Button icono={FileSearch} cargando={iniciar.isPending} onClick={iniciarRevision} className="w-full lg:w-auto">
              Iniciar revisión
            </Button>
          )}
          {puedeResolver && (
            <Link
              to={`${RUTA_BANDEJA}/${encodeURIComponent(expediente.id)}/resolucion`}
              className={`${clasesBoton('primario')} w-full lg:w-auto`}
            >
              <Gavel aria-hidden="true" className="size-4 shrink-0" />
              Resolver expediente
            </Link>
          )}
        </ConPermiso>
      </header>

      {mensaje && (
        <p role="status" className="flex items-center gap-2 text-body-md text-success-strong">
          <CheckCircle2 aria-hidden="true" className="size-4 shrink-0" />
          {mensaje}
        </p>
      )}
      {alerta && (
        <p role="alert" className="flex items-start gap-2 rounded-lg border border-error/30 bg-error/8 p-3 text-body-md text-error-strong">
          <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {alerta}
        </p>
      )}
      {puedeIniciar && (
        <p className="max-w-3xl text-body-md text-text-muted">
          Al iniciar la revisión, el expediente pasa a «En revisión» y la Comisión puede resolverlo.
        </p>
      )}

      <div className="grid gap-6 lg:grid-cols-[minmax(0,5fr)_minmax(0,7fr)] lg:items-start">
        <ResumenIncidencia expediente={expediente} />
        {expediente.resoluciones.length > 0 ? (
          <HistorialResoluciones resoluciones={expediente.resoluciones} />
        ) : (
          <section aria-labelledby="titulo-sin-resolucion" className="flex flex-col gap-2 rounded-lg border border-dashed border-border p-5">
            <h2 id="titulo-sin-resolucion" className="text-headline-sm text-text-main">
              Sin resolución
            </h2>
            <p className="text-body-md text-text-muted">
              {expediente.estado === 'ABIERTO'
                ? 'Primero se inicia la revisión; después la Comisión lo resuelve con un artículo del reglamento.'
                : 'La Comisión lo resuelve con un artículo del reglamento, sus fundamentos y la sanción.'}
            </p>
          </section>
        )}
      </div>

      <SeccionEvidencias expediente={expediente} />
    </div>
  )
}
