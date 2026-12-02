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

-- Estadísticas de jugador (B-17.1, DEC-272, DEC-273), de la migración 20261201150000_estadisticas_jugador.sql.
-- Usa los datos de prueba_flujo.sql: Juan Jugador (club A) jugó el partido a2...01, cédula APROBADA y
-- partido FINALIZADO, con un gol y una tarjeta roja. No tiene consentimiento de difusión.
\o /dev/null
BEGIN;
SELECT prueba.verifica(
  (SELECT partidos = 1 AND goles = 1 AND autogoles = 0 AND tarjetas_amarillas = 0 AND tarjetas_rojas = 1
     FROM siglim.v_estadisticas_jugador WHERE registro_jugador_id = '80000000-0000-4000-8000-000000000001'),
  'RF-054: v_estadisticas_jugador cuenta el partido jugado, el gol y la roja de la cédula aprobada');
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_estadisticas_jugador WHERE registro_jugador_id = '80000000-0000-4000-8000-000000000002') = 0,
  'DEC-272: quien no se alineó no aparece');

SET LOCAL ROLE siglim_app;
SELECT prueba.como('30000000-0000-4000-8000-000000000005');   -- Directiva A
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_estadisticas_jugador WHERE registro_jugador_id = '80000000-0000-4000-8000-000000000001') = 1,
  'ADR-0014: con security_invoker, la directiva A ve las estadísticas de su jugador');
SELECT prueba.como('30000000-0000-4000-8000-000000000006');   -- Directiva B
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_estadisticas_jugador WHERE registro_jugador_id = '80000000-0000-4000-8000-000000000001') = 0,
  'RNF-012: con security_invoker, la directiva B no ve al jugador del club A');
RESET ROLE;

SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_publica_estadisticas_jugador WHERE jugador = 'Juan Jugador') = 0,
  'RF-145: sin consentimiento de difusión el jugador no aparece en el portal');
RESET ROLE;

-- Consentimiento del titular solo para el registro deportivo: tampoco aparece.
INSERT INTO siglim.consentimientos (id, persona_id, otorgado_por_id, aviso_id, finalidades)
SELECT '2c000000-0000-4000-8000-000000000001', '21000000-0000-4000-8000-000000000001', '21000000-0000-4000-8000-000000000001', id,
       ARRAY['REGISTRO_DEPORTIVO']
  FROM siglim.avisos_privacidad
 WHERE liga_id = 'a0000000-0000-4000-8000-000000000001' AND tipo = 'SIMPLIFICADO' AND version = 'v1';
SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_publica_estadisticas_jugador WHERE jugador = 'Juan Jugador') = 0,
  'RF-145: un consentimiento sin la finalidad DIFUSION no publica al jugador');
RESET ROLE;

-- Con DIFUSION aparece con nombre y primer apellido, sin identificadores de la persona.
INSERT INTO siglim.consentimientos (id, persona_id, otorgado_por_id, aviso_id, finalidades)
SELECT '2c000000-0000-4000-8000-000000000002', '21000000-0000-4000-8000-000000000001', '21000000-0000-4000-8000-000000000001', id,
       ARRAY['REGISTRO_DEPORTIVO', 'DIFUSION']
  FROM siglim.avisos_privacidad
 WHERE liga_id = 'a0000000-0000-4000-8000-000000000001' AND tipo = 'SIMPLIFICADO' AND version = 'v1';
SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT partidos = 1 AND goles = 1 AND tarjetas_rojas = 1 AND equipo IS NOT NULL
     FROM siglim.v_publica_estadisticas_jugador WHERE jugador = 'Juan Jugador'),
  'RF-145: con DIFUSION, siglim_publico lee las estadísticas del jugador con su nombre');
