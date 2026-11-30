-- Estructura pública de la temporada (H-19.1, DEC-247), de la migración 20261130150000_vista_publica_estructura.sql.
-- Usa los datos de prueba_flujo.sql: la temporada ACTIVA 50...01 con parámetros versión 1 (es_demo), sus
-- categorías «Primera Fuerza» (orden 1) y «Segunda» (orden 2), con un grupo «Único» cada una. Todo corre en
-- una transacción que se deshace al final.
\o /dev/null
BEGIN;

-- Datos que no pasan por los triggers: una temporada en CONFIGURACION con un grupo, una CERRADA sin
-- parámetros y una categoría de la temporada activa sin grupos.
SET session_replication_role = replica;
INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
SELECT '40000000-0000-4000-8000-0000000000f1', 'a0000000-0000-4000-8000-000000000001', 'Veteranos portal', 'VETERANOS',
       coalesce(max(orden), 0) + 1   -- ux_categorias_orden: el orden es único por liga
  FROM siglim.categorias WHERE liga_id = 'a0000000-0000-4000-8000-000000000001';
INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, estado) VALUES
  ('50000000-0000-4000-8000-0000000000f1', 'a0000000-0000-4000-8000-000000000001', 'Temporada en configuración', '2027-08-01', 'CONFIGURACION'),
  ('50000000-0000-4000-8000-0000000000f2', 'a0000000-0000-4000-8000-000000000001', 'Temporada cerrada sin parámetros', '2025-08-01', 'CERRADA');
INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego) VALUES
  ('51000000-0000-4000-8000-0000000000f1', '50000000-0000-4000-8000-0000000000f1', '40000000-0000-4000-8000-000000000001', '{7}'),
  ('51000000-0000-4000-8000-0000000000f2', '50000000-0000-4000-8000-000000000001', '40000000-0000-4000-8000-0000000000f1', '{6}');
INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre) VALUES
  ('52000000-0000-4000-8000-0000000000f1', '51000000-0000-4000-8000-0000000000f1', 'Oculto');
SET session_replication_role = origin;

SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT string_agg(categoria || '/' || coalesce(grupo, '-'), ',' ORDER BY categoria_orden, grupo)
     FROM siglim.v_publica_estructura WHERE temporada_id = '50000000-0000-4000-8000-000000000001')
  = 'Primera Fuerza/Único,Segunda/Único,Veteranos portal/-',
  'DEC-247: siglim_publico lee la estructura de la temporada activa, una fila por grupo y la categoría sin grupos con grupo NULL');
SELECT prueba.verifica(
  (SELECT bool_and(parametros_demo AND temporada_estado = 'ACTIVA')
     FROM siglim.v_publica_estructura WHERE temporada_id = '50000000-0000-4000-8000-000000000001'),
  'DEC-247: parametros_demo es el es_demo de la versión vigente (1, de demostración)');
SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM siglim.v_publica_estructura
               WHERE temporada_id = '50000000-0000-4000-8000-0000000000f1'
                  OR grupo_id = '52000000-0000-4000-8000-0000000000f1'),
  'VAL-014, DEC-247: una temporada en CONFIGURACION no aparece');
SELECT prueba.verifica(
  (SELECT parametros_demo AND categoria_id IS NULL AND grupo_id IS NULL
     FROM siglim.v_publica_estructura WHERE temporada_id = '50000000-0000-4000-8000-0000000000f2'),
  'DEC-247: una temporada CERRADA sin parámetros aparece, sin categorías y con parametros_demo true');
SELECT prueba.espera_error($$SELECT * FROM siglim.temporadas$$, 'permission denied');
SELECT prueba.espera_error($$SELECT * FROM siglim.grupos$$, 'permission denied');
SELECT prueba.espera_error($$SELECT * FROM siglim.categorias_temporada$$, 'permission denied');
SELECT prueba.espera_error($$SELECT * FROM siglim.parametros_temporada$$, 'permission denied');
RESET ROLE;

-- Una versión nueva de los parámetros confirmada como oficial cambia parametros_demo.
SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000001');   -- Presidente
INSERT INTO siglim.parametros_temporada (temporada_id, motivo, es_demo, creado_por)
VALUES ('50000000-0000-4000-8000-000000000001', 'Reglamento oficial', false, '30000000-0000-4000-8000-000000000001');
RESET ROLE;
SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT bool_and(NOT parametros_demo)
     FROM siglim.v_publica_estructura WHERE temporada_id = '50000000-0000-4000-8000-000000000001'),
  'DEC-247: parametros_demo sigue a la versión vigente (2, oficial)');
RESET ROLE;

SELECT prueba.verifica(
  has_table_privilege('siglim_publico', 'siglim.v_publica_estructura', 'SELECT')
  AND has_table_privilege('siglim_app', 'siglim.v_publica_estructura', 'SELECT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_publica_estructura', 'INSERT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_publica_estructura', 'UPDATE')
  AND NOT has_table_privilege('anon', 'siglim.v_publica_estructura', 'SELECT')
  AND NOT has_table_privilege('authenticated', 'siglim.v_publica_estructura', 'SELECT'),
  'ADR-0014: solo siglim_publico y siglim_app leen v_publica_estructura, y nadie escribe en ella');
ROLLBACK;
\o
