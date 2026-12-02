import { ArrowDown, CalendarRange } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { EnlaceGrupo } from '@/features/portal/EnlaceGrupo'
import { ListaCalendario } from '@/features/portal/ListaCalendario'
import { SelectorGrupo } from '@/features/portal/SelectorGrupo'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { useCalendarioPublico, useTemporadaPublica } from '@/features/portal/api'
import {
  anclaJornada,
  etiquetaCategoriaGrupo,
  jornadaActual,
  nombreTemporada,
} from '@/features/portal/formato'
import { useGrupoPublico } from '@/features/portal/useGrupoPublico'
import { esNoEncontrado } from '@/lib/api/errores'

/**
 * Calendario del portal (ruta `/calendario`, B-10): toda la temporada de un grupo, por jornada
 * publicada [PROPUESTA] (DEC-281). La categoría y el grupo se eligen como en la tabla
 * (`useGrupoPublico`, `?grupo=<id>`), con un enlace a la tabla del mismo grupo. La jornada actual es
 * la primera cuyo último día es hoy o posterior, y un enlace lleva a ella. Solo pinta lo que devuelve
 * el backend: jornadas aprobadas, sin cancelados ni datos personales (RF-056, VAL-014).
 *
 * Refs: B-26.2, B-10, UI-020, RF-085, RF-037, RF-056, VAL-014, DEC-252, DEC-257, DEC-276, DEC-281
 */
export function PortalCalendario() {
  const temporada = useTemporadaPublica()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)
  const {
    categorias,
    categoria,
    grupoId,
    consulta: calendario,
    cargando,
    avisoGrupo,
    alCambiarCategoria,
    alCambiarGrupo,
  } = useGrupoPublico(temporada.data, useCalendarioPublico)

  const actualId = calendario.data ? jornadaActual(calendario.data.jornadas) : undefined

  let contenido
  if (temporada.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando el calendario…" />
  } else if (sinTemporada) {
    contenido = (
      <SinTemporada descripcion="El calendario por jornada aparece cuando la Liga publica la temporada." />
    )
  } else if (temporada.isError) {
    contenido = (
      <ErrorConsulta error={temporada.error} onReintentar={() => void temporada.refetch()} />
    )
  } else if (!categoria) {
    contenido = (
      <EstadoVacio
        titulo="La temporada aún no tiene categorías publicadas"
        descripcion="El calendario aparece cuando la Liga registra categorías y grupos en la temporada."
        icono={CalendarRange}
      />
    )
  } else if (!grupoId) {
    contenido = (
      <EstadoVacio
        titulo="Esta categoría aún no tiene grupos"
        descripcion="Elige otra categoría para consultar su calendario."
        icono={CalendarRange}
      />
    )
  } else if (cargando) {
    contenido = <EstadoCarga etiqueta="Cargando el calendario…" />
  } else if (calendario.isError || !calendario.data) {
    contenido = (
      <ErrorConsulta error={calendario.error} onReintentar={() => void calendario.refetch()} />
    )
  } else {
    const { grupo, jornadas } = calendario.data

    contenido = (
      <div className="flex flex-col gap-4">
        <div className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1">
          <h2 id="titulo-calendario" className="text-headline-lg text-balance text-text-main">
            {etiquetaCategoriaGrupo(grupo.categoria, grupo)}
          </h2>
          <div className="flex flex-wrap items-center gap-x-5">
            {actualId && (
              <a
                href={`#${anclaJornada(actualId)}`}
                className="inline-flex min-h-11 items-center gap-1.5 rounded-md text-label-md text-primary underline-offset-2 hover:underline"
              >
                <ArrowDown aria-hidden="true" className="size-4" />
                Ir a la jornada actual
              </a>
            )}
            <EnlaceGrupo ruta="/tabla" grupoId={grupoId}>
              Ver tabla de posiciones
            </EnlaceGrupo>
          </div>
        </div>

        {jornadas.length === 0 ? (
          <EstadoVacio
            titulo="Este grupo aún no tiene jornadas publicadas"
            descripcion="Las jornadas aparecen cuando el Presidente aprueba su programación."
            icono={CalendarRange}
          />
        ) : (
          <ListaCalendario jornadas={jornadas} actualId={actualId} />
        )}
      </div>
    )
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Calendario"
        titulo="Calendario por jornada"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Todas las jornadas publicadas del grupo, con sus partidos, resultados oficiales y descansos."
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
        id="calendario"
        aria-labelledby={calendario.isSuccess ? 'titulo-calendario' : undefined}
        aria-label={calendario.isSuccess ? undefined : 'Calendario publicado'}
        className="mt-8 scroll-mt-20"
      >
        {contenido}
      </section>

      <AvisoPublicacion>
        <span className="font-medium">Solo se publican jornadas aprobadas.</span>{' '}
        Las fechas y horarios pueden cambiar si un partido se reprograma; el
        marcador aparece cuando la cédula arbitral se aprueba.
      </AvisoPublicacion>
    </div>
  )
}
