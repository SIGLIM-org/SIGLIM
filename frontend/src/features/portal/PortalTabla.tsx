import { useState } from 'react'
import { Trophy, Users } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { InsigniaNoOficial } from '@/components/ui/InsigniaNoOficial'
import { Pestanas } from '@/components/ui/Pestanas'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { EstadisticasJugadores } from '@/features/portal/EstadisticasJugadores'
import { EnlaceGrupo } from '@/features/portal/EnlaceGrupo'
import { SelectorGrupo } from '@/features/portal/SelectorGrupo'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { TablaPosiciones } from '@/features/portal/TablaPosiciones'
import { useTablaPublica, useTemporadaPublica } from '@/features/portal/api'
import { etiquetaCategoriaGrupo, nombreTemporada } from '@/features/portal/formato'
import { useGrupoPublico } from '@/features/portal/useGrupoPublico'
import { esNoEncontrado } from '@/lib/api/errores'

type Vista = 'equipos' | 'jugadores'

/** Las dos vistas de la pantalla de estadísticas B-01: la tabla del grupo y el goleo de sus jugadores. */
const VISTAS = [
  { valor: 'equipos', etiqueta: 'Equipos', icono: Trophy },
  { valor: 'jugadores', etiqueta: 'Jugadores', icono: Users },
] as const

/**
 * Tabla de posiciones del portal (ruta `/tabla`, F-04). Se elige categoría y grupo de la temporada
 * publicada; por omisión, la primera categoría por orden y su primer grupo, con `?grupo=<id>` en la
 * URL (DEC-252, DEC-256). Un grupo que ya no es público (404 o enlace viejo) vuelve al primero de la
 * categoría con un aviso (`useGrupoPublico`). Con parámetros de demostración la tabla se rotula
 * «No oficial» (DEC-72). Es un indicador calculado a partir de los resultados oficiales (RN-022).
 * La pestaña «Jugadores» muestra el goleo y la disciplina del mismo grupo (B-17.2, DEC-273).
 *
 * Refs: H-19.2, B-26.2, F-04, UI-012, UI-020, RF-084, RF-089, RN-022, DEC-72, DEC-252, DEC-256,
 * DEC-257, DEC-281, B-17.2, RF-145, DEC-273
 */
export function PortalTabla() {
  const temporada = useTemporadaPublica()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)
  const {
    categorias,
    categoria,
    grupoId,
    consulta: tabla,
    cargando,
    avisoGrupo,
    alCambiarCategoria,
    alCambiarGrupo,
  } = useGrupoPublico(temporada.data, useTablaPublica)
  /* La tabla se sigue pidiendo en «Jugadores»: su 404 es lo que descarta un grupo que dejó de ser público. */
  const [vista, setVista] = useState<Vista>('equipos')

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
  if (cargando || !grupoId) {
    contenidoTabla = <EstadoCarga etiqueta="Cargando la tabla de posiciones…" columnas={5} />
  } else if (tabla.isError || !tabla.data) {
    contenidoTabla = (
      <ErrorConsulta error={tabla.error} onReintentar={() => void tabla.refetch()} />
    )
  } else {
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
        <p className="-mt-2">
          <EnlaceGrupo ruta="/calendario" grupoId={grupoId}>
            Ver calendario
          </EnlaceGrupo>
        </p>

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
        <SelectorGrupo
          categorias={categorias}
          categoria={categoria}
          grupoId={grupoId}
          avisoGrupo={avisoGrupo}
          onCategoria={alCambiarCategoria}
          onGrupo={alCambiarGrupo}
        />
      )}

      <section
        id="tabla"
        aria-label={contenido ? 'Tabla publicada' : 'Estadísticas publicadas'}
        className="mt-8 scroll-mt-20"
      >
        {contenido}

        {!contenido && grupoId && (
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
              <EstadisticasJugadores
                key={grupoId}
                grupoId={grupoId}
                activa={vista === 'jugadores'}
              />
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
