import { useEffect, useState, type KeyboardEvent } from 'react'
import { useSearchParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { CheckCircle2, CircleAlert, ClipboardCheck, ShieldAlert, TimerOff } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { clavesCedula, useAprobarCedula, useBandejaCedulas } from '@/features/partidos/cedula/api'
import { mensajeDeAccion, tratamientoDeError } from '@/features/partidos/cedula/errores'
import { FilaBandejaCedula } from '@/features/partidos/cedula/FilaBandejaCedula'
import { ModalAprobarCedula } from '@/features/partidos/cedula/ModalAprobarCedula'
import type { CedulaBandeja } from '@/features/partidos/cedula/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/** Cédulas por página de la pestaña activa (DEC-240). */
const TAMANO_PAGINA = 20
const formatoEntero = new Intl.NumberFormat('es-MX')

const pestanas = [
  { vencido: true, texto: 'Plazo vencido', vacia: 'No hay cédulas con el plazo vencido' },
  { vencido: false, texto: 'En plazo', vacia: 'No hay cédulas pendientes en plazo' },
] as const

const CLASE_ENCABEZADO = 'px-4 py-3 text-left text-label-sm uppercase tracking-wide text-text-muted'

/**
 * Página de la ruta `/app/cedulas` (F-28, H-17.3, DEC-234). Exige consultar cédulas; el backend decide
 * el alcance: la Comisión ve las de la liga y el árbitro, las suyas (VAL-024).
 */
export function PantallaBandejaCedulas() {
  return (
    <ConPermiso permiso="partidos.cedula:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <BandejaCedulas />
    </ConPermiso>
  )
}

/**
 * Bandeja de cédulas por validar (F-28, UI-014, RF-124, DEC-237, DEC-239, DEC-240): pestañas «Plazo
 * vencido» y «En plazo» sincronizadas con `?plazoVencido=`, en el orden del backend (la más atrasada
 * primero, DEC-222). La Comisión aprueba las vencidas con el mismo modal de F-27; el árbitro va a F-27
 * para validar.
 */
function BandejaCedulas() {
  const cliente = useQueryClient()
  const { yo } = useSesionActual()
  const [parametros, setParametros] = useSearchParams()
  const valor = parametros.get('plazoVencido')
  // [PROPUESTA] DEC-240: sin parámetro, la Comisión empieza por las vencidas y el árbitro por las suyas en plazo.
  const vencido =
    valor === 'true' ? true : valor === 'false' ? false : tienePermiso(yo.permisos, 'partidos.cedula:APROBAR_VENCIDA')
  const [pagina, setPagina] = useState(0)
  const activa = useBandejaCedulas({ estado: 'PENDIENTE_VALIDACION', plazoVencido: vencido, pagina, tamano: TAMANO_PAGINA })
  const otra = useBandejaCedulas({ estado: 'PENDIENTE_VALIDACION', plazoVencido: !vencido, tamano: 1 })
  const [aprobando, setAprobando] = useState<CedulaBandeja | null>(null)
  const aprobar = useAprobarCedula(aprobando?.partido.id ?? '')
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [alerta, setAlerta] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)
  const datos = activa.data
  const filas = datos?.contenido ?? []
  const pestanaActiva = pestanas.find((pestana) => pestana.vencido === vencido) ?? pestanas[0]

  // Al aprobar la última fila de una página, esa página queda vacía: se vuelve a la última con filas.
  useEffect(() => {
    if (datos && datos.contenido.length === 0 && pagina > 0) {
      setPagina(Math.max(0, datos.totalPaginas - 1))
    }
  }, [datos, pagina])

  const total = (deVencidas: boolean) => (deVencidas === vencido ? activa.data : otra.data)?.totalElementos

  const cambiarPestana = (siguiente: boolean) => {
    setParametros(
      (actuales) => {
        const nuevos = new URLSearchParams(actuales)
        nuevos.set('plazoVencido', String(siguiente))
        return nuevos
      },
      { replace: true },
    )
    setPagina(0)
    setMensaje(null)
    setAlerta(null)
  }

  const navegarPestanas = (evento: KeyboardEvent<HTMLDivElement>) => {
    if (evento.key !== 'ArrowLeft' && evento.key !== 'ArrowRight') {
      return
    }
    evento.preventDefault()
    const siguiente = !vencido
    cambiarPestana(siguiente)
    document.getElementById(`pestana-cedulas-${siguiente}`)?.focus()
  }

  const cerrar = () => {
    setAprobando(null)
    setErrorModal(null)
  }

  const confirmar = () => {
    if (!aprobando) {
      return
    }
    setErrorModal(null)
    aprobar.mutate(aprobando.id, {
      onSuccess: () => {
        cerrar()
        setMensaje('Cédula aprobada. El resultado ya es oficial.')
      },
      onError: (error) => {
        // DEC-239: 403/409 cierran, avisan y reconsultan; sin respuesta, el modal deja reintentar.
        if (tratamientoDeError(error) === 'REINTENTAR') {
          setErrorModal(mensajeDeAccion(error))
          return
        }
        cerrar()
        setAlerta(mensajeDeAccion(error))
        void cliente.invalidateQueries({ queryKey: clavesCedula.bandejas })
      },
    })
  }

  return (
    <div className="flex min-w-0 flex-col gap-6">
      <header className="flex flex-col gap-2">
        <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Cédulas por validar</h1>
        <p className="max-w-3xl text-body-md text-text-muted">
          Cédulas enviadas a validación con el plazo del árbitro. Cuando el plazo vence, la Comisión de Arbitraje
          puede aprobarlas.
        </p>
        <p className="flex items-center gap-2 text-body-sm text-text-muted">
          <ShieldAlert aria-hidden="true" className="size-4 shrink-0" />
          Quien capturó una cédula no puede aprobarla.
        </p>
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

      <section aria-label="Bandeja de cédulas" className="flex flex-col gap-4">
        <div
          role="tablist"
          aria-label="Filtrar por plazo"
          onKeyDown={navegarPestanas}
          className="flex w-fit max-w-full gap-1 rounded-md bg-border/50 p-1"
        >
          {pestanas.map((pestana) => {
            const seleccionada = pestana.vencido === vencido
            const cuenta = total(pestana.vencido)

            return (
              <button
                key={String(pestana.vencido)}
                type="button"
                role="tab"
                id={`pestana-cedulas-${pestana.vencido}`}
                aria-selected={seleccionada}
                aria-controls="panel-cedulas"
                tabIndex={seleccionada ? 0 : -1}
                onClick={() => cambiarPestana(pestana.vencido)}
                className={[
                  'inline-flex min-h-11 items-center gap-2 rounded-md px-4 text-label-md transition-colors',
                  seleccionada ? 'bg-surface text-text-main shadow-sm' : 'text-text-muted hover:text-text-main',
                ].join(' ')}
              >
                {pestana.vencido && <TimerOff aria-hidden="true" className="size-4 shrink-0" />}
                {pestana.texto}
                {cuenta !== undefined && (
                  <span
                    className={[
                      'rounded-[6px] px-1.5 font-mono text-body-sm tabular-nums',
                      pestana.vencido && cuenta > 0 ? 'bg-error-strong text-on-primary' : 'bg-border text-text-main',
                    ].join(' ')}
                  >
                    {formatoEntero.format(cuenta)}
                  </span>
                )}
              </button>
            )
          })}
        </div>

        <div
          role="tabpanel"
          id="panel-cedulas"
          aria-labelledby={`pestana-cedulas-${vencido}`}
          className="flex flex-col gap-3"
        >
          {activa.isPending ? (
            <EstadoCarga etiqueta="Cargando cédulas…" filas={4} columnas={5} />
          ) : activa.isError ? (
            <ErrorConsulta error={activa.error} onReintentar={() => void activa.refetch()} />
          ) : filas.length === 0 ? (
            <EstadoVacio icono={ClipboardCheck} titulo={pestanaActiva.vacia} />
          ) : (
            <>
              <div className="overflow-hidden rounded-lg border border-border bg-surface">
                <table className="block w-full lg:table">
                  <caption className="sr-only">
                    Cédulas pendientes de validación: {pestanaActiva.texto.toLowerCase()}
                  </caption>
                  <thead className="hidden border-b border-border bg-background lg:table-header-group">
                    <tr>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Partido
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Inicio
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Marcador
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Capturista
                      </th>
                      <th scope="col" className={CLASE_ENCABEZADO}>
                        Plazo
                      </th>
                      <th scope="col" className={`${CLASE_ENCABEZADO} text-right`}>
                        Acciones
                      </th>
                    </tr>
                  </thead>
                  <tbody className="block lg:table-row-group">
                    {filas.map((fila) => (
                      <FilaBandejaCedula key={fila.id} fila={fila} onAprobar={(elegida) => {
                        setMensaje(null)
                        setAlerta(null)
                        setErrorModal(null)
                        setAprobando(elegida)
                      }} />
                    ))}
                  </tbody>
                </table>
              </div>
              {(datos?.totalPaginas ?? 0) > 1 && (
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <span className="order-first w-full text-center text-body-sm text-text-muted sm:order-none sm:w-auto">
                    Página {pagina + 1} de {datos?.totalPaginas}
                  </span>
                  <Button variante="secundario" disabled={pagina === 0} onClick={() => setPagina((actual) => actual - 1)}>
                    Anterior
                  </Button>
                  <Button
                    variante="secundario"
                    disabled={pagina + 1 >= (datos?.totalPaginas ?? 1)}
                    onClick={() => setPagina((actual) => actual + 1)}
                  >
                    Siguiente
                  </Button>
                </div>
              )}
            </>
          )}
        </div>
      </section>

      {aprobando && (
        <ModalAprobarCedula
          datos={{
            equipoLocal: aprobando.partido.equipoLocal,
            equipoVisitante: aprobando.partido.equipoVisitante,
            inicio: aprobando.partido.inicio,
            marcador: aprobando.marcador,
          }}
          porComision
          procesando={aprobar.isPending}
          error={errorModal}
          onConfirmar={confirmar}
          onCancelar={cerrar}
        />
      )}
    </div>
  )
}
