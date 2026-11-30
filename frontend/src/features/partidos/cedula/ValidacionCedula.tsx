import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CheckCircle2, CircleAlert, Hourglass, Info, PencilLine, ShieldCheck, TimerOff, Undo2 } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { Insignia } from '@/components/ui/Insignia'
import { ModalMotivo } from '@/components/ui/ModalMotivo'
import { AlineacionesSoloLectura } from '@/features/partidos/cedula/AlineacionesSoloLectura'
import { clavesCedula, useAprobarCedula, useCedula, useDevolverCedula } from '@/features/partidos/cedula/api'
import { mensajeDeAccion, tratamientoDeError } from '@/features/partidos/cedula/errores'
import { LineaEventos } from '@/features/partidos/cedula/LineaEventos'
import { MarcadorValidacion } from '@/features/partidos/cedula/MarcadorValidacion'
import { ModalAprobarCedula } from '@/features/partidos/cedula/ModalAprobarCedula'
import { PanelIncidencias } from '@/features/partidos/cedula/PanelIncidencias'
import { PanelObservaciones } from '@/features/partidos/cedula/PanelObservaciones'
import { describirPlazo } from '@/features/partidos/cedula/plazo'
import type { Cedula } from '@/features/partidos/cedula/tipos'
import { useAccionesCedula } from '@/features/partidos/cedula/useAccionesCedula'
import { estadoCedula } from '@/features/partidos/etiquetas'
import { formatearFechaHora } from '@/features/temporadas/fechas'
import { ApiError } from '@/lib/api/ApiError'

type Props = {
  partidoId: string
}

/** Máximo de las observaciones de la devolución, igual que el backend (DEC-225, DEC-238). */
const MAXIMO_OBSERVACIONES = 1000

type Modal = 'APROBAR' | 'DEVOLVER' | null

/** Aviso del estado de la cédula fuera de la validación (DEC-236). */
function AvisoEstado({ cedula }: { cedula: Cedula }) {
  if (cedula.estado === 'EN_CAPTURA') {
    return (
      <Aviso icono={PencilLine}>
        La cédula todavía está en captura; podrás validarla cuando el capturista la envíe.
      </Aviso>
    )
  }

  if (cedula.estado === 'DEVUELTA') {
    return (
      <div className="flex flex-col gap-2 rounded-lg border border-error/30 bg-error/8 p-4">
        <p className="flex items-center gap-2 text-label-md text-error-strong">
          <Undo2 aria-hidden="true" className="size-4 shrink-0" />
          Devuelta al capturista con estas observaciones:
        </p>
        <p className="whitespace-pre-wrap break-words text-body-md text-text-main">{cedula.devueltaObservaciones}</p>
      </div>
    )
  }

  if (cedula.estado === 'APROBADA') {
    const fecha = cedula.aprobadaEn ? (
      <>
        {' '}el <span className="font-mono tabular-nums">{formatearFechaHora(cedula.aprobadaEn)}</span>
      </>
    ) : null

    return (
      <Aviso icono={ShieldCheck} tono="exito">
        {cedula.aprobadaPorComision ? (
          <>Aprobada por la Comisión de Arbitraje (venció el plazo del árbitro){fecha}.</>
        ) : (
          <>
            Aprobada por {cedula.aprobadaPor?.nombre ?? 'el árbitro central'}
            {fecha}.
          </>
        )}{' '}
        El resultado es oficial.
      </Aviso>
    )
  }

  return null
}

function Aviso({ icono: Icono, tono = 'neutro', children }: { icono: typeof Info; tono?: 'neutro' | 'exito'; children: ReactNode }) {
  return (
    <p
      className={[
        'flex items-start gap-2 rounded-lg border p-3 text-body-md text-text-main',
        tono === 'exito' ? 'border-success/30 bg-success/8' : 'border-border bg-background',
      ].join(' ')}
    >
      <Icono
        aria-hidden="true"
        className={`mt-0.5 size-4 shrink-0 ${tono === 'exito' ? 'text-success-strong' : 'text-text-muted'}`}
      />
      <span>{children}</span>
    </p>
  )
}

/**
 * Validación de la cédula por el árbitro central o la Comisión (F-27, UI-014, H-17.3, RF-048, RF-123 a
 * RF-125, VAL-021, DEC-234 a DEC-239). Móvil primero: encabezado con estado y plazo, marcador,
 * alineaciones, eventos, incidencias y observaciones del capturista en solo lectura, y la barra de
 * acciones fija abajo en el celular. Los botones salen de las `acciones` de la bandeja (DEC-235); los
 * errores se tratan por estado HTTP (DEC-239).
 */
