import { useCallback, useEffect, useId, useState } from 'react'
import { useSearchParams } from 'react-router'
import { Info, Trophy, Users } from 'lucide-react'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { Pestanas } from '@/components/ui/Pestanas'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { EstadisticasJugadores } from '@/features/portal/EstadisticasJugadores'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { TablaPosiciones } from '@/features/portal/TablaPosiciones'
import { useTablaPublica, useTemporadaPublica } from '@/features/portal/api'
import { esUuid } from '@/features/portal/filtros'
import { etiquetaCategoriaGrupo, nombreGrupo, nombreTemporada } from '@/features/portal/formato'
import type { CategoriaPublica } from '@/features/portal/tipos'
import { esNoEncontrado } from '@/lib/api/errores'

type Vista = 'equipos' | 'jugadores'

/** Las dos vistas de la pantalla de estadísticas B-01: la tabla del grupo y el goleo de sus jugadores. */
const VISTAS = [
  { valor: 'equipos', etiqueta: 'Equipos', icono: Trophy },
  { valor: 'jugadores', etiqueta: 'Jugadores', icono: Users },
] as const

/** Primer grupo de la lista de categorías que no se sabe que dejó de ser público. */
function primerGrupo(categorias: (CategoriaPublica | undefined)[], descartados: string[]) {
  for (const categoria of categorias) {
    const grupo = categoria?.grupos.find(({ id }) => !descartados.includes(id))
    if (grupo) {
      return grupo.id
    }
  }

  return undefined
}

/**
 * Tabla de posiciones del portal (ruta `/tabla`, F-04). Se elige categoría y grupo de la temporada
 * publicada; por omisión, la primera categoría por orden y su primer grupo, con `?grupo=<id>` en la
 * URL (DEC-252, DEC-256). Un grupo que ya no es público (404 o enlace viejo) vuelve al primero de la
 * categoría con un aviso. Con parámetros de demostración la tabla se rotula «No oficial» (DEC-72). Es
 * un indicador calculado a partir de los resultados oficiales (RN-022).
 *
 * Refs: H-19.2, F-04, UI-012, UI-020, RF-084, RF-089, RN-022, DEC-72, DEC-252, DEC-256, DEC-257
 */
