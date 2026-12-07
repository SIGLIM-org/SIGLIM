-- =====================================================================================================
-- SIGLIM · Semilla de demostración (T-05.1)
--
-- Datos FICTICIOS para el recorrido completo (temporada → club → registro validado → jornada aprobada →
-- designación → partido → cédula validada → tabla → portal) y para la demostración de la liguilla (B-25).
-- No es una migración: no está en supabase/migrations/ y la integración de GitHub no la aplica. Se carga
-- a mano, DESPUÉS de todas las migraciones, como dueño del esquema (Supabase → SQL Editor, o psql).
--
-- Qué carga (todo con el sufijo «(demo)» y UUID fijos con el prefijo 5eedTTTT-0000-4000-8000-…):
--   · «Temporada Demo 2027» ACTIVA, una vuelta; parámetros [DEMO] con 8 clasificados, liguilla a partido
--     único y empate por penales.
--   · 8 clubes con afiliación aprobada, 16 equipos, 12 jugadores por equipo con registro ACTIVO (documentos
--     aprobados y consentimiento), 4 canchas y 6 árbitros validados con disponibilidad sáb/dom 08:00-18:00.
--   · Libre (domingo): 1 grupo de 10 equipos con la fase regular completa (9 jornadas publicadas, 45
--     partidos FINALIZADO con cédula aprobada por el árbitro central, goles y resultado oficial). Los
--     marcadores dejan la tabla sin empates en puntos del 1.º al 10.º: el corte 8.º/9.º está libre.
--   · Femenil (sábado): 1 grupo de 6 equipos con el calendario generado (emparejamientos de las fechas 1 a
--     5) y sus fechas de programación semanales desde el sábado 5-dic-2026, sin jornadas ni partidos:
--     listo para la asignación (H-33). La fecha 1 ya pasó en la demo: al publicarla, sus partidos
--     pasan solos a EN_CURSO (RF-127) y se puede capturar su cédula.
--   · Cuentas: perfiles con sus roles para +programador, +presidente, +capturista y +comision; Directiva
--     de club en dos clubes demo para +camilo y +directiva. Si ya existe un perfil con ese correo, se
--     reutiliza. Al final se enlaza cada perfil con su cuenta de Supabase Auth si ya existe.
--
-- Reglas que respeta: no desactiva triggers ni cambia session_replication_role; cada estado se alcanza con
-- las transiciones que aceptan los triggers (jornada BORRADOR → REVISION → PUBLICADO; partido PROGRAMADO →
-- EN_CURSO → FINALIZADO; cédula EN_CAPTURA → PENDIENTE_VALIDACION → APROBADA), con el usuario (claim
-- perfil_id) y el motivo (siglim.motivo) de cada paso, como lo hace el backend.
--
-- Idempotente: se puede ejecutar varias veces (por ejemplo, después de invitar las cuentas, para
-- enlazarlas). Cada INSERT usa un UUID fijo con ON CONFLICT DO NOTHING; los que pasan por un trigger
-- BEFORE INSERT que fallaría o tendría efectos al repetirse llevan además WHERE NOT EXISTS, y cada
-- transición parte de su estado de origen. No borra ni modifica datos que no sean de la semilla.
--
-- Guarda: si la liga ya tiene una temporada ACTIVA distinta de la demo, se detiene sin cargar nada (solo
-- puede haber una activa, RN-058): ciérrala desde la aplicación y vuelve a ejecutarla.
--
-- Fuera de alcance: la foto de la tabla por jornada (tabla_historial, B-16), los cobros automáticos por
-- partido (B-30) y la auditoría de cada operación, que los escribe el backend; los archivos de los
-- documentos no existen en S3 (solo sus filas).
--
-- Refs: T-05.1 (SCRUM-322), RF-001, RF-033, RF-046, RF-048, RF-049, RF-077, RF-121, RF-123, RN-021, RN-058,
--       VAL-001, VAL-011, DEC-174, DEC-175, DEC-291
-- =====================================================================================================

BEGIN;

-- -----------------------------------------------------------------------------------------------------
-- 0. Utilidades de la carga (objetos temporales: desaparecen con la sesión)
-- -----------------------------------------------------------------------------------------------------
CREATE FUNCTION pg_temp.demo_id(p_tipo integer, p_n integer) RETURNS uuid
LANGUAGE sql IMMUTABLE AS
$$ SELECT format('5eed%s-0000-4000-8000-%s', lpad(p_tipo::text, 4, '0'), lpad(p_n::text, 12, '0'))::uuid $$;
-- Tipos: 1 temporada · 2 parámetros · 3 categorías · 4 categorías de la temporada · 5 grupos · 6 sede ·
-- 7 canchas · 8 disponibilidad de canchas · 9 clubes · 10 afiliaciones · 11 equipos · 12 personas ·
-- 13 registros · 14 documentos · 15 consentimientos · 16 árbitros · 17 disponibilidad arbitral ·
-- 18 perfiles · 19 asignaciones de rol · 20 jornadas · 21 partidos · 22 designaciones · 23 cédulas ·
-- 24 alineaciones · 25 eventos de cédula · 26 resultados · 27 fechas de programación · 28 emparejamientos

-- Quién actúa en cada paso (clave → perfil); los perfiles de las cuentas pueden ser preexistentes.
CREATE TEMP TABLE demo_actor (clave text PRIMARY KEY, perfil_id uuid NOT NULL) ON COMMIT DROP;

CREATE FUNCTION pg_temp.perfil(p_clave text) RETURNS uuid
LANGUAGE sql STABLE AS $$ SELECT perfil_id FROM pg_temp.demo_actor WHERE clave = p_clave $$;

-- Fija el usuario (claim perfil_id) y el motivo de la transacción, como el backend (ADR-0014).
CREATE FUNCTION pg_temp.actuar(p_clave text, p_motivo text DEFAULT NULL) RETURNS void
LANGUAGE plpgsql AS $$
BEGIN
  PERFORM set_config('request.jwt.claims', json_build_object('perfil_id', pg_temp.perfil(p_clave))::text, true);
  PERFORM set_config('siglim.motivo', coalesce(p_motivo, ''), true);
END $$;

-- Cuentas de la demostración. Antes de cargar, invítalas en Authentication → Users (ver supabase/README.md).
CREATE TEMP TABLE demo_cuenta (clave text PRIMARY KEY, n integer, correo text, nombre text, rol text,
                               ambito text, club integer) ON COMMIT DROP;
INSERT INTO demo_cuenta VALUES
  ('PROGRAMADOR', 1, 'lopezmezaleonardo553+programador@gmail.com', 'Programador (demo)',         'PROGRAMADOR',        'LIGA', NULL),
  ('PRESIDENTE',  2, 'lopezmezaleonardo553+presidente@gmail.com',  'Presidente (demo)',          'PRESIDENTE',         'LIGA', NULL),
  ('CAPTURISTA',  3, 'lopezmezaleonardo553+capturista@gmail.com',  'Capturista (demo)',          'CAPTURISTA',         'LIGA', NULL),
  ('COMISION',    4, 'lopezmezaleonardo553+comision@gmail.com',    'Comisión de Arbitraje (demo)', 'COMISION_ARBITRAJE', 'LIGA', NULL),
  ('CAMILO',      5, 'lopezmezaleonardo553+camilo@gmail.com',      'Directiva Halcones (demo)',  'DIRECTIVA_CLUB',     'CLUB', 1),
  ('DIRECTIVA',   6, 'lopezmezaleonardo553+directiva@gmail.com',   'Directiva Los Fresnos (demo)', 'DIRECTIVA_CLUB',   'CLUB', 2);

