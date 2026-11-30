import { ClipboardCheck, EyeOff, Goal, RotateCcw, ShieldCheck } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { sumarDias } from '@/features/canchas/fechas'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { FiltrosPortal } from '@/features/portal/FiltrosPortal'
import { ListaResultados } from '@/features/portal/ListaResultados'
import { NavegadorSemana } from '@/features/portal/NavegadorSemana'
import { SinTemporada } from '@/features/portal/SinTemporada'
import { useResultadosPublicos, useTemporadaPublica } from '@/features/portal/api'
import {
  ajustarATemporada,
  cambiosDeFiltro,
  contarFiltros,
  useFiltrosPortal,
} from '@/features/portal/filtros'
import { conCantidad, nombreTemporada } from '@/features/portal/formato'
import { useOpcionesEquipo } from '@/features/portal/useOpcionesEquipo'
import { esNoEncontrado } from '@/lib/api/errores'

/** Días que avanzan o retroceden las flechas del rango de resultados (DEC-253). */
const PASO_DIAS = 7

/**
 * Resultados oficiales del portal (ruta `/resultados`, F-03). Sin parámetros pide el rango por
 * omisión del backend (los últimos 7 días, DEC-249) y toma `desde` y `hasta` de la respuesta; las
 * flechas mueven ese rango 7 días (`?desde&hasta`) y «Esta semana» vuelve al rango por omisión
 * (DEC-253). Filtros como la programación, con las opciones de equipo de los propios resultados
 * (DEC-254). Muestra el total del rango, sin paginación (DEC-255). Solo resultados con cédula
 * aprobada y sin datos personales (VAL-014, RNF-012).
 *
 * Refs: H-19.2, F-03, UI-020, RF-056, RF-083, RF-089, VAL-014, RNF-012, DEC-252 a DEC-255, DEC-257
 */
