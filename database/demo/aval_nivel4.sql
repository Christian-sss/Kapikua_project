-- =====================================================================
--  KAPIKUA – Avales de la demostración en los niveles 4 y 3
--
--  Ejecute TODO el archivo en la base de Railway, DESPUÉS de cargar_registros.sql.
--  Deja a dos clientes en un nivel alto de la escalera (RN-14 y RN-26), sin atrasos ni bloqueo:
--    jorge.mamani@outlook.com    Jorge Luis Mamani Flores   celular 953627481   NIVEL 4 (aval de Lucía)
--    patricia.llanos@gmail.com   Patricia Llanos Choque     celular 953471205   NIVEL 3 (aval de reemplazo)
--  Los dos tienen clasificación Normal en la Central de Riesgos simulada, así que pueden ser avales.
--
--  El nivel se guarda en evaluacion.historial_crediticio; la pantalla «Mi nivel» lo lee de ahí.
--  Se puede ejecutar más de una vez.
-- =====================================================================
BEGIN;

DO $$
DECLARE
    v_avales  TEXT[][] := ARRAY[
        -- correo, nivel
        ['jorge.mamani@outlook.com',  '4'],
        ['patricia.llanos@gmail.com', '3']
    ];
    v_usuario BIGINT;
    i INT;
BEGIN
    FOR i IN 1..array_length(v_avales, 1) LOOP
        SELECT id INTO v_usuario FROM identidad.usuario WHERE correo = v_avales[i][1];
        IF v_usuario IS NULL THEN
            RAISE EXCEPTION 'No existe %: primero ejecute cargar_registros.sql', v_avales[i][1];
        END IF;

        INSERT INTO evaluacion.historial_crediticio
            (usuario_id, nivel, creditos_pagados_en_nivel, max_dias_atraso, bloqueado_interno)
        VALUES (v_usuario, v_avales[i][2]::int, 0, 0, FALSE)
        ON CONFLICT (usuario_id) DO UPDATE
            SET nivel = EXCLUDED.nivel, creditos_pagados_en_nivel = 0, max_dias_atraso = 0, bloqueado_interno = FALSE,
                version = evaluacion.historial_crediticio.version + 1;
    END LOOP;
END $$;

COMMIT;

SELECT u.nombres || ' ' || u.apellidos AS cliente, u.correo, b.numero_celular AS celular,
       h.nivel, h.max_dias_atraso, h.bloqueado_interno
FROM evaluacion.historial_crediticio h
JOIN identidad.usuario u ON u.id = h.usuario_id
JOIN billetera.billetera b ON b.usuario_id = u.id
WHERE u.correo IN ('jorge.mamani@outlook.com', 'patricia.llanos@gmail.com')
ORDER BY h.nivel DESC;
