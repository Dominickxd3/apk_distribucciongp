package com.grupopecuario.gpscamiones.ui.ds

import android.content.Context
import android.content.ContextWrapper
import android.content.DialogInterface
import android.view.ViewGroup
import androidx.activity.ComponentActivity
import androidx.annotation.DrawableRes
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy

/**
 * Reemplazo directo de AlertDialog.Builder para pantallas de Vistas (XML) o servicios de UI:
 * misma forma de uso (setTitle, setMessage, setPositiveButton...), pero dibuja [GpDialog]
 * en Compose para que todos los diálogos de la app compartan el sistema de diseño.
 */
object GpDialogo {

    class Builder(private val context: Context) {
        private var titulo = ""
        private var mensaje: String? = null
        private var positivo = ""
        private var alPositivo: DialogInterface.OnClickListener? = null
        private var negativo: String? = null
        private var alNegativo: DialogInterface.OnClickListener? = null
        private var cancelable = true
        private var destructivo = false
        private var icono: Int? = null
        private var tono: GpTone? = null
        private var opciones: List<String> = emptyList()
        private var alElegir: DialogInterface.OnClickListener? = null

        fun setTitle(t: CharSequence) = apply { titulo = t.toString() }
        fun setMessage(m: CharSequence) = apply { mensaje = m.toString() }
        fun setPositiveButton(t: CharSequence, l: DialogInterface.OnClickListener?) = apply { positivo = t.toString(); alPositivo = l }
        fun setNegativeButton(t: CharSequence, l: DialogInterface.OnClickListener?) = apply { negativo = t.toString(); alNegativo = l }
        fun setCancelable(c: Boolean) = apply { cancelable = c }
        fun setItems(items: Array<String>, l: DialogInterface.OnClickListener) = apply { opciones = items.toList(); alElegir = l }
        /** Acción irreversible: botón rojo e ícono con tono de peligro. */
        fun setDestructivo(icono: Int? = null) = apply { destructivo = true; this.icono = icono; tono = GpTone.Danger }
        fun setIcono(@DrawableRes icono: Int, tono: GpTone = GpTone.Neutral) = apply { this.icono = icono; this.tono = tono }

        fun show() {
            val actividad = context.actividad() ?: return
            val raiz = actividad.findViewById<ViewGroup>(android.R.id.content) ?: return
            val visible = mutableStateOf(true)
            val vista = ComposeView(actividad)
            fun cerrar() {
                visible.value = false
                raiz.post { raiz.removeView(vista) }
            }
            vista.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            vista.setContent {
                if (visible.value) GpTheme {
                    GpDialog(
                        title = titulo,
                        description = mensaje,
                        confirmText = positivo,
                        onConfirm = { cerrar(); alPositivo?.onClick(null, DialogInterface.BUTTON_POSITIVE) },
                        onDismiss = { cerrar() },
                        onCancel = { cerrar(); alNegativo?.onClick(null, DialogInterface.BUTTON_NEGATIVE) },
                        dismissText = negativo ?: if (opciones.isNotEmpty() && positivo.isEmpty()) "Cancelar" else null,
                        destructive = destructivo,
                        icon = icono,
                        tone = tono,
                        dismissible = cancelable,
                        items = opciones,
                        onItem = { i -> cerrar(); alElegir?.onClick(null, i) }
                    )
                }
            }
            raiz.addView(vista, ViewGroup.LayoutParams(0, 0))
        }
    }

    private fun Context.actividad(): ComponentActivity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is ComponentActivity) return c
            c = c.baseContext
        }
        return null
    }
}
