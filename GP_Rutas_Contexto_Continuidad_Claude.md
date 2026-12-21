# GP Rutas — Contexto de continuidad para Claude Code
**Grupo Pecuario S.A.C. · Módulo Checklist Pre-Uso · 20/12/2026 (Lima)**

## 1. Instrucción principal para Claude Code

Continúa el desarrollo existente, no reconstruyas la aplicación. Lee este documento completo, luego inspecciona el código real instalado en la máquina Windows de Dominick. Identifica qué cambios ya están aplicados, qué falta y presenta un plan breve antes de modificar. Trabaja incrementalmente, conservando las funcionalidades operativas de GP Rutas y los datos de prueba. Este documento es un traspaso de contexto y requisitos, no un reemplazo de los archivos Kotlin existentes.

**Prioridad:** terminar y validar el piloto del checklist, luego implementar sincronización y gestión web de Distribución en ambiente de prueba. Prohibido desplegar a producción, eliminar datos, ejecutar migraciones sobre producción, hacer push, cambiar claves de firma o alterar la APK corporativa sin autorización explícita.

## 2. Contexto técnico y ubicación

- Aplicación Android nativa GP Rutas, cuyo paquete histórico es `com.grupopecuario.gpscamiones`. Kotlin, Jetpack Compose, componentes de diseño propios GP (GpTheme, GpCard, GpButton, GpColor, GpType, etc.). Integra monitoreo GPS, rutas, despacho, alertas y perfil.
- Proyecto local: `C:\Users\Dominick\Documents\apk_distribucciongp`.
- Rama de piloto prevista: `feature/checklist-preuso-piloto`. Verificar la rama real.
- La aplicación productiva original (referencia 1.4) debe continuar funcionando. No se autoriza su desinstalación ni su actualización en esta etapa.
- El piloto tiene identificador independiente: `com.grupopecuario.gpscamiones.piloto`. Sirve para simular el checklist en el Samsung SM-A057M (Android 15), con unidad ficticia DEMO-001 y conductor de prueba.
- El sistema web actual de Distribución usa React + TypeScript y componentes del sistema existente (PrimeReact/SCSS donde corresponda); API NestJS, SQL Server. Confirmar stack y rutas reales en sus repositorios, sin crearlos de nuevo.
- La empresa tiene aproximadamente 27 unidades, con celular dedicado por unidad; el conductor puede cambiar. La cuenta/dispositivo no equivale necesariamente a la identidad de una persona. Para autoría real se necesita identificación individual, validada por el servidor.
- La actividad de GPS debe mantenerse ajena al módulo checklist. En piloto se desactivó GPS y acceso a internet para evitar efectos productivos; no reutilizar la configuración ficticia en producción.

### Auditoría inicial en PowerShell (solo lectura)

```powershell
cd "C:\Users\Dominick\Documents\apk_distribucciongp"
git status --short
git branch --show-current
git log -5 --oneline
git diff --stat
Get-ChildItem ".\app\src\main\java\com\grupopecuario\gpscamiones\checklist"
Get-ChildItem ".\app\src\piloto" -Recurse -File | Select-Object FullName
adb devices -l
adb shell pm list packages | findstr /i "grupopecuario"
```

Si hay cambios locales no confirmados, respetarlos. No ejecutar `git reset --hard`, `git clean`, `adb uninstall`, `pm clear`, ni hacer checkout destructivo. Generar respaldo de los archivos que se intervengan. El error anterior INSTALL_FAILED_UPDATE_INCOMPATIBLE ocurrió al intentar actualizar la APK original con una firma distinta; se resolvió separando el paquete piloto. No volver a provocar ese conflicto.

### Instalación piloto (solo después de revisar cambios)

```powershell
cd "C:\Users\Dominick\Documents\apk_distribucciongp"
.\gradlew.bat :app:installPiloto --console=plain
if ($LASTEXITCODE -eq 0) {
    adb shell am start -n com.grupopecuario.gpscamiones.piloto/com.grupopecuario.gpscamiones.checklist.ChecklistPilotHomeActivity
}
```

