# GP Rutas: aplicación de distribución (Android)

GP Rutas reemplaza la interfaz operativa de GPSCamiones. Conserva el mismo `applicationId`
(`com.grupopecuario.gpscamiones`) y los datos locales, y sigue enviando las posiciones GPS a
la web igual que antes.

## Instalación y actualización en los celulares

Requisitos en la PC: Android Studio (aporta Java y `adb`) y el celular con **Depuración USB**
activada y autorizada para esta PC.

```powershell
.\compilar.ps1            # compila el APK de desarrollo
.\compilar.ps1 -Pruebas   # ejecuta las pruebas unitarias y luego compila
.\actualizar.ps1          # compila, instala con "adb install -r" y abre la app
.\actualizar.ps1 -Serial R9HT10EWBCZ -SinCompilar   # elegir celular, sin recompilar
.\logs.ps1                # registros en vivo (GPS, paradas, alertas, envío)
```

- `actualizar.ps1` **nunca desinstala**. Si el celular tiene una app firmada con otra clave,
  se detiene y lo avisa, sin borrar nada.
- Con varios celulares conectados, muestra una lista para elegir, o se usa `-Serial`.
- Probado en el emulador: se actualizó desde la versión anterior (`e69557e`, SQLite v3) a esta
  (SQLite v4). Se conservaron las posiciones, la sesión y la asignación, y el seguimiento GPS
  se reanudó solo.

## Navegación

| Módulo | Contenido |
|---|---|
| Inicio | Placa, fecha, conexión, despacho del día, clientes, atendidos, pendientes, carga inicial y pendiente, % de avance, próximo destino y "Ver cliente". Estados: cargando, sin vehículo, sin despacho, sin internet, envío detenido. |
| Mi ruta | Destinos en orden, con cliente, dirección, pedidos, guías, peso y estado. |
| Detalle de cliente | Google Maps y Waze (coordenadas o, si no hay, dirección), documentos con productos, "Registrar llegada" y "Registrar entrega". |
| Mapa | Ubicación actual del vehículo y destinos. **No dibuja el recorrido ni muestra geocercas o radios.** |
| Alertas | Paradas de 10 minutos: pendientes, respondidas e historial. |
| Perfil | Cuenta, vehículo, conexión, pendientes de envío, aviso de seguimiento corporativo y acceso a Sistemas. |

La **sección técnica (Sistemas)** contiene las pantallas anteriores: diagnóstico GPS, historial
SQLite, servidor y asignación manual. Solo entran supervisores o administradores. Se llega
desde Perfil → "Sección técnica (Sistemas)".

## Paradas y alerta de 10 minutos

Motor: `operacion/StopDetectionEngine.kt`. Se apoya en el `DetectorParadas` que ya existía.

| Parámetro | Valor | Dónde |
|---|---|---|
| Velocidad máxima para "detenido" | 1.5 m/s | `UmbralesParada.velocidadDetenidoMps` |
| Radio de quietud | 40 m (salida a 60 m) | `radioParadaMetros`, `radioSalidaMetros` |
| Tiempo para declarar parada | 60 s | `minimoParadaSegundos` |
| Precisión mínima aceptada | 50 m | `UmbralesParada.precisionMaximaMetros` |
| Alerta | 600 s detenido **con señal continua** | `ParametrosAlertaParada.alertaSegundos` |
| Hueco máximo de señal | 120 s (si es mayor, se reinicia la cuenta) | `ParametrosAlertaParada.maximoHuecoSegundos` |

Reglas:

- Perder la señal GPS no cuenta como estar detenido.
- Las lecturas imprecisas o fuera de orden se ignoran.
- Las oscilaciones del GPS dentro del radio no crean paradas duplicadas.
- Cada parada tiene un `stopId` (UUID) y genera **una sola** alerta.
- El estado se guarda en `gps_operacion_estado.xml` y sobrevive a un reinicio de la app o del
  celular.
- Eventos locales: `STOP_STARTED`, `STOP_ALERT_CREATED`, `STOP_REASON_SUBMITTED`,
  `STOP_ALERT_DISMISSED`, `STOP_ENDED`.

La alerta se muestra como notificación de prioridad alta y abre la pantalla de respuesta con el
mensaje exacto. Las opciones son Tráfico vehicular, Falla mecánica y Otro motivo (con
descripción obligatoria), sin ninguna preseleccionada. "Cerrar sin responder" la deja pendiente
en Alertas. Si la parada termina sin respuesta, queda como "Sin respuesta" en el historial.

## Llegada, entrega y evidencias

- **Llegada:** guarda un UUID, despacho, destino, cliente, vehículo, dispositivo, hora de
  registro y la posición GPS. La posición se usa solo si es reciente (≤ 120 s), precisa
  (≤ 50 m) y no simulada. Si no lo es, se guarda `locationStatus = NO_RECENT_POSITION` (o
  `NO_POSITION`) y la última posición conocida va aparte en `lastKnown`, con su antigüedad. Así
  nunca se presenta una posición vieja como actual. El trabajador solo ve "Llegada registrada".
