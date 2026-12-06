-- =====================================================================
--  KAPIKUA – Instalación completa para una base VACÍA (Railway o producción)
--  Generado a partir de: kapikua_db_v6_postgresql.sql + cambios/002 + cambios/003
--  (no editar a mano: si cambia uno de esos archivos, se vuelve a generar).
--
--  Todo corre en UNA transacción: si algo falla, la base queda como estaba.
--  Si la base ya tiene el esquema "identidad", se detiene sin tocar nada;
--  en ese caso aplique solo los cambios que falten (002, 003) por separado.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/railway_instalacion.sql
--
--  Después, una sola vez, el administrador inicial (necesita psql por la variable):
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 \
--      -v admin_hash="$(htpasswd -bnBC 10 '' 'LaClaveDelAdmin1' | tr -d ':\n')" \
--      -f database/cambios/001_administrador_inicial.sql
-- =====================================================================

BEGIN;

-- #####################################################################
-- Base v6 (16 tablas, 5 esquemas)  (kapikua_db_v6_postgresql.sql)
-- #####################################################################
-- =====================================================================
--  KAPIKUA – Base de datos v6 (PostgreSQL 16) · script de creación
--  16 tablas en 5 esquemas: identidad, billetera, evaluacion, credito, cumplimiento
--
--  CÓMO USARLO (sin Flyway)
--  1. Se ejecuta UNA SOLA VEZ en cada base vacía: la de pruebas en Railway
--     (compartida por el equipo) y, al final, la de producción.
--       psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f kapikua_db_v6_postgresql.sql
--     (o en pgAdmin / DBeaver: abrir el archivo y ejecutarlo completo).
--  2. Todo corre en una transacción: si algo falla, no queda nada a medias.
--     Si la base ya tiene el esquema "identidad", el script se detiene sin tocar nada.
--  3. La API NO crea ni modifica tablas. En application.properties:
--       spring.jpa.hibernate.ddl-auto=validate
--     (nunca create, create-drop ni update: en una base compartida borrarían
--      o desfigurarían los datos de todo el equipo).
--  4. Cambios posteriores: un archivo nuevo por cambio en la carpeta
--     database/cambios/ (001_tasa_moratoria.sql, 002_..., en orden), que aplica
--     UNA sola persona en pruebas y en producción, y avisa al equipo.
-- =====================================================================


DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.schemata WHERE schema_name = 'identidad') THEN
        RAISE EXCEPTION 'La base ya tiene el esquema identidad: este script es solo para una base vacía. Para cambios, use un script de database/cambios/';
    END IF;
END $$;

-- =====================================================================
--  1. IDENTIDAD Y BILLETERA
--
--  Reglas de diseño de toda la base (v6, 16 tablas en 5 esquemas):
--    - Un esquema por bounded context y sin FOREIGN KEY entre esquemas:
--      las referencias a otro contexto son IDs lógicos (columna *_id sin REFERENCES).
--    - IDs BIGINT GENERATED ALWAYS AS IDENTITY (Long en Java; ddl-auto=validate).
--    - Dinero en NUMERIC(12,2); tasas y porcentajes en NUMERIC(6,2).
--    - Enumeraciones como VARCHAR + CHECK (@Enumerated(EnumType.STRING)).
--    - Tipos pensados para ddl-auto=validate: VARCHAR (no CHAR), INTEGER (no
--      SMALLINT), TIMESTAMPTZ con Instant u OffsetDateTime, JSONB con @JdbcTypeCode(SqlTypes.JSON).
--    - Topes de la SBS, tasa máxima y política de crédito NO son CHECK:
--      cambian con el tiempo y se leen de cumplimiento.parametro (RNF-12).
--    - Registros de auditoría inmutables por trigger (RNF-10).
--    - Fuera de la base: código de un solo uso (en memoria, RNF-04),
--      sistemas externos simulados (adaptadores), notificaciones en pantalla.
-- =====================================================================

-- Función compartida: impide UPDATE y DELETE en tablas de solo inserción (RNF-10).
CREATE OR REPLACE FUNCTION public.impedir_modificacion() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'La tabla %.% es de solo inserción (RNF-10): % no permitido',
        TG_TABLE_SCHEMA, TG_TABLE_NAME, TG_OP;
END $$;

CREATE SCHEMA IF NOT EXISTS identidad;
CREATE SCHEMA IF NOT EXISTS billetera;

-- =====================================================================
--  IDENTIDAD: quién es la persona, cómo inicia sesión y qué autorizó
-- =====================================================================
CREATE TABLE identidad.usuario
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dni                VARCHAR(8)      NOT NULL UNIQUE,
    correo             VARCHAR(150) NOT NULL UNIQUE,
    password_hash      VARCHAR(255) NOT NULL,             -- BCrypt (RNF-01)
    nombres            VARCHAR(100) NOT NULL,             -- devueltos por RENIEC (simulado)
    apellidos          VARCHAR(100) NOT NULL,
    fecha_nacimiento   DATE         NOT NULL,             -- mayor de edad: se valida en el dominio
    rol                VARCHAR(15)  NOT NULL DEFAULT 'CLIENTE',
    identidad_validada BOOLEAN      NOT NULL DEFAULT FALSE,   -- DNI validado ante RENIEC (N10)
    fecha_validacion   TIMESTAMPTZ,
    activo             BOOLEAN      NOT NULL DEFAULT TRUE,
    fecha_creacion     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT chk_usuario_dni        CHECK (dni ~ '^[0-9]{8}$'),
    CONSTRAINT chk_usuario_correo     CHECK (correo = lower(correo) AND correo LIKE '%_@_%'),
    CONSTRAINT chk_usuario_rol        CHECK (rol IN ('CLIENTE', 'ADMINISTRADOR')),
    CONSTRAINT chk_usuario_validacion CHECK (identidad_validada = (fecha_validacion IS NOT NULL))
);