Si se necesita visualizar el dispositivo desde PC, utilizar `scrcpy` con el dispositivo autorizado por ADB. No ejecutar ADB sobre el paquete original por equivocación.

## 3. Estado real y evidencia de los cambios

**Confirmado mediante logs compartidos por Dominick:** :app:installPiloto terminó con BUILD SUCCESSFUL e instalación en SM-A057M. Se pudieron abrir las pantallas de checklist. Las capturas posteriores muestran la pantalla "Inspección registrada", el candado de cierre, fecha/hora, lectura por secciones, fotos, cantidad de candados y observaciones.

**Último cambio entregado, no confirmado por un nuevo log de compilación:** rediseño visual de la inspección cerrada, con resumen, filtros e indicadores. Verificar si el script fue ejecutado y si compila.

**Importante:** no tenemos acceso directo al árbol actual del Windows de Dominick; confirmar los detalles reales de todas las versiones a partir de su código local, no asumir que todos los scripts se ejecutaron. En particular, el piloto aún no sincroniza inspecciones con el servidor ni valida salida desde web. No afirmar que la auditoría local es inviolable o que existe aprobación administrativa implementada.

### Archivos Kotlin clave (bajo app/src/main/java/com/grupopecuario/gpscamiones/checklist/)

- `ChecklistActivity.kt`: flujo del checklist, pantalla cerrada, diálogos de hallazgo/evidencia, historial, Home piloto y tarjeta de checklist. Comprobar dónde quedó ChecklistPilotHomeActivity.
- `ChecklistStore.kt`: identidad, borrador, almacenamiento local privado, fotos, persistencia y auditoría; clases Draft, ChecklistIdentity, AuditEntry en la versión de auditoría.
- `ChecklistCatalog.kt`: catálogo versionado, secciones, criterios, Answer, Response, Policy y ChecklistRules. Preservar IDs internos aunque se cambie numeración visual.
- `ChecklistPolicyClient.kt`: cliente para recuperar política de vehículo desde la API, no concede autorización.
- `app/src/piloto/AndroidManifest.xml` y configuración de Gradle de la variante piloto.
- `app/src/piloto/java/com/grupopecuario/gpscamiones/despacho/DatosDemostracion.kt`: requerido para que el piloto resuelva DatosDemostracion; en versiones iniciales solo existía en src/debug.
- `app/src/test/java/com/grupopecuario/gpscamiones/checklist/ChecklistRulesTest.kt` (pruebas de reglas, verificar versión).

Scripts entregados durante la iteración (conservar como referencia si se encuentran en Downloads; **no ejecutarlos todos de nuevo ni en orden ciego**):
- GP_Rutas_Rediseno_Checklist.ps1
- GP_Rutas_Checklist_Compacto.ps1
- GP_Rutas_Checklist_Validado.ps1
- GP_Rutas_Checklist_Avisos.ps1
- GP_Rutas_Checklist_Hallazgos.ps1
- GP_Rutas_Checklist_Inicio_Candados.ps1
- GP_Rutas_Checklist_Conteo_y_Frio.ps1
- GP_Rutas_Checklist_Auditoria_Cierre.ps1
- GP_Rutas_Checklist_Resumen_Visual.ps1

Estos scripts tienen parches dirigidos a versiones concretas y varios generan respaldos. Si los archivos locales ya cambiaron, integrar manualmente con diff en vez de forzar reemplazos.

## 4. Objetivo funcional y UX aprobada

Checklist de pre-uso del vehículo asignado, antes del despacho. Objetivo de captura: **5 minutos o menos en una revisión normal**; la aplicación no debe incentivar omitir verificaciones físicas ni saltarse controles críticos. Cuando haya fallas, la captura de hallazgos podrá tomar más tiempo.

