-- =====================================================================
--  KAPIKUA – Agregar a los integrantes del equipo como clientes
--
--  Ejecute TODO el archivo en la base de Railway, DESPUÉS de cargar_registros.sql.
--  Crea 3 clientes con su consentimiento de términos, su billetera ACTIVA y un saldo inicial
--  de S/ 1500 cada uno. Usan la misma clave que el Administrador.
--  Si alguno ya existe (mismo DNI, correo o celular), se detiene sin crear nada.
--
--    christian.apaza@gmail.com   Christian Ronaldo Apaza Turpo     celular 952031846
--    pablo.quispe@outlook.com    Pablo Sebastián Quispe Checa      celular 953142957
--    diego.conccori@gmail.com    Diego Anthony Conccori Calizaya   celular 954253068
-- =====================================================================
BEGIN;

DO $$
DECLARE
    v_hash      TEXT;
    v_ahora     TIMESTAMPTZ := now();
    v_usuario   BIGINT;
    v_billetera BIGINT;
    v_tx        BIGINT;
    v_equipo    TEXT[][] := ARRAY[
        -- DNI, correo, nombres, apellidos, nacimiento, celular
        ['72845614', 'christian.apaza@gmail.com', 'Christian Ronaldo', 'Apaza Turpo',       '2004-06-14', '952031846'],
        ['73956725', 'pablo.quispe@outlook.com',  'Pablo Sebastián',   'Quispe Checa',      '2004-09-03', '953142957'],
        ['74067834', 'diego.conccori@gmail.com',  'Diego Anthony',     'Conccori Calizaya', '2003-12-21', '954253068']
    ];
    i INT;
BEGIN
    SELECT password_hash INTO v_hash FROM identidad.usuario WHERE rol = 'ADMINISTRADOR' ORDER BY id LIMIT 1;
    IF v_hash IS NULL THEN
        RAISE EXCEPTION 'La base no tiene Administrador: primero ejecute cargar_registros.sql';
    END IF;

    FOR i IN 1..array_length(v_equipo, 1) LOOP
        IF EXISTS (SELECT 1 FROM identidad.usuario WHERE dni = v_equipo[i][1] OR correo = v_equipo[i][2])
           OR EXISTS (SELECT 1 FROM billetera.billetera WHERE numero_celular = v_equipo[i][6]) THEN
            RAISE EXCEPTION 'Ya existe un usuario con el DNI %, el correo % o el celular %',
                v_equipo[i][1], v_equipo[i][2], v_equipo[i][6];
        END IF;

        INSERT INTO identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento,
                                       rol, identidad_validada, fecha_validacion, fecha_creacion)
        VALUES (v_equipo[i][1], v_equipo[i][2], v_hash, v_equipo[i][3], v_equipo[i][4], v_equipo[i][5]::date,
                'CLIENTE', TRUE, v_ahora - INTERVAL '60 days', v_ahora - INTERVAL '60 days')
        RETURNING id INTO v_usuario;

        INSERT INTO identidad.consentimiento (usuario_id, tipo, version_texto, otorgado_en)
        VALUES (v_usuario, 'TERMINOS_SERVICIO', 'v1', v_ahora - INTERVAL '60 days');

        INSERT INTO billetera.billetera (usuario_id, numero_celular, nombre_negocio, saldo, version, fecha_apertura)
        VALUES (v_usuario, v_equipo[i][6], NULL, 1500, 1, v_ahora - INTERVAL '60 days')
        RETURNING id INTO v_billetera;

        -- Saldo inicial registrado como la API: transacción y movimiento con su saldo posterior.
        INSERT INTO billetera.transaccion (tipo, monto, referencia, descripcion, fecha)
        VALUES ('RECARGA', 1500, gen_random_uuid()::text, 'Carga inicial de saldo', v_ahora - INTERVAL '59 days')
        RETURNING id INTO v_tx;
        INSERT INTO billetera.movimiento (transaccion_id, billetera_id, monto, saldo_posterior, fecha)
        VALUES (v_tx, v_billetera, 1500, 1500, v_ahora - INTERVAL '59 days');
    END LOOP;
END $$;

COMMIT;

SELECT u.id, u.nombres || ' ' || u.apellidos AS nombre, u.correo, b.numero_celular, b.saldo
FROM identidad.usuario u JOIN billetera.billetera b ON b.usuario_id = u.id
WHERE u.dni IN ('72845614', '73956725', '74067834')
ORDER BY u.id;
