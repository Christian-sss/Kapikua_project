-- =====================================================================
--  KAPIKUA – Clientes de los niveles 2, 3 y 4 con 12 semanas de movimientos
--
--  Ejecute TODO el archivo en la base de Railway, DESPUÉS de cargar_registros.sql.
--  Crea 9 negocios de Tacna (3 por nivel) que se compran y se transfieren dinero entre sí:
--    - Cada semana, cada negocio compra en los otros 8 (pagos a negocio de S/ 120 a S/ 349).
--    - Cada fin de semana, cada negocio transfiere a su proveedor y envía un pago menor a otro negocio.
--  Son 972 transacciones: unos 216 movimientos por cliente, con cobros en las 12 semanas,
--  8 clientes distintos que les pagan y billeteras abiertas hace 300 días.
--  Por eso los 9 cumplen el uso mínimo y pueden solicitar crédito (sale APTO).
--  Los montos se compensan cada semana: ningún saldo crece sin límite ni queda negativo.
--
--  Todos usan la MISMA clave que el Administrador. Clasificación Normal en la Central de Riesgos simulada,
--  así que también pueden ser avales. Los de nivel 2 necesitan aval para su propio crédito.
--  Si alguno ya existe (mismo DNI, correo o celular), se detiene sin crear nada.
--
--  NIVEL 4 (sin aval, hasta 24 cuotas, TEA 70 %)
--    teodoro.quispe@gmail.com     Ferretería El Constructor     961204375
--    hilda.mamani@outlook.com     Restaurante Sabor Tacneño     962315486
--    victor.arias@gmail.com       Distribuidora Arias           963426597
--  NIVEL 3 (sin aval, hasta 16 cuotas, TEA 80 %)
--    fredy.choque@outlook.com     Panadería San Martín          964537608
--    elsa.condori@gmail.com       Botica Santa Elsa             965648719
--    nancy.vargas@outlook.com     Minimarket Nancy              966759820
--  NIVEL 2 (con aval, hasta 12 cuotas, TEA 90 %)
--    marco.flores@gmail.com       Taller Mecánico Flores        967860931
--    judith.laura@outlook.com     Mercería Judith               968971042
--    wilfredo.callo@gmail.com     Cevichería El Puerto          969082153
-- =====================================================================
BEGIN;