- En Inicio / Mi jornada, después de Vehículo asignado, tarjeta "Checklist Pre-Uso" con estado, progreso y CTA para iniciar, continuar o consultar. Mantener despacho y navegación existentes.
- Si no hay vehículo asignado, no crear inspección real. DEMO-001 solo en piloto.
- Datos iniciales: placa, conductor, jornada, hora prevista de salida con selector de hora, configuración mínima relevante. No mostrar textos técnicos innecesarios. Responsable y política vienen del servidor en producción.
- Cinco secciones, preguntas cortas y comprensibles. Mostrar número continuo de 1 a 24 aunque IDs internos estén en otro orden. Ejemplo: icono de neumático, "¿Las llantas están en buen estado?", ayuda breve "Revisa presión, desgaste, cortes y deformaciones".
- Respuestas Sí / No con iconos; No aplica solo cuando está permitido por configuración, nunca como forma de saltar una revisión.
- Estilo monocromático corporativo: tarjetas blancas, fondo gris muy claro, texto y botones principales negro/grafito, bordes suaves; verde moderado para selección conforme y confirmaciones, rojo para hallazgos/riesgo. Evitar colores excesivos, párrafos y campos siempre abiertos.
- Observación y cámara no deben expandir cada pregunta sin necesidad. Ofrecer botón de cámara accesible y detalle bajo demanda, salvo requisito explícito de evidencia.
- Autosave y reanudación, avance de **puntos validados**, no solo respondidos. Indicador de sección y contador total.
- "Siguiente", "Revisar" y acceso desde índice deben validar controles pendientes (respuesta, motivo, detalle, foto cuando corresponda, valores numéricos). No permitir saltos de numeración. Mensaje claro que identifica el punto faltante.
- Desde resumen, al entrar a revisar una sección, Atrás/flecha del sistema debe regresar al resumen de origen, no al inicio de la app. Conservar posición de desplazamiento cuando sea posible.
- Avisos tipo snackbar/toast estilo blanco, icono de check verde, texto oscuro y cierre discreto: "Hallazgo guardado correctamente" después de una persistencia exitosa. Errores claros, no falsos éxitos.

## 5. Los 24 controles: mapeo y preguntas

La numeración presentada sigue el orden de secciones. No renumerar de forma destructiva los IDs persistidos. Confirmar catálogo local y PDF de especificación empresarial antes de cambiar criterios o criticidades.

| Nº visible | ID interno original | Control / pregunta breve |
|---:|---:|---|
| 1 | 1 | Tarjeta REDCOL: ¿Tienes la tarjeta asignada y disponible? |
| 2 | 2 | Aceite del motor: ¿Nivel correcto y sin fugas? |
| 3 | 3 | Hidrolina: ¿Nivel correcto y sin fugas? |
| 4 | 4 | Combustible: ¿Es suficiente para la ruta? |
| 5 | 5 | Refrigerante: ¿Nivel correcto y sin fugas? Comprobar con motor frío, no abrir en caliente. |
| 6 | 6 | Líquido de freno: ¿Nivel correcto y sin fugas ni alertas, según el equipo? |
| 7 | 7 | Neumáticos: ¿Las llantas están en buen estado? |
| 8 | 8 | Arranque: ¿El motor arranca sin problemas? |
| 9 | 9 | Luces: ¿Funcionan todas las luces del camión? |
| 10 | 10 | Cinturón: ¿Funciona correctamente el cinturón? |
| 11 | 11 | Espejos: ¿Están completos y en buen estado? |
| 12 | 12 | Claxon: ¿Funciona el claxon? |
| 13 | 22 | Cabina: ¿Puertas, chapas, timón y palanca están en buen estado? |
| 14 | 13 | Llave de ruedas: ¿Está disponible y en buen estado? |
| 15 | 14 | Conos: ¿Están disponibles y en buen estado? |
| 16 | 15 | Botiquín: ¿Está completo y vigente? |
| 17 | 17 | Gata hidráulica: ¿Está disponible y en buen estado? |
| 18 | 18 | Extintor: ¿Está operativo y vigente? |
| 19 | 19 | Caja de herramientas: ¿Está completa y asegurada? |
| 20 | 16 | Candados: ¿Cuántos candados tiene el vehículo? |
| 21 | 20 | Limpieza: ¿El camión está limpio y ordenado? |
| 22 | 21 | Carreta: ¿Está disponible y en buen estado? |
| 23 | 23 | Furgón: ¿Está en buen estado? |
| 24 | 24 | Refrigeración: ¿Funciona sin alarmas y a la temperatura requerida? |