-- Consentimiento previo e informado (Ley 29733, N12). No se borra:
-- revocar = llenar revocado_en. Solo uno vigente por tipo.
CREATE TABLE identidad.consentimiento
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id    BIGINT      NOT NULL REFERENCES identidad.usuario (id),
    tipo          VARCHAR(30) NOT NULL,
    version_texto VARCHAR(20) NOT NULL,          -- versión del texto que aceptó
    otorgado_en   TIMESTAMPTZ NOT NULL DEFAULT now(),
    revocado_en   TIMESTAMPTZ,
    CONSTRAINT chk_consentimiento_tipo CHECK (tipo IN
        ('TERMINOS_SERVICIO',          -- contrato de la billetera
         'EVALUACION_CON_BILLETERA',   -- usar su historial transaccional para el score
         'ENVIO_DATOS_EFA',            -- compartir la solicitud con la entidad aliada
         'GARANTIA_AVAL')),            -- el aval autoriza el uso de sus datos y la retención
    CONSTRAINT chk_consentimiento_fechas CHECK (revocado_en IS NULL OR revocado_en >= otorgado_en)
);
CREATE UNIQUE INDEX uq_consentimiento_vigente
    ON identidad.consentimiento (usuario_id, tipo) WHERE revocado_en IS NULL;

-- Solo se permite revocar (llenar revocado_en una vez); nunca borrar (RNF-10).
CREATE OR REPLACE FUNCTION identidad.proteger_consentimiento() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        RAISE EXCEPTION 'Los consentimientos no se borran: se revocan (RNF-10)';
    END IF;
    IF OLD.revocado_en IS NOT NULL
       OR NEW.revocado_en IS NULL
       OR (NEW.id, NEW.usuario_id, NEW.tipo, NEW.version_texto, NEW.otorgado_en)
          IS DISTINCT FROM (OLD.id, OLD.usuario_id, OLD.tipo, OLD.version_texto, OLD.otorgado_en) THEN
        RAISE EXCEPTION 'Un consentimiento solo admite su revocación (RNF-10)';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER trg_consentimiento_inmutable
    BEFORE UPDATE OR DELETE ON identidad.consentimiento
    FOR EACH ROW EXECUTE FUNCTION identidad.proteger_consentimiento();


-- =====================================================================
--  BILLETERA: saldo (dinero electrónico) y libro mayor
-- =====================================================================
CREATE TABLE billetera.billetera
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id     BIGINT        NOT NULL UNIQUE,          -- una billetera por persona (ID lógico)
    numero_celular VARCHAR(9)       NOT NULL UNIQUE,          -- identificador para transferir
    nombre_negocio VARCHAR(100),                           -- con valor = puede recibir pagos a negocio
    saldo          NUMERIC(12,2) NOT NULL DEFAULT 0,       -- no genera intereses (N1)
    saldo_apartado NUMERIC(12,2) NOT NULL DEFAULT 0,       -- retenido para la cuota: no se puede gastar
    estado         VARCHAR(10)   NOT NULL DEFAULT 'ACTIVA',
    motivo_bloqueo VARCHAR(150),
    fecha_apertura TIMESTAMPTZ   NOT NULL DEFAULT now(),   -- antigüedad para el uso mínimo (RN-08)
    version        BIGINT        NOT NULL DEFAULT 0,       -- bloqueo optimista (@Version, RNF-08)
    CONSTRAINT chk_billetera_celular CHECK (numero_celular ~ '^9[0-9]{8}$'),
    CONSTRAINT chk_billetera_saldos  CHECK (saldo >= 0 AND saldo_apartado >= 0 AND saldo_apartado <= saldo),
    CONSTRAINT chk_billetera_estado  CHECK (estado IN ('ACTIVA', 'BLOQUEADA')),
    CONSTRAINT chk_billetera_bloqueo CHECK (estado = 'ACTIVA' OR motivo_bloqueo IS NOT NULL)
);

-- Una operación de dinero. Solo se guardan las exitosas (si falla, rollback).
CREATE TABLE billetera.transaccion
(
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    tipo        VARCHAR(16)   NOT NULL,
    monto       NUMERIC(12,2) NOT NULL,
    referencia  VARCHAR(60)   NOT NULL UNIQUE,     -- idempotencia (RNF-07)
    descripcion VARCHAR(150),
    fecha       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_transaccion_tipo CHECK (tipo IN
        ('RECARGA',           -- desde el banco simulado
         'TRANSFERENCIA',     -- por número de celular
         'PAGO_NEGOCIO',      -- dispara la retención si el negocio tiene crédito
         'DESEMBOLSO',        -- entra desde la cuenta de la EFA
         'PAGO_CUOTA',        -- sale hacia la EFA (manual, automático o del aval)
         'PAGO_ANTICIPADO')), -- sale hacia la EFA (N6)
    CONSTRAINT chk_transaccion_monto CHECK (monto > 0)
);
CREATE INDEX idx_transaccion_fecha ON billetera.transaccion (fecha);    -- reportes por día y mes (RF-AD-01)

-- Libro mayor: cada transacción mueve el saldo de 1 o 2 billeteras.
-- "fecha" se copia de la transacción para sumar rápido los acumulados del mes
-- (topes de la SBS) y los cobros semanales (uso mínimo y capacidad de pago).
CREATE TABLE billetera.movimiento
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    transaccion_id  BIGINT        NOT NULL REFERENCES billetera.transaccion (id),
    billetera_id    BIGINT        NOT NULL REFERENCES billetera.billetera (id),
    monto           NUMERIC(12,2) NOT NULL,       -- positivo = entra, negativo = sale
    saldo_posterior NUMERIC(12,2) NOT NULL,
    fecha           TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_movimiento_monto CHECK (monto <> 0),
    CONSTRAINT chk_movimiento_saldo CHECK (saldo_posterior >= 0),
    CONSTRAINT uq_movimiento_tx_billetera UNIQUE (transaccion_id, billetera_id)
);
CREATE INDEX idx_movimiento_billetera_fecha ON billetera.movimiento (billetera_id, fecha);

