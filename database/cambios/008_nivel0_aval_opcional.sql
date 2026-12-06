-- Aplicar después del 007.
-- Nivel 0 de arranque y aval opcional que mejora la oferta (SRS v1.11: RN-08, RN-13 a RN-15, RN-21, RN-25,
-- RN-26, RN-32, RN-33, RN-39 y RN-40; SAD v1.11, sección 2.7.1).
BEGIN;

-- Escalera de 5 niveles (0 a 4). Los clientes nuevos empiezan en el nivel 0; los que ya existen conservan su nivel.
ALTER TABLE evaluacion.historial_crediticio
    DROP CONSTRAINT chk_historial_nivel,
    ADD CONSTRAINT chk_historial_nivel CHECK (nivel BETWEEN 0 AND 4),
    ALTER COLUMN nivel SET DEFAULT 0;

-- La evaluación ya no exige el aval: propone el monto sin aval (monto_sugerido) y, en los niveles 0 a 2,
-- el monto mejorado con aval. Las evaluaciones anteriores que pedían aval conservan su monto como monto con aval.
ALTER TABLE evaluacion.evaluacion ADD COLUMN monto_sugerido_con_aval NUMERIC(12,2);
ALTER TABLE evaluacion.evaluacion DISABLE TRIGGER trg_evaluacion_inmutable;
UPDATE evaluacion.evaluacion SET monto_sugerido_con_aval = monto_sugerido WHERE requiere_aval;
ALTER TABLE evaluacion.evaluacion ENABLE TRIGGER trg_evaluacion_inmutable;
ALTER TABLE evaluacion.evaluacion
    DROP CONSTRAINT chk_eval_no_apto,
    DROP COLUMN requiere_aval,
    ADD CONSTRAINT chk_eval_no_apto CHECK (recomendacion <> 'NO_APTO' OR (motivo IS NOT NULL
        AND monto_sugerido IS NULL AND monto_sugerido_con_aval IS NULL AND cuotas_sugeridas IS NULL
        AND tea_propuesta IS NULL AND cuota_sugerida IS NULL AND porcentaje_retencion IS NULL)),
    ADD CONSTRAINT chk_eval_con_aval CHECK (monto_sugerido_con_aval IS NULL
        OR (monto_sugerido IS NOT NULL AND monto_sugerido_con_aval > 0));

-- El cliente elige la oferta con aval o sin aval. NULL: todavía no eligió.
ALTER TABLE credito.oferta ADD COLUMN con_aval BOOLEAN;
UPDATE credito.oferta o SET con_aval = EXISTS (
    SELECT 1 FROM credito.aval a WHERE a.oferta_id = o.id AND a.estado IN ('ACEPTADO', 'ACTIVADO', 'LIBERADO'))
WHERE o.estado <> 'PENDIENTE_EFA' OR o.codigo_solicitud_efa IS NOT NULL;

-- Lo que paga el aval queda como deuda del deudor con el aval (RN-33).
ALTER TABLE credito.aval
    ADD COLUMN monto_pagado NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN monto_reembolsado NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD CONSTRAINT chk_aval_reembolso CHECK (monto_pagado >= 0 AND monto_reembolsado >= 0
        AND monto_reembolsado <= monto_pagado);

-- Lo retenido al deudor que se transfiere al aval.
ALTER TABLE credito.retencion
    DROP CONSTRAINT chk_retencion_origen,
    ALTER COLUMN origen TYPE VARCHAR(14),
    ADD CONSTRAINT chk_retencion_origen CHECK (origen IN ('DEUDOR', 'AVAL', 'REEMBOLSO_AVAL'));

-- Parámetros del nivel 0 y del aval opcional.
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, fuente) VALUES
    ('NIVEL_0_PORC_CAPACIDAD', 100, '2026-11-01', 'Política de crédito: nivel 0 limitado por la capacidad y un tope fijo (RN-13)'),
    ('NIVEL_0_MAX_CUOTAS', 4, '2026-11-01', 'Política de crédito: escalera de niveles (RN-14)'),
    ('NIVEL_0_TEA', 95, '2026-11-01', 'Política de crédito: escalera de niveles (RN-14)'),
    ('NIVEL_0_CREDITOS_PARA_SUBIR', 1, '2026-11-01', 'Política de crédito: cambio de nivel (RN-26)'),
    ('NIVEL_0_TOPE_SIN_AVAL', 150, '2026-11-01', 'Política de crédito: tope fijo del nivel 0 (RN-13, RN-14)'),
    ('NIVEL_0_TOPE_CON_AVAL', 300, '2026-11-01', 'Política de crédito: tope fijo del nivel 0 (RN-13, RN-14)'),
    ('NIVEL_0_USO_MIN_DIAS', 14, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('NIVEL_0_USO_MIN_SEMANAS_COBRO', 2, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('NIVEL_0_USO_MIN_COBROS', 8, '2026-11-01', 'Política de crédito: uso mínimo del nivel 0 (RN-08)'),
    ('PORC_SIN_AVAL', 50, '2026-11-01', 'Política de crédito: niveles 1 y 2 sin aval (RN-13)'),
    ('RETENCION_MAX_AVAL', 15, '2026-11-01', 'Política de crédito: retención máxima al aval (RN-25)');

COMMIT;