Agrupación: Tarjeta y niveles (6); Neumáticos, arranque y luces (3); Cabina y seguridad (4); Herramientas y equipos de emergencia (6); Carga, orden y refrigeración (5).

## 6. Hallazgos y evidencia

Al pulsar No, abrir modal compacto "Hallazgo · [control]":
1. Motivos sugeridos específicos del control, selección múltiple (no exclusivamente un motivo).
2. Detalle obligatorio, libre, escrito por conductor; no rellenar automáticamente con el mismo texto del motivo. Ejemplo: "Neumático delantero derecho presenta desgaste".
3. Riesgo inmediato, opción visible y clara.
4. Fotografías: obligatorias según criticidad/política, opcionales en controles de menor prioridad si se permite. Ver miniatura inmediatamente tras captura; ampliar fotografía y permitir añadir otras. Antes del cierre, permitir reemplazo según reglas y auditar.
5. Guardar hallazgo valida todos los requisitos antes de marcarlo completo. Aviso claro de guardado correcto. Cerrar modal sin guardar no deja el punto validado.

En el piloto se ejemplificó foto obligatoria incluso con respuesta afirmativa en IDs 7 (neumáticos), 18 (extintor) y 23 (furgón); confirmar que sigue presente. No asumir que es la lista final empresarial: SSOMA/Distribución debe aprobar una matriz configurable de evidencias, incluyendo tipo de vehículo, criticidad y control. En fallas prioritarias procurar evidencia requerida según política; si es inseguro tomar una foto (p. ej. no acercarse a un riesgo), diseñar mecanismo de excepción registrado y revisión responsable, no forzar conducta insegura. No usar fotos de otros controles como sustituto sin trazabilidad.

## 7. Casos especiales

### Candados (ID 16 / visible 20)
- Registrar cantidad real al inicio mediante número entero no negativo, sin dotación fija de 2.
- Un conteo de 5 o 6 debe ser válido si el conductor lo registra, no forzar que confirme una dotación ficticia.
- El conteo es una medición, no equivale a declarar todos conformes. Registrar incidencias de candados mediante hallazgo cuando corresponda. Conservar evidencia.
- Futuro: establecer dotación real aprobada de cada vehículo y comparar salida contra retorno/anterior; registrar diferencia y razón. Si no existe referencia configurada, no fabricar una.
- Guardar valor por versión de inspección, aun si cambia posteriormente el maestro de vehículos.

### Refrigeración (ID 24)
- Vehículo sin equipo: confirmación explícita No aplica, nunca una respuesta Sí/No engañosa. Piloto DEMO-001 sin equipo.
- Vehículo con equipo: temperatura medida en °C, estado de alarmas, respuesta y foto según política. Rango definido por Calidad para producto/vehículo; no inventar un número universal.
- Configuración desconocida: informar que falta validar, no permitir marcar N/A arbitrariamente.
- La confirmación de un checklist no concede autorización de salida.

## 8. Cierre, solo lectura y auditoría

El corte se produce al completar controles, hora prevista, observaciones que corresponden y firma manuscrita; pulsar Finalizar registro y confirmar el diálogo "¿Cerrar inspección?". Debe quedar:

