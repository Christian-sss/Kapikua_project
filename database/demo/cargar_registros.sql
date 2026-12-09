-- =====================================================================
--  KAPIKUA – Reemplazar los datos de prueba por los registros de la presentación
--
--  Ejecute TODO el archivo en la base de Railway. No hay nada que cambiar.
--  1. Borra todos los datos (clientes, billeteras, movimientos, evaluaciones, créditos,
--     alertas y reclamos). Conserva el Administrador y los parámetros regulatorios.
--  2. Carga 19 clientes con 12 semanas de historia, 3 alertas y 3 reclamos.
--  Todo corre en una sola transacción: si algo falla, la base queda como estaba.
--
--  CLAVE: todos los clientes usan la MISMA clave que el Administrador (se copia su hash BCrypt).
--  Las fechas se calculan al ejecutarlo: cárguelo el mismo día o pocos días antes de la presentación.
--
--  Usuarios para la demostración
--    admin@kapikua.pe            Administrador: alertas, reclamos y reportes
--    lucia.condori@gmail.com     Bodega Santa Lucía, 12 semanas de ventas: APTA para crédito
--                                (nivel 1: necesita aval -> Jorge, celular 953627481)
--    jorge.mamani@outlook.com    Aval de Lucía (clasificación Normal)
--    ricardo.ticona@gmail.com    Librería El Estudiante: NO APTO (clasificación Deficiente); reclamo por vencer
--    carmen.huanca@outlook.com   Juguería Carmencita, cliente nueva: NO APTA por uso mínimo; reclamo pendiente
--    + 15 clientes que compran en esos negocios
-- =====================================================================
BEGIN;

-- ---------------------------------------------------------------------
-- 0. Verificaciones
-- ---------------------------------------------------------------------
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM information_schema.schemata WHERE schema_name = 'identidad') THEN
        RAISE EXCEPTION 'La base no tiene el esquema de Kapikua: primero instale la base';
    END IF;
    IF NOT EXISTS (SELECT 1 FROM identidad.usuario WHERE rol = 'ADMINISTRADOR') THEN
        RAISE EXCEPTION 'La base no tiene Administrador: no se borra nada para no quedarse sin acceso';
    END IF;
END $$;

-- ---------------------------------------------------------------------
-- 1. Borrar los datos de prueba (se conservan el Administrador y los parámetros)
--    TRUNCATE no activa los triggers de solo inserción (RNF-10), que impiden DELETE.
-- ---------------------------------------------------------------------
CREATE TEMP TABLE administradores ON COMMIT DROP AS
SELECT dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
       identidad_validada, fecha_validacion, activo, fecha_creacion
FROM identidad.usuario WHERE rol = 'ADMINISTRADOR';

TRUNCATE TABLE
    credito.pago, credito.retencion, credito.cuota, credito.prestamo, credito.aval, credito.oferta,
    evaluacion.evaluacion, evaluacion.historial_crediticio,
    cumplimiento.alerta, cumplimiento.reclamo,
    billetera.movimiento, billetera.transaccion, billetera.billetera,
    identidad.consentimiento, identidad.usuario
RESTART IDENTITY;

INSERT INTO identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
                               identidad_validada, fecha_validacion, activo, fecha_creacion)
SELECT dni, correo, password_hash, nombres, apellidos, fecha_nacimiento, rol,
       identidad_validada, fecha_validacion, activo, fecha_creacion
FROM administradores ORDER BY fecha_creacion;

-- Todos los clientes usan la clave del Administrador.
SELECT set_config('kapikua.clave_hash',
                  (SELECT password_hash FROM identidad.usuario WHERE rol = 'ADMINISTRADOR' ORDER BY id LIMIT 1), true)
       IS NOT NULL AS clave_del_administrador_copiada;

-- ---------------------------------------------------------------------
-- 2. Funciones temporales (desaparecen al cerrar la sesión)
-- ---------------------------------------------------------------------

-- Crea un CLIENTE con su consentimiento de términos y su billetera ACTIVA con saldo cero.
CREATE OR REPLACE FUNCTION pg_temp.cliente(p_dni TEXT, p_correo TEXT, p_nombres TEXT, p_apellidos TEXT, p_nacimiento DATE,
                                p_celular TEXT, p_negocio TEXT, p_desde TIMESTAMPTZ) RETURNS BIGINT
LANGUAGE plpgsql AS $$
DECLARE
    v_usuario   BIGINT;
    v_billetera BIGINT;