export function ValidacionCedula({ partidoId }: Props) {
  const cliente = useQueryClient()
  const consulta = useCedula(partidoId)
  const cedula = consulta.data
  const { cargando, acciones } = useAccionesCedula(cedula)
  const aprobar = useAprobarCedula(partidoId)
  const devolver = useDevolverCedula(partidoId)
  const [modal, setModal] = useState<Modal>(null)
  const [errorCampo, setErrorCampo] = useState<string | null>(null)
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [alerta, setAlerta] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState<string | null>(null)

  const volver = (
    <Link
      to={`/app/partidos/${encodeURIComponent(partidoId)}`}
      className="inline-flex w-fit items-center gap-1.5 rounded-sm text-label-md text-primary underline-offset-4 hover:underline"
    >
      <ArrowLeft aria-hidden="true" className="size-4" />
      Detalle del partido
    </Link>
  )

  if (consulta.isPending) {
    return (
      <div className="flex flex-col gap-4">
        {volver}
        <EstadoCarga etiqueta="Cargando la cédula…" filas={6} columnas={3} />
      </div>
    )
  }

  // El 404 no distingue «no existe» de «no es tu partido» (VAL-024).
  if (consulta.isError || !cedula) {
    return (
      <div className="flex flex-col gap-4">
        {volver}
        <ErrorConsulta error={consulta.error} onReintentar={() => void consulta.refetch()} />
      </div>
    )
  }

  const estado = estadoCedula[cedula.estado]
  const pendiente = cedula.estado === 'PENDIENTE_VALIDACION'
  const plazo = pendiente && cedula.plazoVenceEn ? describirPlazo(cedula.plazoVenceEn) : null
  const { equipoLocal, equipoVisitante } = cedula.partido
  const porComision = !acciones.includes('APROBAR') && acciones.includes('APROBAR_VENCIDA')
  const conBarra = pendiente && !cargando && (acciones.includes('APROBAR') || acciones.includes('APROBAR_VENCIDA'))

  const abrir = (siguiente: Modal) => {
    setErrorCampo(null)
    setErrorModal(null)
    setAlerta(null)
    setMensaje(null)
    setModal(siguiente)
  }

  const cerrar = () => {
    setModal(null)
    setErrorCampo(null)
    setErrorModal(null)
  }

  // DEC-239: 400 al campo; 403/409 cierran, avisan y reconsultan; sin respuesta, reintentar.
  const alFallar = (error: unknown) => {
    const tratamiento = tratamientoDeError(error)
    if (tratamiento === 'CAMPO') {
      setErrorCampo(error instanceof ApiError ? error.problema.detail : null)
    } else if (tratamiento === 'ESTADO') {
      cerrar()
      setAlerta(mensajeDeAccion(error))
      void cliente.invalidateQueries({ queryKey: clavesCedula.dePartido(partidoId) })
      void cliente.invalidateQueries({ queryKey: clavesCedula.bandejas })
    } else {
      setErrorModal(mensajeDeAccion(error))
    }
  }

  const confirmarAprobacion = () => {
    setErrorModal(null)
    aprobar.mutate(cedula.id, {
      onSuccess: () => {
        cerrar()
        setMensaje('Cédula aprobada. El resultado ya es oficial.')
      },
      onError: alFallar,
    })
  }

  const confirmarDevolucion = (observaciones: string) => {
    setErrorCampo(null)
    setErrorModal(null)
    devolver.mutate(
      { cedulaId: cedula.id, observaciones },
      {
        onSuccess: () => {
          cerrar()
          setMensaje('Cédula devuelta al capturista.')
        },
        onError: alFallar,
      },
    )
  }

  const barra = conBarra && (
    <div
      className={[
        'fixed inset-x-0 bottom-0 z-30 flex gap-2 border-t border-border bg-surface px-4 pt-3',
        'pb-[max(0.75rem,env(safe-area-inset-bottom))]',
        'lg:static lg:z-auto lg:shrink-0 lg:border-0 lg:bg-transparent lg:p-0',
      ].join(' ')}
    >
      {acciones.includes('APROBAR') ? (
        <>
          {acciones.includes('DEVOLVER') && (
            <Button variante="secundario" icono={Undo2} className="flex-1 lg:flex-none" onClick={() => abrir('DEVOLVER')}>
              Devolver
            </Button>
          )}
          <Button icono={CheckCircle2} className="flex-1 lg:flex-none" onClick={() => abrir('APROBAR')}>
            Aprobar cédula
          </Button>
        </>
      ) : (
        <Button icono={CheckCircle2} className="flex-1 lg:flex-none" onClick={() => abrir('APROBAR')}>
          Aprobar por plazo vencido
        </Button>
      )}
    </div>
  )

  return (
    // La barra fija mide 69 px (12 + 44 + 12 de relleno y 1 de borde): debajo de lg se reserva 5 rem más la
    // zona segura, para que no tape el último panel.
    <div
      className={[
        'flex min-w-0 flex-col gap-4',
        conBarra ? 'pb-[calc(5rem+env(safe-area-inset-bottom))] lg:pb-0' : '',
      ].join(' ')}
    >
      {volver}

      <header className="flex flex-col gap-3 lg:flex-row lg:items-start lg:justify-between">
        <div className="min-w-0">
          <div className="flex flex-wrap items-center gap-2">
            <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Validación de la cédula</h1>
            {estado && <Insignia variante={estado.variante}>{estado.texto}</Insignia>}
            {plazo && cedula.plazoVenceEn && (
              <span title={formatearFechaHora(cedula.plazoVenceEn)}>
                <Insignia variante={plazo.vencido ? 'error' : 'advertencia'} icono={plazo.vencido ? TimerOff : Hourglass}>
                  {plazo.texto}
                </Insignia>
              </span>
            )}
          </div>
          <p className="mt-1 break-words text-body-lg text-text-main">
            {equipoLocal.nombre} <span className="text-text-muted">vs.</span> {equipoVisitante.nombre}
          </p>
        </div>
        {barra}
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

      <AvisoEstado cedula={cedula} />
      {pendiente && !cargando && !conBarra && (
        <Aviso icono={Info}>
          Solo el árbitro central designado puede validar esta cédula; si vence su plazo, la Comisión de Arbitraje
          puede aprobarla.
        </Aviso>
      )}

      <section aria-label="Marcador">
        <MarcadorValidacion
          equipoLocal={equipoLocal}
          equipoVisitante={equipoVisitante}
          inicio={cedula.partido.inicio}
          marcador={cedula.marcador}
        />
      </section>

      <AlineacionesSoloLectura cedula={cedula} />

      <LineaEventos cedula={cedula} editable={false} />

      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]">
        <PanelIncidencias cedula={cedula} editable={false} />
        <PanelObservaciones
          cedula={cedula}
          editable={false}
          titulo="Observaciones del capturista"
          detalle={
            (cedula.capturista?.nombre || cedula.enviadaEn) && (
              <p>
                {cedula.capturista?.nombre}
                {cedula.capturista?.nombre && cedula.enviadaEn && ' · '}
                {cedula.enviadaEn && (
                  <>
                    Enviada el <span className="font-mono tabular-nums">{formatearFechaHora(cedula.enviadaEn)}</span>
                  </>
                )}
              </p>
            )
          }
        />
      </div>

      {modal === 'APROBAR' && (
        <ModalAprobarCedula
          datos={{ equipoLocal, equipoVisitante, inicio: cedula.partido.inicio, marcador: cedula.marcador }}
          porComision={porComision}
          procesando={aprobar.isPending}
          error={errorModal}
          onConfirmar={confirmarAprobacion}
          onCancelar={cerrar}
        />
      )}
      <ModalMotivo
        abierto={modal === 'DEVOLVER'}
        titulo="Devolver la cédula"
        descripcion="Explica qué debe corregir. La cédula vuelve al capturista y recibirá un aviso; el plazo vuelve a empezar cuando la reenvíe."
        etiquetaCampo="Observaciones para el capturista"
        maximo={MAXIMO_OBSERVACIONES}
        varianteConfirmar="destructivo"
        etiquetaConfirmar="Devolver al capturista"
        procesando={devolver.isPending}
        error={errorCampo}
        onCambiar={() => setErrorCampo(null)}
        aviso={
          errorModal && (
            <p role="alert" className="rounded-md bg-error/8 p-3 text-body-md text-error-strong">
              {errorModal}
            </p>
          )
        }
        onConfirmar={confirmarDevolucion}
        onCancelar={cerrar}
      />
    </div>
  )
}