-- Clubes y equipos. Libre: equipos 1 a 10 (los clubes 1 y 2 tienen dos); Femenil: equipos 11 a 16.
CREATE TEMP TABLE demo_club (n integer PRIMARY KEY, nombre text, colores text) ON COMMIT DROP;
INSERT INTO demo_club VALUES
  (1, 'Club Halcones del Valle (demo)',   'Verde y blanco'),
  (2, 'Deportivo Los Fresnos (demo)',     'Azul marino y gris'),
  (3, 'Club Ciervos Azules (demo)',       'Azul cielo'),
  (4, 'Unión Jacarandas (demo)',          'Morado y blanco'),
  (5, 'Club Estrella Polar (demo)',       'Blanco y plata'),
  (6, 'Deportivo Los Sauces (demo)',      'Verde olivo'),
  (7, 'Atlético Cantera Norte (demo)',    'Rojo y negro'),
  (8, 'Club Colibríes de Oro (demo)',     'Dorado y negro');

CREATE TEMP TABLE demo_equipo (n integer PRIMARY KEY, club integer, categoria integer, nombre text) ON COMMIT DROP;
INSERT INTO demo_equipo VALUES
  ( 1, 1, 1, 'Halcones del Valle (demo)'),
  ( 2, 2, 1, 'Los Fresnos (demo)'),
  ( 3, 3, 1, 'Ciervos Azules (demo)'),
  ( 4, 4, 1, 'Jacarandas (demo)'),
  ( 5, 5, 1, 'Estrella Polar (demo)'),
  ( 6, 6, 1, 'Los Sauces (demo)'),
  ( 7, 7, 1, 'Cantera Norte (demo)'),
  ( 8, 8, 1, 'Colibríes de Oro (demo)'),
  ( 9, 1, 1, 'Halcones del Valle B (demo)'),
  (10, 2, 1, 'Los Fresnos B (demo)'),
  (11, 3, 2, 'Ciervos Azules Femenil (demo)'),
  (12, 4, 2, 'Jacarandas Femenil (demo)'),
  (13, 5, 2, 'Estrella Polar Femenil (demo)'),
  (14, 6, 2, 'Los Sauces Femenil (demo)'),
  (15, 7, 2, 'Cantera Norte Femenil (demo)'),
  (16, 8, 2, 'Colibríes de Oro Femenil (demo)');

-- Fase regular de Libre: método del círculo, 5 partidos por domingo (08:00 en las canchas 1 a 4 y 10:00 en
-- la 1). Árbitro central: nunca de un club de los equipos (VAL-019) ni en dos partidos a la vez.
-- Puntos finales: 25, 21, 19, 18, 16, 15, 9, 5, 4 y 0 (sin empates en puntos).
CREATE TEMP TABLE demo_partido (n integer PRIMARY KEY, jornada integer, hora time, cancha integer, local integer,
                                visitante integer, gl integer, gv integer, arbitro integer) ON COMMIT DROP;
INSERT INTO demo_partido VALUES
  ( 1, 1, '08:00', 1,  1, 10, 2, 3, 3), ( 2, 1, '08:00', 2,  2,  9, 0, 1, 4), ( 3, 1, '08:00', 3,  8,  3, 1, 2, 1),
  ( 4, 1, '08:00', 4,  4,  7, 3, 0, 2), ( 5, 1, '10:00', 1,  6,  5, 1, 0, 1),
  ( 6, 2, '08:00', 1,  9,  1, 2, 3, 5), ( 7, 2, '08:00', 2, 10,  8, 1, 0, 6), ( 8, 2, '08:00', 3,  7,  2, 1, 2, 3),
  ( 9, 2, '08:00', 4,  3,  6, 3, 0, 2), (10, 2, '10:00', 1,  5,  4, 0, 1, 6),
  (11, 3, '08:00', 1,  1,  8, 3, 2, 4), (12, 3, '08:00', 2,  9,  7, 1, 0, 5), (13, 3, '08:00', 3,  6, 10, 2, 1, 1),
  (14, 3, '08:00', 4,  2,  5, 3, 0, 3), (15, 3, '10:00', 1,  4,  3, 1, 1, 2),
  (16, 4, '08:00', 1,  7,  1, 2, 3, 4), (17, 4, '08:00', 2,  8,  6, 0, 1, 5), (18, 4, '08:00', 3,  5,  9, 1, 2, 6),
  (19, 4, '08:00', 4, 10,  4, 0, 3, 1), (20, 4, '10:00', 1,  3,  2, 1, 0, 4),
  (21, 5, '08:00', 1,  1,  6, 3, 2, 2), (22, 5, '08:00', 2,  7,  5, 2, 2, 3), (23, 5, '08:00', 3,  4,  8, 2, 1, 5),
  (24, 5, '08:00', 4,  9,  3, 0, 3, 6), (25, 5, '10:00', 1,  2, 10, 0, 1, 1),
  (26, 6, '08:00', 1,  5,  1, 2, 3, 2), (27, 6, '08:00', 2,  6,  4, 1, 0, 3), (28, 6, '08:00', 3,  3,  7, 2, 1, 4),
  (29, 6, '08:00', 4,  8,  2, 0, 3, 5), (30, 6, '10:00', 1, 10,  9, 0, 1, 6),
  (31, 7, '08:00', 1,  1,  4, 3, 2, 2), (32, 7, '08:00', 2,  5,  3, 0, 1, 1), (33, 7, '08:00', 3,  2,  6, 1, 2, 3),
  (34, 7, '08:00', 4,  7, 10, 0, 3, 4), (35, 7, '10:00', 1,  9,  8, 1, 0, 5),
  (36, 8, '08:00', 1,  3,  1, 3, 2, 6), (37, 8, '08:00', 2,  4,  2, 1, 0, 1), (38, 8, '08:00', 3, 10,  5, 2, 1, 3),
  (39, 8, '08:00', 4,  6,  9, 3, 0, 2), (40, 8, '10:00', 1,  8,  7, 0, 1, 4),
  (41, 9, '08:00', 1,  1,  2, 3, 2, 5), (42, 9, '08:00', 2,  3, 10, 1, 0, 6), (43, 9, '08:00', 3,  9,  4, 2, 1, 2),
  (44, 9, '08:00', 4,  5,  8, 3, 0, 1), (45, 9, '10:00', 1,  7,  6, 1, 1, 3);

-- Calendario de Femenil (método del círculo, una vuelta): emparejamiento, fecha, local, visitante.
CREATE TEMP TABLE demo_emparejamiento (n integer PRIMARY KEY, fecha integer, local integer, visitante integer)
  ON COMMIT DROP;
INSERT INTO demo_emparejamiento VALUES
  ( 1, 1, 11, 16), ( 2, 1, 12, 15), ( 3, 1, 14, 13),
  ( 4, 2, 15, 11), ( 5, 2, 16, 14), ( 6, 2, 13, 12),
  ( 7, 3, 11, 14), ( 8, 3, 15, 13), ( 9, 3, 12, 16),
  (10, 4, 13, 11), (11, 4, 14, 12), (12, 4, 16, 15),
  (13, 5, 11, 12), (14, 5, 13, 16), (15, 5, 15, 14);