BEGIN
    INSERT INTO identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento,
                                   rol, identidad_validada, fecha_validacion, fecha_creacion)
    VALUES (p_dni, p_correo, current_setting('kapikua.clave_hash'),
            p_nombres, p_apellidos, p_nacimiento, 'CLIENTE', TRUE, p_desde, p_desde)
    RETURNING id INTO v_usuario;
    INSERT INTO identidad.consentimiento (usuario_id, tipo, version_texto, otorgado_en)
    VALUES (v_usuario, 'TERMINOS_SERVICIO', 'v1', p_desde);
    INSERT INTO billetera.billetera (usuario_id, numero_celular, nombre_negocio, fecha_apertura)
    VALUES (v_usuario, p_celular, p_negocio, p_desde)
    RETURNING id INTO v_billetera;
    RETURN v_billetera;
END $$;

-- Registra una operación como la API: la transacción, un movimiento por billetera y el saldo posterior.
-- Origen NULL = carga inicial de saldo (tipo RECARGA en la base, "Carga inicial de saldo" en pantalla).
CREATE OR REPLACE FUNCTION pg_temp.mover(p_tipo TEXT, p_monto NUMERIC, p_fecha TIMESTAMPTZ,
                              p_origen BIGINT, p_destino BIGINT, p_descripcion TEXT) RETURNS BIGINT
LANGUAGE plpgsql AS $$
DECLARE
    v_tx    BIGINT;
    v_saldo NUMERIC;
BEGIN
    INSERT INTO billetera.transaccion (tipo, monto, referencia, descripcion, fecha)
    VALUES (p_tipo, p_monto, gen_random_uuid()::text, p_descripcion, p_fecha)
    RETURNING id INTO v_tx;
    IF p_origen IS NOT NULL THEN
        UPDATE billetera.billetera SET saldo = saldo - p_monto, version = version + 1
        WHERE id = p_origen RETURNING saldo INTO v_saldo;
        INSERT INTO billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior, fecha)
        VALUES (v_tx, p_origen, -p_monto, v_saldo, p_fecha);
    END IF;
    IF p_destino IS NOT NULL THEN
        UPDATE billetera.billetera SET saldo = saldo + p_monto, version = version + 1
        WHERE id = p_destino RETURNING saldo INTO v_saldo;
        INSERT INTO billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior, fecha)
        VALUES (v_tx, p_destino, p_monto, v_saldo, p_fecha);
    END IF;
    RETURN v_tx;
END $$;

-- Registra un reclamo como la API: código R-AAAA-NNNNNN con el número del id.
-- Sin fecha límite, la calcula: 15 días hábiles (lunes a viernes) desde el registro.
CREATE OR REPLACE FUNCTION pg_temp.reclamo(p_usuario BIGINT, p_motivo TEXT, p_detalle TEXT, p_registro TIMESTAMPTZ,
                                p_limite DATE, p_respuesta TEXT, p_admin BIGINT, p_fecha_respuesta TIMESTAMPTZ) RETURNS VOID
LANGUAGE plpgsql AS $$
DECLARE
    v_n      BIGINT := nextval(pg_get_serial_sequence('cumplimiento.reclamo', 'id'));
    v_dia    DATE := (p_registro AT TIME ZONE 'America/Lima')::date;
    v_limite DATE := p_limite;
BEGIN
    IF v_limite IS NULL THEN
        SELECT d::date INTO v_limite FROM generate_series(v_dia + 1, v_dia + 40, INTERVAL '1 day') d
        WHERE extract(isodow FROM d) < 6 ORDER BY d OFFSET 14 LIMIT 1;
    END IF;
    INSERT INTO cumplimiento.reclamo (id, codigo, usuario_id, motivo, detalle, estado, fecha_registro, fecha_limite,
                                      respuesta, respondido_por, fecha_respuesta)
    OVERRIDING SYSTEM VALUE
    VALUES (v_n, 'R-' || to_char(v_dia, 'YYYY') || '-' || lpad(v_n::text, 6, '0'), p_usuario, p_motivo, p_detalle,
            CASE WHEN p_respuesta IS NULL THEN 'REGISTRADO' ELSE 'ATENDIDO' END, p_registro, v_limite,
            p_respuesta, p_admin, p_fecha_respuesta);
END $$;

