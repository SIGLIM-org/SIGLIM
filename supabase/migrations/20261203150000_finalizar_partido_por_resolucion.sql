-- M-08 · Finalizar por resolución un partido pendiente de un equipo dado de baja (B-22.1, RF-132, DEC-32, DEC-302)
--
-- Motivo: hasta ahora un partido solo llegaba a FINALIZADO al aprobarse su cédula (RF-127), y la tabla de
-- posiciones solo cuenta partidos FINALIZADO. RF-132 y DEC-32 piden otorgar por default al rival los
-- partidos pendientes de un equipo dado de baja por resolución, así que esos partidos deben terminar
-- FINALIZADO sin cédula, con el resultado por default que registra la resolución.
--
-- Cambio: CREATE OR REPLACE de siglim.tg_partidos_estado() (mismo trigger, misma firma). Se agregan las
-- transiciones PROGRAMADO, REPROGRAMADO y SUSPENDIDO → FINALIZADO, y FINALIZADO acepta, en lugar de la
-- cédula aprobada, un resultado vigente con origen RESOLUCION (el backend lo inserta antes de cambiar el
-- estado). Las demás reglas no cambian: transiciones de DEC-23, motivo obligatorio (RN-021) y partido
-- finalizado o cancelado inmodificable (RF-046).

CREATE OR REPLACE FUNCTION siglim.tg_partidos_estado() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
DECLARE
  v_por_resolucion boolean;
BEGIN
  IF NEW.estado IS DISTINCT FROM OLD.estado THEN
    v_por_resolucion := NEW.estado = 'FINALIZADO' AND EXISTS (
      SELECT 1 FROM siglim.resultados
       WHERE partido_id = NEW.id AND vigente AND origen = 'RESOLUCION');
    IF NOT ((OLD.estado = 'PROGRAMADO' AND NEW.estado IN ('EN_CURSO', 'REPROGRAMADO', 'CANCELADO'))
         OR (OLD.estado = 'EN_CURSO' AND NEW.estado IN ('FINALIZADO', 'SUSPENDIDO'))
         OR (OLD.estado = 'SUSPENDIDO' AND NEW.estado IN ('REPROGRAMADO', 'CANCELADO'))
         OR (OLD.estado = 'REPROGRAMADO' AND NEW.estado = 'EN_CURSO')
         OR (OLD.estado IN ('PROGRAMADO', 'REPROGRAMADO', 'SUSPENDIDO') AND v_por_resolucion)) THEN
      PERFORM siglim.error_negocio('RF-046', format('Transición de partido no permitida: %s → %s.', OLD.estado, NEW.estado));
    END IF;
    IF siglim.motivo_actual() IS NULL THEN
      PERFORM siglim.error_negocio('RN-021', 'Toda transición del partido requiere motivo.');
    END IF;
    IF NEW.estado = 'FINALIZADO' AND NOT v_por_resolucion AND NOT EXISTS (
         SELECT 1 FROM siglim.cedulas WHERE partido_id = NEW.id AND estado = 'APROBADA') THEN
      PERFORM siglim.error_negocio('RF-127', 'El partido solo se finaliza al aprobarse su cédula o por una resolución disciplinaria.');
    END IF;
  ELSIF OLD.estado IN ('FINALIZADO', 'CANCELADO')
        AND (NEW.inicio, NEW.cancha_id, NEW.equipo_local_id, NEW.equipo_visitante_id)
            IS DISTINCT FROM (OLD.inicio, OLD.cancha_id, OLD.equipo_local_id, OLD.equipo_visitante_id) THEN
    PERFORM siglim.error_negocio('RF-046', 'Un partido finalizado o cancelado no se modifica.');
  END IF;
  RETURN NEW;
END $$;

COMMENT ON FUNCTION siglim.tg_partidos_estado() IS
  'M-08 · Máquina de estados del partido (DEC-23, RN-021, RF-046). FINALIZADO exige la cédula aprobada (RF-127) o, '
  'desde PROGRAMADO, REPROGRAMADO o SUSPENDIDO, un resultado vigente por resolución (RF-132, DEC-302).';