- **Entrega:** resultado (completa, parcial, rechazada, no realizada), receptor, observaciones,
  fotos de productos y guía firmada, y firma manuscrita.
  - Completa y parcial exigen receptor y firma.
  - Parcial, rechazada y no realizada exigen observación.
- **Evidencias:** se guardan en el almacenamiento privado de la app (`files/evidencias/`) con
  SHA-256, tamaño, tipo y fecha. Ninguna se borra hasta que el servidor confirme su recepción.

## Datos locales (SQLite `gps_camiones.db`, versión 4)

La migración 3 → 4 solo **agrega** tablas: `gp_paradas`, `gp_cola_eventos`, `gp_entregas` y
`gp_evidencias`. No modifica ni borra las tablas `ubicaciones` y `eventos`.

Las posiciones antiguas sin camión asignado (`provider_unit_id` o `placa` vacíos) ya **no se
envían** a nombre del camión actual. Quedan guardadas y se cuentan en el diagnóstico.

## Qué es real, qué es de prueba y qué depende de la web

| Función | Estado |
|---|---|
| GPS, envío de posiciones, eventos STOP_START/STOP_END y geocercas | Real. Funciona con la web actual. |
| Vehículo y ruta asignados (`/api/mobile/device/config`) | Real. Cada parada de la ruta web se muestra como un destino. |
| Pedidos, guías, productos, pesos y direcciones de clientes | **Depende de la web.** El endpoint de despacho aún no existe; hoy se muestra "La web aún no envía pedidos ni guías". |
| Entregas | Se guardan en SQLite con la ubicación disponible y se reintentan cuando vuelve la conexión. Se marcan confirmadas cuando la web devuelve su identificador. |
| Motivos, llegada, eventos de operación y archivos de evidencia | Se conservan en el celular mientras los endpoints correspondientes sigan pendientes (ver `API_GP_RUTAS.md`). |
| Datos de demostración (5 clientes ficticios) | Solo en la versión debug y solo si Sistemas los activa en Perfil. La versión release no los incluye. |
| Inicio con Google (Credential Manager + JWT) | **Implementado en la app, falta configurarlo.** Necesita el ID de cliente de Google y el endpoint `POST /api/mobile/auth/google` en la web (ver abajo). Sin ellos, la app lo explica y se ingresa con el usuario del ERP. |
| Usuarios de demostración `admin`/`supervisor` | Solo en debug. Rechazados en release. |

## Inicio de sesión

Pantalla `LoginActivity` (Compose):

- **Usuario del ERP:** funciona hoy contra `/api/mobile/auth/login`.
- **Continuar con Google:** usa Credential Manager.
  - La app obtiene un idToken de Google y lo envía a `POST /api/mobile/auth/google`.
  - La web valida el idToken y comprueba que el correo esté autorizado. Si lo está, devuelve su propio JWT, igual que el login del ERP.
  - El idToken no se guarda.
  - La sesión (JWT) se guarda cifrada con EncryptedSharedPreferences.
- **Botón de Google:** en release solo aparece si está configurado el ID de cliente; en debug aparece siempre y explica si falta.
- **Credenciales de demostración** (`admin`/`supervisor`): solo existen en la versión debug.

Para activar Google:

1. En Google Cloud Console, crear un **ID de cliente OAuth de tipo "Aplicación web"**. Su ID es el que usa la app.
2. Crear un **ID de cliente OAuth de tipo "Android"** con:
   - paquete `com.grupopecuario.gpscamiones`;
   - SHA-1 de la firma de desarrollo de esta PC: `44:16:12:49:38:DF:22:11:B6:9A:2D:57:40:0C:A5:8F:41:04:C4:C7`.

   Para la versión release, registrar también el SHA-1 de la clave de publicación.
3. En `local.properties`, que no se sube a git, agregar
   `GOOGLE_WEB_CLIENT_ID=xxxxx.apps.googleusercontent.com` y recompilar.
4. En la web, implementar `POST /api/mobile/auth/google` (contrato en `API_GP_RUTAS.md`), validando el
   idToken contra el mismo ID de cliente web.

Vista previa del diseño en un celular que ya tiene sesión, solo en debug y sin cerrar la sesión:

```powershell
adb shell am start -f 0x10008000 -n com.grupopecuario.gpscamiones/.LoginActivity --ez vista_previa true
```

## Pruebas

`.\compilar.ps1 -Pruebas`: 45 pruebas unitarias, 0 fallas.

- `StopDetectionEngineTest` (10): reloj simulado, alerta a los 600 s, una sola alerta, el
  hueco GPS no cuenta, oscilación, recuperación tras reinicio.
- `CalculoDespachoTest` (6): avance, carga pendiente, próximo destino, conversión de la ruta web.

- `LimitesServidorTest` (2): las paradas de más de 7 días no bloquean el envío.
- Pruebas anteriores: detector de paradas, sincronización y sesión.

Pendiente de probar en un celular físico: pantalla bloqueada durante 10+ minutos, uso
simultáneo de Google Maps, cámara real y ahorro de batería del fabricante.
