import { useId, useMemo, useState, type KeyboardEvent } from 'react'
import { useSearchParams } from 'react-router'
import { CircleCheck, Dices, History, ListOrdered, Trophy } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { useRegistrarSorteo, useTablaGrupo, useTablasGuardadas } from '@/features/partidos/tabla/api'
import { ModalSorteo } from '@/features/partidos/tabla/ModalSorteo'
import { OrdenDesempate } from '@/features/partidos/tabla/OrdenDesempate'
import { ResumenParametros } from '@/features/partidos/tabla/ResumenParametros'
import { TablaGrupo } from '@/features/partidos/tabla/TablaGrupo'
import { TablaHistorica } from '@/features/partidos/tabla/TablaHistorica'
import type { EmpatePendiente, TablaPosiciones } from '@/features/partidos/tabla/tipos'
import { formatearFechaHora } from '@/features/publicacion/fechas'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useCategoriasTemporada, useTemporadas } from '@/features/temporadas/api'
import type { Temporada } from '@/features/temporadas/tipos'
import { ApiError } from '@/lib/api/ApiError'
import { reintentarConsulta } from '@/lib/api/errores'

export const PERMISO_SORTEO = 'partidos.sorteo:REGISTRAR'

const VISTAS = [
  { valor: 'actual', texto: 'Tabla actual', icono: ListOrdered },
  { valor: 'historico', texto: 'Histórico por jornada', icono: History },
] as const

type Vista = (typeof VISTAS)[number]['valor']

/** La temporada activa o, si no hay, la más reciente de la lista. */
function temporadaInicial(temporadas: readonly Temporada[]): string {
  return (temporadas.find(({ estado }) => estado === 'ACTIVA') ?? temporadas[0])?.id ?? ''
}

function Encabezado() {
  return (
    <header>
      <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Tabla de posiciones</h1>
      <p className="mt-1 max-w-3xl text-body-md text-text-muted">
        Calculada en cada consulta con los resultados oficiales y los parámetros vigentes de la temporada. Elige el
        grupo para ver cómo se definió cada empate.
      </p>
    </header>
  )
}

/**
 * Tabla de posiciones interna (F-29, H-18.2, RF-049, RF-050, RF-053, RF-055, VAL-011, UI-012, RN-022).
 *
 * <ul>
 *   <li>Temporada y grupo se eligen arriba y quedan en la URL; por defecto, la temporada activa y su primer
 *       grupo (DEC-270).</li>
 *   <li>La tabla es la de `GET /grupos/{id}/tabla`, en su orden: el nombre nunca decide (RF-050). Cada fila
 *       que empató en puntos lleva el criterio que la separó, con su explicación en un tooltip.</li>
 *   <li>«No oficial» si los parámetros son de demostración; el indicador calculado va aparte (RF-055).</li>
 *   <li>«Tabla actual» se calcula con los resultados vigentes; «Histórico por jornada» muestra la foto
 *       guardada al cerrar la jornada elegida (B-16.2, RF-051), de solo lectura y distinguida de la
 *       actual.</li>
 *   <li>Un empate que persiste se resuelve con «Registrar sorteo» si la sesión tiene `partidos.sorteo:REGISTRAR`
 *       y el sorteo está entre los criterios vigentes (DEC-27, DEC-271). En el histórico no se ofrece:
 *       la foto no cambia.</li>
 * </ul>
 */