-- Personas ficticias: 192 jugadores (12 por equipo; p = (equipo - 1) * 12 + número) y 6 árbitros (193 a
-- 198). CURP sintética válida para ck_personas_curp: DEMO + AAMMDD + sexo + MNDMO + homoclave única.
CREATE TEMP TABLE demo_persona ON COMMIT DROP AS
SELECT p,
       CASE WHEN p BETWEEN 121 AND 192 THEN 'M' ELSE 'H' END AS sexo,
       (CASE WHEN p BETWEEN 121 AND 192
             THEN (ARRAY['Adriana','Brenda','Carla','Daniela','Elena','Fernanda','Gabriela','Hilda','Irene','Julia',
                         'Karen','Lucía','Mariana','Noemí','Olivia','Paola','Regina','Sofía','Tania','Valeria'])[1 + (p * 7) % 20]
             ELSE (ARRAY['Andrés','Bruno','Carlos','Diego','Emilio','Fernando','Gael','Héctor','Iván','Joel',
                         'Kevin','Leonel','Mauricio','Nicolás','Omar','Pablo','Rodrigo','Saúl','Tomás','Uriel'])[1 + (p * 7) % 20]
        END)::varchar AS nombre,
       (ARRAY['Aguilar','Barajas','Cervantes','Domínguez','Escobar','Figueroa','Gallardo','Hinojosa','Ibarra','Jaramillo',
              'Lara','Medina','Navarro','Ochoa','Pacheco','Quintero','Rangel','Salazar','Tapia','Urbina',
              'Valdés','Villaseñor','Zamora','Arreola','Bautista','Cisneros','Esquivel','Galindo','Montoya','Solís'])[1 + (p * 13) % 30]::varchar
         AS apellido_paterno,
       ((ARRAY['Aguilar','Barajas','Cervantes','Domínguez','Escobar','Figueroa','Gallardo','Hinojosa','Ibarra','Jaramillo',
               'Lara','Medina','Navarro','Ochoa','Pacheco','Quintero','Rangel','Salazar','Tapia','Urbina',
               'Valdés','Villaseñor','Zamora','Arreola','Bautista','Cisneros','Esquivel','Galindo','Montoya','Solís'])[1 + (p * 11 + 3) % 30]
         || ' (demo)')::varchar AS apellido_materno,
       (date '1988-01-01' + (p * 97) % 5400) AS fecha_nacimiento
FROM generate_series(1, 198) AS p;

-- -----------------------------------------------------------------------------------------------------
-- 1. Guarda: no cargar nada si algo de la liga lo impide
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE
  v_liga uuid := 'a0000000-0000-4000-8000-000000000001';
  v_demo uuid := pg_temp.demo_id(1, 1);
  v_otra record;
  v_estado siglim.estado_temporada;
BEGIN
  IF NOT EXISTS (SELECT 1 FROM siglim.ligas WHERE id = v_liga) THEN
    RAISE EXCEPTION 'No existe la liga de las migraciones (%): aplica todas las migraciones antes de la semilla.', v_liga;
  END IF;

  SELECT t.id, t.nombre INTO v_otra FROM siglim.temporadas t
   WHERE t.liga_id = v_liga AND t.estado = 'ACTIVA' AND t.id <> v_demo LIMIT 1;
  IF FOUND THEN
    RAISE EXCEPTION 'La liga ya tiene la temporada ACTIVA «%» (%). Solo puede haber una activa (RN-058) y la semilla activa «Temporada Demo 2027»: cierra esa temporada desde la aplicación (Temporadas → Cerrar) y vuelve a ejecutar la semilla. No se cargó nada.',
      v_otra.nombre, v_otra.id;
  END IF;

  SELECT estado INTO v_estado FROM siglim.temporadas WHERE id = v_demo;
  IF v_estado = 'CERRADA' THEN
    RAISE EXCEPTION 'La «Temporada Demo 2027» de la semilla ya está CERRADA y una temporada cerrada no se reabre (RF-001). No se cargó nada.';
  END IF;

  -- Un nombre de la semilla ocupado por otro registro haría que ON CONFLICT lo omitiera en silencio.
  IF EXISTS (SELECT 1 FROM siglim.temporadas WHERE liga_id = v_liga AND nombre = 'Temporada Demo 2027' AND id <> v_demo)
     OR EXISTS (SELECT 1 FROM siglim.clubes c JOIN pg_temp.demo_club d ON d.nombre = c.nombre
                 WHERE c.liga_id = v_liga AND c.id <> pg_temp.demo_id(9, d.n))
     OR EXISTS (SELECT 1 FROM siglim.categorias WHERE liga_id = v_liga AND nombre IN ('Libre (demo)', 'Femenil (demo)')
                   AND id NOT IN (pg_temp.demo_id(3, 1), pg_temp.demo_id(3, 2)))
     OR EXISTS (SELECT 1 FROM siglim.canchas c JOIN generate_series(1, 4) k ON c.nombre = format('Cancha %s (demo)', k)
                 WHERE c.liga_id = v_liga AND c.id <> pg_temp.demo_id(7, k))
     OR EXISTS (SELECT 1 FROM siglim.personas x JOIN pg_temp.demo_persona d
                  ON x.curp = 'DEMO' || to_char(d.fecha_nacimiento, 'YYMMDD') || d.sexo || 'MNDMO' || chr(65 + d.p / 10) || (d.p % 10)
                 WHERE x.id <> pg_temp.demo_id(12, d.p)) THEN
    RAISE EXCEPTION 'Un nombre o CURP de la semilla ya lo usa otro registro de la liga (temporada, club, categoría, cancha o persona). Renómbralo o revisa los datos. No se cargó nada.';
  END IF;
END $$;

-- -----------------------------------------------------------------------------------------------------
-- 2. Perfiles de las cuentas (se reutiliza el perfil si ya existe uno con ese correo)
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE
  c record;
  v_perfil uuid;
BEGIN
  FOR c IN SELECT * FROM pg_temp.demo_cuenta ORDER BY n LOOP
    SELECT id INTO v_perfil FROM siglim.perfiles
     WHERE lower(btrim(correo)) = c.correo AND NOT es_sistema
     ORDER BY (id = pg_temp.demo_id(18, c.n)) DESC, creado_en, id
     LIMIT 1;
    IF v_perfil IS NULL THEN
      v_perfil := pg_temp.demo_id(18, c.n);
      INSERT INTO siglim.perfiles (id, nombre_mostrado, correo) VALUES (v_perfil, c.nombre, c.correo)
      ON CONFLICT DO NOTHING;
    ELSIF v_perfil <> pg_temp.demo_id(18, c.n) THEN
      RAISE NOTICE 'Cuenta %: se reutiliza el perfil existente % (no se cambia su nombre ni su estado).', c.correo, v_perfil;
      IF NOT (SELECT activo FROM siglim.perfiles WHERE id = v_perfil) THEN
        RAISE NOTICE 'Cuenta %: el perfil existente está INACTIVO; actívalo desde la aplicación para usarlo en la demo.', c.correo;
      END IF;
    END IF;
    INSERT INTO pg_temp.demo_actor VALUES (c.clave, v_perfil);
  END LOOP;
END $$;

-- Perfiles sin cuenta: el sistema y la Secretaría (valida registros y documentos)
INSERT INTO pg_temp.demo_actor VALUES ('SISTEMA', 'a0000000-0000-4000-8000-000000000002');
INSERT INTO siglim.perfiles (id, nombre_mostrado, correo)
VALUES (pg_temp.demo_id(18, 7), 'Secretaría (demo)', 'secretaria.demo@example.com')
ON CONFLICT DO NOTHING;
INSERT INTO pg_temp.demo_actor VALUES ('SECRETARIA', pg_temp.demo_id(18, 7));