-- ---------------------------------------------------------------------
-- 3. Clientes, billeteras e historia de 12 semanas
-- ---------------------------------------------------------------------
DO $$
DECLARE
    v_ahora   TIMESTAMPTZ := now();
    v_lunes   DATE := date_trunc('week', now() AT TIME ZONE 'America/Lima')::date;   -- lunes de esta semana (Lima)
    v_domingo DATE;
    v_lucia   BIGINT;
    v_jorge   BIGINT;
    v_ricardo BIGINT;
    v_carmen  BIGINT;
    v_c       BIGINT[] := '{}';
    v_dia     DATE;
    i INT; w INT; k INT;
    v_admin   BIGINT;
    v_tope    NUMERIC;
    v_ids     TEXT;
    v_tx      BIGINT;
    v_monto   NUMERIC;
    -- 15 clientes que compran en los negocios: DNI, correo, nombres, apellidos, nacimiento, celular
    v_clientes TEXT[][] := ARRAY[
        ['71234562', 'rosa.quispe@gmail.com',      'Rosa Elvira',     'Quispe Calizaya',  '1988-03-14', '951203847'],
        ['70845231', 'miguel.flores@outlook.com',  'Miguel Ángel',    'Flores Ccama',     '1992-07-22', '952314968'],
        ['72619045', 'patricia.llanos@gmail.com',  'Patricia',        'Llanos Choque',    '1985-11-05', '953471205'],
        ['73502187', 'cesar.vilca@outlook.com',    'César Augusto',   'Vilca Huanacuni',  '1990-01-30', '954582316'],
        ['70093318', 'yesenia.cutipa@gmail.com',   'Yesenia',         'Cutipa Laura',     '1996-06-18', '955693427'],
        ['71842650', 'raul.copa@outlook.com',      'Raúl',            'Copa Maquera',     '1983-09-09', '956704538'],
        ['72957413', 'gladys.ramos@gmail.com',     'Gladys Marina',   'Ramos Ticona',     '1979-04-27', '957815649'],
        ['73168024', 'eduardo.chambi@outlook.com', 'Eduardo',         'Chambi Pari',      '1994-12-12', '958926750'],
        ['70471592', 'silvia.nina@gmail.com',      'Silvia',          'Nina Alanoca',     '1987-02-03', '959037861'],
        ['71583706', 'oscar.mendoza@outlook.com',  'Óscar Daniel',    'Mendoza Arocutipa','1991-08-15', '950148972'],
        ['72694817', 'karina.zapana@gmail.com',    'Karina',          'Zapana Yucra',     '1998-10-21', '951259083'],
        ['73705928', 'hector.limachi@outlook.com', 'Héctor',          'Limachi Coaquira', '1982-05-08', '952360194'],
        ['70816031', 'noemi.paco@gmail.com',       'Noemí',           'Paco Gutiérrez',   '1993-03-29', '953471306'],
        ['71927142', 'wilber.chura@outlook.com',   'Wilber',          'Chura Aquino',     '1989-07-01', '954582417'],
        ['72038253', 'diana.cahuana@gmail.com',    'Diana Carolina',  'Cahuana Salas',    '1997-01-17', '955693528']
    ];
