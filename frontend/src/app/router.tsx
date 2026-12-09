import { createBrowserRouter, type RouteObject } from 'react-router'
import { CargandoPagina } from '@/app/CargandoPagina'
import { PortalAvisoPrivacidad } from '@/features/portal/PortalAvisoPrivacidad'
import { PortalCalendario } from '@/features/portal/PortalCalendario'
import { PortalComunicado } from '@/features/portal/PortalComunicado'
import { PortalComunicados } from '@/features/portal/PortalComunicados'
import { PortalEquipos } from '@/features/portal/PortalEquipos'
import { PortalProgramacion } from '@/features/portal/PortalProgramacion'
import { PortalResultados } from '@/features/portal/PortalResultados'
import { PortalSanciones } from '@/features/portal/PortalSanciones'
import { PortalTabla } from '@/features/portal/PortalTabla'
import { PublicLayout } from '@/layouts/PublicLayout'
import { seccionesApp } from '@/layouts/navegacion'
import { PaginaNoEncontrada } from '@/pages/PaginaNoEncontrada'

/*
 * El portal público se importa de forma estática: es el fragmento inicial que
 * descarga un visitante. La autenticación, la aplicación interna y cada módulo
 * de `/app` se cargan bajo demanda (DT-01, RNF-007).
 */

/**
 * Marcador de cada módulo de `/app` en un fragmento aparte. Las secciones con pantalla propia
 * (Inicio, Mi información, Mis designaciones y Tesorería) se registran más abajo; el resto sigue usando `EnConstruccion` hasta que su
 * historia lo sustituya.
 */
const RUTAS_CON_PANTALLA_PROPIA = new Set([
  '/app',
  '/app/tesoreria',
  '/app/mi-informacion',
  '/app/mis-designaciones',
  '/app/programacion/arbitros',
])

const paginasApp: RouteObject[] = seccionesApp
  .filter(({ ruta }) => !RUTAS_CON_PANTALLA_PROPIA.has(ruta))
  .map(({ nombre, ruta, subsecciones }) => ({
    path: ruta,
    lazy: async () => {
      const { EnConstruccion } = await import('@/pages/EnConstruccion')

      return {
        element: (
          <EnConstruccion
            titulo={nombre}
            descripcion="Módulo de la aplicación interna en construcción."
            subsecciones={subsecciones}
          />
        ),
      }
    },
    HydrateFallback: CargandoPagina,
  }))

