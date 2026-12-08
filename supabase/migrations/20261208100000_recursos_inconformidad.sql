-- M-09 · Recursos de inconformidad (RF-067, DEC-31, B-21.1).
--
-- 1. Parámetro [DEMO] del plazo para interponer un recurso. El plazo lo fija el reglamento y sigue
--    pendiente (PEN-041). Los 3 días hábiles son [PROPUESTA] (decisión D-3 de la planeación del
--    Sprint 4; DEC-71 lo dejó configurable) y se rotulan «No oficial»: se cambian con una versión
--    nueva de parámetros, no con código (AGENTS.md §3.3, DEC-72). Días hábiles = lunes a viernes en
--    la zona de la Liga; los días inhábiles oficiales no se modelan. El backend valida el plazo.
--
-- 2. Transiciones del expediente que provoca el recurso, como última garantía de las que valida el
--    servicio: interponer (INSERT) lleva el expediente de RESUELTO a EN_RECURSO y resolverlo
--    (INTERPUESTO → RESUELTO) lo lleva a CERRADO. Las hace un trigger SECURITY DEFINER porque la
--    Directiva de club, que interpone, no puede actualizar expedientes (política expedientes_editar,
--    solo ámbito LIGA). Los datos del recurso no cambian después de interponerlo.
--
-- 3. Un solo recurso por resolución impugnada (ux_recursos_resolucion).

-- 1. Plazo ---------------------------------------------------------------------------------
ALTER TABLE siglim.parametros_temporada
  ADD COLUMN plazo_recurso_dias_habiles smallint NOT NULL DEFAULT 3,
  ADD CONSTRAINT ck_parametros_plazo_recurso CHECK (plazo_recurso_dias_habiles > 0);

COMMENT ON COLUMN siglim.parametros_temporada.plazo_recurso_dias_habiles IS
  'Días hábiles (lunes a viernes) para interponer un recurso desde la resolución (3 [DEMO] [PROPUESTA], RF-067, PEN-041, DEC-71).';

-- 2. Transiciones --------------------------------------------------------------------------
CREATE FUNCTION siglim.tg_recursos_expediente() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
DECLARE v_estado siglim.estado_expediente;
BEGIN
  IF TG_OP = 'INSERT' THEN
    SELECT estado INTO v_estado FROM siglim.expedientes WHERE id = NEW.expediente_id FOR UPDATE;
    IF v_estado IS DISTINCT FROM 'RESUELTO' THEN
      PERFORM siglim.error_negocio('RF-067', format('Solo se interpone un recurso contra un expediente resuelto; este está %s.', v_estado));
    END IF;
    IF NEW.estado <> 'INTERPUESTO' OR NEW.resolucion_final_id IS NOT NULL THEN
      PERFORM siglim.error_negocio('RF-067', 'Un recurso nace interpuesto y sin resolución final.');
    END IF;
    IF NOT EXISTS (SELECT 1 FROM siglim.resoluciones
                    WHERE id = NEW.resolucion_id AND expediente_id = NEW.expediente_id AND instancia = 'PRIMERA') THEN
      PERFORM siglim.error_negocio('RF-067', 'El recurso impugna una resolución de primera instancia del mismo expediente.');
    END IF;
    UPDATE siglim.expedientes SET estado = 'EN_RECURSO' WHERE id = NEW.expediente_id;
    RETURN NULL;
  END IF;

  IF (NEW.expediente_id, NEW.resolucion_id, NEW.club_id, NEW.motivo, NEW.interpuesto_por, NEW.interpuesto_en)
     IS DISTINCT FROM (OLD.expediente_id, OLD.resolucion_id, OLD.club_id, OLD.motivo, OLD.interpuesto_por, OLD.interpuesto_en) THEN
    PERFORM siglim.error_negocio('RF-067', 'Los datos de un recurso interpuesto no se modifican.');
  END IF;
  IF NEW.estado IS DISTINCT FROM OLD.estado OR NEW.resolucion_final_id IS DISTINCT FROM OLD.resolucion_final_id THEN
    IF NOT (OLD.estado = 'INTERPUESTO' AND NEW.estado = 'RESUELTO') THEN
      PERFORM siglim.error_negocio('RF-067', format('Transición de recurso no permitida: %s → %s.', OLD.estado, NEW.estado));
    END IF;
    IF NOT EXISTS (SELECT 1 FROM siglim.resoluciones
                    WHERE id = NEW.resolucion_final_id AND expediente_id = NEW.expediente_id AND instancia = 'RECURSO') THEN
      PERFORM siglim.error_negocio('RF-067', 'El recurso se resuelve con una resolución de recurso del mismo expediente.');
    END IF;
    UPDATE siglim.expedientes SET estado = 'CERRADO' WHERE id = NEW.expediente_id;
  END IF;
  RETURN NULL;
END $$;
COMMENT ON FUNCTION siglim.tg_recursos_expediente() IS
  'Interponer un recurso pasa el expediente de RESUELTO a EN_RECURSO y resolverlo lo cierra (RF-067, ERS §4.3.4); los datos del recurso no cambian.';

CREATE TRIGGER tg_recursos_expediente AFTER INSERT OR UPDATE ON siglim.recursos
  FOR EACH ROW EXECUTE FUNCTION siglim.tg_recursos_expediente();

REVOKE EXECUTE ON FUNCTION siglim.tg_recursos_expediente() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION siglim.tg_recursos_expediente() TO siglim_app;

-- 3. Un recurso por resolución -------------------------------------------------------------
CREATE UNIQUE INDEX ux_recursos_resolucion ON siglim.recursos (resolucion_id);
