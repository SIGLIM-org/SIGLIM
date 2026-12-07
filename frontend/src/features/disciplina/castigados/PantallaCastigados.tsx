import { useEffect, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { useQueryClient } from '@tanstack/react-query'
import { ExternalLink, Gavel, RotateCcw } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import {
  FiltrosCastigados,
  filtroBase,
  hayFiltros,
  leerFiltros,
  type FiltrosUrl,
  type Opcion,
} from '@/features/disciplina/castigados/FiltrosCastigados'
import { ModalPublicarSancion } from '@/features/disciplina/castigados/ModalPublicarSancion'
import { TablaCastigados } from '@/features/disciplina/castigados/TablaCastigados'
import { clavesSanciones, usePublicarSancion, useSanciones } from '@/features/disciplina/expedientes/api'
import type { Sancion } from '@/features/disciplina/expedientes/tipos'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { ApiError } from '@/lib/api/ApiError'
import { PaginaSinPermiso } from '@/pages/PaginaSinPermiso'

/** Sanciones por página de la lista. */
const TAMANO_PAGINA = 20
const formatoEntero = new Intl.NumberFormat('es-MX')

const vacia: Record<FiltrosUrl['estado'], string> = {
  vigentes: 'No hay sanciones vigentes',
  'no-vigentes': 'No hay sanciones cumplidas ni revocadas',
  todas: 'No hay sanciones registradas',
}

/**
 * Opciones de un combo sacadas del `contexto` de las sanciones (DEC-289 [PROPUESTA]): la Comisión no puede
 * consultar `GET /categorias` ni `GET /clubes`. Sin duplicados ni `null`, por nombre.
 */
function opcionesDe(sanciones: Sancion[], campo: 'categoria' | 'club'): Opcion[] {
  const porId = new Map<string, Opcion>()
  for (const { contexto } of sanciones) {
    const referencia = contexto[campo]
    if (referencia?.nombre) {
      porId.set(referencia.id, { id: referencia.id, nombre: referencia.nombre })
    }
  }
  return [...porId.values()].sort((a, b) => a.nombre.localeCompare(b.nombre, 'es'))
}

/**
 * Página de la ruta `/app/disciplina/castigados` (B-20.2, UI-016). Exige consultar expedientes; el backend
 * decide el alcance.
 */
export function PantallaCastigados() {
  return (
    <ConPermiso permiso="disciplina.expediente:CONSULTAR" alternativa={<PaginaSinPermiso rutaInicio="/app" />}>
      <ListaCastigados />
    </ConPermiso>
  )
}

/**
 * Lista de castigados de todos los sujetos y su publicación en el portal (B-20.2, UI-016, RF-066, RF-068,
 * RF-145, DEC-288, DEC-289): filtros en la URL, contadores, tabla paginada y confirmación de publicación.
 *
 * Refs: B-20.2, UI-016, RF-066, RF-068, RF-145, DEC-288, DEC-289
 */
function ListaCastigados() {
  const [parametros, setParametros] = useSearchParams()
  const filtros = leerFiltros(parametros)
  const base = filtroBase(filtros)
  const indicePagina = filtros.pagina - 1
  const lista = useSanciones({
    ...base,
    categoriaId: filtros.categoria,
    clubId: filtros.club,
    pagina: indicePagina,
    tamano: TAMANO_PAGINA,
  })
  // Con más de 100 sanciones las opciones salen solo de las 100 más recientes (tamano máximo del API).
  const opciones = useSanciones({ ...base, tamano: 100 })
  const vigentes = useSanciones({ vigente: true, tamano: 1 })
  const publicadas = useSanciones({ vigente: true, publicada: true, tamano: 1 })
  const cliente = useQueryClient()
  const publicar = usePublicarSancion()
  const [elegida, setElegida] = useState<Sancion | null>(null)
  const [errorModal, setErrorModal] = useState<string | null>(null)
  const [mensaje, setMensaje] = useState('')
  const avisoRef = useRef<HTMLParagraphElement>(null)

  const datos = lista.data
  const filas = datos?.contenido ?? []
  const contenidoOpciones = opciones.data?.contenido ?? []

  const actualizar = (cambios: Partial<Record<'estado' | 'publicacion' | 'sujeto' | 'categoria' | 'club' | 'pagina', string>>) =>
    setParametros(
      (actuales) => {
        const nuevos = new URLSearchParams(actuales)
        if (!('pagina' in cambios)) {
          nuevos.delete('pagina')
        }
        for (const [clave, valor] of Object.entries(cambios)) {
          if (valor) {
            nuevos.set(clave, valor)
          } else {
            nuevos.delete(clave)
          }
        }
        return nuevos
      },
      { replace: true },
    )
  const restablecer = () => setParametros(new URLSearchParams(), { replace: true })
  const irAPagina = (numero: number) => actualizar({ pagina: numero > 1 ? String(numero) : '' })

  // Si la página quedó vacía (cambió la lista), se vuelve a la última con filas.
  useEffect(() => {
    if (datos && datos.contenido.length === 0 && indicePagina > 0) {
      setParametros(
        (actuales) => {
          const nuevos = new URLSearchParams(actuales)
          if (datos.totalPaginas > 1) {
            nuevos.set('pagina', String(datos.totalPaginas))
          } else {
            nuevos.delete('pagina')
          }
          return nuevos
        },
        { replace: true },
      )
    }
  }, [datos, indicePagina, setParametros])

  // El aviso recibe el foco tras publicar: el botón que abrió el modal ya no está (como DEC-127). Corre
  // después de que `useDialogoModal` devuelva el foco a ese botón al desmontarse.
  useEffect(() => {
    if (mensaje) {
      avisoRef.current?.focus()
    }
  }, [mensaje])

  const cerrarModal = () => {
    setElegida(null)
    setErrorModal(null)
    publicar.reset()
  }

  const confirmarPublicacion = () => {
    if (!elegida) {
      return
    }
    setErrorModal(null)
    publicar.mutate(elegida.id, {
      onSuccess: (sancion) => {
        setMensaje(`Sanción ${sancion.expediente.folio} publicada en el portal.`)
        cerrarModal()
      },
      onError: (error) => {
        if (!(error instanceof ApiError)) {
          setErrorModal('No se pudo publicar la sanción. Revisa tu conexión e intenta de nuevo.')
          return
        }
        setErrorModal(error.message)
        if (error.estado === 404 || error.estado === 409) {
          void cliente.invalidateQueries({ queryKey: clavesSanciones.listas })
        }
      },
    })
  }

  const total = datos?.totalElementos ?? 0
  const desde = indicePagina * TAMANO_PAGINA + 1
  const hasta = indicePagina * TAMANO_PAGINA + filas.length
  const conteo = (consulta: typeof vigentes) =>
    consulta.isError ? '—' : consulta.data ? formatoEntero.format(consulta.data.totalElementos) : '…'

  return (
    <div className="flex min-w-0 flex-col gap-6">
      <header className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
        <div className="flex flex-col gap-2">
          <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Lista de castigados</h1>
          <p className="max-w-3xl text-body-md text-text-muted">
            Sanciones de jugadores, equipos y clubes. Publica en el portal las vigentes que la Liga debe dar a
            conocer.
          </p>
        </div>
        <a
          href="/sanciones"
          target="_blank"
          rel="noopener noreferrer"
          className="inline-flex min-h-11 w-fit shrink-0 items-center gap-2 text-label-md text-primary underline-offset-2 hover:underline"
        >
          Ver en el portal
          <ExternalLink aria-hidden="true" className="size-4" />
          <span className="sr-only">(se abre en otra pestaña)</span>
        </a>
      </header>

      <dl className="flex flex-wrap gap-x-10 gap-y-3 border-y border-border py-4">
        <div className="flex flex-col gap-1">
          <dt className="text-label-sm uppercase tracking-wide text-text-muted">Sanciones vigentes</dt>
          <dd className="font-mono text-headline-md tabular-nums text-text-main">{conteo(vigentes)}</dd>
        </div>
        <div className="flex flex-col gap-1">
          <dt className="text-label-sm uppercase tracking-wide text-text-muted">Publicadas en el portal</dt>
          <dd className="font-mono text-headline-md tabular-nums text-text-main">
            {conteo(publicadas)} <span className="text-body-md text-text-muted">de {conteo(vigentes)}</span>
          </dd>
        </div>
      </dl>

      <FiltrosCastigados
        filtros={filtros}
        categorias={opcionesDe(contenidoOpciones, 'categoria')}
        clubes={opcionesDe(contenidoOpciones, 'club')}
        sinOpciones={opciones.isError}
        onCambiar={(clave, valor) => actualizar({ [clave]: valor })}
        onRestablecer={restablecer}
      />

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

      <section aria-label="Sanciones" className="flex flex-col gap-3">
        {lista.isPending ? (
          <EstadoCarga etiqueta="Cargando sanciones…" filas={4} columnas={6} />
        ) : lista.isError ? (
          <ErrorConsulta error={lista.error} onReintentar={() => void lista.refetch()} />
        ) : filas.length === 0 ? (
          hayFiltros(filtros) ? (
            <EstadoVacio
              icono={Gavel}
              titulo="No hay sanciones con estos filtros"
              accion={
                <Button variante="secundario" icono={RotateCcw} onClick={restablecer}>
                  Restablecer
                </Button>
              }
            />
          ) : (
            <EstadoVacio icono={Gavel} titulo={vacia[filtros.estado]} />
          )
        ) : (
          <>
            <TablaCastigados
              sanciones={filas}
              descripcion="Sanciones de la lista de castigados"
              onPublicar={(sancion) => {
                setMensaje('')
                setElegida(sancion)
              }}
            />
            <div className="flex flex-wrap items-center justify-between gap-2">
              <span className="order-first w-full text-center text-body-sm text-text-muted sm:order-none sm:w-auto">
                Mostrando {desde}–{hasta} de {formatoEntero.format(total)}
              </span>
              {(datos?.totalPaginas ?? 0) > 1 && (
                <div className="flex gap-2">
                  <Button variante="secundario" disabled={indicePagina === 0} onClick={() => irAPagina(filtros.pagina - 1)}>
                    Anterior
                  </Button>
                  <Button
                    variante="secundario"
                    disabled={filtros.pagina >= (datos?.totalPaginas ?? 1)}
                    onClick={() => irAPagina(filtros.pagina + 1)}
                  >
                    Siguiente
                  </Button>
                </div>
              )}
            </div>
          </>
        )}
      </section>

      {elegida && (
        <ModalPublicarSancion
          sancion={elegida}
          procesando={publicar.isPending}
          error={errorModal}
          onConfirmar={confirmarPublicacion}
          onCancelar={cerrarModal}
        />
      )}
    </div>
  )
}