CREATE TRIGGER trg_transaccion_inmutable BEFORE UPDATE OR DELETE ON billetera.transaccion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();
CREATE TRIGGER trg_movimiento_inmutable BEFORE UPDATE OR DELETE ON billetera.movimiento
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();

-- =====================================================================
--  2. EVALUACIÓN CREDITICIA Y CRÉDITOS
-- =====================================================================
CREATE SCHEMA IF NOT EXISTS evaluacion;
CREATE SCHEMA IF NOT EXISTS credito;

-- =====================================================================
--  EVALUACION (núcleo): Kapikua RECOMIENDA; la entidad aliada decide.
--  Los cobros del cliente no se copian aquí: Evaluación los pide a
--  Billetera por un puerto (sin leer el esquema billetera).
-- =====================================================================

-- Historial interno en Kapikua: define el nivel de la escalera (RN-14, RN-26).
CREATE TABLE evaluacion.historial_crediticio
(
    usuario_id                BIGINT PRIMARY KEY,                 -- ID lógico del usuario
    nivel                     INTEGER  NOT NULL DEFAULT 1,
    creditos_pagados_en_nivel INTEGER  NOT NULL DEFAULT 0,        -- para subir: 1 (niveles 1 y 2) o 2 (nivel 3)
    max_dias_atraso           INTEGER  NOT NULL DEFAULT 0,        -- del crédito en curso: > 8 impide subir
    bloqueado_interno         BOOLEAN  NOT NULL DEFAULT FALSE,    -- atraso > 30 días o el aval tuvo que pagar
    version                   BIGINT   NOT NULL DEFAULT 0,
    CONSTRAINT chk_historial_nivel      CHECK (nivel BETWEEN 1 AND 4),
    CONSTRAINT chk_historial_contadores CHECK (creditos_pagados_en_nivel >= 0 AND max_dias_atraso >= 0)
);

-- Una solicitud evaluada y su recomendación. Inmutable (RN-19, RNF-10).
CREATE TABLE evaluacion.evaluacion
(
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    usuario_id           BIGINT        NOT NULL,
    -- SolicitudCredito
    monto_solicitado     NUMERIC(12,2) NOT NULL,
    cuotas_solicitadas   INTEGER       NOT NULL,             -- cuotas semanales
    destino              VARCHAR(20)   NOT NULL,
    -- Datos de la Central de Riesgos (simulada)
    clasificacion_sbs    VARCHAR(12),                        -- NULL = sin historial (N8)
    deuda_total_sistema  NUMERIC(12,2),                      -- (N8, N9)
    score                INTEGER ,                           -- NULL si falló una regla eliminatoria
    recomendacion        VARCHAR(15)   NOT NULL,
    -- CondicionesSugeridas (solo si APTO o APTO_CON_AJUSTE)
    monto_sugerido       NUMERIC(12,2),
    cuotas_sugeridas     INTEGER ,
    tea_propuesta        NUMERIC(6,2),                       -- ≤ tasa máxima vigente (se valida en el dominio)
    cuota_sugerida       NUMERIC(12,2),
    porcentaje_retencion NUMERIC(5,2),                       -- 5 a 15 % (RN-22)
    requiere_aval        BOOLEAN       NOT NULL DEFAULT FALSE,   -- niveles 1 y 2 (RN-21)
    motivo               VARCHAR(255),                       -- por qué NO_APTO o por qué se ajustó
    factores             JSONB         NOT NULL,             -- FactorEvaluado[]: nombre, valor, puntaje
    fecha                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_eval_solicitud CHECK (monto_solicitado > 0 AND cuotas_solicitadas > 0),
    CONSTRAINT chk_eval_destino CHECK (destino IN ('CAPITAL_TRABAJO', 'SALUD', 'EDUCACION', 'PAGO_DEUDA', 'OTRO')),
    CONSTRAINT chk_eval_clasificacion CHECK (clasificacion_sbs IS NULL OR
        clasificacion_sbs IN ('NORMAL', 'CPP', 'DEFICIENTE', 'DUDOSO', 'PERDIDA')),
    CONSTRAINT chk_eval_deuda CHECK (deuda_total_sistema IS NULL OR deuda_total_sistema >= 0),
    CONSTRAINT chk_eval_score CHECK (score IS NULL OR score BETWEEN 0 AND 1000),
    CONSTRAINT chk_eval_recomendacion CHECK (recomendacion IN ('APTO', 'APTO_CON_AJUSTE', 'NO_APTO')),
    CONSTRAINT chk_eval_factores CHECK (jsonb_typeof(factores) = 'array'),
    -- APTO y APTO_CON_AJUSTE llevan score y condiciones completas.
    -- Ojo: en SQL "NULL > 0" no es falso, así que se exige IS NOT NULL explícito.
    CONSTRAINT chk_eval_condiciones CHECK (recomendacion = 'NO_APTO' OR (
        score IS NOT NULL
        AND monto_sugerido IS NOT NULL AND cuotas_sugeridas IS NOT NULL
        AND tea_propuesta IS NOT NULL AND cuota_sugerida IS NOT NULL AND porcentaje_retencion IS NOT NULL
        AND monto_sugerido > 0 AND cuotas_sugeridas > 0 AND tea_propuesta > 0 AND cuota_sugerida > 0
        AND porcentaje_retencion BETWEEN 5 AND 15)),
    -- NO_APTO: sin condiciones, sin aval y con motivo.
    CONSTRAINT chk_eval_no_apto CHECK (recomendacion <> 'NO_APTO' OR (
        motivo IS NOT NULL AND NOT requiere_aval
        AND monto_sugerido IS NULL AND cuotas_sugeridas IS NULL AND tea_propuesta IS NULL
        AND cuota_sugerida IS NULL AND porcentaje_retencion IS NULL)),
    CONSTRAINT chk_eval_ajuste CHECK (recomendacion <> 'APTO_CON_AJUSTE' OR motivo IS NOT NULL)
);
CREATE INDEX idx_evaluacion_usuario ON evaluacion.evaluacion (usuario_id, fecha);