export function PortalResultados() {
  const temporada = useTemporadaPublica()
  const { filtros, actualizar } = useFiltrosPortal()
  const sinTemporada = temporada.isError && esNoEncontrado(temporada.error)

  const rangoUrl = { desde: filtros.desde, hasta: filtros.hasta }
  const seleccion = ajustarATemporada(filtros, temporada.data)
  const resultados = useResultadosPublicos(
    { ...rangoUrl, ...seleccion },
    { enabled: temporada.isSuccess },
  )
  const { equipos } = useOpcionesEquipo(
    rangoUrl,
    seleccion.categoriaId,
    seleccion.grupoId,
    'resultados',
    { enabled: temporada.isSuccess },
  )

  /* El rango que se muestra es el de la URL o, sin ella, el que aplicó el backend. */
  const desde = filtros.desde ?? resultados.data?.desde
  const hasta = filtros.hasta ?? resultados.data?.hasta
  const moverRango = (dias: number) => {
    if (desde && hasta) {
      actualizar({ desde: sumarDias(desde, dias), hasta: sumarDias(hasta, dias) })
    }
  }
  const limpiarFiltros = () =>
    actualizar({ categoria: undefined, grupo: undefined, equipo: undefined })
  const conFiltros = contarFiltros(seleccion) > 0

  let contenido
  if (temporada.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando los resultados…" />
  } else if (sinTemporada) {
    contenido = <SinTemporada />
  } else if (temporada.isError) {
    contenido = (
      <ErrorConsulta error={temporada.error} onReintentar={() => void temporada.refetch()} />
    )
  } else if (resultados.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando los resultados…" />
  } else if (resultados.isError) {
    contenido = (
      <ErrorConsulta error={resultados.error} onReintentar={() => void resultados.refetch()} />
    )
  } else if (resultados.data.resultados.length === 0) {
    contenido = (
      <EstadoVacio
        titulo={
          conFiltros
            ? 'No hay resultados oficiales en estas fechas con estos filtros'
            : 'No hay resultados oficiales en estas fechas'
        }
        descripcion="Un marcador aparece cuando se aprueba la cédula arbitral del partido. Consulta otras fechas o la programación."
        icono={Goal}
        accion={
          conFiltros && (
            <Button variante="secundario" icono={RotateCcw} onClick={limpiarFiltros}>
              Limpiar filtros
            </Button>
          )
        }
      />
    )
  } else {
    contenido = <ListaResultados resultados={resultados.data.resultados} />
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Resultados"
        titulo="Resultados oficiales"
        temporada={temporada.data ? nombreTemporada(temporada.data.nombre) : undefined}
        descripcion="Marcadores de los partidos con cédula arbitral aprobada, sin datos personales."
        complemento={
          temporada.isSuccess && (
            <NavegadorSemana
              desde={desde}
              hasta={hasta}
              onAnterior={() => moverRango(-PASO_DIAS)}
              onSiguiente={() => moverRango(PASO_DIAS)}
              onActual={() => actualizar({ desde: undefined, hasta: undefined })}
              esActual={!filtros.desde}
            />
          )
        }
      />

      {temporada.isSuccess && (
        <FiltrosPortal
          categorias={temporada.data.categorias}
          equipos={equipos}
          filtros={seleccion}
          onCambiar={(filtro, valor) => actualizar(cambiosDeFiltro(filtro, valor))}
          onLimpiar={limpiarFiltros}
        />
      )}

      <AvisoPublicacion>
        <span className="font-medium">
          Solo se publican resultados oficiales.
        </span>{' '}
        Un marcador aparece cuando la cédula arbitral está aprobada; el portal no
        expone datos personales.
      </AvisoPublicacion>

      <section
        id="resultados"
        aria-labelledby="titulo-resultados"
        className="mt-8 scroll-mt-20"
      >
        <div className="mb-4 flex flex-wrap items-baseline justify-between gap-2">
          <h2 id="titulo-resultados" className="text-headline-lg text-text-main">
            Resultados publicados
          </h2>
          <p aria-live="polite" className="font-mono text-mono-data text-text-muted">
            {resultados.isSuccess &&
              conCantidad(
                resultados.data.resultados.length,
                'resultado oficial',
                'resultados oficiales',
              )}
          </p>
        </div>
        {contenido}
      </section>

      <section aria-labelledby="titulo-lectura" className="mt-8">
        <h2 id="titulo-lectura" className="text-headline-lg text-text-main">
          Qué encontrarás en los resultados
        </h2>
        <p className="mt-1 max-w-3xl text-body-md text-text-muted">
          Cada marcador conserva su carácter oficial y se distingue de los
          indicadores calculados, como la tabla de posiciones.
        </p>

        <div className="mt-4 grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
          <article className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <ClipboardCheck aria-hidden="true" className="size-5" />
            </span>
            <h3 className="text-headline-sm text-text-main">Marcador oficial</h3>
            <p className="text-body-md text-text-muted">
              El resultado se publica cuando la cédula arbitral del partido está
              aprobada.
            </p>
          </article>

          <article className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <ShieldCheck aria-hidden="true" className="size-5" />
            </span>
            <h3 className="text-headline-sm text-text-main">
              Resultado por default
            </h3>
            <p className="text-body-md text-text-muted">
              Cuando el reglamento lo determine, el marcador se identifica como
              «Por default».
            </p>
          </article>

          <article className="flex flex-col gap-2 rounded-lg border border-border bg-surface p-5">
            <span className="grid size-10 place-items-center rounded-md bg-primary/10 text-primary">
              <EyeOff aria-hidden="true" className="size-5" />
            </span>
            <h3 className="text-headline-sm text-text-main">Sin datos personales</h3>
            <p className="text-body-md text-text-muted">
              Se muestran equipos y marcadores; no se exponen datos de
              jugadores.
            </p>
          </article>
        </div>
      </section>
    </div>
  )
}
