import { useState } from 'react'
import { useQueryClient } from '@tanstack/react-query'
import { CheckCircle2, CircleAlert, Eye, FileText, Image as IconoImagen, Plus } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { clavesExpedientes, useCargarEvidencia, useEvidencias } from '@/features/disciplina/expedientes/api'
import { accionErrorEvidencia } from '@/features/disciplina/expedientes/erroresEvidencia'
import type { EstadoExpediente, Evidencia, Expediente } from '@/features/disciplina/expedientes/tipos'
import { VisorEvidencia } from '@/features/disciplina/expedientes/VisorEvidencia'
import { CargaDocumento } from '@/features/registros/documentos/CargaDocumento'
import { esMimeImagen, tamanoLegible } from '@/features/registros/documentos/archivoDocumento'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'
import { formatearFechaHora } from '@/features/temporadas/fechas'

/**
 * [PROPUESTA] Estados en los que el expediente admite evidencias, los mismos que valida el backend
 * (B-18.1): mientras se investiga, se revisa o se atiende un recurso.
 */
const ADMITEN_EVIDENCIAS: readonly EstadoExpediente[] = ['ABIERTO', 'EN_REVISION', 'EN_RECURSO']

const tipoEvidencia = (evidencia: Evidencia) => (esMimeImagen(evidencia.tipoMime) ? 'Fotografía' : 'PDF')

/**
 * Evidencias del expediente en F-30 (B-18.2, RF-059): lista con visor seguro y, con
 * `disciplina.expediente:RESOLVER` y el expediente abierto, en revisión o en recurso, la carga con
 * vista previa de H-10.3 (DEC-112, DEC-113). El backend no guarda el nombre original del archivo, así
 * que cada evidencia se nombra por su orden de carga («Evidencia 1» es la más antigua).
 *
 * Refs: B-18.2, RF-059, RF-003, RNF-018, DEC-112, DEC-113
 */