CREATE TRIGGER trg_evaluacion_inmutable BEFORE UPDATE OR DELETE ON evaluacion.evaluacion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();


-- =====================================================================
--  CREDITO: oferta con la EFA, aval, préstamo, cuotas, retención y pagos
-- =====================================================================

-- La oferta nace PENDIENTE_EFA con la evaluación y vence a los 7 días
-- (los avales se buscan dentro de ese plazo). La EFA la confirma o deniega.
CREATE TABLE credito.oferta
(
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    evaluacion_id        BIGINT        NOT NULL UNIQUE,     -- una evaluación, una oferta (ID lógico)
    usuario_id           BIGINT        NOT NULL,
    codigo_solicitud_efa VARCHAR(30)   UNIQUE,              -- número que devuelve la EFA
    estado               VARCHAR(15)   NOT NULL DEFAULT 'PENDIENTE_EFA',
    -- CondicionesCredito (las fija la EFA; van a la hoja resumen)
    monto                NUMERIC(12,2),
    numero_cuotas        INTEGER ,
    tea                  NUMERIC(6,2),
    tcea                 NUMERIC(6,2),
    monto_cuota          NUMERIC(12,2),
    motivo_denegacion    VARCHAR(255),
    fecha                TIMESTAMPTZ   NOT NULL DEFAULT now(),
    vigente_hasta        DATE          NOT NULL,            -- fecha + 7 días (RN-19)
    version              BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_oferta_estado CHECK (estado IN
        ('PENDIENTE_EFA', 'CONFIRMADA', 'DENEGADA', 'ACEPTADA', 'VENCIDA')),
    CONSTRAINT chk_oferta_vigencia CHECK (vigente_hasta >= fecha::date),
    -- CONFIRMADA y ACEPTADA = la EFA fijó condiciones completas
    CONSTRAINT chk_oferta_condiciones CHECK (estado NOT IN ('CONFIRMADA', 'ACEPTADA') OR (
        codigo_solicitud_efa IS NOT NULL AND monto IS NOT NULL AND numero_cuotas IS NOT NULL
        AND tea IS NOT NULL AND tcea IS NOT NULL AND monto_cuota IS NOT NULL
        AND monto > 0 AND numero_cuotas > 0 AND tea > 0 AND tcea >= tea AND monto_cuota > 0)),
    CONSTRAINT chk_oferta_denegada CHECK (estado <> 'DENEGADA' OR motivo_denegacion IS NOT NULL)
);
CREATE INDEX idx_oferta_usuario ON credito.oferta (usuario_id);

-- Aval (RN-21, RN-25, RN-32): otro usuario respalda el crédito en los niveles 1 y 2.
-- Hasta 3 por oferta (el original y 2 reemplazos): lo controla el dominio.
CREATE TABLE credito.aval
(
    id                              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    oferta_id                       BIGINT       NOT NULL REFERENCES credito.oferta (id),
    usuario_deudor_id               BIGINT       NOT NULL,   -- copia de oferta.usuario_id para el CHECK
    usuario_aval_id                 BIGINT       NOT NULL,
    estado                          VARCHAR(10)  NOT NULL DEFAULT 'PENDIENTE',
    porcentaje_retencion_autorizado NUMERIC(5,2),            -- lo que autoriza retener de sus ventas
    fecha_invitacion                TIMESTAMPTZ  NOT NULL DEFAULT now(),   -- tiene 48 h para responder
    fecha_respuesta                 TIMESTAMPTZ,
    dispositivo_aceptacion          VARCHAR(150),            -- constancia (código de un solo uso, N11)
    fecha_aviso                     TIMESTAMPTZ,             -- aviso por atraso (día 9): evita repetirlo
    fecha_activacion                TIMESTAMPTZ,             -- se retiene de sus ventas (día 15)
    fecha_liberacion                TIMESTAMPTZ,             -- préstamo pagado
    version                         BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT chk_aval_distinto CHECK (usuario_aval_id <> usuario_deudor_id),
    CONSTRAINT chk_aval_estado CHECK (estado IN ('PENDIENTE', 'ACEPTADO', 'RECHAZADO', 'ACTIVADO', 'LIBERADO')),
    CONSTRAINT chk_aval_porcentaje CHECK (porcentaje_retencion_autorizado IS NULL
        OR porcentaje_retencion_autorizado BETWEEN 5 AND 15),
    CONSTRAINT chk_aval_respuesta CHECK (estado = 'PENDIENTE' OR
        (fecha_respuesta IS NOT NULL AND fecha_respuesta >= fecha_invitacion)),
    -- aceptó: con constancia y porcentaje autorizado
    CONSTRAINT chk_aval_aceptacion CHECK (estado IN ('PENDIENTE', 'RECHAZADO') OR
        (dispositivo_aceptacion IS NOT NULL AND porcentaje_retencion_autorizado IS NOT NULL)),
    CONSTRAINT chk_aval_activado CHECK (estado <> 'ACTIVADO' OR fecha_activacion IS NOT NULL),
    CONSTRAINT chk_aval_liberado CHECK (estado <> 'LIBERADO' OR fecha_liberacion IS NOT NULL),
    -- no se invita dos veces a la misma persona para la misma oferta
    CONSTRAINT uq_aval_oferta_persona UNIQUE (oferta_id, usuario_aval_id)
);
-- Un usuario respalda como máximo un préstamo a la vez.
CREATE UNIQUE INDEX uq_aval_una_garantia
    ON credito.aval (usuario_aval_id) WHERE estado IN ('ACEPTADO', 'ACTIVADO');