export function ConsultaTablaPosiciones() {
  const id = useId()
  const [url, setUrl] = useSearchParams()
  const temporadas = useTemporadas(0, 100)
  const listaTemporadas = temporadas.data?.contenido ?? []
  const temporadaId = url.get('temporada') || temporadaInicial(listaTemporadas)
  const categorias = useCategoriasTemporada(temporadaId)
  const grupos = useMemo(
    () => (categorias.data ?? []).flatMap((categoria) => categoria.grupos.map((grupo) => ({ ...grupo, categoria }))),
    [categorias.data],
  )
  const grupoId = url.get('grupo') || grupos[0]?.id || ''
  const vista: Vista = url.get('vista') === 'historico' ? 'historico' : 'actual'
  const tabla = useTablaGrupo(grupoId, vista === 'actual')
  const fotos = useTablasGuardadas(grupoId, vista === 'historico')
  const jornadaUrl = url.get('jornada') ?? ''
  const jornadaSeleccionada = fotos.data
    ? fotos.data.some((foto) => foto.jornada.id === jornadaUrl)
      ? jornadaUrl
      : (fotos.data.at(-1)?.jornada.id ?? '')
    : ''

  const cambiarTemporada = (temporada: string) => setUrl(new URLSearchParams({ temporada }))

  const cambiarGrupo = (grupo: string) => {
    const siguiente = new URLSearchParams({ temporada: temporadaId, grupo })
    if (vista === 'historico') {
      siguiente.set('vista', 'historico')
    }
    setUrl(siguiente)
  }

  const cambiarVista = (siguienteVista: Vista) => {
    const siguiente = new URLSearchParams({ temporada: temporadaId, grupo: grupoId })
    if (siguienteVista === 'historico') {
      siguiente.set('vista', 'historico')
    }
    setUrl(siguiente)
  }

  const cambiarJornada = (jornada: string) => {
    setUrl(new URLSearchParams({ temporada: temporadaId, grupo: grupoId, vista: 'historico', jornada }))
  }

  const navegarVistas = (evento: KeyboardEvent<HTMLDivElement>) => {
    if (evento.key !== 'ArrowLeft' && evento.key !== 'ArrowRight') {
      return
    }

    evento.preventDefault()
    const actual = VISTAS.findIndex((opcion) => opcion.valor === vista)
    const paso = evento.key === 'ArrowRight' ? 1 : -1
    const siguiente = VISTAS[(actual + paso + VISTAS.length) % VISTAS.length].valor

    cambiarVista(siguiente)
    document.getElementById(`${id}-vista-${siguiente}`)?.focus()
  }

  const verActual = () => cambiarVista('actual')

  if (temporadas.isPending) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <EstadoCarga etiqueta="Cargando temporadas…" filas={6} columnas={5} />
      </div>
    )
  }

  if (temporadas.isError) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <ErrorConsulta
          error={temporadas.error}
          onReintentar={reintentarConsulta(0, temporadas.error) ? () => void temporadas.refetch() : undefined}
        />
      </div>
    )
  }

  if (listaTemporadas.length === 0) {
    return (
      <div className="flex flex-col gap-6">
        <Encabezado />
        <EstadoVacio icono={Trophy} titulo="Aún no hay temporadas" descripcion="La tabla aparece cuando la temporada tenga grupos con equipos." />
      </div>
    )
  }

  return (
    <div className="flex flex-col gap-6">
      <Encabezado />

      <section aria-label="Grupo" className="grid gap-3 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2">
        <CampoSeleccion
          id={`${id}-temporada`}
          etiqueta="Temporada"
          value={temporadaId}
          onChange={(evento) => cambiarTemporada(evento.target.value)}
        >
          {listaTemporadas.map((temporada) => (
            <option key={temporada.id} value={temporada.id}>
              {temporada.nombre}
              {temporada.estado === 'ACTIVA' ? ' (activa)' : ''}
            </option>
          ))}
        </CampoSeleccion>
        <CampoSeleccion
          id={`${id}-grupo`}
          etiqueta="Categoría y grupo"
          value={grupoId}
          disabled={categorias.isPending || grupos.length === 0}
          error={categorias.isError ? 'No se pudieron cargar los grupos de la temporada.' : undefined}
          onChange={(evento) => cambiarGrupo(evento.target.value)}
        >
          {categorias.isPending && <option value="">Cargando grupos…</option>}
          {!categorias.isPending && grupos.length === 0 && <option value="">Sin grupos</option>}
          {(categorias.data ?? []).map((categoria) => (
            <optgroup key={categoria.id} label={categoria.categoria.nombre}>
              {categoria.grupos.map((grupo) => (
                <option key={grupo.id} value={grupo.id}>
                  {categoria.categoria.nombre} · Grupo {grupo.nombre}
                </option>
              ))}
            </optgroup>
          ))}
        </CampoSeleccion>
      </section>

      {!categorias.isPending && !categorias.isError && grupos.length === 0 && (
        <EstadoVacio
          icono={ListOrdered}
          titulo="Esta temporada no tiene grupos"
          descripcion="Los grupos se crean en la estructura de la temporada; después aparece aquí su tabla."
        />
      )}

      <div
        role="tablist"
        aria-label="Vista de la tabla"
        onKeyDown={navegarVistas}
        className="flex w-fit gap-1 rounded-md bg-border/50 p-1"
      >
        {VISTAS.map(({ valor, texto, icono: Icono }) => {
          const activa = vista === valor

          return (
            <button
              key={valor}
              type="button"
              role="tab"
              id={`${id}-vista-${valor}`}
              aria-selected={activa}
              aria-controls={`${id}-panel-${valor}`}
              tabIndex={activa ? 0 : -1}
              onClick={() => cambiarVista(valor)}
              className={[
                'inline-flex min-h-11 items-center gap-2 rounded-md px-4 text-label-md transition-colors',
                activa ? 'bg-surface text-text-main shadow-sm' : 'text-text-muted hover:text-text-main',
              ].join(' ')}
            >
              <Icono aria-hidden="true" className="size-4 shrink-0" />
              {texto}
            </button>
          )
        })}
      </div>

      {vista === 'actual' && (
        <div
          role="tabpanel"
          id={`${id}-panel-actual`}
          aria-labelledby={`${id}-vista-actual`}
          className="flex flex-col gap-4"
        >
          {grupoId && tabla.isPending && <EstadoCarga etiqueta="Calculando la tabla…" filas={8} columnas={8} />}

          {grupoId && tabla.isError && (
            <ErrorConsulta
              error={tabla.error}
              onReintentar={reintentarConsulta(0, tabla.error) ? () => void tabla.refetch() : undefined}
            />
          )}

          {tabla.data && !tabla.isError && (
            <ResultadoTabla tabla={tabla.data} actualizando={tabla.isFetching} onRecargar={() => void tabla.refetch()} />
          )}
        </div>
      )}

      {vista === 'historico' && (
        <div
          role="tabpanel"
          id={`${id}-panel-historico`}
          aria-labelledby={`${id}-vista-historico`}
          className="flex flex-col gap-4"
        >
          {grupoId && fotos.isPending && (
            <EstadoCarga etiqueta="Buscando jornadas cerradas…" filas={4} columnas={4} />
          )}

          {grupoId && fotos.isError && (
            <ErrorConsulta
              error={fotos.error}
              onReintentar={reintentarConsulta(0, fotos.error) ? () => void fotos.refetch() : undefined}
            />
          )}

          {grupoId && fotos.data && fotos.data.length === 0 && (
            <EstadoVacio
              icono={History}
              titulo="Este grupo todavía no tiene tablas guardadas"
              descripcion="La tabla se guarda sola al cerrar cada jornada, cuando todos sus partidos están finalizados o cancelados y al menos uno se jugó. Mientras tanto, consulta la tabla actual."
              accion={
                <Button variante="secundario" onClick={verActual}>
                  Ver tabla actual
                </Button>
              }
            />
          )}

          {grupoId && fotos.data && fotos.data.length > 0 && (
            <>
              <section
                aria-label="Jornada guardada"
                className="grid gap-3 rounded-lg border border-border bg-surface p-4 sm:max-w-md"
              >
                <CampoSeleccion
                  id={`${id}-jornada`}
                  etiqueta="Jornada cerrada"
                  ayuda="Solo aparecen las jornadas que ya tienen su tabla guardada."
                  value={jornadaSeleccionada}
                  onChange={(evento) => cambiarJornada(evento.target.value)}
                >
                  {fotos.data.map((foto) => (
                    <option key={foto.jornada.id} value={foto.jornada.id}>
                      Jornada {foto.jornada.numero} · guardada el {formatearFechaHora(foto.generadaEn)}
                    </option>
                  ))}
                </CampoSeleccion>
              </section>

              {jornadaSeleccionada && <TablaHistorica jornadaId={jornadaSeleccionada} onVerActual={verActual} />}
            </>
          )}
        </div>
      )}
    </div>
  )
}