- ID de inspección, vehículo/placa, jornada operativa, conductor/cuenta, dispositivo, versión de catálogo y política, fecha/hora de inicio y cierre, duración derivada, firma y respuestas/evidencias.
- Antes del cierre: borrador editable y cambios auditados.
- Después del cierre: solo lectura tanto en UI como en almacenamiento/servicio. No reabrir ante cambio de configuración, migración o navegación.
- En el piloto, ChecklistStore guarda atómicamente y rechaza `save` de un registro ya cerrado; CompletedScreen muestra solo lectura. Verificarlo mediante prueba. `completedAt` es hora local del dispositivo; no se considera hora certificada.
- El historial registra fecha/hora, usuario/cuenta, dispositivo, campo/control, tipo de evento, anterior/nuevo. Incluir cambios de respuesta, motivos, detalle, riesgo, fotos, conteo, hora prevista, firma y cierre. En producción derivar identidad del token del servidor y verificar vínculo con persona/unidad; no confiar en actor enviado por el cliente.
- Los registros previos a incorporar auditoría no pueden recuperar autoría ni eventos que nunca se almacenaron. Mostrar "No consta (registro anterior)" y no inventar historial.
- La firma manuscrita es constancia interna de revisión, no certificación digital formal.
- Estado de inspección, de revisión y de autorización de salida son conceptos independientes; nunca permitir que cerrar o marcar conforme automáticamente autorice salir.

### Pantalla cerrada (último rediseño entregado)
Encabezado "Inspección registrada" + placa. Tarjeta compacta de registro cerrado, cuenta, fecha/hora, hora prevista, firma, solo lectura. Resumen de controles registrados, hallazgos y riesgos inmediatos. Historial con acceso al detalle. Filtro Todos/Hallazgos. Cinco secciones plegables con contadores y controles diferenciados: icono, estado, motivos, detalle, riesgo, miniaturas de fotos. Observaciones del conductor al final, sin confundirlas con una validación. CTA Volver a Mi jornada. Mantener datos y auditoría originales.

## 9. Pendiente prioritario: solicitud de correcciones con versiones

No permitir que el conductor edite una inspección cerrada. Añadir acción secundaria "Solicitar corrección", no "Editar".

Flujo propuesto:
1. Conductor elige control de inspección, indica motivo detallado y valor propuesto o adjunta evidencia nueva según necesidad.
2. Registro de solicitud: ID de inspección y versión base, control, valor previo/propuesto, actor, fecha/hora, motivo y estado PENDIENTE.
3. Supervisor/Distribución autorizado revisa desde web; aprueba o rechaza con razón, actor y hora.
4. Si se aprueba, permitir una modificación acotada a los campos autorizados en una nueva revisión/versión, con firma y nuevo cierre cuando corresponda. Nunca cambiar el snapshot original. Vincular versiones, conservar fotografías previas y nuevas.
5. Si ya salió a ruta, registrar un hallazgo posterior/incidencia separada en lugar de modificar la inspección original; si se cambió unidad, crear una nueva inspección.
6. Mostrar solicitudes pendientes e historial de aprobación. No conceder autorización de salida por la aprobación de una corrección.

Estados sugeridos (validar nomenclatura):
- Inspección: PENDIENTE / BORRADOR / CERRADA.
- Sincronización: PENDIENTE / SINCRONIZANDO / SINCRONIZADA / ERROR.
- Revisión: PENDIENTE / OBSERVADA / VALIDADA.
- Corrección: PENDIENTE / APROBADA / RECHAZADA / APLICADA.
- Salida: PENDIENTE / AUTORIZADA / NO_AUTORIZADA (servidor).

Estos flujos de supervisor y corrección son requisitos pendientes, no funcionalidades desplegadas.

## 10. Backend y sincronización (fase posterior al piloto)

Existió una propuesta inicial en el entorno de desarrollo remoto, no confirmada en el Windows ni desplegada: endpoint GET /api/mobile/checklist/config, controlador en api/src/modulos/checklist y migración propuesta 028_checklist_politica_vehiculo.sql. Verificar existencia y compatibilidad con el repo API, esquema, autenticación, vínculos y versiones reales. No ejecutar la migración ciegamente. Si falta política, responder estado pendiente, no fabricar configuración. No incluir credenciales ni datos reales en código, documentar variables sin valores secretos.