-- Una oferta tiene a lo sumo un aval en curso (los reemplazos van de uno en uno).
CREATE UNIQUE INDEX uq_aval_en_curso_por_oferta
    ON credito.aval (oferta_id) WHERE estado IN ('PENDIENTE', 'ACEPTADO', 'ACTIVADO');

-- El préstamo aceptado. La deuda oficial es de la EFA; aquí está la copia
-- que Kapikua muestra y cobra, con las condiciones aceptadas y la constancia (N6).
CREATE TABLE credito.prestamo
(
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    oferta_id                BIGINT        NOT NULL UNIQUE REFERENCES credito.oferta (id),
    usuario_id               BIGINT        NOT NULL,
    codigo_entidad           VARCHAR(20)   NOT NULL,          -- qué EFA otorgó el crédito
    codigo_credito_efa       VARCHAR(30)   NOT NULL UNIQUE,   -- número del crédito en la EFA
    monto                    NUMERIC(12,2) NOT NULL,          -- condiciones aceptadas (copia del contrato)
    tea                      NUMERIC(6,2)  NOT NULL,
    tcea                     NUMERIC(6,2)  NOT NULL,
    porcentaje_retencion     NUMERIC(5,2)  NOT NULL,
    -- ConstanciaAceptacion
    version_hoja_resumen     VARCHAR(20)   NOT NULL,
    fecha_aceptacion         TIMESTAMPTZ   NOT NULL,
    dispositivo_aceptacion   VARCHAR(150)  NOT NULL,
    -- Cargo automático (retención y cobro al vencimiento): autorización expresa y revocable (N6)
    cargo_autorizado         BOOLEAN       NOT NULL DEFAULT FALSE,
    fecha_autorizacion_cargo TIMESTAMPTZ,
    fecha_revocacion_cargo   TIMESTAMPTZ,
    estado                   VARCHAR(10)   NOT NULL DEFAULT 'VIGENTE',
    fecha_desembolso         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    version                  BIGINT        NOT NULL DEFAULT 0,
    CONSTRAINT chk_prestamo_condiciones CHECK (monto > 0 AND tea > 0 AND tcea >= tea
        AND porcentaje_retencion BETWEEN 5 AND 15),
    CONSTRAINT chk_prestamo_estado CHECK (estado IN ('VIGENTE', 'EN_MORA', 'PAGADO')),
    CONSTRAINT chk_prestamo_cargo CHECK (NOT cargo_autorizado OR fecha_autorizacion_cargo IS NOT NULL),
    CONSTRAINT chk_prestamo_revocacion CHECK (fecha_revocacion_cargo IS NULL OR
        (fecha_autorizacion_cargo IS NOT NULL AND fecha_revocacion_cargo >= fecha_autorizacion_cargo
         AND NOT cargo_autorizado))
);
-- RN-09: un solo préstamo activo por persona.
CREATE UNIQUE INDEX uq_un_prestamo_activo
    ON credito.prestamo (usuario_id) WHERE estado IN ('VIGENTE', 'EN_MORA');

CREATE TABLE credito.cuota
(
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestamo_id       BIGINT        NOT NULL REFERENCES credito.prestamo (id),
    numero            INTEGER       NOT NULL,
    fecha_vencimiento DATE          NOT NULL,
    capital           NUMERIC(12,2) NOT NULL,
    interes           NUMERIC(12,2) NOT NULL,
    interes_moratorio NUMERIC(12,2) NOT NULL DEFAULT 0,   -- solo interés: sin penalidades (N4, RN-24)
    monto_pagado      NUMERIC(12,2) NOT NULL DEFAULT 0,   -- suma de credito.pago de esta cuota
    monto_apartado    NUMERIC(12,2) NOT NULL DEFAULT 0,   -- retenido de las ventas para esta cuota
    fecha_pago        DATE,
    estado            VARCHAR(10)   NOT NULL DEFAULT 'PENDIENTE',
    CONSTRAINT uq_cuota_numero UNIQUE (prestamo_id, numero),
    CONSTRAINT chk_cuota_numero  CHECK (numero > 0),
    CONSTRAINT chk_cuota_montos  CHECK (capital >= 0 AND interes >= 0 AND interes_moratorio >= 0),
    CONSTRAINT chk_cuota_pagado  CHECK (monto_pagado >= 0 AND monto_pagado <= capital + interes + interes_moratorio),
    CONSTRAINT chk_cuota_apartado CHECK (monto_apartado >= 0),
    CONSTRAINT chk_cuota_estado  CHECK (estado IN
        ('PENDIENTE', 'VENCIDA', 'PAGADA',
         'ANULADA')),                                       -- eliminada por un pago anticipado que reduce el plazo
    CONSTRAINT chk_cuota_pagada  CHECK (estado <> 'PAGADA' OR
        (fecha_pago IS NOT NULL AND monto_pagado = capital + interes + interes_moratorio))
);
-- La tarea diaria (CU-13) solo busca cuotas sin pagar.
CREATE INDEX idx_cuota_por_cobrar ON credito.cuota (fecha_vencimiento) WHERE estado IN ('PENDIENTE', 'VENCIDA');

-- Retención (RN-22): cada venta aparta un % para la cuota, como máximo una vez por venta.
-- Solo APARTA dinero dentro de la billetera; el pago a la EFA está en credito.pago.
CREATE TABLE credito.retencion
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    cuota_id       BIGINT        NOT NULL REFERENCES credito.cuota (id),
    transaccion_id BIGINT        NOT NULL UNIQUE,       -- la venta (billetera.transaccion): idempotencia
    origen         VARCHAR(7)    NOT NULL,              -- de qué ventas salió
    monto          NUMERIC(12,2) NOT NULL,
    fecha          TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_retencion_origen CHECK (origen IN ('DEUDOR', 'AVAL')),
    CONSTRAINT chk_retencion_monto  CHECK (monto > 0)
);
CREATE INDEX idx_retencion_cuota ON credito.retencion (cuota_id);

