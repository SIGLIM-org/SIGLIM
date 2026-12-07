import { useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { ArrowLeft, CircleAlert, ClipboardList, Plus } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { useArticulos } from '@/features/disciplina/api'
import { CampoCasilla } from '@/features/disciplina/CampoCasilla'
import { etiquetaSujeto } from '@/features/disciplina/etiquetas'
import { clavesExpedientes, useExpediente, useResolverExpediente } from '@/features/disciplina/expedientes/api'
import {
  borradorInicial,
  hoyEnMexico,
  idDeInvolucrado,
  sancionables,
  vistaPrevia,
  type BorradorSancion,
} from '@/features/disciplina/expedientes/efectos'
import { EditorSancion } from '@/features/disciplina/expedientes/EditorSancion'
import {
  FUNDAMENTOS_MAXIMO,
  FUNDAMENTOS_MINIMO,
  validarResolucion,
  type ErroresFormulario,
} from '@/features/disciplina/expedientes/formulario'
import { ModalEmitirResolucion } from '@/features/disciplina/expedientes/ModalEmitirResolucion'
import type { EstadoNavegacionExpediente } from '@/features/disciplina/expedientes/PantallaDetalleExpediente'
import { ResumenIncidencia } from '@/features/disciplina/expedientes/ResumenIncidencia'
import { SelectorArticulo } from '@/features/disciplina/expedientes/SelectorArticulo'
import type { Expediente, ResolverExpedientePeticion } from '@/features/disciplina/expedientes/tipos'
import { VistaPreviaEfectos } from '@/features/disciplina/expedientes/VistaPreviaEfectos'
import type { Articulo } from '@/features/disciplina/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { ApiError } from '@/lib/api/ApiError'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

const RUTA_BANDEJA = '/app/disciplina/expedientes'

/**
 * Página de la ruta `/app/disciplina/expedientes/:expedienteId/resolucion` (F-31, H-27.3). Exige resolver
 * expedientes; el backend vuelve a autorizar (VAL-015).
 */
export function PantallaResolverExpediente() {
  return (
    <ConPermiso permiso="disciplina.expediente:RESOLVER" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <ResolverExpediente />
    </ConPermiso>
  )
}

function ResolverExpediente() {
  const { expedienteId = '' } = useParams()
  const expediente = useExpediente(expedienteId)
  const articulos = useArticulos()
  const rutaExpediente = `${RUTA_BANDEJA}/${encodeURIComponent(expedienteId)}`

  const volver = (
    <Link
      to={rutaExpediente}
      className="inline-flex min-h-11 w-fit items-center gap-1.5 rounded-md text-label-md text-text-muted hover:text-text-main"
    >
      <ArrowLeft aria-hidden="true" className="size-4 shrink-0" />
      Volver al expediente
    </Link>
  )

  if (expediente.isPending || articulos.isPending) {
    return (
      <div className="flex flex-col gap-6">
        {volver}
        <EstadoCarga etiqueta="Cargando expediente…" filas={4} columnas={2} />
      </div>
    )
  }
  if (expediente.isError || articulos.isError) {
    const error = expediente.isError ? expediente.error : articulos.error
    return (
      <div className="flex flex-col gap-6">
        {volver}
        <ErrorConsulta
          error={error}
          onReintentar={() => void (expediente.isError ? expediente.refetch() : articulos.refetch())}
          accion={
            <Link to={RUTA_BANDEJA} className={clasesBoton('secundario')}>
              Volver a expedientes
            </Link>
          }
        />
      </div>
    )
  }
  if (!expediente.data.acciones.includes('RESOLVER')) {
    return (
      <div className="flex flex-col gap-6">
        {volver}
        <EstadoVacio
          icono={ClipboardList}
          titulo={
            expediente.data.estado === 'ABIERTO'
              ? 'Inicia la revisión antes de resolver este expediente'
              : 'Este expediente ya no se puede resolver'
          }
          descripcion={
            expediente.data.estado === 'ABIERTO'
              ? 'Desde el expediente, inicia la revisión; después podrás resolverlo aquí.'
              : 'Ya tiene una resolución, y las resoluciones no se modifican.'
          }
          accion={
            <Link to={rutaExpediente} className={clasesBoton('secundario')}>
              Ir al expediente
            </Link>
          }
        />
      </div>
    )
  }
  return (
    <FormularioResolver
      expediente={expediente.data}
      articulos={articulos.data.filter((articulo) => articulo.activo)}
      volver={volver}
    />
  )
}

type PropsFormulario = {
  expediente: Expediente
  articulos: Articulo[]
  volver: ReactNode
}

/** Motivo por el que un artículo no puede sancionar a nadie en este expediente. */
function motivoDeBloqueo(articulo: Articulo, expediente: Expediente): string | null {
  if (sancionables(articulo.sujeto, expediente.involucrados).length > 0) {
    return null
  }
  if (!expediente.incidencia) {
    return 'Este expediente no viene de una incidencia: no tiene involucrados que sancionar aquí.'
  }
  return articulo.sujeto === 'CLUB'
    ? 'Sanciona a un club; desde aquí solo se sanciona a jugadores y equipos involucrados.'
    : `No hay ${etiquetaSujeto[articulo.sujeto].toLowerCase()}s involucrados en la incidencia.`
}

/**
 * Formulario de resolución (F-31, UI-015, RF-062, RF-063, VAL-012, VAL-013): artículo del catálogo,
 * fundamentos y sanciones a los involucrados, con la vista previa de efectos al lado y una confirmación
 * antes de emitir. Lo que el contrato no ofrece no se pinta: varios artículos por resolución, audiencias,
 * alegatos, sesión u órgano actuante (D-07, D-14).
 */
function FormularioResolver({ expediente, articulos, volver }: PropsFormulario) {
  const navegar = useNavigate()
  const cliente = useQueryClient()
  const resolver = useResolverExpediente(expediente.id)
  const [hoy] = useState(hoyEnMexico)
  const [sinSancion, setSinSancion] = useState(false)
  const [articulo, setArticulo] = useState<Articulo | null>(null)
  const [fundamentos, setFundamentos] = useState('')
  const [sanciones, setSanciones] = useState<BorradorSancion[]>([])
  const [errores, setErrores] = useState<ErroresFormulario>({})
  const [alerta, setAlerta] = useState<string | null>(null)
  const [peticion, setPeticion] = useState<ResolverExpedientePeticion | null>(null)
  const [errorModal, setErrorModal] = useState<string | null>(null)

  const bloqueados = useMemo(() => {
    const motivos: Record<string, string> = {}
    for (const candidato of articulos) {
      const motivo = motivoDeBloqueo(candidato, expediente)
      if (motivo) {
        motivos[candidato.id] = motivo
      }
    }
    return motivos
  }, [articulos, expediente])

  const opciones = articulo ? sancionables(articulo.sujeto, expediente.involucrados) : []
  const previa = articulo && !sinSancion ? vistaPrevia(articulo, sanciones, expediente.involucrados) : []
  const elegidos = new Set(sanciones.map((sancion) => sancion.sujetoId))
  const libres = opciones.filter((opcion) => !elegidos.has(idDeInvolucrado(opcion)))
  const todosBloqueados = articulos.length > 0 && articulos.every((candidato) => bloqueados[candidato.id])

  const limpiarError = (campo: string) =>
    setErrores((actuales) => {
      if (!(campo in actuales)) {
        return actuales
      }
      const siguientes = { ...actuales }
      delete siguientes[campo]
      return siguientes
    })

  const elegirArticulo = (elegido: Articulo) => {
    setArticulo(elegido)
    limpiarError('articuloId')
    const candidatos = sancionables(elegido.sujeto, expediente.involucrados)
    // Con un solo involucrado posible se preselecciona; con varios, la Comisión elige.
    setSanciones([borradorInicial(elegido, candidatos.length === 1 ? idDeInvolucrado(candidatos[0]) : '', hoy)])
    setErrores((actuales) =>
      Object.fromEntries(Object.entries(actuales).filter(([campo]) => !campo.startsWith('sanciones'))),
    )
  }

  const enviar = (evento: FormEvent<HTMLFormElement>) => {
    evento.preventDefault()
    setAlerta(null)
    const resultado = validarResolucion({ sinSancion, articulo, fundamentos, sanciones })
    if (!resultado.valida) {
      setErrores(resultado.errores)
      setAlerta('Revisa los campos marcados antes de emitir la resolución.')
      return
    }
    setErrores({})
    setErrorModal(null)
    setPeticion(resultado.peticion)
  }

  const confirmar = () => {
    if (!peticion) {
      return
    }
    setErrorModal(null)
    resolver.mutate(peticion, {
      onSuccess: () => {
        const estado: EstadoNavegacionExpediente = { mensaje: 'Resolución emitida. El expediente quedó resuelto.' }
        void navegar(`${RUTA_BANDEJA}/${encodeURIComponent(expediente.id)}`, { state: estado })
      },
      onError: (error) => {
        if (!(error instanceof ApiError)) {
          setErrorModal('No se pudo emitir la resolución. Revisa tu conexión e intenta de nuevo.')
          return
        }
        setPeticion(null)
        setErrores(Object.fromEntries(error.errores.map(({ campo, mensaje }) => [campo, mensaje])))
        setAlerta(error.problema.detail)
        if (error.estado === 403 || error.estado === 404 || error.estado === 409) {
          // Otro integrante pudo resolverlo o el permiso cambió: se recarga el expediente.
          void cliente.invalidateQueries({ queryKey: clavesExpedientes.detalle(expediente.id) })
        }
      },
    })
  }

  return (
    <div className="flex min-w-0 flex-col gap-6">
      {volver}
      <header className="flex flex-col gap-2">
        <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">
          Resolver expediente <span className="whitespace-nowrap font-mono tabular-nums">{expediente.folio}</span>
        </h1>
        <p className="max-w-3xl text-body-md text-text-muted">
          Funda la resolución en un artículo del reglamento y define la sanción. Revisa la vista previa: una vez
          emitida, la resolución no se modifica.
        </p>
      </header>

      {alerta && (
        <p role="alert" className="flex items-start gap-2 rounded-lg border border-error/30 bg-error/8 p-3 text-body-md text-error-strong">
          <CircleAlert aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          {alerta}
        </p>
      )}

      <form noValidate onSubmit={enviar} className="grid gap-6 lg:grid-cols-[minmax(0,7fr)_minmax(0,5fr)] lg:items-start">
        <div className="flex min-w-0 flex-col gap-6">
          <ResumenIncidencia expediente={expediente} />

          <section aria-label="Resolución" className="flex flex-col gap-6 rounded-lg border border-border bg-surface p-4 sm:p-5">
            <CampoCasilla
              id="sin-sancion"
              etiqueta="Resolver sin sanción"
              descripcion="Cuando no se acredita la falta. El artículo es opcional y no se registra ninguna sanción."
              checked={sinSancion}
              onChange={(marcada) => {
                setSinSancion(marcada)
                setErrores({})
                setAlerta(null)
              }}
            />

            {articulos.length === 0 ? (
              <p className="text-body-md text-text-muted">
                El catálogo de la liga no tiene artículos activos. Sin artículo solo se puede resolver sin sanción.
              </p>
            ) : (
              <>
                <SelectorArticulo
                  articulos={articulos}
                  seleccionado={articulo?.id ?? null}
                  bloqueados={sinSancion ? {} : bloqueados}
                  onSeleccionar={elegirArticulo}
                  error={errores.articuloId}
                  deshabilitado={sinSancion}
                />
                {todosBloqueados && !sinSancion && (
                  <p className="text-body-md text-text-muted">
                    Ningún artículo puede sancionar a alguien de este expediente desde aquí. Puedes resolverlo sin
                    sanción.
                  </p>
                )}
              </>
            )}

            <div className="flex flex-col gap-1.5">
              <label htmlFor="fundamentos" className="text-label-md text-text-main">
                Fundamentos y motivación
                <span aria-hidden="true" className="ml-0.5 text-error">
                  *
                </span>
              </label>
              <textarea
                id="fundamentos"
                required
                rows={6}
                maxLength={FUNDAMENTOS_MAXIMO}
                value={fundamentos}
                onChange={(evento) => {
                  setFundamentos(evento.target.value)
                  limpiarError('fundamentos')
                }}
                aria-invalid={errores.fundamentos ? true : undefined}
                aria-describedby={errores.fundamentos ? 'fundamentos-error' : 'fundamentos-ayuda'}
                className={`min-h-32 w-full rounded-md border bg-surface px-3 py-2 text-body-md text-text-main ${errores.fundamentos ? 'border-error' : 'border-border'}`}
              />
              {errores.fundamentos ? (
                <p id="fundamentos-error" role="alert" className="text-body-sm text-error-strong">
                  {errores.fundamentos}
                </p>
              ) : (
                <p id="fundamentos-ayuda" className="text-body-sm text-text-muted">
                  Hechos acreditados y por qué encuadran en el artículo. De {FUNDAMENTOS_MINIMO} a{' '}
                  <span className="font-mono tabular-nums">{FUNDAMENTOS_MAXIMO}</span> caracteres; llevas{' '}
                  <span className="font-mono tabular-nums">{fundamentos.trim().length}</span>.
                </p>
              )}
            </div>

            {!sinSancion && articulo && (
              <section aria-labelledby="titulo-sanciones" className="flex flex-col gap-3">
                <h2 id="titulo-sanciones" className="text-headline-sm text-text-main">
                  Sanciones
                </h2>
                {errores.sanciones && (
                  <p role="alert" className="text-body-sm text-error-strong">
                    {errores.sanciones}
                  </p>
                )}
                {sanciones.map((borrador, indice) => (
                  <EditorSancion
                    key={indice}
                    indice={indice}
                    articulo={articulo}
                    borrador={borrador}
                    opciones={opciones.filter(
                      (opcion) =>
                        idDeInvolucrado(opcion) === borrador.sujetoId || !elegidos.has(idDeInvolucrado(opcion)),
                    )}
                    errores={errores}
                    removible={sanciones.length > 1}
                    onCambiar={(cambiado) =>
                      setSanciones((actuales) => actuales.map((actual, posicion) => (posicion === indice ? cambiado : actual)))
                    }
                    onQuitar={() => {
                      setSanciones((actuales) => actuales.filter((_, posicion) => posicion !== indice))
                      setErrores({})
                    }}
                  />
                ))}
                {libres.length > 0 && sanciones.every((sancion) => sancion.sujetoId) && (
                  <Button
                    variante="secundario"
                    icono={Plus}
                    className="w-full sm:w-fit"
                    onClick={() =>
                      setSanciones((actuales) => [
                        ...actuales,
                        borradorInicial(articulo, libres.length === 1 ? idDeInvolucrado(libres[0]) : '', hoy),
                      ])
                    }
                  >
                    Sancionar a otro involucrado
                  </Button>
                )}
              </section>
            )}
          </section>
        </div>

        <aside
          aria-labelledby="titulo-vista-previa"
          className="flex flex-col gap-4 rounded-lg border border-border bg-background p-4 sm:p-5 lg:sticky lg:top-6"
        >
          <VistaPreviaEfectos sinSancion={sinSancion} articulo={articulo} sanciones={previa} />
          <Button type="submit" className="w-full">
            Revisar y emitir
          </Button>
        </aside>
      </form>

      {peticion && (
        <ModalEmitirResolucion
          folio={expediente.folio}
          sinSancion={sinSancion}
          articulo={articulo}
          sanciones={previa}
          procesando={resolver.isPending}
          error={errorModal}
          onConfirmar={confirmar}
          onCancelar={() => {
            setPeticion(null)
            setErrorModal(null)
          }}
        />
      )}
    </div>
  )
}