Diseñar tablas/entidades nuevas de forma aditiva en base de prueba SQL Server, siguiendo las convenciones existentes:
- Inspeccion (identidad estable, vehículo/unidad, jornada, conductor, dispositivo).
- InspeccionVersion (snapshot inmutable, catálogo/política, cierre, firma, relación con revisión previa).
- InspeccionRespuesta (ID del control, estado, valores, detalle, motivos, riesgo).
- InspeccionEvidencia (referencia privada, hash de integridad calculado/verificado por servidor, tipo/tamaño, control, versión, fecha).
- InspeccionEventoAuditoria (append-only para aplicación, actor servidor, timestamps UTC, cambios).
- SolicitudCorreccion / decisión / nueva versión.
- Revisión de supervisor y autorización de salida, separadas.
- Política versionada por unidad y evidencia, rango de refrigeración y dotación.

No fijar nombres definitivos de tablas sin revisar el esquema. Usar transacciones, parámetros SQL, FK, índices por jornada/unidad y estado, unicidad e idempotencia por ID de inspección/versión/evento. No reescribir el esquema GPS ni ERP. Compatibilidad con SQL Server de la empresa (verificar versión; históricamente 2014). Confirmar backend existente antes de usar sintaxis que requiera versiones posteriores.

API móvil propuesta (nombres orientativos):
- GET /api/mobile/checklist/config (política aprobada para identidad/unidad vigente).
- POST /api/mobile/checklist/inspecciones (sincronización idempotente de registro/versión).
- POST /api/mobile/checklist/inspecciones/:id/evidencias (subida autenticada y vinculada).
- GET /api/mobile/checklist/inspecciones/:id (estado autorizado de la inspección).
- POST /api/mobile/checklist/inspecciones/:id/correcciones (solicitud).

El contrato debe distinguir recepción parcial de confirmación completa. Manejar ausencia de internet: persistir cola local, reintentos con backoff, reanudación al reiniciar, integridad e idempotencia; no eliminar evidencias locales al recibir respuesta parcial. Los datos no se marcan sincronizados sin confirmación del servidor. Aislar la cola por identidad y mantener la jornada original aunque se sincronice al día siguiente. Usar UTC del servidor y mostrar America/Lima; almacenar fecha local del dispositivo solo como dato auxiliar y detectar diferencias de reloj. Definir política de retención/espacio y no purgar registros no sincronizados. Evitar duplicados en reintentos.

Seguridad: HTTPS, autenticación ya existente y permisos verificados servidor a servidor, autorización por unidad/identidad, validación de cargas/tamaños, fotos y firmas privadas (URLs protegidas). Acceder al servidor desde móvil mediante API, jamás SQL directo. No confiar en valores administrativos que envíe el cliente. No incluir información sensible en logs. No mostrar geocercas al conductor como parte de este trabajo.

## 11. Pendiente: módulo web de supervisor / Distribución

Integrarlo al sistema web existente, no construir un segundo APK ni otra web independiente. Menú "Inspecciones vehiculares":
- Inspecciones de hoy.
- Historial.
- Hallazgos pendientes.
- Solicitudes de corrección.

Vista Historial:
- Filtros por rango de fecha, placa, conductor y estados; incluir inspecciones anteriores, no solo día actual.
- Tabla paginada con fecha operativa, placa, conductor, inicio/cierre, hallazgos, riesgo, estado de revisión y acción Ver detalle; estado de sincronización cuando sea verificable.
- Detalle: datos de unidad, jornada, conductor, duración, 24 controles, motivos, observaciones, fotos ampliables, firma, historial de modificaciones, versiones y supervisor.
- No confundir "no recibido" con "no inspeccionado": el móvil pudo quedar sin conexión. Diferenciar ambos si existe evidencia.
- Acciones supervisor: validar, observar, aprobar/rechazar solicitudes, registrar reevaluación y gestionar autorización según permisos y proceso aprobado. No edición directa de un snapshot.
- Comparación entre días de una misma placa: resaltar fallas recurrentes, estado de revisión y cambios de cantidad de candados; respetar versión de catálogo y N/A, distinguir faltantes de conformes.
- Exportación PDF del informe (controlar permisos y reflejar versión, metadatos, estado y trazabilidad).
- UI corporativa consistente con panel actual. Contraste claro, filtros y estados legibles, fotos bajo demanda sin descargar todas en el listado.

