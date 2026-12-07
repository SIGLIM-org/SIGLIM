import { useId } from 'react'
import { useSearchParams } from 'react-router'
import { FileSpreadsheet, FileText, Lock, SearchX } from 'lucide-react'
import { Button } from '@/components/ui/Button'
import { CampoSeleccion } from '@/components/ui/CampoSeleccion'
import { ErrorConsulta } from '@/components/ui/ErrorConsulta'
import { EstadoCarga } from '@/components/ui/EstadoCarga'
import { EstadoVacio } from '@/components/ui/EstadoVacio'
import { PaginacionAuditoria } from '@/features/auditoria/PaginacionAuditoria'
import { useExportarReporte, useVistaReporte, type FormatoExportacion } from '@/features/reportes/api'
import { GRUPOS, REPORTES, reporteDeRuta, type DefinicionReporte } from '@/features/reportes/catalogo'
import { conValor, FiltrosReporte } from '@/features/reportes/FiltrosReporte'
import { formatearCelda, TablaReporte } from '@/features/reportes/TablaReporte'
import { ConPermiso } from '@/features/seguridad/ConPermiso'
import { useSesionActual } from '@/features/seguridad/ProveedorSesionActual'
import { tienePermiso } from '@/features/seguridad/permisos'
import { ApiError } from '@/lib/api/ApiError'
import { reintentarConsulta } from '@/lib/api/errores'

const EXPORTAR = 'reportes.reporte:EXPORTAR'
const TAMANO_INICIAL = 50
const formatoEntero = new Intl.NumberFormat('es-MX')

/**
 * Reportes (B-06, B-28.2, RF-091, RF-092, UI-021): elegir un reporte, filtrarlo, ver la vista
 * previa paginada y exportarlo a Excel o PDF. El reporte, sus filtros y la página viven en la URL;
 * la exportación lleva los filtros aplicados y todas las filas (convenciones §6.12). Solo se listan
 * los reportes que la sesión puede consultar; el backend decide el ámbito de las filas (ADR-0007).
 */