RESET ROLE;
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_publica_estadisticas_jugador p
     JOIN siglim.v_estadisticas_jugador v ON v.grupo_id = p.grupo_id AND v.equipo_id = p.equipo_id
          AND v.nombre || ' ' || v.apellido_paterno = p.jugador
    WHERE (p.partidos, p.goles, p.autogoles, p.tarjetas_amarillas, p.tarjetas_rojas)
          IS DISTINCT FROM (v.partidos, v.goles, v.autogoles, v.tarjetas_amarillas, v.tarjetas_rojas)) = 0
  AND (SELECT count(*) FROM siglim.v_publica_estadisticas_jugador) > 0,
  'DEC-272: la vista pública da las mismas cifras que v_estadisticas_jugador');
SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = 'siglim' AND table_name = 'v_publica_estadisticas_jugador'
                 AND column_name IN ('persona_id', 'registro_jugador_id', 'curp', 'apellido_materno')),
  'RNF-012: la vista pública no expone identificadores de la persona ni el segundo apellido');

-- Revocado, deja de aparecer.
UPDATE siglim.consentimientos SET revocado_en = now() WHERE id = '2c000000-0000-4000-8000-000000000002';
SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_publica_estadisticas_jugador WHERE jugador = 'Juan Jugador') = 0,
  'RF-145: al revocar el consentimiento de difusión el jugador sale del portal');
RESET ROLE;

SELECT prueba.verifica(
  has_table_privilege('siglim_app', 'siglim.v_estadisticas_jugador', 'SELECT')
  AND NOT has_table_privilege('siglim_publico', 'siglim.v_estadisticas_jugador', 'SELECT')
  AND has_table_privilege('siglim_publico', 'siglim.v_publica_estadisticas_jugador', 'SELECT')
  AND has_table_privilege('siglim_app', 'siglim.v_publica_estadisticas_jugador', 'SELECT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_estadisticas_jugador', 'INSERT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_publica_estadisticas_jugador', 'UPDATE')
  AND NOT has_table_privilege('anon', 'siglim.v_publica_estadisticas_jugador', 'SELECT')
  AND NOT has_table_privilege('authenticated', 'siglim.v_estadisticas_jugador', 'SELECT'),
  'ADR-0014: siglim_publico solo lee la vista pública; nadie escribe en las vistas de estadísticas');
ROLLBACK;
\o

-- Calendario, sanciones y equipos del portal (B-26.1, DEC-276 a DEC-279), de la migración
-- 20261201170000_vistas_publicas_portal.sql. Usa los datos de prueba_flujo.sql: el grupo «Único» de Segunda
-- (52...02) con Atlético A, Deportivo B y Unión C, y la sanción de suspensión de Juan Jugador (registrado en
-- Atlético A Segunda), VIGENTE y todavía no publicable.
\o /dev/null
BEGIN;
SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT count(*) FROM siglim.v_publica_sanciones) = 0,
  'RF-087: una sanción no publicable no aparece en el portal');
RESET ROLE;

-- Datos que no pasan por los triggers: la sanción se publica; una multa al club A publicada; una sanción
-- CUMPLIDA publicada; una fecha de programación con una jornada PUBLICADO y otra BORRADOR, cada una con un
-- descanso, y un descanso reemplazado.
SET session_replication_role = replica;
UPDATE siglim.sanciones SET publicable = true, publicada_en = now()
 WHERE resolucion_id = 'c3000000-0000-4000-8000-000000000001';
INSERT INTO siglim.sanciones (id, resolucion_id, tipo, sujeto, efecto, club_id, temporada_id, monto, publicable, publicada_en)
VALUES ('c4000000-0000-4000-8000-0000000000f1', 'c3000000-0000-4000-8000-000000000001', 'MULTA', 'CLUB', 'HACIA_ADELANTE',
        'c0000000-0000-4000-8000-00000000000a', '50000000-0000-4000-8000-000000000001', 987.65, true, now());
INSERT INTO siglim.sanciones (id, resolucion_id, tipo, sujeto, efecto, equipo_id, temporada_id, partidos,
                              partidos_cumplidos, estado, publicable, publicada_en)
