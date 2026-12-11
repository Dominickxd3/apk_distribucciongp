# Contratos API propuestos para GP Rutas

Los endpoints de operaciones, evidencia y latido siguen propuestos. Las entregas
se guardan en SQLite y se reintentan contra `/deliveries/batch` hasta que el servidor
confirma sus identificadores. Esa ruta debe estar desplegada en la web.

Convenciones:

- Base: `https://<servidor>/api/mobile`.
- Autenticación: `Authorization: Bearer <JWT emitido por la web>`.
- Fechas en milisegundos epoch (UTC). Coordenadas en WGS84. Pesos en kg.
- **Idempotencia:** cada registro lleva un `id` UUID generado en el celular. El servidor
  responde `processedIds` con los ids aceptados, incluidos los que ya tenía. La app reintenta
  hasta recibir confirmación y solo entonces marca `CONFIRMADO`.
- Cada registro incluye `providerUnitId`, `plate` y `deviceId`, tomados del momento en que se
  generó, no del camión actual.

## Existentes (sin cambios)

| Método | Ruta | Uso |
|---|---|---|
| POST | `/auth/login` | Usuario y clave del ERP → `{ token, expiresAt, user }` |
| GET | `/device/config` | Vehículo, ruta del día con paradas y geocercas |
| POST | `/positions/batch` | Posiciones GPS → `{ processedIds }` |
| POST | `/events/batch` | Solo `STOP_START`, `STOP_END`, `GEOFENCE_ENTER`, `GEOFENCE_EXIT` |

## 1. Inicio con Google

`POST /auth/google`

```json
{ "idToken": "<token de Google Credential Manager>", "deviceId": "a1b2c3" }
```

La web valida el `idToken` con Google y comprueba que el correo pertenezca a un usuario
**autorizado** en su propia tabla. Iniciar sesión con Google no basta para tener acceso. La
respuesta es la misma que la de `/auth/login`. Si el correo no está autorizado, responde
`403 { "message": "Cuenta no autorizada" }`.

## 2. Despacho del día

`GET /dispatch/current`

```json
{
  "dispatchId": "DES-2026-12-11-125",
  "date": "2026-12-11",
  "plate": "BLH-779",
  "destinations": [{
    "id": "DST-1", "order": 1,
    "clientId": "C001", "clientName": "BODEGA ...", "address": "Av. ...",
    "latitude": -11.98, "longitude": -77.06,
    "orders": [{ "id": "P1", "number": "000123", "weightKg": 120.5,
      "products": [{ "code": "POL-01", "description": "Pollo entero", "quantity": 20, "unit": "kg", "weightKg": 120.5 }] }],
    "guides": [{ "number": "T001-000123", "weightKg": 120.5, "orderId": "P1" }]
  }]
}
```

Respuestas: `204` si no hay despacho hoy, `409` si el dispositivo no tiene vehículo asignado.
Un destino puede tener varios pedidos y varias guías. **No** se envían geocercas ni radios a
esta pantalla.

## 3. Eventos operativos

`POST /operations/events/batch`

```json
{ "events": [{
  "id": "uuid", "type": "ARRIVAL_REGISTERED", "timestamp": 1796965499615,
  "dispatchId": "...", "destinationId": "...", "clientId": "...", "stopId": null,
  "providerUnitId": 1084, "plate": "BLH-779", "deviceId": "a1b2c3",
  "latitude": -12.05, "longitude": -77.05, "accuracyMeters": 5, "gpsTimestamp": 1796965495000,
  "data": { "locationStatus": "RECENT" }
}] }
```

Tipos: `STOP_STARTED`, `STOP_ALERT_CREATED`, `STOP_REASON_SUBMITTED`, `STOP_ALERT_DISMISSED`,
`STOP_ENDED`, `NAVIGATION_REQUESTED`, `ARRIVAL_REGISTERED`, `PHOTO_CAPTURED`,
`SIGNATURE_CAPTURED`, `DELIVERY_CONFIRMED`.

- `data.locationStatus` puede ser `RECENT`, `NO_RECENT_POSITION` o `NO_POSITION`. Si no es
  `RECENT`, `latitude` y `longitude` son nulos y `data.lastKnown` trae la última posición con
  `ageSeconds`.
- `STOP_REASON_SUBMITTED`: `data.reason` es `TRAFICO_VEHICULAR`, `FALLA_MECANICA` u `OTRO`;
  `data.notes` es obligatorio si es `OTRO`.
- `STOP_ENDED`: `data.durationSeconds`.

La validación geográfica (si la llegada ocurrió dentro de la geocerca del cliente) la hace la
**web**. El resultado no se devuelve al trabajador.

Respuesta: `{ "processedIds": ["uuid", ...] }`.

## 4. Entregas

`POST /deliveries/batch`

```json
{ "deliveries": [{
  "id": "uuid", "dispatchId": "...", "destinationId": "...", "clientId": "...",
  "result": "COMPLETA | PARCIAL | RECHAZADA | NO_REALIZADA",
  "receiverName": "Juan Pérez", "notes": "...",
  "confirmedTimestamp": 1796965600000,
  "latitude": -12.05, "longitude": -77.05, "accuracyMeters": 5, "gpsTimestamp": 1796965598000,
  "locationStatus": "RECENT",
  "lastKnown": { "latitude": -12.05, "longitude": -77.05, "accuracyMeters": 5,
    "gpsTimestamp": 1796965598000, "ageSeconds": 2 },
  "lastSent": null,
  "providerUnitId": 1084, "plate": "BLH-779", "deviceId": "a1b2c3"
}] }
```

`lastKnown` es la última lectura real del vehículo guardada al confirmar y
`lastSent` es la última ya confirmada por el servidor en ese momento. Pueden
ser nulas. Si solo hay una lectura antigua, las coordenadas principales quedan
nulas y el estado es `LAST_KNOWN`. La respuesta es `{ "processedIds": [...] }`.
Los archivos permanecen en el dispositivo.

## 5. Evidencias (archivos)

`PUT /evidence/{id}` con `Content-Type: image/jpeg` o `image/png`, y las cabeceras:

- `X-Evidence-Sha256`
- `X-Evidence-Type`: `FOTO_PRODUCTO`, `FOTO_GUIA` o `FIRMA`
- `X-Dispatch-Id`
- `X-Destination-Id`
- `X-Delivery-Id`

El servidor recalcula el SHA-256. Si coincide, responde `200 { "id": "...", "stored": true }`;
si no, `422`. La app conserva el archivo hasta recibir `stored: true`. Si se repite un id ya
almacenado con el mismo hash, el servidor responde `200`.

## 6. Latido del dispositivo

`POST /device/heartbeat`

```json
{ "deviceId": "a1b2c3", "plate": "BLH-779", "timestamp": 1796965600000,
  "trackingActive": true, "batteryPercent": 64, "pendingPositions": 3, "pendingEvents": 5,
  "appVersion": "1.0" }
```

Lo usa la web para detectar celulares apagados o sin seguimiento. Respuesta: `204`.
