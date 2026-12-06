# Bounded context Evaluacion — flujo de inicio a fin y relación con otros contextos

## Mapa de contextos

![Mapa de contextos de Evaluacion](./evaluacion-mapa-contextos.png)

Muestra con quién habla Evaluacion y qué intercambia:

- **Proveedores (arriba):** Identidad (consentimiento, DNI), Billetera (resumen de cobros), Cumplimiento (parámetros de la política) y la Central de Riesgos SBS (hoy simulada). Evaluacion los consume por sus puertos de salida; cada adaptador traduce el modelo ajeno al propio (capa anticorrupción).
- **Credito (abajo):** es el cliente principal. Llama de forma síncrona a `evaluar`, `evaluarAval`, `nivel` y `porId`, y a su vez publica los eventos de préstamo que alimentan el historial.
- **EvaluacionEmitida:** se publica al guardar una evaluación, pero hoy ningún contexto lo escucha.

**Por qué este tipo de diagrama:** un mapa de contextos (DDD) responde "¿con quién se relaciona?" sin entrar en el orden de las llamadas. Va de arriba abajo: proveedores arriba, Evaluacion al centro, consumidores abajo.

## Diagrama de secuencia: de inicio a fin

![Secuencia de Evaluacion](./evaluacion-secuencia.png)

Tiene tres tramos:

- **A. Evaluar la solicitud (inicio):** Credito llama a `evaluar`. Evaluacion revisa el consentimiento y los datos en Identidad, lee los parámetros de Cumplimiento, el historial propio y los cobros de Billetera, verifica la elegibilidad, consulta la Central SBS y ejecuta `PoliticaCredito`. Guarda la evaluación y publica el evento en una sola transacción, y devuelve `ResultadoEvaluacion`.
- **B. Credito continúa (fin de Evaluacion):** si es NO_APTO, Credito responde con el motivo. Si es apta, crea la oferta, pide `evaluarAval` cuando hace falta y vuelve a leer la evaluación con `porId`.
- **C. Ciclo de vuelta:** los eventos `PrestamoDesembolsado`, `AtrasoDetectado` y `PrestamoPagado` actualizan el `HistorialCrediticio` dentro de la transacción de Credito. El nuevo nivel cambia las condiciones de la próxima evaluación.

**Por qué este tipo de diagrama:** un diagrama de secuencia PlantUML muestra el orden de las llamadas, los puntos donde se corta con error (EV-xx) y los límites de la transacción. Los participantes se agrupan por contexto con colores (Credito, Evaluacion, proveedores) para que se vea en qué momento se cruza cada frontera.

## Supuestos y simplificaciones

- "Evaluacion application" agrupa `EvaluarSolicitudService`, `ConsultarEvaluacionService` y `ActualizarHistorialService`.
- "Dominio" agrupa `PoliticaCredito` y `HistorialCrediticio`. "BD evaluacion" agrupa los dos adaptadores de persistencia.
- En el tramo C, la lectura de parámetros y del historial solo se dibuja la primera vez; se repite en cada evento.

## Archivos

- `evaluacion-mapa-contextos.puml` / `.png` / `.svg`
- `evaluacion-secuencia.puml` / `.png` / `.svg`
