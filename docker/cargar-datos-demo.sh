#!/bin/bash
# Carga los datos de demostración (administrador + 31 clientes, billeteras, movimientos, historiales,
# alertas y reclamos) en las bases de Docker. Se ejecuta UNA vez, con los contenedores ya levantados:
#
#   docker compose up -d --build
#   ./docker/cargar-datos-demo.sh
#
# La clave del Administrador (y de todos los clientes de demostración) se pide por pantalla: no se
# escribe en ningún archivo ni en el historial. Los scripts de database/demo están pensados para una sola
# base con todos los esquemas; por eso se arma una base temporal, se cargan allí y se copia cada esquema
# a la base de su servicio. La base temporal se borra al terminar.
#
# Variables opcionales:
#   KAPIKUA_PG_CONTENEDOR  nombre del contenedor de Postgres (por defecto, el servicio "postgres" del compose)
set -euo pipefail

RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
cd "$RAIZ"
TEMPORAL="kapikua_carga"

CONTENEDOR="${KAPIKUA_PG_CONTENEDOR:-$(docker compose ps -q postgres 2>/dev/null || true)}"
if [ -z "$CONTENEDOR" ] || [ "$(docker inspect -f '{{.State.Running}}' "$CONTENEDOR" 2>/dev/null)" != "true" ]; then
  echo "No encuentro el contenedor de Postgres en marcha. Ejecute antes: docker compose up -d --build" >&2
  exit 1
fi

# psql como superusuario dentro del contenedor. psql_en recibe el SQL por la entrada estándar;
# consulta ejecuta una sola orden con -c y no toca la entrada estándar (así no se traga la clave).
psql_en() { docker exec -i "$CONTENEDOR" psql -U postgres -v ON_ERROR_STOP=1 -q -X "$@"; }
consulta() { docker exec "$CONTENEDOR" psql -U postgres -v ON_ERROR_STOP=1 -q -X "$@"; }

limpiar() { consulta -d postgres -c "DROP DATABASE IF EXISTS $TEMPORAL" >/dev/null 2>&1 || true; }
trap limpiar EXIT

# 1. No pisar datos: se carga solo en bases vacías.
existentes="$(consulta -d kapikua_identidad -tA -c "SELECT count(*) FROM identidad.usuario")"
if [ "$existentes" != "0" ]; then
  echo "kapikua_identidad ya tiene $existentes usuarios: no se carga nada para no pisar datos." >&2
  echo "Para empezar de cero, borre el volumen:  docker compose down -v" >&2
  exit 1
fi
for ctx in billetera evaluacion credito cumplimiento; do
  n="$(consulta -d kapikua_$ctx -tA -c "SELECT count(*) FROM pg_tables WHERE schemaname = '$ctx' AND tablename <> 'parametro'")"
  [ "$n" -gt 0 ] || { echo "kapikua_$ctx no tiene su esquema: ¿arrancaron los servicios al menos una vez?" >&2; exit 1; }
done

# 2. La clave, por pantalla.
read -r -s -p "Clave para el Administrador y los clientes de demostración (mínimo 8 caracteres): " CLAVE; echo
read -r -s -p "Repita la clave: " CLAVE2; echo
[ "$CLAVE" = "$CLAVE2" ] || { echo "Las claves no coinciden." >&2; exit 1; }
[ "${#CLAVE}" -ge 8 ] || { echo "La clave debe tener al menos 8 caracteres." >&2; exit 1; }

# 3. Base temporal con todos los esquemas actuales.
echo "1/4 Preparando una base temporal con los esquemas..."
limpiar
consulta -d postgres -c "CREATE DATABASE $TEMPORAL" >/dev/null
consulta -d $TEMPORAL -c "CREATE EXTENSION IF NOT EXISTS pgcrypto" >/dev/null
for f in comun/evento_procesado identidad/V1__base identidad/V2__consentimiento_asistente \
         billetera/V1__base billetera/V2__retencion_activa evaluacion/V1__base \
         credito/V1__base credito/V2__estados_desembolso cumplimiento/V1__base; do
  psql_en -d $TEMPORAL < "database/$f.sql" >/dev/null
done
# Las alertas de los datos de ejemplo no traen referencia; el esquema actual la exige (TX-<operación>).
psql_en -d $TEMPORAL >/dev/null <<'SQL'
CREATE FUNCTION public.referencia_de_alerta() RETURNS trigger LANGUAGE plpgsql AS
$$ BEGIN NEW.referencia := COALESCE(NEW.referencia, 'TX-' || NEW.transaccion_id); RETURN NEW; END $$;
CREATE TRIGGER trg_referencia_de_alerta BEFORE INSERT ON cumplimiento.alerta
    FOR EACH ROW EXECUTE FUNCTION public.referencia_de_alerta();
SQL

# 4. Administrador con la clave pedida (BCrypt) y datos de ejemplo.
echo "2/4 Creando el Administrador y cargando los datos de ejemplo..."
CLAVE="$CLAVE" docker exec -i -e CLAVE "$CONTENEDOR" psql -U postgres -d $TEMPORAL -v ON_ERROR_STOP=1 -q -X >/dev/null <<'SQL'
\getenv clave CLAVE
INSERT INTO identidad.usuario (dni, correo, password_hash, nombres, apellidos, fecha_nacimiento,
                               rol, identidad_validada, fecha_validacion)
VALUES ('00000001', 'admin@kapikua.pe', crypt(:'clave', gen_salt('bf', 10)),
        'Administrador', 'Kapikua', DATE '1980-01-01', 'ADMINISTRADOR', TRUE, now());
SQL
unset CLAVE CLAVE2
# cargar_registros.sql vacía las tablas con TRUNCATE ... RESTART IDENTITY; con las claves foráneas de
# billetera -> transaccion hace falta CASCADE (la base temporal solo tiene el Administrador).
sed 's/^RESTART IDENTITY;/RESTART IDENTITY CASCADE;/' database/demo/cargar_registros.sql | psql_en -d $TEMPORAL >/dev/null
for f in agregar_equipo aval_nivel4 agregar_clientes_niveles; do
  psql_en -d $TEMPORAL < "database/demo/$f.sql" >/dev/null
done

# 5. Copiar cada esquema a la base de su servicio.
echo "3/4 Copiando los datos a las bases de cada servicio..."
copiar() { # esquema base [opciones de pg_dump]
  local esquema="$1" base="$2"; shift 2
  docker exec "$CONTENEDOR" sh -c "pg_dump -U postgres -d $TEMPORAL --data-only -n $esquema $* | psql -U postgres -d $base -v ON_ERROR_STOP=1 -q -X" >/dev/null
}
copiar identidad kapikua_identidad
copiar billetera kapikua_billetera
copiar evaluacion kapikua_evaluacion
copiar credito kapikua_credito
copiar cumplimiento kapikua_cumplimiento "-T cumplimiento.parametro"

# 6. Resumen.
echo "4/4 Listo. Datos cargados:"
docker exec "$CONTENEDOR" psql -U postgres -d kapikua_identidad -tA -F ' ' -c \
  "SELECT rol, count(*) FROM identidad.usuario GROUP BY rol ORDER BY rol" | sed 's/^/   usuarios /'
docker exec "$CONTENEDOR" psql -U postgres -d kapikua_billetera -tA -c \
  "SELECT 'billeteras ' || count(*) FROM billetera.billetera UNION ALL SELECT 'movimientos ' || count(*) FROM billetera.movimiento" | sed 's/^/   /'
echo "Ingrese con admin@kapikua.pe o con cualquier cliente de database/demo/CLIENTES.txt (por ejemplo lucia.condori@gmail.com)."
