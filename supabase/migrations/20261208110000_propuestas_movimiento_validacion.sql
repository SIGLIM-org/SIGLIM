-- B-24.1 · Propuesta de ascensos y descensos: quién la genera, separación de funciones y transiciones
-- (RF-073, RF-074, RF-075, RN-035, DEC-29, DEC-312 a DEC-316).
--
-- 1. `propuestas_movimiento.generada_por`: perfil que generó la propuesta. La valida o la observa un
--    usuario distinto (DEC-314): CHECK `ck_propuestas_validador_distinto`. `categorias_omitidas`: las
--    categorías que no se pudieron calcular, con su causa (DEC-316).
-- 2. Una sola propuesta PROPUESTA o VALIDADA por temporada (`ux_propuestas_movimiento_vigente`): una
--    OBSERVADA no cuenta y permite generar otra (DEC-313).
-- 3. Trigger `tg_propuestas_movimiento_transicion`: solo PROPUESTA → VALIDADA | OBSERVADA, con quien
--    resuelve, cuándo y observaciones (el motivo); lo demás no cambia y nada se borra.
-- 4. `propuesta_movimiento_detalle` es inmutable (`tg_inmutable()`), como las resoluciones.
-- 5. Permiso nuevo `competencias.propuesta:GENERAR` para el Programador de partidos [PROPUESTA]
--    (Apéndice E: M-10 C E). La validación sigue en `competencias.propuesta:APROBAR` (Presidente), y el
--    par GENERAR/APROBAR es incompatible.
--
-- La tabla no tiene filas en ningún entorno (ni en la semilla): la columna nueva puede ser NOT NULL.

-- 1. Quién generó la propuesta --------------------------------------------------------------------------
ALTER TABLE siglim.propuestas_movimiento
  ADD COLUMN generada_por uuid NOT NULL REFERENCES siglim.perfiles (id);
COMMENT ON COLUMN siglim.propuestas_movimiento.generada_por IS
  'Perfil que generó la propuesta; nunca la valida ni la observa (RF-074, DEC-314).';

ALTER TABLE siglim.propuestas_movimiento
  ADD COLUMN categorias_omitidas jsonb NOT NULL DEFAULT '[]',
  ADD CONSTRAINT ck_propuestas_omitidas CHECK (jsonb_typeof(categorias_omitidas) = 'array');
COMMENT ON COLUMN siglim.propuestas_movimiento.categorias_omitidas IS
  'Categorías que no se calcularon, cada una con categoria {id, nombre}, codigo y motivo (DEC-316).';

ALTER TABLE siglim.propuestas_movimiento
  ADD CONSTRAINT ck_propuestas_validador_distinto
    CHECK (validada_por IS NULL OR validada_por <> generada_por),
  ADD CONSTRAINT ck_propuestas_resolucion
    CHECK ((estado = 'PROPUESTA') = (validada_por IS NULL AND validada_en IS NULL)
           AND (estado = 'PROPUESTA' OR observaciones IS NOT NULL));

-- 2. Una propuesta vigente por temporada ---------------------------------------------------------------
CREATE UNIQUE INDEX ux_propuestas_movimiento_vigente ON siglim.propuestas_movimiento (temporada_id)
  WHERE estado IN ('PROPUESTA', 'VALIDADA');
COMMENT ON INDEX siglim.ux_propuestas_movimiento_vigente IS
  'RF-073: la temporada ya tiene una propuesta de ascensos y descensos pendiente o validada.';