-- -----------------------------------------------------------------------------------------------------
-- 3. Temporada, parámetros, categorías y grupos (M-02)
-- -----------------------------------------------------------------------------------------------------
SELECT pg_temp.actuar('SISTEMA');

INSERT INTO siglim.temporadas (id, liga_id, nombre, fecha_inicio, fecha_fin, creado_por)
VALUES (pg_temp.demo_id(1, 1), 'a0000000-0000-4000-8000-000000000001', 'Temporada Demo 2027',
        DATE '2026-09-05', DATE '2027-06-27', pg_temp.perfil('SISTEMA'))
ON CONFLICT DO NOTHING;

-- [DEMO] Valores de demostración (es_demo = true): 8 clasificados, partido único y penales.
INSERT INTO siglim.parametros_temporada (id, temporada_id, version, clasificados_liguilla, formato_liguilla,
                                         empate_liguilla_por_penales, vueltas, es_demo, motivo, creado_por)
SELECT pg_temp.demo_id(2, 1), pg_temp.demo_id(1, 1), 1, 8, 'PARTIDO_UNICO', true, 1, true,
       'Parámetros de demostración de la semilla T-05.1 (no oficiales)', pg_temp.perfil('SISTEMA')
WHERE NOT EXISTS (SELECT 1 FROM siglim.parametros_temporada WHERE temporada_id = pg_temp.demo_id(1, 1))
ON CONFLICT DO NOTHING;

INSERT INTO siglim.categorias (id, liga_id, nombre, tipo, orden)
SELECT pg_temp.demo_id(3, x.n), 'a0000000-0000-4000-8000-000000000001', x.nombre, 'LIBRE',
       (SELECT coalesce(max(orden), 0) FROM siglim.categorias
         WHERE liga_id = 'a0000000-0000-4000-8000-000000000001') + x.n
FROM (VALUES (1, 'Libre (demo)'), (2, 'Femenil (demo)')) AS x (n, nombre)
WHERE NOT EXISTS (SELECT 1 FROM siglim.categorias WHERE id = pg_temp.demo_id(3, x.n))
ON CONFLICT DO NOTHING;

-- Libre juega en domingo (7) y Femenil en sábado (6) (DEC-177)
INSERT INTO siglim.categorias_temporada (id, temporada_id, categoria_id, dias_juego)
VALUES (pg_temp.demo_id(4, 1), pg_temp.demo_id(1, 1), pg_temp.demo_id(3, 1), '{7}'),
       (pg_temp.demo_id(4, 2), pg_temp.demo_id(1, 1), pg_temp.demo_id(3, 2), '{6}')
ON CONFLICT DO NOTHING;

INSERT INTO siglim.grupos (id, categoria_temporada_id, nombre)
VALUES (pg_temp.demo_id(5, 1), pg_temp.demo_id(4, 1), 'Grupo A'),
       (pg_temp.demo_id(5, 2), pg_temp.demo_id(4, 2), 'Grupo A')
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------------------------------
-- 4. Sede, canchas y su disponibilidad sáb/dom 08:00-18:00 durante la temporada (M-06)
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.sedes (id, liga_id, nombre, direccion)
VALUES (pg_temp.demo_id(6, 1), 'a0000000-0000-4000-8000-000000000001', 'Unidad Deportiva Poniente (demo)',
        'Dirección ficticia de demostración')
ON CONFLICT DO NOTHING;

INSERT INTO siglim.canchas (id, liga_id, sede_id, nombre, ubicacion, propietario, caracteristicas)
SELECT pg_temp.demo_id(7, k), 'a0000000-0000-4000-8000-000000000001', pg_temp.demo_id(6, 1),
       format('Cancha %s (demo)', k), 'UNIDAD_DEPORTIVA', 'LIGA', 'Pasto sintético, futbol 11 (demo)'
FROM generate_series(1, 4) AS k
ON CONFLICT DO NOTHING;

INSERT INTO siglim.disponibilidad_canchas (id, cancha_id, tipo, periodo, creado_por)
SELECT pg_temp.demo_id(8, k * 1000 + d), pg_temp.demo_id(7, k), 'DISPONIBLE',
       tstzrange(((DATE '2026-09-05' + d) + TIME '08:00') AT TIME ZONE 'America/Mexico_City',
                 ((DATE '2026-09-05' + d) + TIME '18:00') AT TIME ZONE 'America/Mexico_City'),
       pg_temp.perfil('SISTEMA')
FROM generate_series(1, 4) AS k
CROSS JOIN generate_series(0, DATE '2027-06-27' - DATE '2026-09-05') AS d
WHERE extract(isodow FROM DATE '2026-09-05' + d) IN (6, 7)
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------------------------------
-- 5. Clubes, afiliaciones y equipos (M-03)
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.clubes (id, liga_id, nombre)
SELECT pg_temp.demo_id(9, c.n), 'a0000000-0000-4000-8000-000000000001', c.nombre FROM pg_temp.demo_club c
ON CONFLICT DO NOTHING;

INSERT INTO siglim.afiliaciones (id, club_id, temporada_id, folio, colores_uniforme, estado, capturada_por,
                                 resuelta_por, resuelta_en, observaciones)
SELECT pg_temp.demo_id(10, c.n), pg_temp.demo_id(9, c.n), pg_temp.demo_id(1, 1), format('DEMO-%s', lpad(c.n::text, 3, '0')),
       c.colores, 'APROBADA', pg_temp.perfil('SECRETARIA'), pg_temp.perfil('PRESIDENTE'), now(),
       'Afiliación de demostración'
FROM pg_temp.demo_club c
ON CONFLICT DO NOTHING;

INSERT INTO siglim.afiliacion_categorias (afiliacion_id, categoria_id)
SELECT DISTINCT pg_temp.demo_id(10, e.club), pg_temp.demo_id(3, e.categoria) FROM pg_temp.demo_equipo e
ON CONFLICT DO NOTHING;

INSERT INTO siglim.equipos (id, club_id, grupo_id, nombre)
SELECT pg_temp.demo_id(11, e.n), pg_temp.demo_id(9, e.club), pg_temp.demo_id(5, e.categoria), e.nombre
FROM pg_temp.demo_equipo e
ON CONFLICT DO NOTHING;

-- La temporada se activa con sus parámetros ya registrados (RF-001, RF-100)
UPDATE siglim.temporadas SET estado = 'ACTIVA' WHERE id = pg_temp.demo_id(1, 1) AND estado = 'CONFIGURACION';

-- -----------------------------------------------------------------------------------------------------
-- 6. Roles de las cuentas y de la Secretaría (M-01)
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.asignaciones_rol (id, perfil_id, rol_id, liga_id, ambito, club_id, creado_por)
SELECT pg_temp.demo_id(19, x.n), pg_temp.perfil(x.clave), r.id, r.liga_id, x.ambito::siglim.ambito,
       CASE WHEN x.club IS NOT NULL THEN pg_temp.demo_id(9, x.club) END, pg_temp.perfil('SISTEMA')
FROM (SELECT clave, n, rol, ambito, club FROM pg_temp.demo_cuenta
      UNION ALL SELECT 'SECRETARIA', 7, 'SECRETARIO', 'LIGA', NULL) AS x
