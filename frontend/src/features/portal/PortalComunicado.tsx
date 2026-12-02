import { Link, useParams } from 'react-router'
import { ArrowLeft, Megaphone } from 'lucide-react'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { clasesBoton } from '@/components/ui/estilosBoton'
import { useComunicadoPublico } from '@/features/portal/api'
import { esUuid } from '@/features/portal/filtros'
import { formatearFechaDeInstante } from '@/features/portal/formato'
import { esNoEncontrado } from '@/lib/api/errores'

const clasesVolver =
  'inline-flex min-h-11 items-center gap-1.5 rounded-md text-label-md text-primary underline-offset-2 hover:underline'

/**
 * Detalle de un comunicado publicado (ruta `/comunicados/:id`) [PROPUESTA] (DEC-282): título, fecha
 * de publicación y cuerpo. El cuerpo es **texto plano**: se respetan sus saltos de línea y nunca se
 * interpreta como HTML. Un comunicado que no existe o no está publicado (404, o un id sin formato
 * UUID, que no se consulta) muestra que no está disponible con enlace a la lista.
 *
 * Refs: B-26.2, B-10, UI-020, RF-086, RF-056, DEC-277, DEC-282
 */
export function PortalComunicado() {
  const { id } = useParams()
  const idValido = esUuid(id) ? id : undefined
  const comunicado = useComunicadoPublico(idValido)

  let contenido
  if (!idValido || (comunicado.isError && esNoEncontrado(comunicado.error))) {
    contenido = (
      <EstadoVacio
        titulo="Este comunicado no está disponible"
        descripcion="Puede que el enlace esté incompleto o que el comunicado ya no esté publicado."
        icono={Megaphone}
        accion={
          <Link to="/comunicados" className={clasesBoton('secundario')}>
            Ver todos los comunicados
          </Link>
        }
      />
    )
  } else if (comunicado.isPending) {
    contenido = <EstadoCarga etiqueta="Cargando el comunicado…" filas={4} columnas={1} />
  } else if (comunicado.isError) {
    contenido = (
      <ErrorConsulta error={comunicado.error} onReintentar={() => void comunicado.refetch()} />
    )
  } else {
    const { titulo, cuerpo, publicadoEn } = comunicado.data

    contenido = (
      <article
        aria-labelledby="titulo-comunicado"
        className="rounded-lg border border-border bg-surface p-6 sm:p-8"
      >
        {publicadoEn && (
          <p className="text-body-md text-text-muted">
            Publicado el{' '}
            <time dateTime={publicadoEn} className="font-mono text-mono-data">
              {formatearFechaDeInstante(publicadoEn)}
            </time>
          </p>
        )}
        <h1
          id="titulo-comunicado"
          className="mt-2 text-display-lg-mobile text-balance break-words text-text-main sm:text-display-lg"
        >
          {titulo}
        </h1>
        <div className="mt-6 max-w-[70ch] text-body-lg break-words whitespace-pre-line text-text-main">
          {cuerpo}
        </div>
      </article>
    )
  }

  return (
    <div className="mx-auto max-w-4xl px-4 py-8 sm:px-6 lg:px-8">
      <Link to="/comunicados" className={`${clasesVolver} mb-4`}>
        <ArrowLeft aria-hidden="true" className="size-4" />
        Volver a comunicados
      </Link>
      {!(idValido && comunicado.isSuccess) && <h1 className="sr-only">Comunicado</h1>}
      {contenido}
    </div>
  )
}
