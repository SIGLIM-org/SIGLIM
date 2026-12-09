import { useEffect, useId, useRef, useState } from 'react'
import { Scale } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { ModalMotivo } from '@/components/ui/ModalMotivo'
import { useExpedientes } from '@/features/disciplina/expedientes/api'
import { useRecursos, useResolverRecurso } from '@/features/disciplina/recursos/api'
import { FormularioRecurso } from '@/features/disciplina/recursos/FormularioRecurso'
import { ListaRecursos } from '@/features/disciplina/recursos/ListaRecursos'
import type { EstadoRecurso, Recurso } from '@/features/disciplina/recursos/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { ApiError } from '@/lib/api/ApiError'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/** Recursos por página. */
const TAMANO_PAGINA = 20
/** Límite del contrato para los fundamentos de la segunda instancia (§6.9). */
const MAXIMO_FUNDAMENTOS = 4000
const formatoEntero = new Intl.NumberFormat('es-MX')

const vacia: Record<EstadoRecurso | 'TODOS', string> = {
  TODOS: 'No hay recursos interpuestos',
  INTERPUESTO: 'No hay recursos en trámite',
  RESUELTO: 'No hay recursos resueltos',
}

/**
 * Página de la ruta `/app/disciplina/recursos` (B-21.2, UI-017, pantalla B-03). Exige consultar
 * expedientes; el backend decide el ámbito (la liga ve todos los recursos y un club los suyos).
 */
export function PantallaRecursos() {
  return (
    <ConPermiso permiso="disciplina.expediente:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <Recursos />
    </ConPermiso>
  )
}

/**
 * Recursos de inconformidad (RF-067, DEC-31): el club interpone contra la resolución de primera instancia
 * dentro del plazo, que se muestra con lo que le queda y rotulado «No oficial» mientras sea [DEMO]
 * (PEN-041), y la Presidencia lo resuelve en segunda instancia con sus fundamentos.
 *
 * Refs: B-21.2, RF-067, UI-017, PEN-041, DEC-31
 */