JOIN siglim.roles r ON r.codigo = x.rol AND r.liga_id = 'a0000000-0000-4000-8000-000000000001'
WHERE NOT EXISTS (SELECT 1 FROM siglim.asignaciones_rol a
                   WHERE a.perfil_id = pg_temp.perfil(x.clave) AND a.rol_id = r.id AND a.activa
                     AND a.club_id IS NOT DISTINCT FROM (CASE WHEN x.club IS NOT NULL THEN pg_temp.demo_id(9, x.club) END))
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------------------------------
-- 7. Personas, registros con documentos aprobados y consentimiento (M-03, M-04)
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.personas (id, curp, nombre, apellido_paterno, apellido_materno, fecha_nacimiento, correo, creado_por)
SELECT pg_temp.demo_id(12, d.p),
       'DEMO' || to_char(d.fecha_nacimiento, 'YYMMDD') || d.sexo || 'MNDMO' || chr(65 + d.p / 10) || (d.p % 10),
       d.nombre, d.apellido_paterno, d.apellido_materno, d.fecha_nacimiento,
       CASE WHEN d.p > 192 THEN format('arbitro%s.demo@example.com', d.p - 192) END,
       pg_temp.perfil('SECRETARIA')
FROM pg_temp.demo_persona d
ON CONFLICT DO NOTHING;

-- Alta del registro (PENDIENTE_VALIDACION) por la Secretaría
SELECT pg_temp.actuar('SECRETARIA');
INSERT INTO siglim.registros_jugador (id, persona_id, equipo_id, temporada_id, alta_en, creado_por)
SELECT pg_temp.demo_id(13, d.p), pg_temp.demo_id(12, d.p), pg_temp.demo_id(11, (d.p - 1) / 12 + 1),
       pg_temp.demo_id(1, 1), DATE '2026-08-24', pg_temp.perfil('SECRETARIA')
FROM pg_temp.demo_persona d
WHERE d.p <= 192
  AND NOT EXISTS (SELECT 1 FROM siglim.registros_jugador r WHERE r.id = pg_temp.demo_id(13, d.p))
ON CONFLICT DO NOTHING;

-- Documentos que exige LIBRE (identificación y 2 fotografías), ya aprobados (VAL-001, DEC-101). Solo filas:
-- los archivos no existen en S3, así que la vista previa del documento no abrirá.
INSERT INTO siglim.documentos (id, tipo_documento_id, registro_id, s3_bucket, s3_clave, url, tipo_mime, tamano_bytes,
                               sha256, estado_validacion, validado_por, validado_en, cargado_por)
SELECT pg_temp.demo_id(14, r.p * 10 + r.k), td.id, pg_temp.demo_id(13, r.p), 'siglim-demo', r.clave,
       'https://siglim-demo.s3.amazonaws.com/' || r.clave, r.mime, 40000 + r.p * 10 + r.k,
       encode(sha256(convert_to(pg_temp.demo_id(14, r.p * 10 + r.k)::text, 'UTF8')), 'hex'),
       'APROBADO', pg_temp.perfil('SECRETARIA'), now(), pg_temp.perfil('SECRETARIA')
FROM (SELECT p, k, CASE k WHEN 1 THEN 'IDENTIFICACION' ELSE 'FOTOGRAFIA' END AS tipo,
             CASE k WHEN 1 THEN 'application/pdf' ELSE 'image/jpeg' END AS mime,
             format('demo/registros/%s/%s.%s', pg_temp.demo_id(13, p), k, CASE k WHEN 1 THEN 'pdf' ELSE 'jpg' END) AS clave
        FROM generate_series(1, 192) AS p CROSS JOIN generate_series(1, 3) AS k) AS r
JOIN siglim.tipos_documento td ON td.codigo = r.tipo
ON CONFLICT DO NOTHING;

-- Consentimiento del titular adulto con el aviso de privacidad v1 [DEMO] (registro deportivo y difusión)
INSERT INTO siglim.consentimientos (id, persona_id, otorgado_por_id, aviso_id, finalidades, otorgado_en, registrado_por)
SELECT pg_temp.demo_id(15, p), pg_temp.demo_id(12, p), pg_temp.demo_id(12, p), a.id, a.finalidades,
       TIMESTAMPTZ '2026-08-24 10:00-06', pg_temp.perfil('SECRETARIA')
FROM generate_series(1, 192) AS p
JOIN siglim.avisos_privacidad a ON a.liga_id = 'a0000000-0000-4000-8000-000000000001'
                               AND a.tipo = 'SIMPLIFICADO' AND a.version = 'v1'
ON CONFLICT DO NOTHING;

-- Validación de la liga: PENDIENTE_VALIDACION → ACTIVO con motivo (VAL-015, RN-021)
SELECT pg_temp.actuar('SECRETARIA', 'Documentos completos y aprobados (demo)');
UPDATE siglim.registros_jugador
   SET estado = 'ACTIVO', validado_por = pg_temp.perfil('SECRETARIA'), validado_en = now()
 WHERE id IN (SELECT pg_temp.demo_id(13, p) FROM generate_series(1, 192) AS p)
   AND estado = 'PENDIENTE_VALIDACION';

-- -----------------------------------------------------------------------------------------------------
-- 8. Árbitros validados, sus perfiles (rol ARBITRO) y disponibilidad (M-05)
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.perfiles (id, persona_id, nombre_mostrado, correo)
SELECT pg_temp.demo_id(18, 10 + a), pg_temp.demo_id(12, 192 + a),
       format('Árbitro %s %s (demo)', d.nombre, d.apellido_paterno), format('arbitro%s.demo@example.com', a)
FROM generate_series(1, 6) AS a JOIN pg_temp.demo_persona d ON d.p = 192 + a
ON CONFLICT DO NOTHING;

INSERT INTO pg_temp.demo_actor
SELECT 'ARBITRO' || a, pg_temp.demo_id(18, 10 + a) FROM generate_series(1, 6) AS a;

INSERT INTO siglim.asignaciones_rol (id, perfil_id, rol_id, liga_id, ambito, creado_por)
SELECT pg_temp.demo_id(19, 10 + a), pg_temp.demo_id(18, 10 + a), r.id, r.liga_id, 'PROPIO', pg_temp.perfil('SISTEMA')
FROM generate_series(1, 6) AS a
JOIN siglim.roles r ON r.codigo = 'ARBITRO' AND r.liga_id = 'a0000000-0000-4000-8000-000000000001'
ON CONFLICT DO NOTHING;

-- Árbitro a presentado por el club a (1 a 6); no puede dirigir partidos de ese club (VAL-019)
INSERT INTO siglim.arbitros (id, persona_id, club_id, estado, propuesto_en, validado_por, validado_en)
SELECT pg_temp.demo_id(16, a), pg_temp.demo_id(12, 192 + a), pg_temp.demo_id(9, a), 'VALIDADO',
       TIMESTAMPTZ '2026-08-20 10:00-06', pg_temp.perfil('COMISION'), TIMESTAMPTZ '2026-08-22 10:00-06'
FROM generate_series(1, 6) AS a
ON CONFLICT DO NOTHING;

INSERT INTO siglim.disponibilidad_arbitral (id, arbitro_id, periodo, disponible)
SELECT pg_temp.demo_id(17, a * 1000 + d), pg_temp.demo_id(16, a),
       tstzrange(((DATE '2026-09-05' + d) + TIME '08:00') AT TIME ZONE 'America/Mexico_City',
                 ((DATE '2026-09-05' + d) + TIME '18:00') AT TIME ZONE 'America/Mexico_City'),
       true
