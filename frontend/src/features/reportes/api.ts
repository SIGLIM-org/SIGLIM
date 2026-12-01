import { keepPreviousData, useMutation, useQuery } from '@tanstack/react-query'
import { api, descargar } from '@/lib/api/cliente'

/** Vista de un reporte: mismos nombres del contrato (convenciones de API §6.12, DEC-243). */
export type VistaReporte = {
  codigo: string
  titulo: string
  filtros: Record<string, string>
  columnas: { clave: string; titulo: string }[]
  filas: Record<string, unknown>[]
  totalElementos: number
  pagina: number
  tamano: number
  generadoEn: string
}

export type FormatoExportacion = 'xlsx' | 'pdf'

const TIPOS: Record<FormatoExportacion, string> = {
  xlsx: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
  pdf: 'application/pdf',
}

export type ParametrosReporte = {
  ruta: string
  /** Filtros aplicados, solo los que tienen valor. */
  filtros: Record<string, string>
  pagina: number
  tamano: number
}

function consulta(filtros: Record<string, string>, extra: Record<string, string> = {}): string {
  return new URLSearchParams({ ...filtros, ...extra }).toString()
}

export function useVistaReporte(parametros: ParametrosReporte | undefined) {
  return useQuery({
    queryKey: ['reportes', parametros] as const,
    queryFn: () => {
      const { ruta, filtros, pagina, tamano } = parametros!
      return api.get<VistaReporte>(
        `reportes/${ruta}?${consulta(filtros, { pagina: String(pagina), tamano: String(tamano) })}`,
      )
    },
    enabled: Boolean(parametros),
    placeholderData: keepPreviousData,
  })
}

/**
 * Exporta el reporte completo con los filtros aplicados (RF-092): la API ignora la paginación y
 * responde el archivo como adjunto; aquí se guarda con el nombre que propone.
 */
export function useExportarReporte() {
  return useMutation({
    mutationFn: async ({
      ruta,
      codigo,
      filtros,
      formato,
    }: {
      ruta: string
      codigo: string
      filtros: Record<string, string>
      formato: FormatoExportacion
    }) => {
      const sufijo = Object.keys(filtros).length > 0 ? `?${consulta(filtros)}` : ''
      const archivo = await descargar(`reportes/${ruta}${sufijo}`, TIPOS[formato])
      const enlace = document.createElement('a')
      const url = URL.createObjectURL(archivo.contenido)

      enlace.href = url
      enlace.download = archivo.nombre ?? `${codigo}.${formato}`
      enlace.click()
      // Se revoca después: hacerlo en el mismo turno puede cancelar la descarga en algunos navegadores.
      setTimeout(() => URL.revokeObjectURL(url), 0)
    },
  })
}