-- Pago (RN-23, RN-27, RN-32): todo dinero que sale hacia la EFA para el préstamo.
--   CUOTA      : pago de una cuota (manual, automático al vencimiento o del aval),
--                con la imputación moratorio → interés → capital.
--   ANTICIPADO : pago total o parcial sin penalidad (N6); va a capital.
CREATE TABLE credito.pago
(
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    prestamo_id        BIGINT        NOT NULL REFERENCES credito.prestamo (id),
    cuota_id           BIGINT        REFERENCES credito.cuota (id),   -- NULL en un pago anticipado
    transaccion_id     BIGINT        NOT NULL,           -- billetera.transaccion PAGO_CUOTA o PAGO_ANTICIPADO
    tipo               VARCHAR(10)   NOT NULL,
    origen             VARCHAR(7)    NOT NULL DEFAULT 'DEUDOR',
    automatico         BOOLEAN       NOT NULL DEFAULT FALSE,   -- lo hizo la tarea diaria (CU-13)
    modalidad          VARCHAR(13),                      -- solo ANTICIPADO
    monto              NUMERIC(12,2) NOT NULL,
    imputado_moratorio NUMERIC(12,2) NOT NULL DEFAULT 0,
    imputado_interes   NUMERIC(12,2) NOT NULL DEFAULT 0,
    imputado_capital   NUMERIC(12,2) NOT NULL DEFAULT 0,
    fecha              TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT chk_pago_tipo    CHECK (tipo IN ('CUOTA', 'ANTICIPADO')),
    CONSTRAINT chk_pago_origen  CHECK (origen IN ('DEUDOR', 'AVAL')),
    CONSTRAINT chk_pago_monto   CHECK (monto > 0),
    CONSTRAINT chk_pago_imputacion CHECK (imputado_moratorio >= 0 AND imputado_interes >= 0
        AND imputado_capital >= 0 AND imputado_moratorio + imputado_interes + imputado_capital = monto),
    CONSTRAINT chk_pago_cuota CHECK (tipo <> 'CUOTA' OR (cuota_id IS NOT NULL AND modalidad IS NULL)),
    CONSTRAINT chk_pago_anticipado CHECK (tipo <> 'ANTICIPADO' OR (
        cuota_id IS NULL AND origen = 'DEUDOR' AND NOT automatico
        AND modalidad IN ('TOTAL', 'REDUCIR_CUOTA', 'REDUCIR_PLAZO')))
);
-- Idempotencia: una transacción paga una cuota una sola vez
-- (una transacción puede cubrir varias cuotas vencidas, una fila por cuota).
CREATE UNIQUE INDEX uq_pago_tx_cuota ON credito.pago (transaccion_id, cuota_id) WHERE cuota_id IS NOT NULL;
CREATE UNIQUE INDEX uq_pago_tx_anticipado ON credito.pago (transaccion_id) WHERE cuota_id IS NULL;
CREATE INDEX idx_pago_prestamo ON credito.pago (prestamo_id);

CREATE TRIGGER trg_retencion_inmutable BEFORE UPDATE OR DELETE ON credito.retencion
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();
CREATE TRIGGER trg_pago_inmutable BEFORE UPDATE OR DELETE ON credito.pago
    FOR EACH ROW EXECUTE FUNCTION public.impedir_modificacion();

-- =====================================================================
--  3. CUMPLIMIENTO
-- =====================================================================
CREATE SCHEMA IF NOT EXISTS cumplimiento;
CREATE EXTENSION IF NOT EXISTS btree_gist SCHEMA public;   -- para que las vigencias de un parámetro no se crucen

-- Operación inusual detectada por una regla (RN-28, N10). La revisa el
-- Administrador (en producción, el oficial de cumplimiento).
-- Guarda la transacción que disparó la regla; en el fraccionamiento, las
-- demás operaciones se describen en "detalle".
CREATE TABLE cumplimiento.alerta
(
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    billetera_id   BIGINT       NOT NULL,             -- ID lógico
    transaccion_id BIGINT       NOT NULL,             -- la operación que la disparó
    regla          VARCHAR(25)  NOT NULL,
    detalle        VARCHAR(500) NOT NULL,
    estado         VARCHAR(10)  NOT NULL DEFAULT 'PENDIENTE',
    comentario     VARCHAR(255),
    revisado_por   BIGINT,                            -- usuario ADMINISTRADOR
    fecha          TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_revision TIMESTAMPTZ,
    CONSTRAINT chk_alerta_regla CHECK (regla IN
        ('FRACCIONAMIENTO',            -- 3 o más operaciones en 24 h que juntas superan el tope por operación
         'CERCA_DEL_TOPE',             -- operación de 90 % o más del tope por operación
         'TRANSFERENCIAS_SEGUIDAS')),  -- 5 o más transferencias en 10 minutos
    CONSTRAINT chk_alerta_estado CHECK (estado IN ('PENDIENTE', 'DESCARTADA', 'ESCALADA')),
    CONSTRAINT chk_alerta_revision CHECK (estado = 'PENDIENTE' OR
        (revisado_por IS NOT NULL AND fecha_revision IS NOT NULL AND comentario IS NOT NULL)),
    CONSTRAINT uq_alerta_regla_tx UNIQUE (transaccion_id, regla)   -- la misma regla no se dispara dos veces
);
CREATE INDEX idx_alerta_pendiente ON cumplimiento.alerta (fecha) WHERE estado = 'PENDIENTE';