export function PortalTabla() {
  const id = useId()
  const temporada = useTemporadaPublica()
  const [parametros, setParametros] = useSearchParams()
  const [categoriaSinGrupos, setCategoriaSinGrupos] = useState<string>()
  const [descartados, setDescartados] = useState<string[]>([])
  const [avisoGrupo, setAvisoGrupo] = useState(false)
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)

  const categorias = temporada.data?.categorias ?? []
  const categoriaDe = (grupoId?: string) =>
    categorias.find(({ grupos }) => grupos.some(({ id: idGrupo }) => idGrupo === grupoId))

  const parametroGrupo = parametros.get('grupo')
  const grupoUrl = esUuid(parametroGrupo) ? parametroGrupo : undefined
  const grupoUrlValido =
    grupoUrl && categoriaDe(grupoUrl) && !descartados.includes(grupoUrl) ? grupoUrl : undefined
  const grupoId = categoriaSinGrupos
    ? undefined
    : (grupoUrlValido ?? primerGrupo([categoriaDe(grupoUrl), categorias[0]], descartados))
  const categoria = categoriaSinGrupos
    ? categorias.find(({ id: idCategoria }) => idCategoria === categoriaSinGrupos)
    : (categoriaDe(grupoId) ?? categorias[0])

  const [vista, setVista] = useState<Vista>('equipos')
  /* Cada pestaña pide lo suyo: la tabla no se consulta mientras se ven las estadísticas. */
  const tabla = useTablaPublica(grupoId, {
    enabled: temporada.isSuccess && vista === 'equipos',
  })
  const grupoNoPublico = tabla.isError && esNoEncontrado(tabla.error)

  const elegirGrupo = useCallback(
    (nuevo: string | undefined) => {
      setParametros(
        (actuales) => {
          const siguientes = new URLSearchParams(actuales)
          if (nuevo) {
            siguientes.set('grupo', nuevo)
          } else {
            siguientes.delete('grupo')
          }
          return siguientes
        },
        { replace: true },
      )
    },
    [setParametros],
  )

  /* Un grupo que respondió 404 ya no es público: se descarta y se elige otro. */
  useEffect(() => {
    if (grupoNoPublico && grupoId && !descartados.includes(grupoId)) {
      setDescartados((actuales) => [...actuales, grupoId])
    }
  }, [grupoNoPublico, grupoId, descartados])

  /* Si la URL pide un grupo que no se puede mostrar, se reemplaza por el que se muestra y se avisa. */
  useEffect(() => {
    if (temporada.isSuccess && grupoUrl && grupoId && grupoUrl !== grupoId) {
      setAvisoGrupo(true)
      elegirGrupo(grupoId)
    }
  }, [temporada.isSuccess, grupoUrl, grupoId, elegirGrupo])

  const alCambiarCategoria = (idCategoria: string) => {
    const elegida = categorias.find(({ id: idOpcion }) => idOpcion === idCategoria)
    setAvisoGrupo(false)

    if (elegida?.grupos.length) {
      setCategoriaSinGrupos(undefined)
      elegirGrupo(elegida.grupos[0].id)
    } else {
      setCategoriaSinGrupos(idCategoria)
      elegirGrupo(undefined)
    }
  }

  const alCambiarGrupo = (idGrupo: string) => {
    setAvisoGrupo(false)
    elegirGrupo(idGrupo)
  }

  let contenido
  if (temporada.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando la tabla de posiciones…" columnas={5} />
  } else if (sinTemporada) {
    contenido = <SinTemporada />
  } else if (temporada.isError) {
    contenido = (
      <ErrorConsulta error={temporada.error} onReintentar={() => void temporada.refetch()} />
    )
  } else if (!categoria) {
    contenido = (
      <EstadoVacio
        titulo="La temporada aún no tiene categorías publicadas"
        descripcion="Las tablas aparecen cuando la Liga registra categorías y grupos en la temporada."
        icono={Trophy}
      />
    )
  } else if (!grupoId) {
    contenido = (
      <EstadoVacio
        titulo="Esta categoría aún no tiene grupos"
        descripcion="Elige otra categoría para consultar su tabla de posiciones."
        icono={Trophy}
      />
    )
  }

  let contenidoTabla
  const cargandoTabla =
    grupoId !== undefined &&
    (tabla.isPending || (grupoNoPublico && !descartados.includes(grupoId)))

  if (cargandoTabla) {
    contenidoTabla = <EstadoCarga etiqueta="Cargando la tabla de posiciones…" columnas={5} />
  } else if (tabla.isError) {
    contenidoTabla = (
      <ErrorConsulta error={tabla.error} onReintentar={() => void tabla.refetch()} />
    )
  } else if (tabla.data) {
    contenidoTabla = (
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <h2 id="titulo-tabla" className="text-headline-lg text-balance text-text-main">
            {etiquetaCategoriaGrupo(tabla.data.categoria, tabla.data.grupo)}
          </h2>
          {tabla.data.parametrosDemo && (
            <p className="flex flex-wrap items-center gap-2 text-body-md text-text-muted">
              <InsigniaNoOficial />
              Valores de demostración hasta que la Liga confirme su reglamento.
            </p>
          )}
        </div>

        {tabla.data.filas.length === 0 ? (
          <EstadoVacio
            titulo="Este grupo aún no tiene resultados oficiales"
            descripcion="La tabla se calcula a partir de los resultados con cédula arbitral aprobada."
            icono={Trophy}
          />
        ) : (
          <TablaPosiciones tabla={tabla.data} />
        )}
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Tabla de posiciones"
        titulo="Tabla de posiciones"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Posiciones por categoría y grupo y goleo de sus jugadores, calculados a partir de los resultados oficiales."
      />

      {temporada.isSuccess && categorias.length > 0 && (
        <section
          aria-label="Elegir categoría y grupo"
          className="mt-6 grid gap-4 rounded-lg border border-border bg-surface p-4 sm:grid-cols-2"
        >
          <CampoSeleccion
            id={`${id}-categoria`}
            etiqueta="Categoría"
            value={categoria?.id ?? ''}
            onChange={(evento) => alCambiarCategoria(evento.target.value)}
          >
            {categorias.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {opcion.nombre}
              </option>
            ))}
          </CampoSeleccion>

          <CampoSeleccion
            id={`${id}-grupo`}
            etiqueta="Grupo"
            value={grupoId ?? ''}
            disabled={!categoria?.grupos.length}
            onChange={(evento) => alCambiarGrupo(evento.target.value)}
          >
            {!categoria?.grupos.length && <option value="">Sin grupos</option>}
            {categoria?.grupos.map((opcion) => (
              <option key={opcion.id} value={opcion.id}>
                {nombreGrupo(opcion.nombre)}
              </option>
            ))}
          </CampoSeleccion>
        </section>
      )}

      {avisoGrupo && (
        <p
          role="status"
          className="mt-4 flex items-start gap-2 rounded-lg border border-info/30 bg-info/8 p-3 text-body-md text-info-strong"
        >
          <Info aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
          Ese grupo no está disponible; se muestra el primero de la categoría.
        </p>
      )}

      <section
        id="tabla"
        aria-label={contenido ? 'Estadísticas publicadas' : undefined}
        className="mt-8 scroll-mt-20"
      >
        {contenido}

        {!contenido && (
          <>
            <Pestanas
              etiqueta="Vista de las estadísticas"
              pestanas={VISTAS}
              activa={vista}
              onCambiar={(valor) => setVista(valor as Vista)}
            />

            <div
              role="tabpanel"
              id="panel-equipos"
              aria-labelledby="pestana-equipos"
              className={vista === 'equipos' ? 'mt-6 flex flex-col gap-4' : 'hidden'}
            >
              {contenidoTabla}
            </div>

            <div
              role="tabpanel"
              id="panel-jugadores"
              aria-labelledby="pestana-jugadores"
              className={vista === 'jugadores' ? 'mt-6 flex flex-col gap-4' : 'hidden'}
            >
              {grupoId && (
                <EstadisticasJugadores
                  key={grupoId}
                  grupoId={grupoId}
                  activa={vista === 'jugadores'}
                />
              )}
            </div>
          </>
        )}
      </section>

      <AvisoPublicacion>
        <span className="font-medium">La tabla y las estadísticas son indicadores calculados.</span>{' '}
        El resultado del partido es el dato oficial; las posiciones y las cifras de los jugadores
        se derivan de los resultados publicados.
      </AvisoPublicacion>
    </div>
  )
}