FROM generate_series(1, 6) AS a
CROSS JOIN generate_series(0, DATE '2027-06-27' - DATE '2026-09-05') AS d
WHERE extract(isodow FROM DATE '2026-09-05' + d) IN (6, 7)
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------------------------------
-- 9. Libre: jornadas, partidos y designaciones; la jornada se envía y la aprueba el Presidente (M-05, M-07)
-- -----------------------------------------------------------------------------------------------------
SELECT pg_temp.actuar('PROGRAMADOR');
INSERT INTO siglim.jornadas (id, grupo_id, numero, creado_por)
SELECT pg_temp.demo_id(20, j), pg_temp.demo_id(5, 1), j, pg_temp.perfil('PROGRAMADOR')
FROM generate_series(1, 9) AS j
ON CONFLICT DO NOTHING;

-- fin_bloque lo recalcula tg_partidos_programacion con el bloque de cancha (VAL-003 a VAL-005)
INSERT INTO siglim.partidos (id, jornada_id, equipo_local_id, equipo_visitante_id, cancha_id, inicio, fin_bloque, creado_por)
SELECT pg_temp.demo_id(21, d.n), pg_temp.demo_id(20, d.jornada), pg_temp.demo_id(11, d.local),
       pg_temp.demo_id(11, d.visitante), pg_temp.demo_id(7, d.cancha), x.inicio, x.inicio + interval '2 hours',
       pg_temp.perfil('PROGRAMADOR')
FROM pg_temp.demo_partido d
CROSS JOIN LATERAL (SELECT ((DATE '2026-09-06' + (d.jornada - 1) * 7) + d.hora) AT TIME ZONE 'America/Mexico_City'
                           AS inicio) AS x
WHERE NOT EXISTS (SELECT 1 FROM siglim.partidos p WHERE p.id = pg_temp.demo_id(21, d.n))
ON CONFLICT DO NOTHING;

SELECT pg_temp.actuar('COMISION');
INSERT INTO siglim.designaciones (id, partido_id, arbitro_id, funcion, designado_por, designado_en)
SELECT pg_temp.demo_id(22, d.n), pg_temp.demo_id(21, d.n), pg_temp.demo_id(16, d.arbitro), 'CENTRAL',
       pg_temp.perfil('COMISION'), now()
FROM pg_temp.demo_partido d
WHERE NOT EXISTS (SELECT 1 FROM siglim.designaciones x WHERE x.id = pg_temp.demo_id(22, d.n))
ON CONFLICT DO NOTHING;

-- BORRADOR → REVISION (Programador) → PUBLICADO (Presidente, RF-121)
SELECT pg_temp.actuar('PROGRAMADOR', 'Jornada completa enviada a aprobación (demo)');
UPDATE siglim.jornadas
   SET estado_publicacion = 'REVISION', enviada_por = pg_temp.perfil('PROGRAMADOR'), enviada_en = now()
 WHERE id IN (SELECT pg_temp.demo_id(20, j) FROM generate_series(1, 9) AS j) AND estado_publicacion = 'BORRADOR';

SELECT pg_temp.actuar('PRESIDENTE', 'Jornada aprobada para publicación (demo)');
UPDATE siglim.jornadas
   SET estado_publicacion = 'PUBLICADO', aprobada_por = pg_temp.perfil('PRESIDENTE'), aprobada_en = now()
 WHERE id IN (SELECT pg_temp.demo_id(20, j) FROM generate_series(1, 9) AS j) AND estado_publicacion = 'REVISION';

-- -----------------------------------------------------------------------------------------------------
-- 10. Libre: partido en curso, cédula, aprobación del árbitro central y resultado oficial (M-08)
-- -----------------------------------------------------------------------------------------------------
SELECT pg_temp.actuar('PROGRAMADOR', 'Inicio del partido (demo)');
UPDATE siglim.partidos SET estado = 'EN_CURSO'
 WHERE id IN (SELECT pg_temp.demo_id(21, n) FROM pg_temp.demo_partido) AND estado = 'PROGRAMADO';

SELECT pg_temp.actuar('CAPTURISTA');
INSERT INTO siglim.cedulas (id, partido_id, capturista_id, goles_local, goles_visitante)
SELECT pg_temp.demo_id(23, d.n), pg_temp.demo_id(21, d.n), pg_temp.perfil('CAPTURISTA'), d.gl, d.gv
FROM pg_temp.demo_partido d
WHERE NOT EXISTS (SELECT 1 FROM siglim.cedulas c WHERE c.partido_id = pg_temp.demo_id(21, d.n))
ON CONFLICT DO NOTHING;

-- Alineación: los 12 registrados de cada equipo; 11 titulares y el 12 de suplente (playera = número)
INSERT INTO siglim.alineaciones (id, cedula_id, registro_jugador_id, equipo_id, numero_playera, titular)
SELECT pg_temp.demo_id(24, d.n * 100 + l.lado * 20 + k), c.id, pg_temp.demo_id(13, (l.equipo - 1) * 12 + k),
       pg_temp.demo_id(11, l.equipo), k, k <= 11
FROM pg_temp.demo_partido d
JOIN siglim.cedulas c ON c.id = pg_temp.demo_id(23, d.n) AND c.estado = 'EN_CAPTURA'
CROSS JOIN LATERAL (VALUES (1, d.local), (2, d.visitante)) AS l (lado, equipo)
CROSS JOIN generate_series(1, 12) AS k
WHERE NOT EXISTS (SELECT 1 FROM siglim.alineaciones a WHERE a.id = pg_temp.demo_id(24, d.n * 100 + l.lado * 20 + k))
ON CONFLICT DO NOTHING;

-- Goles (anota uno de los números 7 a 11 de cada equipo), una amarilla al local y un cambio del visitante
INSERT INTO siglim.eventos_cedula (id, cedula_id, tipo, minuto, equipo_id, alineacion_id, alineacion_entra_id)
SELECT e.id, c.id, e.tipo::siglim.tipo_evento_cedula, e.minuto, pg_temp.demo_id(11, e.equipo),
       pg_temp.demo_id(24, d.n * 100 + e.lado * 20 + e.sale), e.entra
FROM pg_temp.demo_partido d
JOIN siglim.cedulas c ON c.id = pg_temp.demo_id(23, d.n) AND c.estado = 'EN_CAPTURA'
CROSS JOIN LATERAL (
  SELECT pg_temp.demo_id(25, d.n * 100 + l.lado * 20 + g) AS id, 'GOL' AS tipo,
         5 + g * 17 + (d.n * 3 + l.lado * 7) % 13 AS minuto, l.equipo, l.lado, 7 + (d.n + g + l.lado) % 5 AS sale,
         NULL::uuid AS entra
    FROM (VALUES (1, d.local, d.gl), (2, d.visitante, d.gv)) AS l (lado, equipo, goles)
    CROSS JOIN LATERAL generate_series(1, l.goles) AS g
  UNION ALL
  SELECT pg_temp.demo_id(25, d.n * 100 + 90), 'TARJETA_AMARILLA', 20 + d.n % 60, d.local, 1, 2 + d.n % 8, NULL
  UNION ALL
  SELECT pg_temp.demo_id(25, d.n * 100 + 91), 'SUSTITUCION', 75, d.visitante, 2, 10,
         pg_temp.demo_id(24, d.n * 100 + 2 * 20 + 12)
) AS e
WHERE NOT EXISTS (SELECT 1 FROM siglim.eventos_cedula x WHERE x.id = e.id)
ON CONFLICT DO NOTHING;