function Recursos() {
  const id = useId()
  const [estado, setEstado] = useState<EstadoRecurso | ''>('')
  const [pagina, setPagina] = useState(0)
  const lista = useRecursos({ ...(estado ? { estado } : {}), pagina, tamano: TAMANO_PAGINA })
  const resolver = useResolverRecurso()
  const [elegido, setElegido] = useState<Recurso | null>(null)
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState('')
  const avisoRef = useRef<HTMLParagraphElement>(null)

  const datos = lista.data
  const filas = datos?.contenido ?? []

  // El aviso recibe el foco tras interponer o resolver: el formulario se vació o el botón ya no está.
  useEffect(() => {
    if (mensaje) {
      avisoRef.current?.focus()
    }
  }, [mensaje])

  const cerrarModal = () => {
    setElegido(null)
    setErrorModal(null)
    resolver.reset()
  }

  const confirmarResolucion = (fundamentos: string) => {
    if (!elegido) {
      return
    }
    setErrorModal(null)
    resolver.mutate(
      { id: elegido.id, peticion: { fundamentos } },
      {
        onSuccess: (recurso) => {
          setMensaje(`Recurso del expediente ${recurso.expediente.folio} resuelto. El expediente quedó cerrado.`)
          cerrarModal()
        },
        onError: (error) => {
          setErrorModal(
            error instanceof ApiError
              ? (error.mensajeDe('fundamentos') ?? error.message)
              : 'No se pudo resolver el recurso. Revisa tu conexión e intenta de nuevo.',
          )
        },
      },
    )
  }

  const total = datos?.totalElementos ?? 0
  const desde = pagina * TAMANO_PAGINA + 1
  const hasta = pagina * TAMANO_PAGINA + filas.length

  return (
    <div className="flex min-w-0 flex-col gap-8">
      <header className="flex flex-col gap-2">
        <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Recursos de inconformidad</h1>
        <p className="max-w-3xl text-body-md text-text-muted">
          Un club puede impugnar la resolución de un expediente dentro del plazo. La Presidencia resuelve en
          segunda instancia y su resolución cierra el expediente.
        </p>
      </header>

      <p
        ref={avisoRef}
        role="status"
        tabIndex={-1}
        className={
          mensaje
            ? 'text-body-md text-success-strong focus:outline-none focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-primary'
            : 'sr-only'
        }
      >
        {mensaje}
      </p>

      <ConPermiso permiso="disciplina.recurso:INTERPONER">
        <section aria-labelledby={`${id}-interponer`} className="flex max-w-3xl flex-col gap-4">
          <div className="flex flex-col gap-1">
            <h2 id={`${id}-interponer`} className="text-headline-md text-text-main">
              Interponer un recurso
            </h2>
            <p className="text-body-md text-text-muted">
              Elige el expediente para ver cuánto queda del plazo antes de escribir tus argumentos.
            </p>
          </div>
          <SeccionInterponer
            onInterpuesto={(recurso) =>
              setMensaje(
                `Recurso del expediente ${recurso.expediente.folio} interpuesto. La Presidencia lo resolverá en segunda instancia.`,
              )
            }
          />
        </section>
      </ConPermiso>

      <section aria-labelledby={`${id}-lista`} className="flex flex-col gap-4">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
          <h2 id={`${id}-lista`} className="text-headline-md text-text-main">
            Recursos
          </h2>
          <div className="sm:w-56">
            <CampoSeleccion
              id={`${id}-estado`}
              etiqueta="Estado"
              value={estado}
              onChange={(evento) => {
                setEstado(evento.target.value as EstadoRecurso | '')
                setPagina(0)
              }}
            >
              <option value="">Todos</option>
              <option value="INTERPUESTO">En trámite</option>
              <option value="RESUELTO">Resueltos</option>
            </CampoSeleccion>
          </div>
        </div>

        {lista.isPending ? (
          <EstadoCarga etiqueta="Cargando recursos…" filas={3} columnas={5} />
        ) : lista.isError ? (
          <ErrorConsulta error={lista.error} onReintentar={() => void lista.refetch()} />
        ) : filas.length === 0 ? (
          <EstadoVacio icono={Scale} titulo={vacia[estado || 'TODOS']} />
        ) : (
          <>
            <ListaRecursos
              recursos={filas}
              onResolver={(recurso) => {
                setMensaje('')
                setElegido(recurso)
              }}
            />
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="text-body-sm text-text-muted">
                Mostrando {desde}–{hasta} de {formatoEntero.format(total)}
              </span>
              {(datos?.totalPaginas ?? 0) > 1 && (
                <div className="flex gap-2">
                  <Button variante="secundario" disabled={pagina === 0} onClick={() => setPagina(pagina - 1)}>
                    Anterior
                  </Button>
                  <Button
                    variante="secundario"
                    disabled={pagina + 1 >= (datos?.totalPaginas ?? 1)}
                    onClick={() => setPagina(pagina + 1)}
                  >
                    Siguiente
                  </Button>
                </div>
              )}
            </div>
          </>
        )}
      </section>

      <ModalMotivo
        abierto={elegido !== null}
        titulo={elegido ? `Resolver el recurso del expediente ${elegido.expediente.folio}` : 'Resolver el recurso'}
        descripcion="La resolución de segunda instancia es definitiva: cierra el expediente y no admite otro recurso."
        aviso={
          elegido && (
            <figure className="flex flex-col gap-1 rounded-md border border-border bg-background p-3">
              <figcaption className="text-label-md text-text-main">
                Argumentos de {elegido.club.nombre ?? 'el club'}
              </figcaption>
              <blockquote className="max-h-40 overflow-y-auto whitespace-pre-line text-body-md text-text-muted">
                {elegido.motivo}
              </blockquote>
            </figure>
          )
        }
        etiquetaCampo="Fundamentos"
        maximo={MAXIMO_FUNDAMENTOS}
        etiquetaConfirmar="Resolver y cerrar"
        procesando={resolver.isPending}
        error={errorModal}
        onCambiar={() => setErrorModal(null)}
        onConfirmar={confirmarResolucion}
        onCancelar={cerrarModal}
      />
    </div>
  )
}

/** Expedientes `RESUELTO` del ámbito (hasta 100, el máximo del API) y el formulario para interponer. */
function SeccionInterponer({ onInterpuesto }: { onInterpuesto: (recurso: Recurso) => void }) {
  const resueltos = useExpedientes({ estado: 'RESUELTO', tamano: 100 })

  if (resueltos.isPending) {
    return <EstadoCarga etiqueta="Cargando expedientes resueltos…" filas={1} columnas={1} />
  }
  if (resueltos.isError) {
    return <ErrorConsulta error={resueltos.error} onReintentar={() => void resueltos.refetch()} />
  }
  return <FormularioRecurso expedientes={resueltos.data.contenido} onInterpuesto={onInterpuesto} />
}
