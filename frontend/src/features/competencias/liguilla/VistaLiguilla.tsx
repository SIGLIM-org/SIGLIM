import { useId, useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { CircleCheck, ListOrdered, RotateCw, Trophy } from 'lucide-react'
import { AlertaBloqueo } from '@/components/ui/AlertaBloqueo'
import { Button } from '@/components/ui/Button'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { Insignia } from '@/components/ui/Insignia'
import { useGenerarLiguilla } from '@/features/competencias/liguilla/api'
import { CuadroLlaves } from '@/features/competencias/liguilla/CuadroLlaves'
import { EnlaceParametros } from '@/features/competencias/liguilla/EnlaceParametros'
import { estadoLiguilla, GENERAR_LIGUILLA, nombreRonda } from '@/features/competencias/liguilla/etiquetas'
import { ModalGenerarLiguilla } from '@/features/competencias/liguilla/ModalGenerarLiguilla'
import { ModalProgramarLlave } from '@/features/competencias/liguilla/ModalProgramarLlave'
import { ResumenParametrosLiguilla } from '@/features/competencias/liguilla/ResumenParametrosLiguilla'
import type { Liguilla, Llave } from '@/features/competencias/liguilla/tipos'
import { VistaPreviaLiguilla } from '@/features/competencias/liguilla/VistaPreviaLiguilla'
import { EDITAR_JORNADA } from '@/features/programacion/permisos'
import { formatearFechaHora } from '@/features/publicacion/fechas'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'
import { ApiError } from '@/lib/api/ApiError'

type Props = {
  liguilla: Liguilla
  onRecargar: () => void
}

type Aviso = { tipo: 'exito' | 'error'; contenido: ReactNode }

const claseEnlace = 'font-medium underline underline-offset-4'

/**
 * La liguilla de un grupo en B-05 (UI-019, RF-076 a RF-081, DEC-304 a DEC-308).
 *
 * <ul>
 *   <li>Sin fase: vista previa con la tabla actual y, si algo falta, la lista de bloqueos en las palabras del
 *       Programador (sin códigos). «Generar liguilla» pide confirmación en un modal (D-12) y queda
 *       deshabilitado mientras haya bloqueos. Un empate en el corte (`409 VAL-011`) enlaza al sorteo de la
 *       tabla del grupo.</li>
 *   <li>Con fase: el cuadro de cruces por ronda, el ganador de cada llave y, al concluir, campeón y
 *       subcampeón. Las llaves programables ofrecen «Programar partido» con `programacion.jornada:EDITAR`.</li>
 *   <li>Sin exportar ni imprimir (D-06) y sin datos que el backend no manda (D-11).</li>
 * </ul>
 */
export function VistaLiguilla({ liguilla, onRecargar }: Props) {
  const id = useId()
  const { yo } = useSesionActual()
  const generar = useGenerarLiguilla(liguilla.grupo.id)
  const [confirmando, setConfirmando] = useState(false)
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [aviso, setAviso] = useState<Aviso | null>(null)
  const [llaveAProgramar, setLlaveAProgramar] = useState<Llave | null>(null)
  const { fase, parametros, bloqueos } = liguilla
  const estado = estadoLiguilla(fase)
  const nombreGrupo = `${liguilla.categoria.nombre} · Grupo ${liguilla.grupo.nombre}`
  const puedeProgramar = tienePermiso(yo.permisos, EDITAR_JORNADA)
  const rutaTabla = `/app/partidos/tabla?${new URLSearchParams({
    temporada: liguilla.temporada.id,
    grupo: liguilla.grupo.id,
  }).toString()}`

  const abrirConfirmacion = () => {
    setAviso(null)
    setErrorModal(null)
    setConfirmando(true)
  }

  const confirmarGeneracion = () => {
    setErrorModal(null)
    generar.mutate(undefined, {
      onSuccess: (generada) => {
        setConfirmando(false)
        setAviso({
          tipo: 'exito',
          contenido: `Liguilla generada: clasificaron ${generada.clasificados.length} equipos y se crearon todas las llaves. Programa los partidos de la primera ronda llave por llave.`,
        })
      },
      onError: (error) => {
        if (!(error instanceof ApiError)) {
          setErrorModal('No se pudo generar la liguilla. Revisa tu conexión e intenta de nuevo.')
          return
        }

        // La regla lo impidió o la liguilla cambió: se cierra, se explica y se vuelve a consultar (como DEC-239).
        setConfirmando(false)
        setAviso({
          tipo: 'error',
          contenido:
            error.codigo === 'VAL-011' ? (
              <>
                {error.problema.detail}{' '}
                <Link to={rutaTabla} className={claseEnlace}>
                  Registra el sorteo en la tabla del grupo
                </Link>{' '}
                y vuelve a generar la liguilla.
              </>
            ) : (
              error.problema.detail
            ),
        })
        onRecargar()
      },
    })
  }

  const alProgramar = (numeroJornada: number) => {
    setLlaveAProgramar(null)
    setAviso({
      tipo: 'exito',
      contenido: (
        <>
          Partido programado en la Jornada {numeroJornada} de la liguilla. Envíala a aprobación en{' '}
          <Link to="/app/programacion/jornadas" className={claseEnlace}>
            Programación
          </Link>{' '}
          (vista «Por jornada»).
        </>
      ),
    })
  }

  return (
    <section aria-labelledby={`${id}-titulo`} className="flex flex-col gap-4">
      <div className="flex flex-col gap-1">
        <div className="flex flex-wrap items-center gap-2">
          <h2 id={`${id}-titulo`} className="text-headline-lg text-text-main">
            {nombreGrupo}
          </h2>
          <Insignia variante={estado.variante} icono={fase?.estado === 'CONCLUIDA' ? Trophy : undefined}>
            {estado.texto}
          </Insignia>
        </div>
        <p className="text-body-sm text-text-muted">
          {liguilla.temporada.nombre}
          {fase &&
            ` · Generada el ${formatearFechaHora(fase.creadaEn)}${fase.configuradaPor.nombre ? ` por ${fase.configuradaPor.nombre}` : ''}`}
        </p>
      </div>

      {aviso && (
        <div
          role={aviso.tipo === 'error' ? 'alert' : 'status'}
          className={[
            'flex items-start gap-2 rounded-lg border px-4 py-3 text-body-md',
            aviso.tipo === 'error'
              ? 'border-error/30 bg-error/8 text-error-strong'
              : 'border-success/30 bg-success/8 text-success-strong',
          ].join(' ')}
        >
          {aviso.tipo === 'exito' && <CircleCheck aria-hidden="true" className="mt-0.5 size-4 shrink-0" />}
          <p>{aviso.contenido}</p>
        </div>
      )}

      {!parametros ? (
        <EstadoVacio
          icono={ListOrdered}
          titulo="La temporada no tiene parámetros"
          descripcion="Sin el número de clasificados no se puede armar la vista previa ni generar la liguilla. Regístralos en la pestaña Parámetros de la estructura de la temporada."
          accion={<EnlaceParametros temporadaId={liguilla.temporada.id} />}
        />
      ) : (
        <>
          <ResumenParametrosLiguilla parametros={parametros} temporadaId={liguilla.temporada.id} generada={fase !== null} />

          {fase?.estado === 'CONCLUIDA' && fase.campeon && (
            <section
              aria-label="Campeón de la liguilla"
              className="flex flex-col gap-4 rounded-lg bg-surface-dark p-5 text-on-surface-dark sm:flex-row sm:items-center sm:gap-6"
            >
              <Trophy aria-hidden="true" className="size-10 shrink-0 text-success" />
              <dl className="grid flex-1 gap-4 sm:grid-cols-2">
                <div>
                  <dt className="text-label-sm uppercase text-on-surface-dark/75">Campeón</dt>
                  <dd className="mt-1 text-headline-lg">{fase.campeon.nombre}</dd>
                </div>
                {fase.subcampeon && (
                  <div>
                    <dt className="text-label-sm uppercase text-on-surface-dark/75">Subcampeón</dt>
                    <dd className="mt-1 text-headline-md">{fase.subcampeon.nombre}</dd>
                  </div>
                )}
              </dl>
            </section>
          )}

          {!fase && (
            <>
              {bloqueos.length > 0 && (
                <AlertaBloqueo
                  causa="Todavía no se puede generar la liguilla"
                  conflicto={
                    <ul className="flex list-disc flex-col gap-1 pl-5">
                      {bloqueos.map((bloqueo, indice) => (
                        <li key={`${bloqueo.codigo}-${indice}`}>{bloqueo.mensaje}</li>
                      ))}
                    </ul>
                  }
                  accion={
                    <span className="flex flex-col items-start gap-2">
                      <span>Resuelve cada punto y vuelve a revisar. Los empates en el corte se resuelven con el sorteo.</span>
                      <Button variante="secundario" icono={RotateCw} onClick={onRecargar}>
                        Volver a revisar
                      </Button>
                    </span>
                  }
                />
              )}

              <ConPermiso permiso={GENERAR_LIGUILLA}>
                <div className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-4 sm:flex-row sm:items-center sm:justify-between">
                  <p id={`${id}-razon`} className="text-body-md text-text-muted">
                    {bloqueos.length > 0
                      ? 'Se habilita cuando no quede ninguna condición pendiente de la lista.'
                      : `Clasifican los ${parametros.clasificados} primeros de la tabla actual. No se puede deshacer ni volver a generar.`}
                  </p>
                  <Button
                    icono={Trophy}
                    disabled={bloqueos.length > 0}
                    aria-describedby={`${id}-razon`}
                    onClick={abrirConfirmacion}
                    className="shrink-0"
                  >
                    Generar liguilla
                  </Button>
                </div>
              </ConPermiso>

              <VistaPreviaLiguilla
                clasificados={liguilla.clasificados}
                llaves={liguilla.llaves.filter(({ ronda }) => ronda === 1)}
                esperados={parametros.clasificados}
                primeraRonda={nombreRonda(1, liguilla.rondas)}
              />
            </>
          )}

          {fase && (
            <CuadroLlaves
              rondas={liguilla.rondas}
              llaves={liguilla.llaves}
              puedeProgramar={puedeProgramar}
              onProgramar={(llave) => {
                setAviso(null)
                setLlaveAProgramar(llave)
              }}
            />
          )}
        </>
      )}

      {confirmando && parametros && (
        <ModalGenerarLiguilla
          grupo={nombreGrupo}
          clasificados={parametros.clasificados}
          procesando={generar.isPending}
          error={errorModal}
          onConfirmar={confirmarGeneracion}
          onCancelar={() => setConfirmando(false)}
        />
      )}

      {fase && llaveAProgramar && (
        <ModalProgramarLlave
          grupoId={liguilla.grupo.id}
          faseId={fase.id}
          llave={llaveAProgramar}
          ronda={nombreRonda(llaveAProgramar.ronda, liguilla.rondas)}
          onCerrar={() => setLlaveAProgramar(null)}
          onProgramado={alProgramar}
        />
      )}
    </section>
  )
}