export function SeccionEvidencias({ expediente }: { expediente: Expediente }) {
  const cliente = useQueryClient()
  const { yo } = useSesionActual()
  const consulta = useEvidencias(expediente.id)
  const cargar = useCargarEvidencia(expediente.id)
  const [cargando, setCargando] = useState(false)
  const [errorArchivo, setErrorArchivo] = useState<string | undefined>()
  const [alerta, setAlerta] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const [soloLectura, setSoloLectura] = useState(false)
  const [abierta, setAbierta] = useState<{ evidencia: Evidencia; numero: number } | null>(null)

  const puedeResolver = tienePermiso(yo.permisos, 'disciplina.expediente:RESOLVER')
  const admite = ADMITEN_EVIDENCIAS.includes(expediente.estado) && !soloLectura
  const puedeCargar = puedeResolver && admite
  const evidencias = consulta.data ?? []

  const abrirCarga = () => {
    setMensaje(null)
    setAlerta(null)
    setErrorArchivo(undefined)
    setCargando(true)
  }

  const subir = (archivo: File) => {
    setAlerta(null)
    setErrorArchivo(undefined)
    cargar.mutate(archivo, {
      onSuccess: () => {
        setCargando(false)
        setMensaje('Evidencia agregada al expediente.')
      },
      onError: (error) => {
        const accion = accionErrorEvidencia(error)
        if (accion.lugar === 'archivo') {
          setErrorArchivo(accion.mensaje)
          return
        }
        setAlerta(accion.mensaje)
        if (accion.soloLectura) {
          setCargando(false)
          setSoloLectura(true)
          // El expediente cambió de estado mientras tanto: se muestra el vigente.
          void cliente.invalidateQueries({ queryKey: clavesExpedientes.detalle(expediente.id) })
        }
      },
    })
  }

  return (
    <section aria-labelledby="titulo-evidencias" className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4 sm:p-5">
      <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
        <div className="flex flex-col gap-1">
          <h2 id="titulo-evidencias" className="flex items-baseline gap-2 text-headline-md text-text-main">
            Evidencias
            {consulta.isSuccess && evidencias.length > 0 && (
              <span className="font-mono text-mono-data tabular-nums text-text-muted">{evidencias.length}</span>
            )}
          </h2>
          <p className="max-w-prose text-body-md text-text-muted">
            Fotografías o documentos que respaldan los hechos. Solo los consulta la liga.
          </p>
        </div>
        {puedeCargar && !cargando && (
          <Button variante="secundario" icono={Plus} onClick={abrirCarga} className="w-full shrink-0 sm:w-auto">
            Agregar evidencia
          </Button>
        )}
      </div>

      {mensaje && (
        <p role="status" className="flex items-center gap-2 text-body-md text-success-strong">
          <CheckCircle2 aria-hidden="true" className="size-4 shrink-0" />
          {mensaje}
        </p>
      )}
      {alerta && (
        <p role="alert" className="flex items-start gap-2 rounded-md bg-error/8 p-3 text-body-md text-error-strong">
          <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {alerta}
        </p>
      )}

      {puedeCargar && cargando && (
        <CargaDocumento
          nombre="evidencia"
          modo="cargar"
          enviando={cargar.isPending}
          errorServidor={errorArchivo}
          onSubir={subir}
          onCancelar={() => {
            setCargando(false)
            setErrorArchivo(undefined)
          }}
          onElegir={() => setErrorArchivo(undefined)}
        />
      )}

      {consulta.isPending ? (
        <EstadoCarga etiqueta="Cargando evidencias…" filas={2} columnas={1} />
      ) : consulta.isError ? (
        <ErrorConsulta error={consulta.error} onReintentar={() => void consulta.refetch()} />
      ) : evidencias.length === 0 ? (
        <p className="rounded-md bg-background p-4 text-body-md text-text-muted">
          {puedeCargar
            ? 'Aún no hay evidencias. Agrega fotografías o documentos en PDF que respalden los hechos.'
            : 'Este expediente no tiene evidencias.'}
        </p>
      ) : (
        <ul className="-mx-4 flex flex-col divide-y divide-border border-y border-border sm:-mx-5">
          {evidencias.map((evidencia, indice) => {
            const numero = indice + 1
            const Icono = esMimeImagen(evidencia.tipoMime) ? IconoImagen : FileText

            return (
              <li key={evidencia.id} className="flex flex-col gap-3 px-4 py-3 sm:flex-row sm:items-center sm:justify-between sm:px-5">
                <div className="flex min-w-0 items-start gap-3">
                  <Icono aria-hidden="true" className="mt-0.5 size-5 shrink-0 text-primary" />
                  <div className="flex min-w-0 flex-col gap-0.5">
                    <span className="text-body-md font-medium text-text-main">Evidencia {numero}</span>
                    <span className="flex flex-wrap gap-x-3 gap-y-0.5 text-body-sm text-text-muted">
                      <span>{tipoEvidencia(evidencia)}</span>
                      <span className="font-mono tabular-nums">{tamanoLegible(evidencia.tamanoBytes)}</span>
                      <span className="font-mono tabular-nums">{formatearFechaHora(evidencia.cargadoEn)}</span>
                      {evidencia.cargadoPor.nombre && <span className="break-words">Cargada por {evidencia.cargadoPor.nombre}</span>}
                    </span>
                  </div>
                </div>
                <Button
                  variante="secundario"
                  icono={Eye}
                  aria-label={`Ver evidencia ${numero}`}
                  onClick={() => setAbierta({ evidencia, numero })}
                  className="w-full shrink-0 sm:w-auto"
                >
                  Ver
                </Button>
              </li>
            )
          })}
        </ul>
      )}

      {puedeResolver && !admite && (
        <p className="text-body-sm text-text-muted">
          Solo se agregan evidencias mientras el expediente está abierto, en revisión o en recurso.
        </p>
      )}

      {abierta && (
        <VisorEvidencia
          evidencia={abierta.evidencia}
          titulo={`Evidencia ${abierta.numero}`}
          tipo={tipoEvidencia(abierta.evidencia)}
          onCerrar={() => setAbierta(null)}
        />
      )}
    </section>
  )
}
