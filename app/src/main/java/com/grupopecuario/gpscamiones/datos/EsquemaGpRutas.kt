package com.grupopecuario.gpscamiones.datos

import android.database.sqlite.SQLiteDatabase

/**
 * Tablas de GP Rutas (versión 4 de gps_camiones.db). Solo se crean tablas nuevas:
 * las posiciones y eventos existentes no se modifican ni se borran.
 *
 * Todo registro guarda el vehículo, el celular y el despacho que tenía al crearse,
 * y un estado de sincronización. Mientras la web no publique los endpoints de
 * GP Rutas, los registros quedan como PENDIENTE_BACKEND y NO se borran.
 */
object EsquemaGpRutas {

    const val PARADAS = "gp_paradas"
    const val COLA = "gp_cola_eventos"
    const val ENTREGAS = "gp_entregas"
    const val EVIDENCIAS = "gp_evidencias"

    /** Aún no existe endpoint en la web: se conserva para enviarlo después. */
    const val SYNC_PENDIENTE_BACKEND = "PENDIENTE_BACKEND"
    const val SYNC_PENDIENTE = "PENDIENTE"
    const val SYNC_CONFIRMADO = "CONFIRMADO"
    /** El archivo ya no está en el celular: no hay nada que enviar. */
    const val SYNC_SIN_ARCHIVO = "SIN_ARCHIVO"

    fun crear(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $PARADAS (
                stop_id TEXT PRIMARY KEY,
                inicio_ms INTEGER NOT NULL,
                fin_ms INTEGER,
                latitud REAL NOT NULL,
                longitud REAL NOT NULL,
                precision_m REAL,
                alerta_ms INTEGER,
                respuesta_ms INTEGER,
                motivo TEXT,
                observacion TEXT,
                estado_respuesta TEXT NOT NULL DEFAULT 'NO_REQUERIDA',
                provider_unit_id INTEGER NOT NULL,
                placa TEXT NOT NULL,
                device_id TEXT NOT NULL,
                despacho_id TEXT,
                sync_estado TEXT NOT NULL DEFAULT '$SYNC_PENDIENTE_BACKEND',
                actualizado_ms INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gp_paradas_inicio ON $PARADAS(inicio_ms DESC)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $COLA (
                id TEXT PRIMARY KEY,
                tipo TEXT NOT NULL,
                fecha_ms INTEGER NOT NULL,
                stop_id TEXT,
                despacho_id TEXT,
                destino_id TEXT,
                cliente_id TEXT,
                latitud REAL,
                longitud REAL,
                precision_m REAL,
                fecha_gps_ms INTEGER,
                datos_json TEXT NOT NULL,
                provider_unit_id INTEGER NOT NULL,
                placa TEXT NOT NULL,
                device_id TEXT NOT NULL,
                sync_estado TEXT NOT NULL DEFAULT '$SYNC_PENDIENTE_BACKEND',
                intentos INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gp_cola_sync ON $COLA(sync_estado, fecha_ms)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gp_cola_destino ON $COLA(despacho_id, destino_id, tipo)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $ENTREGAS (
                id TEXT PRIMARY KEY,
                despacho_id TEXT NOT NULL,
                destino_id TEXT NOT NULL,
                cliente_id TEXT,
                resultado TEXT NOT NULL,
                receptor TEXT,
                observaciones TEXT,
                firma_evidencia_id TEXT,
                confirmada_ms INTEGER NOT NULL,
                ultima_ubicacion_json TEXT,
                ultima_enviada_json TEXT,
                latitud REAL,
                longitud REAL,
                precision_m REAL,
                fecha_gps_ms INTEGER,
                provider_unit_id INTEGER NOT NULL,
                placa TEXT NOT NULL,
                device_id TEXT NOT NULL,
                sync_estado TEXT NOT NULL DEFAULT '$SYNC_PENDIENTE_BACKEND'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gp_entregas_destino ON $ENTREGAS(despacho_id, destino_id)")

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $EVIDENCIAS (
                id TEXT PRIMARY KEY,
                entrega_id TEXT,
                despacho_id TEXT NOT NULL,
                destino_id TEXT NOT NULL,
                pedido_id TEXT,
                guia TEXT,
                tipo TEXT NOT NULL,
                ruta_archivo TEXT NOT NULL,
                sha256 TEXT NOT NULL,
                bytes INTEGER NOT NULL,
                capturada_ms INTEGER NOT NULL,
                latitud REAL,
                longitud REAL,
                precision_m REAL,
                fecha_gps_ms INTEGER,
                provider_unit_id INTEGER NOT NULL,
                placa TEXT NOT NULL,
                device_id TEXT NOT NULL,
                sync_estado TEXT NOT NULL DEFAULT '$SYNC_PENDIENTE_BACKEND'
            )
            """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_gp_evidencias_destino ON $EVIDENCIAS(despacho_id, destino_id)")
    }

    fun agregarUbicacionesDeEntrega(db: SQLiteDatabase) {
        db.execSQL("ALTER TABLE $ENTREGAS ADD COLUMN ultima_ubicacion_json TEXT")
        db.execSQL("ALTER TABLE $ENTREGAS ADD COLUMN ultima_enviada_json TEXT")
    }
}