VALUES ('c4000000-0000-4000-8000-0000000000f2', 'c3000000-0000-4000-8000-000000000001', 'SUSPENSION_PARTIDOS', 'EQUIPO',
        'HACIA_ADELANTE', '60000000-0000-4000-8000-00000000000b', '50000000-0000-4000-8000-000000000001', 1, 1,
        'CUMPLIDA', true, now());
INSERT INTO siglim.fechas_programacion (id, temporada_id, numero, dias) VALUES
  ('5f000000-0000-4000-8000-0000000000f1', '50000000-0000-4000-8000-000000000001', 98, '{2026-12-06,2026-12-05}'),
  ('5f000000-0000-4000-8000-0000000000f2', '50000000-0000-4000-8000-000000000001', 99, '{2026-12-12}');
INSERT INTO siglim.jornadas (id, grupo_id, numero, estado_publicacion, fecha_id) VALUES
  ('5e000000-0000-4000-8000-0000000000f1', '52000000-0000-4000-8000-000000000002', 98, 'PUBLICADO', '5f000000-0000-4000-8000-0000000000f1'),
  ('5e000000-0000-4000-8000-0000000000f2', '52000000-0000-4000-8000-000000000002', 99, 'BORRADOR', '5f000000-0000-4000-8000-0000000000f2');
INSERT INTO siglim.emparejamientos (id, grupo_id, vuelta, numero_fecha, equipo_local_id, vigente, reemplazado_en, motivo_reemplazo) VALUES
  ('5d000000-0000-4000-8000-0000000000f1', '52000000-0000-4000-8000-000000000002', 1, 98, '60000000-0000-4000-8000-00000000000c', true, NULL, NULL),
  ('5d000000-0000-4000-8000-0000000000f2', '52000000-0000-4000-8000-000000000002', 1, 99, '60000000-0000-4000-8000-00000000000a', true, NULL, NULL),
  ('5d000000-0000-4000-8000-0000000000f3', '52000000-0000-4000-8000-000000000002', 1, 98, '60000000-0000-4000-8000-00000000000b', false, now(), 'Calendario regenerado');
-- Liguilla (B-25): jornada de fase final PUBLICADO con la fecha 97 y un descanso vigente con numero_fecha 97.
INSERT INTO siglim.fases (id, grupo_id, parametros_id) VALUES
  ('5c000000-0000-4000-8000-0000000000f1', '52000000-0000-4000-8000-000000000002', gen_random_uuid());
INSERT INTO siglim.fechas_programacion (id, temporada_id, numero, dias) VALUES
  ('5f000000-0000-4000-8000-0000000000f3', '50000000-0000-4000-8000-000000000001', 97, '{2026-12-19}');
INSERT INTO siglim.jornadas (id, grupo_id, fase_id, numero, estado_publicacion, fecha_id) VALUES
  ('5e000000-0000-4000-8000-0000000000f3', '52000000-0000-4000-8000-000000000002', '5c000000-0000-4000-8000-0000000000f1',
   1, 'PUBLICADO', '5f000000-0000-4000-8000-0000000000f3');
INSERT INTO siglim.emparejamientos (id, grupo_id, vuelta, numero_fecha, equipo_local_id) VALUES
  ('5d000000-0000-4000-8000-0000000000f4', '52000000-0000-4000-8000-000000000002', 1, 97, '60000000-0000-4000-8000-00000000000b');
SET session_replication_role = origin;

SET LOCAL ROLE siglim_publico;
SELECT prueba.verifica(
  (SELECT sancionado = 'Jugador (dato reservado)' AND equipo = 'Atlético A Segunda' AND categoria IS NOT NULL
          AND partidos = 2 AND partidos_cumplidos = 0 AND articulo = 'P-1' AND articulo_descripcion = 'Suspensión por expulsión'
     FROM siglim.v_publica_sanciones WHERE sujeto = 'JUGADOR'),
  'DEC-278: la sanción del jugador publicada trae el equipo y la categoría de su registro, los partidos cumplidos y el artículo');