Permisos propuestos:
- Conductor: inspeccionar unidad asignada, ver sus registros autorizados, solicitar corrección.
- Supervisor/Distribución: ver unidades en su ámbito, historial, revisión, decisiones y exportación.
- Administrador: configuración y control de permisos según rol.
- Nadie edita directamente inspecciones cerradas; incluso corrección aprobada crea nueva versión. Auditoría de acceso/operaciones administrativas según política.

## 12. Plan recomendado para mañana (21/12/2026)

P0. Diagnosticar máquina y compilar piloto actual; no volver al diseño previo. Revisar si quedó aplicado el último PS1.
P1. Validar flujo completo, navegación, conteo libre, frío, fotos y cierre. Corregir bugs detectados sin romper GPS/despacho. Agregar pruebas unitarias y de UI donde corresponda.
P2. Diseñar solicitud de corrección y estado solo lectura; en piloto, si se simula el supervisor, marcarlo expresamente como demo, nunca dar aprobación real. Confirmar con Dominick el proceso de autorización empresarial.
P3. Inspeccionar repositorios backend/frontend, confirmar modelo real y preparar migración aditiva + API + pruebas en ambiente aislado. Validar sincronización con servidor, evidencias y auditoría.
P4. Implementar vista de supervisor (hoy, historial, hallazgos, solicitudes), permisos y comparación histórica. Probar extremo a extremo en entorno de prueba.
P5. Solo tras aceptación, plan de versión, firma compatible, migraciones, rollback y despliegue autorizado.

## 13. Criterios de aceptación y pruebas

| Caso | Resultado requerido |
|---|---|
| Original instalado y piloto instalado | Coexisten, sin conflicto de firmas ni borrado de datos |
| Sin unidad real | No inicia inspección real |
| Control incompleto | No permite saltar; aviso señala punto y requisito |
| Respuesta No con dos motivos | Guarda ambos y el detalle libre; no copia motivo automáticamente |
| Foto requerida ausente | No valida hallazgo/ítem sin evidencia, salvo excepción formal autorizada |
| Capturar foto | Miniatura visible y ampliación, persistencia tras cerrar/abrir |
| Conteo 0, 5, 6 y campo vacío | Enteros no negativos aceptados sin dotación ficticia; vacío no validado |
| Sin equipo de frío | N/A explícito permitido por política; con equipo requiere parámetros definidos |
| Atrás desde sección abierta en resumen | Regresa al resumen, conserva cambios |
| Cierre sin firma o pendientes | Rechazo |
| Cierre válido | Confirmación, hora y cuenta registradas; consulta en solo lectura incluso tras reinicio |
| Checklist antiguo sin auditoría | No inventa actor o historial faltante |
| Edición en UI o intento de guardar cerrado | Rechazo; no cambia snapshot original |
| Solicitud aprobada | Nueva versión y auditoría; original inmutable |
| Sin internet y reinicio | Registro y fotos sobreviven; sincronización posterior segura |
| Reintento de carga | Sin duplicar inspección/eventos/evidencias; estado correcto |
| Dos días de misma placa | Supervisor consulta ambos con versión y evidencias correctas |
| Identidad equivocada o acceso sin rol | Rechazo por API, no solo ocultamiento en UI |
| Actualización del piloto | GPS y módulos productivos no afectados |

## 14. Entregables de Claude Code

Al terminar cada etapa, devolver: resumen de archivos modificados, diff/estado Git, pruebas ejecutadas con evidencia real y las que faltan, instrucciones reproducibles de compilación/instalación piloto, riesgos y decisiones pendientes. No declarar funcionalidades compiladas si no se ejecutó Gradle o las pruebas correspondientes. No subir secretos, APK firmada, credenciales, datos personales de conductores ni evidencias reales a servicios externos.

Ante cualquier discrepancia entre este documento y el código local, el código local y la prueba en dispositivo son la fuente de verdad del estado implementado; los requisitos de este documento siguen siendo objetivos a validar con Dominick, Distribución, Calidad y SSOMA.