BEGIN
    -- Negocios y aval. El último dígito del DNI define la respuesta de la Central de Riesgos simulada:
    -- 4 o 5 = Normal, 8 = Deficiente, 1 = sin historial.
    v_lucia   := pg_temp.cliente('72458194', 'lucia.condori@gmail.com',   'Lucía Fernanda', 'Condori Quispe', DATE '1986-05-19',
                                 '952418736', 'Bodega Santa Lucía',     v_ahora - INTERVAL '200 days');
    v_jorge   := pg_temp.cliente('70391845', 'jorge.mamani@outlook.com',  'Jorge Luis',     'Mamani Flores',  DATE '1984-09-02',
                                 '953627481', NULL,                     v_ahora - INTERVAL '200 days');
    v_ricardo := pg_temp.cliente('43128578', 'ricardo.ticona@gmail.com',  'Ricardo',        'Ticona Apaza',   DATE '1978-12-10',
                                 '954182037', 'Librería El Estudiante', v_ahora - INTERVAL '200 days');
    v_carmen  := pg_temp.cliente('76214531', 'carmen.huanca@outlook.com', 'Carmen Rosa',    'Huanca Vargas',  DATE '1995-02-25',
                                 '955730264', 'Juguería Carmencita',    v_ahora - INTERVAL '3 days');

    FOR i IN 1..15 LOOP
        v_c := v_c || pg_temp.cliente(v_clientes[i][1], v_clientes[i][2], v_clientes[i][3], v_clientes[i][4],
                                      v_clientes[i][5]::date, v_clientes[i][6], NULL, v_ahora - INTERVAL '240 days');
        PERFORM pg_temp.mover('RECARGA', 2500, v_ahora - INTERVAL '230 days', NULL, v_c[i], 'Carga inicial de saldo');
    END LOOP;
    -- Saldo adicional para los clientes de las alertas 1 y 3.
    PERFORM pg_temp.mover('RECARGA', 3300, v_ahora - INTERVAL '229 days', NULL, v_c[3],  'Carga inicial de saldo');
    PERFORM pg_temp.mover('RECARGA', 3300, v_ahora - INTERVAL '229 days', NULL, v_c[11], 'Carga inicial de saldo');
    PERFORM pg_temp.mover('RECARGA', 300,  v_ahora - INTERVAL '190 days', NULL, v_jorge,  'Carga inicial de saldo');
    PERFORM pg_temp.mover('RECARGA', 200,  v_ahora - INTERVAL '2 days',   NULL, v_carmen, 'Carga inicial de saldo');

    -- 12 semanas completas, de la más antigua a la más reciente (los saldos posteriores quedan en orden).
    FOR w IN REVERSE 12..1 LOOP
        -- Bodega Santa Lucía: 5 ventas por semana, de lunes a viernes, de S/ 260 a S/ 349, a 15 clientes distintos.
        FOR k IN 0..4 LOOP
            v_dia := v_lunes - 7 * w + k;
            PERFORM pg_temp.mover('PAGO_NEGOCIO', 260 + ((w * 5 + k) * 37) % 90,
                                  (v_dia + TIME '10:00') AT TIME ZONE 'America/Lima' + k * INTERVAL '1 hour',
                                  v_c[((w - 1) * 5 + k) % 15 + 1], v_lucia, 'Bodega Santa Lucía');
        END LOOP;
        -- Librería El Estudiante: 3 ventas por semana de S/ 200.
        FOR k IN 0..2 LOOP
            v_dia := v_lunes - 7 * w + k * 2;
            PERFORM pg_temp.mover('PAGO_NEGOCIO', 200, (v_dia + TIME '16:00') AT TIME ZONE 'America/Lima',
                                  v_c[((w - 1) * 3 + k + 7) % 15 + 1], v_ricardo, 'Librería El Estudiante');
        END LOOP;
        -- Sábado: cada negocio paga a su proveedor.
        v_dia := v_lunes - 7 * w + 5;
        PERFORM pg_temp.mover('TRANSFERENCIA', 1300, (v_dia + TIME '18:00') AT TIME ZONE 'America/Lima',
                              v_lucia, v_c[w % 15 + 1], 'Pago a proveedor de abarrotes');
        PERFORM pg_temp.mover('TRANSFERENCIA', 500, (v_dia + TIME '19:00') AT TIME ZONE 'America/Lima',
                              v_ricardo, v_c[(w + 7) % 15 + 1], 'Pago a proveedor de útiles');
    END LOOP;

    -- -----------------------------------------------------------------
    -- 4. Alertas de operaciones inusuales (CU-14), con las reglas y textos de la API.
    --    Van el domingo de la última semana completa.
    -- -----------------------------------------------------------------
    SELECT id INTO v_admin FROM identidad.usuario WHERE rol = 'ADMINISTRADOR' ORDER BY id LIMIT 1;
    SELECT round(t.valor * u.valor, 2) INTO v_tope
    FROM cumplimiento.parametro t, cumplimiento.parametro u
    WHERE t.codigo = 'TOPE_OPERACION_UIT' AND t.vigente_desde <= current_date AND (t.vigente_hasta IS NULL OR t.vigente_hasta >= current_date)
      AND u.codigo = 'UIT' AND u.vigente_desde <= current_date AND (u.vigente_hasta IS NULL OR u.vigente_hasta >= current_date);
    IF v_tope IS NULL THEN
        RAISE EXCEPTION 'No hay UIT o tope por operación vigentes en cumplimiento.parametro';
    END IF;
    v_domingo := v_lunes - 1;

    -- 1) FRACCIONAMIENTO, ya revisada (DESCARTADA): 3 transferencias en 24 h que juntas superan el tope.
    v_monto := round(v_tope * 0.37, 0);
    v_ids := '';
    FOR k IN 0..2 LOOP
        v_tx := pg_temp.mover('TRANSFERENCIA', v_monto,
                              (v_domingo + TIME '09:00') AT TIME ZONE 'America/Lima' + k * INTERVAL '4 hours',
                              v_c[3], v_c[4], 'Pago de mercadería');
        v_ids := v_ids || CASE WHEN k > 0 THEN ', ' ELSE '' END || v_tx;
    END LOOP;
    INSERT INTO cumplimiento.alerta (billetera_id, transaccion_id, regla, detalle, estado, comentario, revisado_por, fecha, fecha_revision)
    VALUES (v_c[3], v_tx, 'FRACCIONAMIENTO',
            format('3 operaciones en 24 horas suman S/ %s, más que el tope por operación (S/ %s). Operaciones N° %s.',
                   to_char(v_monto * 3, 'FM999999990.00'), to_char(v_tope, 'FM999999990.00'), v_ids),
            'DESCARTADA', 'Pagos a un mismo proveedor para reponer mercadería; coherente con su historial.', v_admin,
            (v_domingo + TIME '17:00') AT TIME ZONE 'America/Lima', now() - INTERVAL '5 minutes');

    -- 2) TRANSFERENCIAS_SEGUIDAS, pendiente: 5 envíos en 10 minutos.
    v_ids := '';
    FOR k IN 0..4 LOOP
        v_tx := pg_temp.mover('TRANSFERENCIA', 20,
                              (v_domingo + TIME '20:00') AT TIME ZONE 'America/Lima' + k * INTERVAL '2 minutes',
                              v_c[7], v_ricardo, 'Envío');
        v_ids := v_ids || CASE WHEN k > 0 THEN ', ' ELSE '' END || v_tx;
    END LOOP;
    INSERT INTO cumplimiento.alerta (billetera_id, transaccion_id, regla, detalle, fecha)
    VALUES (v_c[7], v_tx, 'TRANSFERENCIAS_SEGUIDAS', format('5 envíos en 10 minutos. Operaciones N° %s.', v_ids),
            (v_domingo + TIME '20:08') AT TIME ZONE 'America/Lima');

    -- 3) CERCA_DEL_TOPE, pendiente: una transferencia del 91 % del tope por operación.
    v_monto := round(v_tope * 0.91, 0);
    v_tx := pg_temp.mover('TRANSFERENCIA', v_monto, (v_domingo + TIME '21:00') AT TIME ZONE 'America/Lima',
                          v_c[11], v_c[12], 'Compra de un equipo');
    INSERT INTO cumplimiento.alerta (billetera_id, transaccion_id, regla, detalle, fecha)
    VALUES (v_c[11], v_tx, 'CERCA_DEL_TOPE',
            format('Operación N° %s de S/ %s: 90 %% o más del tope por operación (S/ %s).',
                   v_tx, to_char(v_monto, 'FM999999990.00'), to_char(v_tope, 'FM999999990.00')),
            (v_domingo + TIME '21:00') AT TIME ZONE 'America/Lima');

    -- -----------------------------------------------------------------
    -- 5. Reclamos (CU-15): uno por vencer, uno recién registrado y uno ya atendido.
    -- -----------------------------------------------------------------
    PERFORM pg_temp.reclamo((SELECT usuario_id FROM billetera.billetera WHERE id = v_ricardo), 'OPERACION',
        'Un cliente me pagó S/ 200 por una venta y no encuentro el abono en mi historial de movimientos.',
        now() - INTERVAL '19 days', current_date + 2, NULL, NULL, NULL);
    PERFORM pg_temp.reclamo((SELECT usuario_id FROM billetera.billetera WHERE id = v_carmen), 'OTRO',
        'Quiero cambiar el nombre de mi negocio que aparece cuando me pagan, pero no encuentro la opción.',
        now() - INTERVAL '1 day', NULL, NULL, NULL, NULL);
    PERFORM pg_temp.reclamo((SELECT usuario_id FROM billetera.billetera WHERE id = v_lucia), 'OPERACION',
        'Transferí S/ 1300 a mi proveedor y me dice que no le llegó.',
        now() - INTERVAL '10 days', NULL,
        'Revisamos la operación: la transferencia se acreditó al instante en la billetera de su proveedor. '
        || 'Le enviamos el número de operación para que lo verifique en su historial.',
        v_admin, now() - INTERVAL '3 days');
END $$;

COMMIT;

-- ---------------------------------------------------------------------
-- Resumen
-- ---------------------------------------------------------------------
SELECT u.id, u.correo, u.rol, coalesce(b.numero_celular, '-') AS celular, coalesce(b.nombre_negocio, '-') AS negocio,
       coalesce(b.saldo::text, '-') AS saldo,
       (SELECT count(*) FROM billetera.movimiento m WHERE m.billetera_id = b.id) AS movimientos
FROM identidad.usuario u
LEFT JOIN billetera.billetera b ON b.usuario_id = u.id
ORDER BY u.id;

SELECT 'alertas' AS dato, estado, count(*) FROM cumplimiento.alerta GROUP BY estado
UNION ALL
SELECT 'reclamos', estado, count(*) FROM cumplimiento.reclamo GROUP BY estado
ORDER BY 1, 2;