SELECT prueba.verifica(
  (SELECT sancionado = 'Club Atlético A' AND equipo_id IS NULL AND categoria_id IS NULL
     FROM siglim.v_publica_sanciones WHERE sancion_id = 'c4000000-0000-4000-8000-0000000000f1'),
  'DEC-278: la multa al club aparece con su nombre, sin equipo ni categoría');
SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM siglim.v_publica_sanciones WHERE sancion_id = 'c4000000-0000-4000-8000-0000000000f2'),
  'RF-087: una sanción CUMPLIDA no aparece aunque esté publicada');
SELECT prueba.verifica(
  (SELECT fecha_inicio = DATE '2026-12-05' AND fecha_fin = DATE '2026-12-06' AND NOT es_fase_final
     FROM siglim.v_publica_jornadas WHERE jornada_id = '5e000000-0000-4000-8000-0000000000f1'),
  'DEC-276: la jornada publicada trae el primer y el último día de su fecha de programación');
SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM siglim.v_publica_jornadas WHERE jornada_id = '5e000000-0000-4000-8000-0000000000f2'),
  'VAL-014: una jornada BORRADOR no aparece en el calendario');
SELECT prueba.verifica(
  (SELECT string_agg(equipo, ',') FROM siglim.v_publica_descansos WHERE grupo_id = '52000000-0000-4000-8000-000000000002')
  = 'Unión C Segunda',
  'RF-037, DEC-276: solo el descanso vigente de la jornada publicada; ni el de la BORRADOR ni el reemplazado');
SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM siglim.v_publica_descansos
               WHERE jornada_id = '5e000000-0000-4000-8000-0000000000f3'
                  OR emparejamiento_id = '5d000000-0000-4000-8000-0000000000f4'),
  'DEC-276: una jornada de fase final publicada no se cruza con el descanso vigente de su mismo número de fecha');
SELECT prueba.verifica(
  (SELECT bool_and(club_id IS NOT NULL) AND count(*) > 0
     FROM siglim.v_publica_equipos WHERE grupo_id = '52000000-0000-4000-8000-000000000002'),
  'DEC-279: v_publica_equipos trae el identificador del club');
SELECT prueba.espera_error($$SELECT * FROM siglim.emparejamientos$$, 'permission denied');
SELECT prueba.espera_error($$SELECT * FROM siglim.sanciones$$, 'permission denied');
RESET ROLE;

SELECT prueba.verifica(
  NOT EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = 'siglim'
                 AND table_name IN ('v_publica_sanciones', 'v_publica_equipos', 'v_publica_comunicados',
                                    'v_publica_jornadas', 'v_publica_descansos')
                 AND column_name IN ('curp', 'persona_id', 'folio', 'expediente_id', 'monto', 'correo', 'telefono',
                                     'fecha_nacimiento', 'redactado_por', 'aprobado_por')),
  'RNF-012, DEC-278: las vistas del portal no exponen CURP, persona, folio, monto ni redactor');
SELECT prueba.verifica(
  has_table_privilege('siglim_publico', 'siglim.v_publica_jornadas', 'SELECT')
  AND has_table_privilege('siglim_publico', 'siglim.v_publica_descansos', 'SELECT')
  AND has_table_privilege('siglim_publico', 'siglim.v_publica_sanciones', 'SELECT')
  AND has_table_privilege('siglim_publico', 'siglim.v_publica_equipos', 'SELECT')
  AND has_table_privilege('siglim_app', 'siglim.v_publica_jornadas', 'SELECT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_publica_jornadas', 'INSERT')
  AND NOT has_table_privilege('siglim_app', 'siglim.v_publica_descansos', 'UPDATE')
  AND NOT has_table_privilege('anon', 'siglim.v_publica_jornadas', 'SELECT')
  AND NOT has_table_privilege('authenticated', 'siglim.v_publica_descansos', 'SELECT'),
  'ADR-0014: siglim_publico lee las vistas nuevas y las redefinidas; nadie escribe en las nuevas');
ROLLBACK;
\o
