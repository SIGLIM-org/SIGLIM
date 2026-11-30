import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { act, render, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { expediente, permisos } from '@/features/disciplina/expedientes/datosPruebaExpedientes'
import { SeccionEvidencias } from '@/features/disciplina/expedientes/SeccionEvidencias'
import type { Evidencia, Expediente } from '@/features/disciplina/expedientes/tipos'
import type { Permiso } from '@/features/seguridad/tipos'
import { ApiError } from '@/lib/api/ApiError'

const { get, post, sesion } = vi.hoisted(() => ({
  get: vi.fn(),
  post: vi.fn(),
  sesion: {
    yo: {
      perfil: { id: 'perfil-comision', nombreMostrado: 'Comisión', correo: null },
      asignaciones: [],
      permisos: [] as Permiso[],
    },
  },
}))

vi.mock('@/lib/api/cliente', () => ({ api: { get, post } }))
vi.mock('@/features/seguridad/ProveedorSesionActual', () => ({ useSesionActual: () => sesion }))

const URL_FIRMADA = 'https://bucket.s3.amazonaws.com/evidencia?X-Amz-Expires=60'

function evidencia(id: string, cambios: Partial<Evidencia> = {}): Evidencia {
  return {
    id,
    expedienteId: 'x1',
    tipoMime: 'image/jpeg',
    tamanoBytes: 820 * 1024,
    cargadoPor: { id: 'perfil-comision', nombre: 'Laura Comisión' },
    cargadoEn: '2035-09-08T10:00:00-06:00',
    ...cambios,
  }
}

const enlace = (segundos = 60) => ({ url: URL_FIRMADA, expiraEn: new Date(Date.now() + segundos * 1000).toISOString() })

const archivo = (nombre: string, tipo: string, tamano = 1024) =>
  new File([new Uint8Array(tamano)], nombre, { type: tipo })

function montar(exp: Expediente = expediente(), evidencias: Evidencia[] = []) {
  get.mockImplementation((ruta: string) =>
    ruta.endsWith('/enlace') ? Promise.resolve(enlace()) : Promise.resolve(evidencias),
  )
  const cliente = new QueryClient({ defaultOptions: { queries: { retry: false }, mutations: { retry: false } } })
  return render(
    <QueryClientProvider client={cliente}>
      <SeccionEvidencias expediente={exp} />
    </QueryClientProvider>,
  )
}

beforeEach(() => {
  vi.resetAllMocks()
  sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR', 'disciplina.expediente:RESOLVER')
  // jsdom no implementa las URL de objetos locales.
  URL.createObjectURL = vi.fn(() => 'blob:vista-previa')
  URL.revokeObjectURL = vi.fn()
})

afterEach(() => {
  vi.useRealTimers()
})

describe('SeccionEvidencias (F-30, B-18.2)', () => {
  it('RF-059: lista las evidencias en orden de carga, con tipo, tamaño y quién las cargó', async () => {
    montar(expediente(), [evidencia('ev1'), evidencia('ev2', { tipoMime: 'application/pdf', tamanoBytes: 2_516_582 })])

    const lista = await screen.findByRole('list')
    const filas = within(lista).getAllByRole('listitem')
    expect(get).toHaveBeenCalledWith('expedientes/x1/evidencias')
    expect(filas[0]).toHaveTextContent('Evidencia 1')
    expect(filas[0]).toHaveTextContent('Fotografía')
    expect(filas[0]).toHaveTextContent('820 KB')
    expect(filas[0]).toHaveTextContent('Cargada por Laura Comisión')
    expect(filas[1]).toHaveTextContent('Evidencia 2')
    expect(filas[1]).toHaveTextContent('PDF')
    expect(filas[1]).toHaveTextContent('2.4 MB')
  })

  it('DEC-112: carga con vista previa local y, al subir, envía el archivo como multipart', async () => {
    const usuario = userEvent.setup()
    post.mockResolvedValue(evidencia('ev1'))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Agregar evidencia' }))
    const foto = archivo('jugada.jpg', 'image/jpeg')
    await usuario.upload(screen.getByLabelText('Archivo de evidencia'), foto)

    expect(URL.createObjectURL).toHaveBeenCalledWith(foto)
    expect(screen.getByRole('img', { name: 'Vista previa de evidencia' })).toHaveAttribute('src', 'blob:vista-previa')
    await usuario.click(screen.getByRole('button', { name: 'Subir' }))

    expect(post).toHaveBeenCalledWith('expedientes/x1/evidencias', expect.any(FormData))
    const formulario = post.mock.calls[0][1] as FormData
    expect(formulario.get('archivo')).toBe(foto)
    expect(await screen.findByRole('status')).toHaveTextContent('Evidencia agregada al expediente.')
    expect(screen.queryByLabelText('Archivo de evidencia')).not.toBeInTheDocument()
    await waitFor(() => expect(get).toHaveBeenCalledTimes(2))
  })

  it('el navegador rechaza un archivo de otro tipo antes de enviarlo', async () => {
    const usuario = userEvent.setup({ applyAccept: false })
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Agregar evidencia' }))
    await usuario.upload(screen.getByLabelText('Archivo de evidencia'), archivo('notas.txt', 'text/plain'))

    expect(screen.getByRole('alert')).toHaveTextContent('El archivo debe ser JPEG, PNG, WebP o PDF.')
    expect(screen.queryByRole('button', { name: 'Subir' })).not.toBeInTheDocument()
    expect(post).not.toHaveBeenCalled()
  })

  it('RF-059: un 415 del servidor se marca junto al archivo y deja elegir otro', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(new ApiError({ title: 'Tipo no permitido', status: 415, codigo: 'TIPO_ARCHIVO_NO_PERMITIDO',
      detail: 'El contenido del archivo no es JPEG, PNG, WebP ni PDF.' }))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Agregar evidencia' }))
    await usuario.upload(screen.getByLabelText('Archivo de evidencia'), archivo('jugada.jpg', 'image/jpeg'))
    await usuario.click(screen.getByRole('button', { name: 'Subir' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('no es JPEG, PNG, WebP ni PDF')
    expect(screen.getByLabelText('Archivo de evidencia')).toHaveAttribute('aria-invalid', 'true')
  })

  it('RF-059: si el expediente se resolvió mientras tanto (409), avisa y quita la carga', async () => {
    const usuario = userEvent.setup()
    post.mockRejectedValue(new ApiError({ title: 'Conflicto', status: 409, codigo: 'RF-059',
      detail: 'El expediente EXP-2035-0001 está resuelto: solo se agregan evidencias mientras está abierto, en revisión o en recurso.' }))
    montar()

    await usuario.click(await screen.findByRole('button', { name: 'Agregar evidencia' }))
    await usuario.upload(screen.getByLabelText('Archivo de evidencia'), archivo('acta.pdf', 'application/pdf'))
    await usuario.click(screen.getByRole('button', { name: 'Subir' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('está resuelto')
    expect(screen.queryByLabelText('Archivo de evidencia')).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Agregar evidencia' })).not.toBeInTheDocument()
  })

  it('[PROPUESTA] un expediente resuelto no ofrece la carga y explica por qué', async () => {
    montar(expediente({ estado: 'RESUELTO', acciones: [] }), [evidencia('ev1')])

    expect(await screen.findByText('Evidencia 1')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Agregar evidencia' })).not.toBeInTheDocument()
    expect(screen.getByText(/Solo se agregan evidencias mientras el expediente está abierto/)).toBeInTheDocument()
  })

  it('sin RESOLVER se consultan las evidencias pero no se cargan', async () => {
    sesion.yo.permisos = permisos('disciplina.expediente:CONSULTAR')
    montar(expediente(), [])

    expect(await screen.findByText('Este expediente no tiene evidencias.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Agregar evidencia' })).not.toBeInTheDocument()
  })

  it('DEC-113 · RNF-018: el visor pide un enlace de 60 s, lo muestra sin referrer y ofrece «Ver de nuevo» al vencer', async () => {
    vi.useFakeTimers({ shouldAdvanceTime: true })
    const usuario = userEvent.setup({ advanceTimers: vi.advanceTimersByTime })
    montar(expediente(), [evidencia('ev1')])

    await usuario.click(await screen.findByRole('button', { name: 'Ver evidencia 1' }))

    const dialogo = await screen.findByRole('dialog', { name: 'Evidencia 1' })
    const imagen = await within(dialogo).findByRole('img', { name: 'Evidencia 1' })
    expect(get).toHaveBeenCalledWith('expedientes/x1/evidencias/ev1/enlace')
    expect(imagen).toHaveAttribute('src', URL_FIRMADA)
    expect(imagen).toHaveAttribute('referrerpolicy', 'no-referrer')
    expect(within(dialogo).getByRole('link', { name: 'Abrir en otra pestaña' }))
      .toHaveAttribute('rel', 'noopener noreferrer')

    await act(async () => {
      vi.advanceTimersByTime(61_000)
    })
    expect(within(dialogo).getByRole('alert')).toHaveTextContent('El enlace venció')
    await usuario.click(within(dialogo).getByRole('button', { name: 'Ver de nuevo' }))
    await waitFor(() =>
      expect(get.mock.calls.filter(([ruta]) => String(ruta).endsWith('/enlace'))).toHaveLength(2),
    )

    await usuario.click(within(dialogo).getByRole('button', { name: 'Cerrar' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })
})