SELECT pg_temp.actuar('CAPTURISTA', 'Cédula capturada y enviada a validación (demo)');
UPDATE siglim.cedulas SET estado = 'PENDIENTE_VALIDACION'
 WHERE id IN (SELECT pg_temp.demo_id(23, n) FROM pg_temp.demo_partido) AND estado = 'EN_CAPTURA';

-- Cada árbitro central aprueba las cédulas de sus partidos (RF-123, VAL-021); el resultado oficial nace de
-- la cédula aprobada (RF-048) y el partido pasa a FINALIZADO (RF-127).
DO $$
DECLARE
  a integer;
BEGIN
  FOR a IN 1..6 LOOP
    PERFORM pg_temp.actuar('ARBITRO' || a, 'Cédula revisada y aprobada por el árbitro central (demo)');

    UPDATE siglim.cedulas c
       SET estado = 'APROBADA', aprobada_por = pg_temp.perfil('ARBITRO' || a), aprobada_en = p.inicio + interval '2 hours'
      FROM pg_temp.demo_partido d
      JOIN siglim.partidos p ON p.id = pg_temp.demo_id(21, d.n)
     WHERE d.arbitro = a AND c.id = pg_temp.demo_id(23, d.n) AND c.estado = 'PENDIENTE_VALIDACION';

    INSERT INTO siglim.resultados (id, partido_id, version, goles_local, goles_visitante, origen, cedula_id, motivo,
                                   registrado_por, registrado_en)
    SELECT pg_temp.demo_id(26, d.n), p.id, 1, c.goles_local, c.goles_visitante, 'CEDULA', c.id,
           'Resultado oficial de la cédula aprobada por el árbitro central (demo)', pg_temp.perfil('ARBITRO' || a),
           p.inicio + interval '2 hours'
      FROM pg_temp.demo_partido d
      JOIN siglim.partidos p ON p.id = pg_temp.demo_id(21, d.n)
      JOIN siglim.cedulas c ON c.id = pg_temp.demo_id(23, d.n) AND c.estado = 'APROBADA'
     WHERE d.arbitro = a
       AND NOT EXISTS (SELECT 1 FROM siglim.resultados r WHERE r.partido_id = p.id)
    ON CONFLICT DO NOTHING;

    UPDATE siglim.partidos p SET estado = 'FINALIZADO'
      FROM pg_temp.demo_partido d
     WHERE d.arbitro = a AND p.id = pg_temp.demo_id(21, d.n) AND p.estado = 'EN_CURSO';
  END LOOP;
END $$;

-- -----------------------------------------------------------------------------------------------------
-- 11. Femenil: fechas de programación 1 a 5 y su calendario, sin jornadas (DEC-174, DEC-175)
--     Semanales desde el sábado 5-dic-2026 (fecha 1: 5 y 6 de diciembre). La cédula solo se abre con el
--     partido EN_CURSO y a ese estado lo lleva la tarea de inicio cuando llega su hora (RF-127,
--     InicioPartidosService): la fecha 1 debe caer en o antes del día de la demo para capturarla.
-- -----------------------------------------------------------------------------------------------------
SELECT pg_temp.actuar('PROGRAMADOR');
INSERT INTO siglim.fechas_programacion (id, temporada_id, numero, dias, creado_por)
SELECT pg_temp.demo_id(27, f), pg_temp.demo_id(1, 1), f,
       ARRAY[DATE '2026-12-05' + (f - 1) * 7, DATE '2026-12-06' + (f - 1) * 7], pg_temp.perfil('PROGRAMADOR')
FROM generate_series(1, 5) AS f
ON CONFLICT DO NOTHING;

INSERT INTO siglim.emparejamientos (id, grupo_id, vuelta, numero_fecha, equipo_local_id, equipo_visitante_id, creado_por)
SELECT pg_temp.demo_id(28, e.n), pg_temp.demo_id(5, 2), 1, e.fecha, pg_temp.demo_id(11, e.local),
       pg_temp.demo_id(11, e.visitante), pg_temp.perfil('PROGRAMADOR')
FROM pg_temp.demo_emparejamiento e
WHERE NOT EXISTS (SELECT 1 FROM siglim.emparejamientos x WHERE x.id = pg_temp.demo_id(28, e.n))
ON CONFLICT DO NOTHING;

-- -----------------------------------------------------------------------------------------------------
-- 12. Auditoría de la carga (RF-093): una sola entrada, sin datos personales
-- -----------------------------------------------------------------------------------------------------
INSERT INTO siglim.auditoria (liga_id, perfil_id, modulo, accion, entidad, entidad_id, motivo, detalle)
SELECT 'a0000000-0000-4000-8000-000000000001', pg_temp.perfil('SISTEMA'), 'M-02', 'CARGAR_SEMILLA_DEMO', 'temporadas',
       pg_temp.demo_id(1, 1)::text, 'Semilla de demostración T-05.1 (supabase/seed.sql), datos ficticios',
       jsonb_build_object('clubes', 8, 'equipos', 16, 'partidosLibre', 45, 'emparejamientosFemenil', 15)
WHERE NOT EXISTS (SELECT 1 FROM siglim.auditoria
                   WHERE accion = 'CARGAR_SEMILLA_DEMO' AND entidad_id = pg_temp.demo_id(1, 1)::text);

-- -----------------------------------------------------------------------------------------------------
-- 13. Enlace de los perfiles con sus cuentas de Supabase Auth (lower(email) = correo del perfil)
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE
  c record;
  v_auth uuid;
  v_actual uuid;
BEGIN
  FOR c IN SELECT k.*, pg_temp.perfil(k.clave) AS perfil_id FROM pg_temp.demo_cuenta k ORDER BY k.n LOOP
    SELECT id INTO v_auth FROM auth.users WHERE lower(email) = c.correo ORDER BY created_at NULLS LAST, id LIMIT 1;
    SELECT usuario_auth_id INTO v_actual FROM siglim.perfiles WHERE id = c.perfil_id;
    IF v_auth IS NULL THEN
      RAISE NOTICE 'Cuenta %: no existe en Supabase Auth. Invítala (Authentication → Users) y vuelve a ejecutar la semilla para enlazarla.', c.correo;
    ELSIF v_actual = v_auth THEN
      RAISE NOTICE 'Cuenta %: ya enlazada.', c.correo;
    ELSIF v_actual IS NOT NULL THEN
      RAISE NOTICE 'Cuenta %: el perfil ya está enlazado con otra cuenta de Auth; no se cambia.', c.correo;
    ELSIF EXISTS (SELECT 1 FROM siglim.perfiles WHERE usuario_auth_id = v_auth) THEN
      RAISE NOTICE 'Cuenta %: la cuenta de Auth ya pertenece a otro perfil; no se cambia.', c.correo;
    ELSE
      UPDATE siglim.perfiles SET usuario_auth_id = v_auth WHERE id = c.perfil_id;
      RAISE NOTICE 'Cuenta %: enlazada con su cuenta de Auth.', c.correo;
    END IF;
  END LOOP;
END $$;

-- -----------------------------------------------------------------------------------------------------
-- 14. Verificación (solo avisos: no revierte la carga)
-- -----------------------------------------------------------------------------------------------------
DO $$
DECLARE
  v_libre uuid := pg_temp.demo_id(5, 1);
  v_femenil uuid := pg_temp.demo_id(5, 2);
  r record;
  v_n integer;
  v_octavo record;
  v_noveno record;
  v_distintas integer;
