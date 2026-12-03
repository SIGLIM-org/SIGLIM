import type { VersionResultado } from '@/features/partidos/tipos'

/** Permiso con que se corrige el resultado por resolución (DEC-290). */
export const CORREGIR_RESULTADO = 'disciplina.expediente:RESOLVER'

/** Goles y, si hubo tanda, penales: «2 – 1» o «1 – 1 (pen. 4 – 3)». */
export function textoMarcador(
  version: Pick<VersionResultado, 'golesLocal' | 'golesVisitante' | 'penalesLocal' | 'penalesVisitante'>,
): string {
  const goles = `${version.golesLocal} – ${version.golesVisitante}`
  return version.penalesLocal === null || version.penalesVisitante === null
    ? goles
    : `${goles} (pen. ${version.penalesLocal} – ${version.penalesVisitante})`
}