type PropsResultado = {
  tabla: TablaPosiciones
  actualizando: boolean
  onRecargar: () => void
}

function ResultadoTabla({ tabla, actualizando, onRecargar }: PropsResultado) {
  const id = useId()
  const registrar = useRegistrarSorteo(tabla.grupo.id)
  const [empateAbierto, setEmpateAbierto] = useState<EmpatePendiente | null>(null)
  const [errorMotivo, setErrorMotivo] = useState<string | null>(null)
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [aviso, setAviso] = useState<{ tipo: 'exito' | 'error'; texto: string } | null>(null)
  const { parametros } = tabla
  const empatados = useMemo(
    () => new Set(tabla.empatesPendientes.flatMap(({ equipos }) => equipos.map(({ id: equipo }) => equipo))),
    [tabla.empatesPendientes],
  )

  const abrir = (empate: EmpatePendiente) => {
    setAviso(null)
    setErrorMotivo(null)
    setErrorModal(null)
    setEmpateAbierto(empate)
  }

  const confirmar = (equipos: string[], motivo: string) => {
    setErrorModal(null)
    registrar.mutate(
      { equipos, motivo },
      {
        onSuccess: () => {
          setEmpateAbierto(null)
          setAviso({ tipo: 'exito', texto: 'Sorteo registrado. La tabla ya aplica el nuevo orden.' })
        },
        onError: (error) => {
          if (error instanceof ApiError && error.estado === 400) {
            setErrorMotivo(error.message)
          } else if (error instanceof ApiError && (error.estado === 409 || error.estado === 403 || error.estado === 404)) {
            // La tabla cambió o la regla lo impide: se cierra, se explica y se vuelve a pedir (como DEC-239).
            setEmpateAbierto(null)
            setAviso({ tipo: 'error', texto: error.message })
            onRecargar()
          } else {
            setErrorModal('No se pudo registrar el sorteo. Revisa tu conexión e intenta de nuevo.')
          }
        },
      },
    )
  }

  return (
    <section aria-labelledby={`${id}-titulo`} className="flex flex-col gap-4">
      <div className="flex flex-col gap-2">
        <h2 id={`${id}-titulo`} className="text-headline-lg text-text-main">
          {tabla.categoria.nombre} · Grupo {tabla.grupo.nombre}
        </h2>
        <ResumenParametros temporada={tabla.temporada.nombre} parametros={parametros} />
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
          <p>{aviso.texto}</p>
        </div>
      )}

      {!parametros ? (
        <EstadoVacio
          icono={ListOrdered}
          titulo="La temporada no tiene parámetros"
          descripcion="Sin puntos ni criterios de desempate no se puede calcular la tabla. Regístralos en los parámetros de la temporada."
        />
      ) : tabla.filas.length === 0 ? (
        <EstadoVacio icono={Trophy} titulo="Este grupo aún no tiene equipos" />
      ) : (
        <>
          {tabla.empatesPendientes.length > 0 && (
            <div className="flex flex-col gap-3 rounded-lg border border-warning/40 bg-warning/8 p-4">
              <div>
                <p className="text-label-md text-warning-strong">
                  {tabla.empatesPendientes.length === 1
                    ? 'Un empate sigue después de todos los criterios'
                    : `${tabla.empatesPendientes.length} empates siguen después de todos los criterios`}
                </p>
                <p className="mt-0.5 text-body-sm text-text-main">
                  {parametros.admiteSorteo
                    ? 'El orden se define con el sorteo que registra la Presidencia.'
                    : 'Los criterios vigentes no incluyen el sorteo: los equipos comparten el lugar.'}
                </p>
              </div>
              <ul className="flex flex-col gap-2">
                {tabla.empatesPendientes.map((empate) => (
                  <li
                    key={empate.posicion}
                    className="flex flex-col gap-2 rounded-md border border-border bg-surface px-3 py-2 sm:flex-row sm:items-center sm:justify-between"
                  >
                    <p className="text-body-md text-text-main">
                      <span className="font-mono tabular-nums">{empate.posicion}.º</span> lugar:{' '}
                      {empate.equipos.map(({ nombre }) => nombre).join(', ')}
                    </p>
                    {parametros.admiteSorteo && (
                      <ConPermiso permiso={PERMISO_SORTEO}>
                        <Button
                          variante="secundario"
                          icono={Dices}
                          onClick={() => abrir(empate)}
                          aria-label={`Registrar sorteo del ${empate.posicion}.º lugar`}
                        >
                          Registrar sorteo
                        </Button>
                      </ConPermiso>
                    )}
                  </li>
                ))}
              </ul>
            </div>
          )}

          <TablaGrupo filas={tabla.filas} empatados={empatados} actualizando={actualizando} />

          <OrdenDesempate
            criterios={parametros.criteriosDesempate}
            nota="PJ a puntos y expulsiones son dato oficial: solo cuentan partidos con resultado oficial. La efectividad (puntos obtenidos entre puntos posibles) es un indicador calculado y no decide posiciones."
          />
        </>
      )}

      {empateAbierto && (
        <ModalSorteo
          empate={empateAbierto}
          procesando={registrar.isPending}
          errorMotivo={errorMotivo}
          error={errorModal}
          onCambiarMotivo={() => setErrorMotivo(null)}
          onConfirmar={confirmar}
          onCancelar={() => setEmpateAbierto(null)}
        />
      )}
    </section>
  )
}
