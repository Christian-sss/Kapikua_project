# Cómo ejecutar Kapikua (desarrollo)

## Con Docker (recomendado)

```bash
docker compose up -d --build
```

Se entra por el gateway: <http://localhost:8080>. Postgres queda publicado en el puerto **5433** del equipo y RabbitMQ en el 5672 (consola en el 15672).

### Si el volumen de Postgres ya existía

Los scripts de `docker/postgres/init` solo corren con un volumen nuevo. Para dejar al día una base existente (usuario y base del asistente, esquema V1–V3 e identidad V2) ejecuta, desde la raíz:

```bash
./docker/actualizar-base-existente.sh
docker compose up -d --build
```

El script es idempotente: solo aplica lo que falta y no borra datos. Alternativa que borra todo: `docker compose down -v`.

## Desde IntelliJ

Cada servicio tiene su configuración en `.run/` con las variables de desarrollo ya puestas (tokens, secreto JWT y base de datos en `127.0.0.1:5433`). Antes de ejecutar un servicio, detén su contenedor para no chocar el puerto:

```bash
docker compose stop credito-service
```

Los servicios fallan al arrancar si falta `KAPIKUA_TOKEN_INTERNO` (las rutas `/internal/**` nunca quedan abiertas por olvido). El asistente no recibe ese token: solo el de solo lectura (`KAPIKUA_TOKEN_ASISTENTE`) y el de borradores (`KAPIKUA_TOKEN_BORRADORES`). La clase `KapikuaApiApplication` ya no existe; si IntelliJ conserva una configuración con ese nombre, bórrala.

## Asistente (ADR-22)

| Variable | Para qué | Por defecto |
|---|---|---|
| `KAPIKUA_IA_PROVEEDOR` | `simulado` (sin red), `ollama` u `openai` (formato de chat de OpenAI: GitHub Models, Groq, OpenAI...) | `simulado` |
| `KAPIKUA_IA_URL` | Ollama: `http://host.docker.internal:11434` o `https://ollama.com`. OpenAI: la base antes de `/chat/completions` | local |
| `KAPIKUA_IA_MODELO` | Modelo a usar | `llama3.1` |
| `KAPIKUA_IA_API_KEY` | Clave o token del proveedor (obligatoria con `openai`). **Solo por entorno**: nunca en un archivo ni en el repositorio | vacía |
| `KAPIKUA_IA_LLAMADAS_MENSUALES` | Tope mensual de llamadas al proveedor (control de costos) | 20000 |

Ejemplo con Ollama en la nube, sin dejar la clave en el historial:

```bash
read -s KAPIKUA_IA_API_KEY && export KAPIKUA_IA_API_KEY
export KAPIKUA_IA_PROVEEDOR=ollama KAPIKUA_IA_URL=https://ollama.com KAPIKUA_IA_MODELO=<modelo>
docker compose up -d --build
```

Ejemplo con **GitHub Models** (usa un token de GitHub con permiso `models`):

```bash
read -s KAPIKUA_IA_API_KEY && export KAPIKUA_IA_API_KEY
export KAPIKUA_IA_PROVEEDOR=openai KAPIKUA_IA_URL=https://models.github.ai/inference KAPIKUA_IA_MODELO=openai/gpt-4.1-mini
docker compose up -d --build asistente-service
```

Con **Groq**: `KAPIKUA_IA_URL=https://api.groq.com/openai/v1` y el modelo que muestre su consola.

- Si el proveedor falla o se agota el tope mensual, el cliente recibe un aviso y sigue desde las pantallas de Kapikua. Tras 5 fallas seguidas el circuito deja de llamar al proveedor 30 s.
- Las métricas (solo números) salen en el registro cada 10 minutos: `docker compose logs asistente-service | grep asistente.metricas`.
- Motivo de una falla del modelo: `docker compose logs asistente-service | grep asistente.ia`.
- Las frases de referencia para medir el acierto de la IA están en `asistente-service/src/test/resources/frases-de-referencia.csv`.

## Pruebas

```bash
RABBITMQ_PORT=5999 KAPIKUA_DB_PRUEBAS=jdbc:postgresql://localhost:5432/<base_temporal> KAPIKUA_DB_USUARIO=$(whoami) ./mvnw -o verify
```
