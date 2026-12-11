package com.grupopecuario.gpscamiones

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Invalidación de datos de pantalla después de un cambio local o de la red. */
internal object CambiosOperativos {
    private val cambios = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val flujo = cambios.asSharedFlow()

    fun notificar() {
        cambios.tryEmit(Unit)
    }
}
