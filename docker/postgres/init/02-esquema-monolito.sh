#!/bin/bash
# Aplica a kapikua_monolito el script base (v6 + cambios 002 y 003) y los cambios 007, 008 y 009,
# como usuario kapikua_monolito para que sea dueño de las tablas.
set -e
export PGPASSWORD=kapikua_monolito
for f in /docker-entrypoint-initdb.d/sql/*.sql; do
  echo "Aplicando $f"
  psql -v ON_ERROR_STOP=1 -h localhost --username kapikua_monolito --dbname kapikua_monolito -f "$f"
done
