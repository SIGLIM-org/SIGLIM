-- =====================================================================================================
-- M-10 · Clasificados de la liguilla (B-25.1)
--
-- Motivo: al generar la liguilla de un grupo (DEC-290) el sistema clasifica a los N primeros de la
-- tabla oficial y arma todas las llaves (RF-077, RF-078). La tabla de posiciones se calcula en cada
-- consulta y nunca se guarda (RN-022), así que la clasificación con la que se armaron las llaves se
-- perdería si después se corrige un resultado. Esta tabla la conserva: siembra, posición y puntos de
-- cada clasificado en el momento de generar (DEC-292).
--
-- Efecto:
--   1. siglim.clasificados_fase: un renglón por equipo clasificado a la fase, con su siembra (única por
--      fase), la posición que tenía en la tabla y sus puntos. Sin columnas de auditoría propias: quién
--      y cuándo generó están en fases.configurada_por, fases.creado_en y en la auditoría
--      GENERAR_LIGUILLA.
--   2. RLS con la política app_sin_restriccion (el bucle de la §10 de la migración inicial solo corrió
--      una vez) y solo SELECT e INSERT a siglim_app (se revoca el UPDATE que dan los privilegios por
--      defecto): la clasificación no se edita ni se borra; la fase no se regenera (DEC-290).
--
-- No se agrega trigger BEFORE TRUNCATE (20261027140000): esa protección es para las tablas
-- inmutables por trigger de fila (auditoría, resoluciones y parámetros). Aquí la inmutabilidad la da
-- el privilegio: siglim_app no tiene UPDATE, DELETE ni TRUNCATE, igual que en las demás tablas de
-- historial que no están en esa lista.
--
-- Regla: no se editan las migraciones ya aplicadas (supabase/README.md, ADR-0004).
-- Refs: B-25.1, RF-076, RF-077, RF-078, RN-022, DEC-28, DEC-290, DEC-292, ADR-0014
-- =====================================================================================================

CREATE TABLE siglim.clasificados_fase (
  fase_id         uuid NOT NULL REFERENCES siglim.fases (id),
  equipo_id       uuid NOT NULL REFERENCES siglim.equipos (id),
  siembra         smallint NOT NULL,
  posicion_tabla  smallint NOT NULL,
  puntos          smallint NOT NULL,
  PRIMARY KEY (fase_id, equipo_id),
  UNIQUE (fase_id, siembra),
  CONSTRAINT ck_clasificados_fase_posiciones CHECK (siembra > 0 AND posicion_tabla > 0)
);
CREATE INDEX ix_clasificados_fase_equipo ON siglim.clasificados_fase (equipo_id);
-- fase_id queda cubierta por la llave primaria (columna inicial).

COMMENT ON TABLE siglim.clasificados_fase IS
  'M-10 · Equipos clasificados a la fase final con su siembra, tal como estaba la tabla oficial al generar la liguilla; no se edita (RF-077, DEC-290, DEC-292).';
COMMENT ON COLUMN siglim.clasificados_fase.fase_id IS 'Fase final (liguilla) a la que clasificó el equipo.';
COMMENT ON COLUMN siglim.clasificados_fase.equipo_id IS 'Equipo clasificado.';
COMMENT ON COLUMN siglim.clasificados_fase.siembra IS 'Lugar de siembra en la llave (1 = mejor); es la posición en la tabla (único por fase; DEC-292).';
COMMENT ON COLUMN siglim.clasificados_fase.posicion_tabla IS 'Posición del equipo en calcular_tabla() con la versión vigente de los parámetros al generar (RF-077).';
COMMENT ON COLUMN siglim.clasificados_fase.puntos IS 'Puntos del equipo en la tabla al generar la liguilla (RF-077).';
COMMENT ON INDEX siglim.ix_clasificados_fase_equipo IS 'Fases finales a las que clasificó un equipo (llave foránea equipo_id).';

-- Seguridad (ADR-0007, ADR-0014) ------------------------------------------------------------------------
ALTER TABLE siglim.clasificados_fase ENABLE ROW LEVEL SECURITY;
CREATE POLICY app_sin_restriccion ON siglim.clasificados_fase TO siglim_app USING (true) WITH CHECK (true);

-- Sin UPDATE ni DELETE: la clasificación con que se armaron las llaves no cambia (DEC-290). Los
-- privilegios por defecto del esquema (§11 de la migración inicial) dan UPDATE a las tablas nuevas:
-- se revoca aquí.
GRANT SELECT, INSERT ON siglim.clasificados_fase TO siglim_app;
REVOKE UPDATE ON siglim.clasificados_fase FROM siglim_app;
