#!/bin/bash
# Crea una base y un usuario por servicio (solo desarrollo) y kapikua_monolito (temporal, hasta la fase 8).
set -e
for ctx in identidad billetera evaluacion credito cumplimiento monolito; do
  psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<SQL
CREATE USER kapikua_${ctx} WITH PASSWORD 'kapikua_${ctx}';
CREATE DATABASE kapikua_${ctx} OWNER kapikua_${ctx};
SQL
done
