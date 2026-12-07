-- =====================================================================
--  KAPIKUA – identidad-service · base kapikua_identidad · script base (V1)
--
--  Esquema "identidad" completo (usuario, consentimiento) en su estado actual: el que
--  traía kapikua_db_v6_postgresql.sql. Ningún cambio posterior (002 a 009) lo tocó.
--  La API no crea tablas: spring.jpa.hibernate.ddl-auto=validate.
--
--    psql "$DATABASE_URL" -v ON_ERROR_STOP=1 -f database/identidad/V1__base.sql
--
--  Se aplica UNA sola vez en una base vacía. (La tabla evento_procesado de los
--  consumidores va aparte: database/comun/evento_procesado.sql.)
--  El Administrador no se siembra aquí: se crea con un INSERT manual (rol ADMINISTRADOR).
-- =====================================================================

BEGIN;

CREATE SCHEMA IF NOT EXISTS identidad;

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

COMMIT;