-- Reclamo del usuario: respuesta en 15 días hábiles (Res. SBS 4036-2022, N7, RN-29).
-- fecha_limite la calcula el dominio contando días hábiles.
CREATE TABLE cumplimiento.reclamo
(
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo          VARCHAR(20)  NOT NULL UNIQUE,     -- p. ej. R-2026-000123, se entrega al cliente
    usuario_id      BIGINT       NOT NULL,
    motivo          VARCHAR(10)  NOT NULL,
    detalle         VARCHAR(500) NOT NULL,
    estado          VARCHAR(10)  NOT NULL DEFAULT 'REGISTRADO',
    fecha_registro  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    fecha_limite    DATE         NOT NULL,
    prorroga        VARCHAR(255),                     -- justificación si se amplía el plazo
    respuesta       VARCHAR(500),
    respondido_por  BIGINT,
    fecha_respuesta TIMESTAMPTZ,
    CONSTRAINT chk_reclamo_motivo CHECK (motivo IN ('OPERACION', 'CREDITO', 'COBRO', 'OTRO')),
    CONSTRAINT chk_reclamo_estado CHECK (estado IN ('REGISTRADO', 'ATENDIDO')),
    CONSTRAINT chk_reclamo_plazo  CHECK (fecha_limite >= fecha_registro::date),
    CONSTRAINT chk_reclamo_respuesta CHECK (estado <> 'ATENDIDO' OR
        (respuesta IS NOT NULL AND respondido_por IS NOT NULL AND fecha_respuesta IS NOT NULL))
);
CREATE INDEX idx_reclamo_usuario ON cumplimiento.reclamo (usuario_id);

-- Parámetros regulatorios y de la política de crédito (RNF-12).
-- Un valor nuevo = un INSERT con su vigencia (script de cambio), sin recompilar.
-- Los valores por nivel usan el prefijo NIVEL_n_.
CREATE TABLE cumplimiento.parametro
(
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    codigo        VARCHAR(40)   NOT NULL,
    valor         NUMERIC(14,4) NOT NULL,
    vigente_desde DATE          NOT NULL,
    vigente_hasta DATE,                               -- NULL = sin fecha de fin
    fuente        VARCHAR(150)  NOT NULL,             -- norma o decisión que lo fija
    CONSTRAINT chk_parametro_codigo   CHECK (codigo ~ '^[A-Z][A-Z0-9_]*$'),
    CONSTRAINT chk_parametro_valor    CHECK (valor >= 0),
    CONSTRAINT chk_parametro_vigencia CHECK (vigente_hasta IS NULL OR vigente_hasta >= vigente_desde),
    -- dos vigencias del mismo parámetro no pueden cruzarse
    CONSTRAINT exc_parametro_vigencia EXCLUDE USING gist (
        codigo WITH =,
        daterange(vigente_desde, vigente_hasta, '[]') WITH &&)
);

-- Ningún registro de cumplimiento se borra (RNF-10).
CREATE OR REPLACE FUNCTION cumplimiento.impedir_borrado() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Los registros de %.% no se borran (RNF-10)', TG_TABLE_SCHEMA, TG_TABLE_NAME;
END $$;
CREATE TRIGGER trg_alerta_sin_borrado BEFORE DELETE ON cumplimiento.alerta
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();
CREATE TRIGGER trg_reclamo_sin_borrado BEFORE DELETE ON cumplimiento.reclamo
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();
CREATE TRIGGER trg_parametro_sin_borrado BEFORE DELETE ON cumplimiento.parametro
    FOR EACH ROW EXECUTE FUNCTION cumplimiento.impedir_borrado();

-- =====================================================================
--  4. PARÁMETROS INICIALES
--  Regulatorios (normas) y de la política de crédito (SRS, RN-08 a RN-29).
--  Para cambiar un valor: cerrar la vigencia anterior (vigente_hasta) e
--  insertar la nueva fila en un script de cambio (ver el encabezado).
--  Verificar fechas y valores regulatorios en El Peruano / BCRP / SBS.
-- =====================================================================
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
-- Regulatorios ---------------------------------------------------------
('UIT',                       5500.0000, '2026-01-01', '2026-12-31', 'UIT 2026'),
('TASA_MAXIMA_TEA',            114.1300, '2026-05-01', '2026-10-31', 'BCRP, Ley 31143 (mayo-octubre 2026)'),
('TASA_MAXIMA_TEA',            114.6800, '2026-11-01', '2027-04-30', 'BCRP, Ley 31143 (noviembre 2026-abril 2027)'),
('TOPE_OPERACION_UIT',           0.6000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-01)'),
('TOPE_SALDO_UIT',               1.9000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-02)'),
('TOPE_RECARGAS_MES_UIT',        1.9000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-03)'),
('TOPE_PAGOS_MES_UIT',           2.8000, '2026-03-01', NULL,         'Res. SBS 00704-2026 (N3, RN-04)'),
('DEUDA_MAX_MICROEMPRESA',   20000.0000, '2026-01-01', NULL,         'Res. SBS 11356-2008 (N8, RN-11)'),
('RECLAMO_DIAS_HABILES',        15.0000, '2026-01-01', NULL,         'Res. SBS 4036-2022 (N7, RN-29)'),
-- PENDIENTE: TASA_MORATORIA_MAX. Circular 0008-2021-BCRP: la misma que entre
-- personas ajenas al sistema financiero (15 % de su tasa compensatoria máxima).
-- Tomar el valor de la publicación del BCRP e insertarlo con un script de cambio.