BEGIN
  RAISE NOTICE '== Semilla de demostración: verificación ==';
  FOR r IN
    SELECT * FROM (VALUES
      ('Temporada Demo 2027 ACTIVA', (SELECT count(*) FROM siglim.temporadas WHERE id = pg_temp.demo_id(1, 1) AND estado = 'ACTIVA'), 1),
      ('Clubes', (SELECT count(*) FROM siglim.clubes c JOIN pg_temp.demo_club d ON c.id = pg_temp.demo_id(9, d.n)), 8),
      ('Afiliaciones APROBADA', (SELECT count(*) FROM siglim.afiliaciones WHERE temporada_id = pg_temp.demo_id(1, 1) AND estado = 'APROBADA'), 8),
      ('Equipos Libre', (SELECT count(*) FROM siglim.equipos WHERE grupo_id = v_libre AND estado = 'ACTIVO'), 10),
      ('Equipos Femenil', (SELECT count(*) FROM siglim.equipos WHERE grupo_id = v_femenil AND estado = 'ACTIVO'), 6),
      ('Registros ACTIVO', (SELECT count(*) FROM siglim.registros_jugador WHERE temporada_id = pg_temp.demo_id(1, 1) AND estado = 'ACTIVO'), 192),
      ('Canchas activas', (SELECT count(*) FROM siglim.canchas WHERE sede_id = pg_temp.demo_id(6, 1) AND activa), 4),
      ('Árbitros VALIDADO', (SELECT count(*) FROM siglim.arbitros a JOIN generate_series(1, 6) k ON a.id = pg_temp.demo_id(16, k) WHERE a.estado = 'VALIDADO'), 6),
      ('Jornadas Libre PUBLICADO', (SELECT count(*) FROM siglim.jornadas WHERE grupo_id = v_libre AND fase_id IS NULL AND estado_publicacion = 'PUBLICADO'), 9),
      ('Partidos Libre FINALIZADO', (SELECT count(*) FROM siglim.partidos p JOIN siglim.jornadas j ON j.id = p.jornada_id
                                     WHERE j.grupo_id = v_libre AND j.fase_id IS NULL AND p.estado = 'FINALIZADO'), 45),
      ('Partidos Libre pendientes', (SELECT count(*) FROM siglim.partidos p JOIN siglim.jornadas j ON j.id = p.jornada_id
                                     WHERE j.grupo_id = v_libre AND j.fase_id IS NULL AND p.estado <> 'CANCELADO'
                                       AND NOT (p.estado = 'FINALIZADO' AND EXISTS (SELECT 1 FROM siglim.resultados x WHERE x.partido_id = p.id AND x.vigente))), 0),
      ('Cédulas Libre APROBADA', (SELECT count(*) FROM siglim.cedulas c JOIN pg_temp.demo_partido d ON c.id = pg_temp.demo_id(23, d.n) WHERE c.estado = 'APROBADA'), 45),
      ('Resultados Libre vigentes', (SELECT count(*) FROM siglim.resultados x JOIN pg_temp.demo_partido d ON x.partido_id = pg_temp.demo_id(21, d.n) WHERE x.vigente), 45),
      ('Emparejamientos Femenil vigentes sin partido', (SELECT count(*) FROM siglim.emparejamientos WHERE grupo_id = v_femenil AND vigente AND partido_id IS NULL), 15),
      ('Fechas de programación', (SELECT count(*) FROM siglim.fechas_programacion WHERE temporada_id = pg_temp.demo_id(1, 1)), 5),
      ('Jornadas Femenil', (SELECT count(*) FROM siglim.jornadas WHERE grupo_id = v_femenil), 0)
    ) AS t (concepto, obtenido, esperado)
  LOOP
    RAISE NOTICE '%', format('%-46s %4s  %s', r.concepto, r.obtenido,
                             CASE WHEN r.obtenido = r.esperado THEN 'OK' ELSE 'ATENCIÓN: se esperaban ' || r.esperado END);
  END LOOP;

  RAISE NOTICE 'Cuentas (perfil · rol · enlace con Auth):';
  FOR r IN
    SELECT k.correo, k.rol, p.id, p.usuario_auth_id IS NOT NULL AS enlazada,
           EXISTS (SELECT 1 FROM siglim.asignaciones_rol a JOIN siglim.roles ro ON ro.id = a.rol_id
                    WHERE a.perfil_id = p.id AND a.activa AND ro.codigo = k.rol) AS con_rol
      FROM pg_temp.demo_cuenta k JOIN siglim.perfiles p ON p.id = pg_temp.perfil(k.clave)
     ORDER BY k.n
  LOOP
    RAISE NOTICE '%', format('  %-44s %-19s %s · %s', r.correo, r.rol,
                             CASE WHEN r.con_rol THEN 'rol activo' ELSE 'SIN ROL' END,
                             CASE WHEN r.enlazada THEN 'enlazada' ELSE 'sin enlazar' END);
  END LOOP;

  RAISE NOTICE 'Tabla de Libre (demo), grupo A:';
  FOR r IN SELECT * FROM siglim.calcular_tabla(v_libre) LOOP
    RAISE NOTICE '%', format('  %2s. %-30s PJ %s  G %s  E %s  P %s  GF %2s  GC %2s  DG %3s  Pts %2s',
                             r.posicion, r.equipo, r.pj, r.pg, r.pe, r.pp, r.gf, r.gc, r.dg, r.puntos);
  END LOOP;

  SELECT count(DISTINCT posicion) INTO v_distintas FROM siglim.calcular_tabla(v_libre) WHERE posicion <= 9;
  SELECT count(*) INTO v_n FROM siglim.calcular_tabla(v_libre) WHERE posicion <= 9;
  SELECT posicion, equipo, puntos INTO v_octavo FROM siglim.calcular_tabla(v_libre) ORDER BY posicion, equipo OFFSET 7 LIMIT 1;
  SELECT posicion, equipo, puntos INTO v_noveno FROM siglim.calcular_tabla(v_libre) ORDER BY posicion, equipo OFFSET 8 LIMIT 1;
  IF v_distintas = 9 AND v_n = 9 AND v_octavo.posicion = 8 AND v_noveno.posicion = 9 AND v_octavo.puntos > v_noveno.puntos THEN
    RAISE NOTICE 'Corte 8.º/9.º sin empate: 8.º % (% pts) · 9.º % (% pts). Posiciones 1 a 9 sin empates: la liguilla se puede generar.',
      v_octavo.equipo, v_octavo.puntos, v_noveno.equipo, v_noveno.puntos;
  ELSE
    RAISE WARNING 'El corte 8.º/9.º o las posiciones 1 a 9 tienen empate: la liguilla pedirá el sorteo (VAL-011).';
  END IF;
END $$;

DROP FUNCTION pg_temp.actuar(text, text);
DROP FUNCTION pg_temp.perfil(text);
DROP FUNCTION pg_temp.demo_id(integer, integer);

COMMIT;

-- Tabla de Libre al terminar (el SQL Editor muestra este resultado; los avisos van en la consola de psql)
SELECT posicion, equipo, pj, pg AS g, pe AS e, pp AS p, gf, gc, dg, puntos
  FROM siglim.calcular_tabla('5eed0005-0000-4000-8000-000000000001');
