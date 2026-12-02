import { useEffect } from 'react'
import { Link, useSearchParams } from 'react-router'
import { ArrowRight, Megaphone } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { AvisoPublicacion } from '@/features/portal/AvisoPublicacion'
import { EncabezadoPortal } from '@/features/portal/EncabezadoPortal'
import { PaginacionPortal } from '@/features/portal/PaginacionPortal'
import { useComunicadosPublicos } from '@/features/portal/api'
import { leerPagina } from '@/features/portal/filtros'
import { formatearFechaDeInstante } from '@/features/portal/formato'
import type { ComunicadoResumen } from '@/features/portal/tipos'

function TarjetaComunicado({ comunicado }: { comunicado: ComunicadoResumen }) {
  const idTitulo = `titulo-comunicado-${comunicado.id}`

  return (
    <li>
      <article
        aria-labelledby={idTitulo}
        className="flex h-full flex-col gap-2 rounded-lg border border-border bg-surface p-5"
      >
        {comunicado.publicadoEn && (
          <time
            dateTime={comunicado.publicadoEn}
            className="font-mono text-mono-data text-text-muted"
          >
            {formatearFechaDeInstante(comunicado.publicadoEn)}
          </time>
        )}
        <h3 id={idTitulo} className="text-headline-sm text-balance break-words text-text-main">
          {comunicado.titulo}
        </h3>
        <p className="text-body-md break-words text-text-muted">{comunicado.resumen}</p>
        <Link
          to={`/comunicados/${encodeURIComponent(comunicado.id)}`}
          className="mt-auto inline-flex min-h-11 items-center gap-1.5 self-start rounded-md text-label-md text-primary underline-offset-2 hover:underline"
        >
          Leer comunicado
          <span className="sr-only">: {comunicado.titulo}</span>
          <ArrowRight aria-hidden="true" className="size-4" />
        </Link>
      </article>
    </li>
  )
}

/**
 * Comunicados del portal (ruta `/comunicados`, B-10) [PROPUESTA] (DEC-282): tarjetas con título,
 * fecha de publicación (si la hay) y resumen, del más reciente al más antiguo, con enlace al detalle.
 * La página va en `?pagina=` empezando en 1 (en el API empieza en 0); un valor inválido o fuera de
 * rango vuelve a la página 1. No depende de la temporada publicada.
 *
 * Refs: B-26.2, B-10, UI-020, RF-086, RF-056, DEC-277, DEC-282
 */
export function PortalComunicados() {
  const [parametros, setParametros] = useSearchParams()
  const pagina = leerPagina(parametros.get('pagina'))
  const comunicados = useComunicadosPublicos(pagina - 1)
  const totalPaginas = comunicados.data?.totalPaginas ?? 0
  const fueraDeRango = comunicados.isSuccess && pagina > 1 && pagina > totalPaginas

  const irAPagina = (nueva: number, reemplazar = false) => {
    setParametros(
      (actuales) => {
        const siguientes = new URLSearchParams(actuales)
        if (nueva > 1) {
          siguientes.set('pagina', String(nueva))
        } else {
          siguientes.delete('pagina')
        }
        return siguientes
      },
      { replace: reemplazar },
    )
  }

  /* Una página inválida o que ya no existe se cambia por la 1 sin dejarla en el historial. */
  const parametroPagina = parametros.get('pagina')
  const paginaInvalida = parametroPagina !== null && String(pagina) !== parametroPagina
  useEffect(() => {
    if (paginaInvalida || fueraDeRango) {
      setParametros(
        (actuales) => {
          const siguientes = new URLSearchParams(actuales)
          siguientes.delete('pagina')
          return siguientes
        },
        { replace: true },
      )
    }
  }, [paginaInvalida, fueraDeRango, setParametros])

  let contenido
  if (comunicados.isPending || fueraDeRango) {
    contenido = <EstadoCarga etiqueta="Cargando los comunicados…" columnas={2} />
  } else if (comunicados.isError) {
    contenido = (
      <ErrorConsulta error={comunicados.error} onReintentar={() => void comunicados.refetch()} />
    )
  } else if (comunicados.data.contenido.length === 0) {
    contenido = (
      <EstadoVacio
        titulo="Aún no hay comunicados publicados"
        descripcion="Los avisos de la Liga aparecen aquí cuando se aprueban para su publicación."
        icono={Megaphone}
      />
    )
  } else {
    contenido = (
      <>
        <ul className="grid gap-4 md:grid-cols-2">
          {comunicados.data.contenido.map((comunicado) => (
            <TarjetaComunicado key={comunicado.id} comunicado={comunicado} />
          ))}
        </ul>
        <PaginacionPortal
          pagina={pagina}
          totalPaginas={totalPaginas}
          onCambiar={(nueva) => {
            irAPagina(nueva)
            window.scrollTo?.({ top: 0 })
          }}
        />
      </>
    )
  }

  return (
    <div className="mx-auto max-w-7xl px-4 py-8 sm:px-6 lg:px-8">
      <EncabezadoPortal
        seccion="Comunicados"
        titulo="Comunicados de la Liga"
        descripcion="Avisos oficiales publicados por la Liga, del más reciente al más antiguo."
      />

      <section aria-labelledby="titulo-comunicados" className="mt-8">
        <h2 id="titulo-comunicados" className="mb-4 text-headline-lg text-text-main">
          Comunicados publicados
        </h2>
        {contenido}
      </section>

      <AvisoPublicacion>
        <span className="font-medium">Solo se publican comunicados aprobados.</span>{' '}
        Cada comunicado se redacta y se aprueba por personas distintas antes de
        aparecer en el portal.
      </AvisoPublicacion>
    </div>
  )
}