-- Registra una operación como la API: la transacción, un movimiento por billetera y el saldo posterior.
CREATE OR REPLACE FUNCTION pg_temp.nv_mover(p_tipo TEXT, p_monto NUMERIC, p_fecha TIMESTAMPTZ,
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

DO $$
DECLARE
    v_hash    TEXT;
    v_ahora   TIMESTAMPTZ := now();
    v_lunes   DATE := date_trunc('week', now() AT TIME ZONE 'America/Lima')::date;   -- lunes de esta semana (Lima)
    v_inicio  DATE;
    v_fecha   TIMESTAMPTZ;
    v_usuario BIGINT;
    v_b       BIGINT[] := '{}';
    v_negocio TEXT[] := '{}';
    v_n       INT;
    i INT; j INT; w INT; p INT;
    v_monto   NUMERIC;
    -- DNI, correo, nombres, apellidos, nacimiento, celular, negocio, nivel, créditos pagados en el nivel, mayor atraso
    v_c TEXT[][] := ARRAY[
        ['41875234', 'teodoro.quispe@gmail.com', 'Teodoro',        'Quispe Ramos',     '1975-03-11', '961204375', 'Ferretería El Constructor', '4', '1', '0'],
        ['42963185', 'hilda.mamani@outlook.com', 'Hilda Rosario',  'Mamani Coaquira',  '1980-08-22', '962315486', 'Restaurante Sabor Tacneño', '4', '1', '0'],
        ['40517624', 'victor.arias@gmail.com',   'Víctor Hugo',    'Arias Cutipa',     '1977-11-02', '963426597', 'Distribuidora Arias',       '4', '1', '0'],
        ['44128574', 'fredy.choque@outlook.com', 'Fredy',          'Choque Ticona',    '1983-01-05', '964537608', 'Panadería San Martín',      '3', '1', '0'],
        ['45239685', 'elsa.condori@gmail.com',   'Elsa Marina',    'Condori Huanca',   '1987-04-17', '965648719', 'Botica Santa Elsa',         '3', '1', '0'],
        ['46018345', 'nancy.vargas@outlook.com', 'Nancy',          'Vargas Pari',      '1985-07-29', '966759820', 'Minimarket Nancy',          '3', '0', '0'],
        ['46340794', 'marco.flores@gmail.com',   'Marco Antonio',  'Flores Apaza',     '1990-10-30', '967860931', 'Taller Mecánico Flores',    '2', '0', '0'],
        ['47451805', 'judith.laura@outlook.com', 'Judith',         'Laura Velásquez',  '1992-12-08', '968971042', 'Mercería Judith',           '2', '0', '3'],
        ['48562914', 'wilfredo.callo@gmail.com', 'Wilfredo',       'Callo Mamani',     '1989-05-14', '969082153', 'Cevichería El Puerto',      '2', '0', '0']
    ];
BEGIN
    SELECT password_hash INTO v_hash FROM identidad.usuario WHERE rol = 'ADMINISTRADOR' ORDER BY id LIMIT 1;
    IF v_hash IS NULL THEN
        RAISE EXCEPTION 'La base no tiene Administrador: primero ejecute cargar_registros.sql';
    END IF;
    v_n := array_length(v_c, 1);

    -- 1. Clientes, consentimientos, billeteras, nivel y saldo inicial (de S/ 2850 a S/ 3299, distinto por cliente).
    FOR i IN 1..v_n LOOP
        IF EXISTS (SELECT 1 FROM identidad.usuario WHERE dni = v_c[i][1] OR correo = v_c[i][2])
           OR EXISTS (SELECT 1 FROM billetera.billetera WHERE numero_celular = v_c[i][6]) THEN
            RAISE EXCEPTION 'Ya existe un usuario con el DNI %, el correo % o el celular %',
                v_c[i][1], v_c[i][2], v_c[i][6];
        END IF;

        INSERT INTO identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento,
                                       rol, identidad_validada, fecha_validacion, fecha_creacion)
        VALUES (v_c[i][1], v_c[i][2], v_hash, v_c[i][3], v_c[i][4], v_c[i][5]::date,
                'CLIENTE', TRUE, v_ahora - INTERVAL '300 days', v_ahora - INTERVAL '300 days')
        RETURNING id INTO v_usuario;
        INSERT INTO identidad.consentimiento (usuario_id, tipo, version_texto, otorgado_en)
        VALUES (v_usuario, 'TERMINOS_SERVICIO', 'v1', v_ahora - INTERVAL '300 days');
        INSERT INTO evaluacion.historial_crediticio (usuario_id, nivel, creditos_pagados_en_nivel, max_dias_atraso)
        VALUES (v_usuario, v_c[i][8]::int, v_c[i][9]::int, v_c[i][10]::int);

        INSERT INTO billetera.billetera (usuario_id, numero_celular, nombre_negocio, fecha_apertura)
        VALUES (v_usuario, v_c[i][6], v_c[i][7], v_ahora - INTERVAL '300 days')
        RETURNING id INTO j;
        v_b := v_b || j::bigint;
        v_negocio := v_negocio || v_c[i][7];

        PERFORM pg_temp.nv_mover('RECARGA', 2850 + (i * 173) % 450, v_ahora - INTERVAL '299 days', NULL, v_b[i], 'Carga inicial de saldo');
    END LOOP;

    -- 2. Doce semanas completas, en orden de fecha (así el saldo posterior de cada movimiento queda en orden).
    FOR w IN REVERSE 12..1 LOOP
        v_inicio := v_lunes - 7 * w;

        -- Compras entre negocios: cada uno compra una vez por semana en cada uno de los otros 8.
        -- El monto depende del par de negocios, no del orden: lo que i paga a j, j se lo paga a i esa semana.
        p := 0;
        FOR i IN 1..v_n LOOP
            FOR j IN 1..v_n LOOP
                CONTINUE WHEN i = j;
                v_monto := 120 + ((w * 7 + i + j) * 53) % 230;
                v_fecha := (v_inicio + (p / 12) + TIME '08:30') AT TIME ZONE 'America/Lima' + (p % 12) * INTERVAL '50 minutes';
                PERFORM pg_temp.nv_mover('PAGO_NEGOCIO', v_monto, v_fecha, v_b[i], v_b[j], v_negocio[j]);
                p := p + 1;
            END LOOP;
        END LOOP;

        -- Domingo: cada negocio transfiere a su proveedor (el siguiente de la lista) y envía un pago menor
        -- a otro negocio. Todos envían y reciben el mismo monto, así que los saldos no se desbalancean.
        v_monto := 400 + (w * 41) % 300;
        FOR i IN 1..v_n LOOP
            PERFORM pg_temp.nv_mover('TRANSFERENCIA', v_monto,
                (v_inicio + 6 + TIME '18:00') AT TIME ZONE 'America/Lima' + i * INTERVAL '3 minutes',
                v_b[i], v_b[i % v_n + 1], 'Pago a proveedor');
        END LOOP;
        v_monto := 50 + (w * 13) % 80;
        FOR i IN 1..v_n LOOP
            PERFORM pg_temp.nv_mover('TRANSFERENCIA', v_monto,
                (v_inicio + 6 + TIME '20:00') AT TIME ZONE 'America/Lima' + i * INTERVAL '3 minutes',
                v_b[i], v_b[(i + 3) % v_n + 1], 'Devolución de mercadería');
        END LOOP;
    END LOOP;
END $$;  

COMMIT;

-- Resumen
SELECT u.nombres || ' ' || u.apellidos AS cliente, u.correo, b.numero_celular AS celular, b.nombre_negocio AS negocio,
       h.nivel, b.saldo,
       (SELECT count(*) FROM billetera.movimiento m WHERE m.billetera_id = b.id) AS movimientos
FROM identidad.usuario u
JOIN billetera.billetera b ON b.usuario_id = u.id
JOIN evaluacion.historial_crediticio h ON h.usuario_id = u.id
WHERE u.dni IN ('41875234', '42963185', '40517624', '44128574', '45239685', '46018345', '46340794', '47451805', '48562914')
ORDER BY h.nivel DESC, u.id;