-- 3. Transiciones de la propuesta ----------------------------------------------------------------------
CREATE FUNCTION siglim.tg_propuestas_movimiento_transicion() RETURNS trigger
LANGUAGE plpgsql SECURITY DEFINER
SET search_path = siglim, pg_temp
AS $$
BEGIN
  IF TG_OP = 'DELETE' THEN
    PERFORM siglim.error_negocio('RNF-015', 'Una propuesta de ascensos y descensos no se borra.');
  END IF;
  IF OLD.estado <> 'PROPUESTA' OR NEW.estado NOT IN ('VALIDADA', 'OBSERVADA') THEN
    PERFORM siglim.error_negocio('RF-074', format('Transición de la propuesta no permitida: %s → %s.',
                                                  OLD.estado, NEW.estado));
  END IF;
  IF NEW.temporada_id IS DISTINCT FROM OLD.temporada_id
     OR NEW.parametros_id IS DISTINCT FROM OLD.parametros_id
     OR NEW.generada_en IS DISTINCT FROM OLD.generada_en
     OR NEW.generada_por IS DISTINCT FROM OLD.generada_por
     OR NEW.categorias_omitidas IS DISTINCT FROM OLD.categorias_omitidas THEN
    PERFORM siglim.error_negocio('RNF-015', 'La propuesta conserva su temporada, sus reglas, sus categorías omitidas y quién la generó.');
  END IF;
  IF NEW.validada_por IS NULL OR NEW.validada_por = OLD.generada_por THEN
    PERFORM siglim.error_negocio('RF-074', 'La propuesta la resuelve un usuario distinto de quien la generó.');
  END IF;
  IF coalesce(length(btrim(NEW.observaciones)), 0) < 10 THEN
    PERFORM siglim.error_negocio('RN-021', 'La resolución de la propuesta exige un motivo de al menos 10 caracteres.');
  END IF;
  RETURN NEW;
END $$;
COMMENT ON FUNCTION siglim.tg_propuestas_movimiento_transicion() IS
  'M-10 · Solo PROPUESTA → VALIDADA | OBSERVADA, por alguien distinto de quien la generó y con motivo (RF-074, DEC-314).';

CREATE TRIGGER tg_propuestas_movimiento_transicion BEFORE UPDATE OR DELETE ON siglim.propuestas_movimiento
  FOR EACH ROW EXECUTE FUNCTION siglim.tg_propuestas_movimiento_transicion();
CREATE TRIGGER tg_propuestas_movimiento_sin_truncate BEFORE TRUNCATE ON siglim.propuestas_movimiento
  FOR EACH STATEMENT EXECUTE FUNCTION siglim.tg_inmutable();

-- 4. El detalle no cambia ------------------------------------------------------------------------------
CREATE TRIGGER tg_propuesta_detalle_inmutable BEFORE UPDATE OR DELETE ON siglim.propuesta_movimiento_detalle
  FOR EACH ROW EXECUTE FUNCTION siglim.tg_inmutable();
CREATE TRIGGER tg_propuesta_detalle_sin_truncate BEFORE TRUNCATE ON siglim.propuesta_movimiento_detalle
  FOR EACH STATEMENT EXECUTE FUNCTION siglim.tg_inmutable();

-- 5. Permiso para generar la propuesta -----------------------------------------------------------------
INSERT INTO siglim.permisos (codigo, modulo, descripcion)
VALUES ('competencias.propuesta:GENERAR', 'M-10', 'Generar la propuesta de ascensos y descensos (RF-073)')
ON CONFLICT (codigo) DO NOTHING;

INSERT INTO siglim.rol_permisos (rol_id, permiso_id)
SELECT r.id, p.id
  FROM siglim.roles r
  JOIN siglim.permisos p ON p.codigo = 'competencias.propuesta:GENERAR'
 WHERE r.codigo = 'PROGRAMADOR'
ON CONFLICT DO NOTHING;

-- Generar y aprobar la propuesta son funciones separadas (RF-074, RN-035) [PROPUESTA], como programar y
-- aprobar la programación: un rol que reúna ambos permisos queda pendiente de aprobación (VAL-023).
INSERT INTO siglim.pares_incompatibles (permiso_a_id, permiso_b_id, motivo)
SELECT least(a.id, b.id), greatest(a.id, b.id), 'Generar y validar la propuesta de ascensos y descensos (RF-074)'
  FROM siglim.permisos a
  JOIN siglim.permisos b ON b.codigo = 'competencias.propuesta:APROBAR'
 WHERE a.codigo = 'competencias.propuesta:GENERAR'
ON CONFLICT DO NOTHING;