-- Política de crédito: elegibilidad y score -----------------------------
('USO_MIN_DIAS',                30.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('USO_MIN_SEMANAS_COBRO',        3.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('USO_MIN_COBROS',              20.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-08)'),
('SCORE_APTO',                 650.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_AJUSTE',               500.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('PORC_AJUSTE',                 60.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('PORC_CAPACIDAD_PAGO',         30.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-12, N9)'),
('CUOTA_MINIMA',                20.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-17)'),
('CUOTAS_MIN',                   4.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
-- Escalera de niveles (RN-14) --------------------------------------------
('NIVEL_1_PORC_CAPACIDAD',      25.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_2_PORC_CAPACIDAD',      50.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_3_PORC_CAPACIDAD',      75.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_4_PORC_CAPACIDAD',     100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-13)'),
('NIVEL_1_MAX_CUOTAS',           8.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_2_MAX_CUOTAS',          12.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_3_MAX_CUOTAS',          16.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_4_MAX_CUOTAS',          24.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-14)'),
('NIVEL_1_TEA',                 95.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_2_TEA',                 90.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_3_TEA',                 80.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_4_TEA',                 70.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-16: la menor con la tasa máxima)'),
('NIVEL_1_CREDITOS_PARA_SUBIR',  1.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('NIVEL_2_CREDITOS_PARA_SUBIR',  1.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('NIVEL_3_CREDITOS_PARA_SUBIR',  2.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_MAX_PARA_SUBIR',   8.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_BAJA_NIVEL',       9.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
('DIAS_ATRASO_BLOQUEO',         31.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-26)'),
-- Oferta, retención y aval -----------------------------------------------
('VIGENCIA_OFERTA_DIAS',         7.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-19)'),
('RETENCION_MIN',                5.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('RETENCION_MAX',               15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('RETENCION_DEFECTO',           10.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-22)'),
('NIVEL_MAX_CON_AVAL',           2.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('MAX_AVALES_SOLICITUD',         3.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('HORAS_RESPUESTA_AVAL',        48.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-21)'),
('DIAS_AVISO_AVAL',              9.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-25)'),
('DIAS_ACTIVACION_AVAL',        15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-25)'),
-- Alertas (RN-28) y seguridad --------------------------------------------
('ALERTA_FRACC_HORAS',          24.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_FRACC_OPERACIONES',     3.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_PORC_TOPE',            90.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_TRANSF_CANTIDAD',       5.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('ALERTA_TRANSF_MINUTOS',       10.0000, '2026-11-01', NULL, 'Reglas de alerta Kapikua (RN-28)'),
('SESION_MIN_INACTIVIDAD',      15.0000, '2026-11-01', NULL, 'Seguridad Kapikua (RNF-03)'),
('CODIGO_MIN_VIGENCIA',          5.0000, '2026-11-01', NULL, 'Seguridad Kapikua (RNF-04)');

-- #####################################################################
-- Cambio 002: parámetros del score  (cambios/002_parametros_score.sql)
-- #####################################################################
-- =====================================================================
--  KAPIKUA – Cambio 002: parámetros del score (RN-12, RN-15)
--  Evaluación Crediticia lee de cumplimiento.parametro los pesos y las referencias
--  del score, y las semanas que se promedian para la capacidad de pago.
--  Los valores son los de la política de crédito del SRS v1.4 (RN-15) y coinciden con
--  la copia de Documentation/kapikua_db_v6_postgresql.sql.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/cambios/002_parametros_score.sql
--
--  Se aplica UNA sola vez por base (pruebas en Railway y producción).
-- =====================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM cumplimiento.parametro WHERE codigo = 'SCORE_PESO_REGULARIDAD') THEN
        RAISE EXCEPTION 'El cambio 002 ya fue aplicado: existen los parámetros SCORE_*';
    END IF;
END $$;

-- Score (RN-15): suma de 6 factores; cada uno da un puntaje de 0 a 100 por su peso.
-- Los pesos suman 1000 (el máximo del score).
INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
('PERIODO_COBROS_SEMANAS',      12.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-12): semanas completas para promediar los cobros'),
('SCORE_PESO_REGULARIDAD',     250.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): semanas con cobros / semanas del periodo'),
('SCORE_PESO_HOLGURA',         200.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): 1 - cuota pedida / cuota máxima'),
('SCORE_PESO_HISTORIAL',       200.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): historial de pagos en Kapikua'),
('SCORE_PESO_PAGADORES',       150.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): pagadores distintos en el periodo'),
('SCORE_PESO_ANTIGUEDAD',      100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): días desde la apertura'),
('SCORE_PESO_CLASIFICACION',   100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): clasificación SBS'),
('SCORE_REF_PAGADORES',         15.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): pagadores que dan puntaje 100'),
('SCORE_REF_ANTIGUEDAD_DIAS',  180.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): días que dan puntaje 100'),
('SCORE_HISTORIAL_NUEVO',       50.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): puntaje sin créditos previos'),
('SCORE_HISTORIAL_MENOS_POR_DIA', 5.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15): puntos menos por día del mayor atraso'),
('SCORE_SBS_NORMAL',           100.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_SBS_SIN_HISTORIAL',     70.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)'),
('SCORE_SBS_CPP',               40.0000, '2026-11-01', NULL, 'Política de crédito Kapikua (RN-15)');

-- #####################################################################
-- Cambio 003: tasa moratoria máxima  (cambios/003_tasa_moratoria.sql)
-- #####################################################################
-- =====================================================================
--  KAPIKUA – Cambio 003: tasa moratoria máxima (N5, RN-24)
--  El script v6 la dejó como PENDIENTE. Circular 0008-2021-BCRP: la tasa moratoria máxima es el 15 % de
--  la tasa máxima de interés convencional compensatorio, con la misma vigencia que esta.
--  Valores iguales a los de Documentation/kapikua_db_v6_postgresql.sql.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/cambios/003_tasa_moratoria.sql
--
--  Se aplica UNA sola vez por base (pruebas en Railway y producción). Cada semestre, al publicarse una
--  nueva tasa máxima del BCRP, se agrega su moratoria con un script de cambio nuevo.
-- =====================================================================

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM cumplimiento.parametro WHERE codigo = 'TASA_MORATORIA_MAX') THEN
        RAISE EXCEPTION 'El cambio 003 ya fue aplicado: existe TASA_MORATORIA_MAX';
    END IF;
END $$;

INSERT INTO cumplimiento.parametro (codigo, valor, vigente_desde, vigente_hasta, fuente) VALUES
('TASA_MORATORIA_MAX', 17.1195, '2026-05-01', '2026-10-31', 'Circular 0008-2021-BCRP: 15 % de 114,13 %'),
('TASA_MORATORIA_MAX', 17.2020, '2026-11-01', '2027-04-30', 'Circular 0008-2021-BCRP: 15 % de 114,68 %');

COMMIT;