export function ConsultaReportes() {
  const id = useId()
  const { yo } = useSesionActual()
  const [url, setUrl] = useSearchParams()
  const solicitado = reporteDeRuta(url.get('reporte'))
  const pagina = Math.max(Number(url.get('pagina')) || 0, 0)
  const tamano = Number(url.get('tamano')) === 100 ? 100 : TAMANO_INICIAL

  const disponible = (definicion: DefinicionReporte) =>
    !definicion.permisoExtra || tienePermiso(yo.permisos, definicion.permisoExtra)
  const disponibles = REPORTES.filter(disponible)
  // DEF-12, O-2: un reporte de la URL que la cuenta no puede consultar no se toma como elegido;
  // así el selector no queda en otro reporte ni se muestran sus filtros.
  const reporte = solicitado && disponible(solicitado) ? solicitado : undefined
  const filtros = reporte
    ? conValor(Object.fromEntries(reporte.filtros.map(({ nombre }) => [nombre, url.get(nombre) ?? ''])))
    : {}

  const consulta = useVistaReporte(reporte ? { ruta: reporte.ruta, filtros, pagina, tamano } : undefined)
  const exportar = useExportarReporte()

  const navegar = (cambios: { reporte?: string; filtros?: Record<string, string>; pagina?: number; tamano?: number }) => {
    const siguiente = new URLSearchParams()
    const ruta = cambios.reporte ?? reporte?.ruta
    if (ruta) {
      siguiente.set('reporte', ruta)
    }
    for (const [clave, valor] of Object.entries(cambios.filtros ?? (cambios.reporte ? {} : filtros))) {
      siguiente.set(clave, valor)
    }
    if (cambios.pagina) {
      siguiente.set('pagina', String(cambios.pagina))
    }
    const tamanoNuevo = cambios.tamano ?? tamano
    if (tamanoNuevo !== TAMANO_INICIAL) {
      siguiente.set('tamano', String(tamanoNuevo))
    }
    exportar.reset()
    setUrl(siguiente)
  }

  const descargarComo = (formato: FormatoExportacion) => {
    if (reporte) {
      exportar.mutate({ ruta: reporte.ruta, codigo: reporte.codigo, filtros, formato })
    }
  }

  const vista = consulta.data
  const hayFiltros = Object.keys(filtros).length > 0
  const totalPaginas = vista ? Math.ceil(vista.totalElementos / tamano) : 0

  return (
    <div className="flex flex-col gap-6">
      <header>
        <h1 className="text-display-lg-mobile text-text-main sm:text-display-lg">Reportes</h1>
        <p className="mt-1 max-w-3xl text-body-md text-text-muted">
          Elige un reporte, filtra lo que necesitas y descárgalo en Excel o PDF. Ves solo los datos de
          tu ámbito.
        </p>
      </header>

      <section aria-label="Reporte y filtros" className="flex flex-col gap-4 rounded-lg border border-border bg-surface p-4">
        <div className="max-w-xl">
          <CampoSeleccion
            id={`${id}-reporte`}
            etiqueta="Reporte"
            value={reporte?.ruta ?? ''}
            ayuda={reporte?.descripcion}
            onChange={(evento) => navegar({ reporte: evento.target.value, filtros: {}, pagina: 0 })}
          >
            <option value="" disabled>
              Elige un reporte
            </option>
            {GRUPOS.map((grupo) => (
              <optgroup key={grupo} label={grupo}>
                {disponibles
                  .filter((opcion) => opcion.grupo === grupo)
                  .map((opcion) => (
                    <option key={opcion.ruta} value={opcion.ruta}>
                      {opcion.codigo} · {opcion.titulo}
                    </option>
                  ))}
              </optgroup>
            ))}
          </CampoSeleccion>
        </div>
        {reporte && reporte.filtros.length > 0 && (
          <div className="border-t border-border pt-4">
            <FiltrosReporte
              key={reporte.ruta}
              filtros={reporte.filtros}
              aplicados={filtros}
              onAplicar={(valores) => navegar({ filtros: valores, pagina: 0 })}
            />
          </div>
        )}
      </section>

      {!reporte && solicitado && (
        <EstadoVacio
          icono={Lock}
          titulo="No tienes permiso para consultar este reporte"
          descripcion="Elige otro reporte de la lista."
        />
      )}

      {!reporte && !solicitado && (
        <EstadoVacio
          icono={FileText}
          titulo="Elige un reporte para ver su vista previa"
          descripcion="La vista previa muestra las mismas columnas que el archivo que descargues."
        />
      )}

      {reporte && consulta.isPending && (
        <EstadoCarga etiqueta={`Generando ${reporte.titulo}…`} filas={8} columnas={6} />
      )}

      {reporte && consulta.isError && (
        <ErrorConsulta
          error={consulta.error}
          onReintentar={reintentarConsulta(0, consulta.error) ? () => void consulta.refetch() : undefined}
        />
      )}

      {reporte && !consulta.isError && vista && (
        <section aria-labelledby={`${id}-titulo`} className="flex flex-col gap-3">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-end sm:justify-between">
            <div>
              <h2 id={`${id}-titulo`} className="text-headline-md text-text-main">
                <span className="font-mono text-mono-data text-text-muted">{vista.codigo}</span>{' '}
                {vista.titulo}
              </h2>
              <p aria-live="polite" className="mt-1 text-body-sm text-text-muted">
                {vista.totalElementos === 1
                  ? '1 fila'
                  : `${formatoEntero.format(vista.totalElementos)} filas`}
                {' · generado el '}
                <span className="font-mono tabular-nums">{formatearCelda(vista.generadoEn).texto}</span>
              </p>
            </div>
            <ConPermiso permiso={EXPORTAR}>
              <div className="flex flex-col gap-2 sm:flex-row">
                <Button
                  variante="secundario"
                  icono={FileSpreadsheet}
                  disabled={vista.totalElementos === 0 || exportar.isPending}
                  cargando={exportar.isPending && exportar.variables?.formato === 'xlsx'}
                  onClick={() => descargarComo('xlsx')}
                >
                  Descargar Excel
                </Button>
                <Button
                  variante="secundario"
                  icono={FileText}
                  disabled={vista.totalElementos === 0 || exportar.isPending}
                  cargando={exportar.isPending && exportar.variables?.formato === 'pdf'}
                  onClick={() => descargarComo('pdf')}
                >
                  Descargar PDF
                </Button>
              </div>
            </ConPermiso>
          </div>

          {exportar.isError && (
            <div role="alert" className="rounded-lg border border-error/30 bg-error/8 px-4 py-3 text-body-md">
              <p className="text-label-md text-error-strong">No se pudo descargar el archivo</p>
              <p className="mt-0.5 text-text-main">
                {exportar.error instanceof ApiError
                  ? exportar.error.message
                  : 'Ocurrió un error al guardar el archivo. Intenta de nuevo.'}
              </p>
            </div>
          )}

          {vista.totalElementos === 0 ? (
            hayFiltros ? (
              <EstadoVacio
                icono={SearchX}
                titulo="Ninguna fila coincide con los filtros"
                accion={
                  <Button variante="secundario" onClick={() => navegar({ filtros: {}, pagina: 0 })}>
                    Limpiar filtros
                  </Button>
                }
              />
            ) : (
              <EstadoVacio titulo="Este reporte no tiene filas en tu ámbito" />
            )
          ) : vista.filas.length === 0 ? (
            <EstadoVacio
              icono={SearchX}
              titulo="Esta página ya no tiene filas"
              accion={
                <Button variante="secundario" onClick={() => navegar({ pagina: 0 })}>
                  Ir a la primera página
                </Button>
              }
            />
          ) : (
            <>
              <TablaReporte vista={vista} actualizando={consulta.isPlaceholderData} />
              <PaginacionAuditoria
                pagina={pagina}
                totalPaginas={totalPaginas}
                tamano={tamano}
                onCambiarPagina={(nueva) => navegar({ pagina: nueva })}
                onCambiarTamano={(nuevo) => navegar({ tamano: nuevo, pagina: 0 })}
              />
            </>
          )}
        </section>
      )}
    </div>
  )
}