export const rutas: RouteObject[] = [
  {
    element: <PublicLayout />,
    children: [
      { path: '/', element: <PortalProgramacion /> },
      { path: '/resultados', element: <PortalResultados /> },
      { path: '/tabla', element: <PortalTabla /> },
      { path: '/calendario', element: <PortalCalendario /> },
      { path: '/comunicados', element: <PortalComunicados /> },
      { path: '/comunicados/:id', element: <PortalComunicado /> },
      { path: '/sanciones', element: <PortalSanciones /> },
      { path: '/equipos', element: <PortalEquipos /> },
      { path: '/aviso-de-privacidad', element: <PortalAvisoPrivacidad /> },
      { path: '*', element: <PaginaNoEncontrada /> },
    ],
  },
  {
    path: '/login',
    lazy: async () => {
      const { InicioSesion } = await import('@/features/seguridad/InicioSesion')

      return { Component: InicioSesion }
    },
    HydrateFallback: CargandoPagina,
  },
  {
    path: '/restablecer-contrasena',
    lazy: async () => {
      const { RestablecerContrasena } = await import(
        '@/features/seguridad/RestablecerContrasena'
      )

      return { Component: RestablecerContrasena }
    },
    HydrateFallback: CargandoPagina,
  },
  {
    lazy: async () => {
      const { RutaProtegida } = await import('@/app/RutaProtegida')

      return { Component: RutaProtegida }
    },
    HydrateFallback: CargandoPagina,
    children: [
      {
        lazy: async () => {
          const { AplicacionInterna } = await import('@/layouts/AplicacionInterna')

          return { Component: AplicacionInterna }
        },
        children: [
          /*
           * RutaConPermiso es la barrera por módulo de todas las rutas de
           * /app: las rutas nuevas deben colgar de aquí (H-02.4).
           */
          {
            lazy: async () => {
              const { RutaConPermiso } = await import('@/app/RutaConPermiso')

              return { Component: RutaConPermiso }
            },
            HydrateFallback: CargandoPagina,
            children: [
              {
                path: '/app',
                lazy: async () => {
                  const { PanelInicio } = await import('@/pages/PanelInicio')

                  return { Component: PanelInicio }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/tesoreria',
                lazy: async () => {
                  const { PantallaTesoreria } = await import(
                    '@/features/tesoreria/PantallaTesoreria'
                  )

                  return { Component: PantallaTesoreria }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/mi-informacion',
                lazy: async () => {
                  const { PantallaMiInformacion } = await import(
                    '@/features/registros/mi-informacion/PantallaMiInformacion'
                  )

                  return { Component: PantallaMiInformacion }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/mis-designaciones',
                lazy: async () => {
                  const { PantallaMisDesignaciones } = await import(
                    '@/features/arbitraje/mis-designaciones/PantallaMisDesignaciones'
                  )

                  return { Component: PantallaMisDesignaciones }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                // F-09 (H-25.2): M-14 no tiene sección en el menú; se entra desde la campana.
                path: '/app/notificaciones',
                lazy: async () => {
                  const { PantallaNotificaciones } = await import(
                    '@/features/notificaciones/PantallaNotificaciones'
                  )

                  return { Component: PantallaNotificaciones }
                },
                HydrateFallback: CargandoPagina,
              },
              ...paginasApp,
              {
                path: '/app/organizacion/operaciones-equipo',
                lazy: async () => {
                  const { PantallaOperacionesEquipo } = await import(
                    '@/features/organizacion/operaciones/PantallaOperacionesEquipo'
                  )

                  return { Component: PantallaOperacionesEquipo }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/clubes/:clubId?',
                lazy: async () => {
                  const { PantallaClubes } = await import(
                    '@/features/organizacion/PantallaClubes'
                  )

                  return { Component: PantallaClubes }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/afiliaciones/:afiliacionId?',
                lazy: async () => {
                  const { PantallaAfiliaciones } = await import(
                    '@/features/organizacion/afiliaciones/PantallaAfiliaciones'
                  )

                  return { Component: PantallaAfiliaciones }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/jugadores',
                lazy: async () => {
                  const { PantallaPlantilla } = await import(
                    '@/features/registros/plantilla/PantallaPlantilla'
                  )

                  return { Component: PantallaPlantilla }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/jugadores/alta',
                lazy: async () => {
                  const { PantallaAltaJugador } = await import(
                    '@/features/registros/PantallaAltaJugador'
                  )

                  return { Component: PantallaAltaJugador }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/jugadores/:registroId/documentos',
                lazy: async () => {
                  const { PantallaDocumentosRegistro } = await import(
                    '@/features/registros/documentos/PantallaDocumentosRegistro'
                  )

                  return { Component: PantallaDocumentosRegistro }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/organizacion/registros/:registroId?',
                lazy: async () => {
                  const { PantallaValidacionRegistros } = await import(
                    '@/features/registros/validacion/PantallaValidacionRegistros'
                  )

                  return { Component: PantallaValidacionRegistros }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/canchas/:canchaId?',
                lazy: async () => {
                  const { PantallaCanchas } = await import(
                    '@/features/canchas/PantallaCanchas'
                  )

                  return { Component: PantallaCanchas }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/tramites-cancha',
                lazy: async () => {
                  const { PantallaTramitesCancha } = await import(
                    '@/features/canchas/tramites/PantallaTramitesCancha'
                  )

                  return { Component: PantallaTramitesCancha }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/arbitros',
                lazy: async () => {
                  const { PantallaArbitros } = await import(
                    '@/features/arbitraje/PantallaArbitros'
                  )

                  return { Component: PantallaArbitros }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                // B-24.2 (B-04, UI-018): propuesta de ascensos y descensos de la temporada.
                path: '/app/programacion/ascensos-descensos',
                lazy: async () => {
                  const { PantallaAscensos } = await import(
                    '@/features/competencias/ascensos/PantallaAscensos'
                  )

                  return { Component: PantallaAscensos }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/designaciones',
                lazy: async () => {
                  const { PantallaDesignaciones } = await import(
                    '@/features/arbitraje/designaciones/PantallaDesignaciones'
                  )

                  return { Component: PantallaDesignaciones }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/jornadas',
                lazy: async () => {
                  const { PantallaProgramacion } = await import(
                    '@/features/programacion/PantallaProgramacion'
                  )

                  return { Component: PantallaProgramacion }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/jornadas/:jornadaId/revision',
                lazy: async () => {
                  const { PantallaRevisionJornada } = await import(
                    '@/features/programacion/PantallaRevisionJornada'
                  )

                  return { Component: PantallaRevisionJornada }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/programacion/jornadas/fechas/:fechaId/revision',
                lazy: async () => {
                  const { PantallaRevisionFecha } = await import(
                    '@/features/programacion/PantallaRevisionFecha'
                  )

                  return { Component: PantallaRevisionFecha }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/partidos/:partidoId',
                lazy: async () => {
                  const { PantallaDetallePartido } = await import(
                    '@/features/partidos/PantallaDetallePartido'
                  )

                  return { Component: PantallaDetallePartido }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/partidos/:partidoId/cedula',
                lazy: async () => {
                  const { PantallaCapturaCedula } = await import(
                    '@/features/partidos/cedula/PantallaCapturaCedula'
                  )

                  return { Component: PantallaCapturaCedula }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/partidos/:partidoId/validacion',
                lazy: async () => {
                  const { PantallaValidacionCedula } = await import(
                    '@/features/partidos/cedula/PantallaValidacionCedula'
                  )

                  return { Component: PantallaValidacionCedula }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/partidos/tabla',
                lazy: async () => {
                  const { PantallaTablaPosiciones } = await import(
                    '@/features/partidos/tabla/PantallaTablaPosiciones'
                  )

                  return { Component: PantallaTablaPosiciones }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/partidos/liguilla',
                lazy: async () => {
                  const { PantallaLiguilla } = await import(
                    '@/features/competencias/liguilla/PantallaLiguilla'
                  )

                  return { Component: PantallaLiguilla }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/cedulas',
                lazy: async () => {
                  const { PantallaBandejaCedulas } = await import(
                    '@/features/partidos/cedula/PantallaBandejaCedulas'
                  )

                  return { Component: PantallaBandejaCedulas }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                // B-20.2 (UI-016): lista de castigados y publicación de sanciones.
                path: '/app/disciplina/castigados',
                lazy: async () => {
                  const { PantallaCastigados } = await import(
                    '@/features/disciplina/castigados/PantallaCastigados'
                  )

                  return { Component: PantallaCastigados }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/disciplina/expedientes',
                lazy: async () => {
                  const { PantallaExpedientes } = await import(
                    '@/features/disciplina/expedientes/PantallaExpedientes'
                  )

                  return { Component: PantallaExpedientes }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/disciplina/expedientes/:expedienteId',
                lazy: async () => {
                  const { PantallaDetalleExpediente } = await import(
                    '@/features/disciplina/expedientes/PantallaDetalleExpediente'
                  )

                  return { Component: PantallaDetalleExpediente }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/disciplina/expedientes/:expedienteId/resolucion',
                lazy: async () => {
                  const { PantallaResolverExpediente } = await import(
                    '@/features/disciplina/expedientes/PantallaResolverExpediente'
                  )

                  return { Component: PantallaResolverExpediente }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                // B-21.2 (UI-017): recursos de inconformidad.
                path: '/app/disciplina/recursos',
                lazy: async () => {
                  const { PantallaRecursos } = await import('@/features/disciplina/recursos/PantallaRecursos')

                  return { Component: PantallaRecursos }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/disciplina/catalogos',
                lazy: async () => {
                  const { PantallaCatalogosDisciplinarios } = await import(
                    '@/features/disciplina/PantallaCatalogosDisciplinarios'
                  )

                  return { Component: PantallaCatalogosDisciplinarios }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/temporadas',
                lazy: async () => {
                  const { PantallaTemporadas } = await import(
                    '@/features/temporadas/PantallaTemporadas'
                  )

                  return { Component: PantallaTemporadas }
                },
                HydrateFallback: CargandoPagina,
              },
                            {
                path: '/app/administracion/temporadas/:temporadaId/estructura',
                lazy: async () => {
                  const { PantallaEstructuraTemporada } = await import(
                    '@/features/temporadas/PantallaEstructuraTemporada'
                  )

                  return { Component: PantallaEstructuraTemporada }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/usuarios',
                lazy: async () => {
                  const { PantallaUsuarios } = await import(
                    '@/features/usuarios/PantallaUsuarios'
                  )

                  return { Component: PantallaUsuarios }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/roles',
                lazy: async () => {
                  const { PantallaRolesPermisos } = await import(
                    '@/features/roles/PantallaRolesPermisos'
                  )

                  return { Component: PantallaRolesPermisos }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/comunicados',
                lazy: async () => {
                  const { PantallaComunicados } = await import(
                    '@/features/publicacion/PantallaComunicados'
                  )

                  return { Component: PantallaComunicados }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/reportes',
                lazy: async () => {
                  const { PantallaReportes } = await import('@/features/reportes/PantallaReportes')

                  return { Component: PantallaReportes }
                },
                HydrateFallback: CargandoPagina,
              },
              {
                path: '/app/administracion/auditoria',
                lazy: async () => {
                  const { PantallaAuditoria } = await import(
                    '@/features/auditoria/PantallaAuditoria'
                  )

                  return { Component: PantallaAuditoria }
                },
                HydrateFallback: CargandoPagina,
              },
              { path: '/app/*', element: <PaginaNoEncontrada rutaInicio="/app" /> },
            ],
          },
        ],
      },
    ],
  },
]

export const router = createBrowserRouter(rutas)
