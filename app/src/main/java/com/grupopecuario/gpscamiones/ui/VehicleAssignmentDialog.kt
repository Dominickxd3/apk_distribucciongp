package com.grupopecuario.gpscamiones.ui

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.fragment.app.DialogFragment
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.ui.ds.GpButton
import com.grupopecuario.gpscamiones.ui.ds.GpButtonVariant
import com.grupopecuario.gpscamiones.ui.ds.GpCard
import com.grupopecuario.gpscamiones.ui.ds.GpColor
import com.grupopecuario.gpscamiones.ui.ds.GpInput
import com.grupopecuario.gpscamiones.ui.ds.GpSpace
import com.grupopecuario.gpscamiones.ui.ds.GpTheme
import com.grupopecuario.gpscamiones.ui.ds.GpType

/** Nombre manual del camión, usado mientras la web no asigne uno. */
class VehicleAssignmentDialog : DialogFragment() {

    private var alGuardar: (() -> Unit)? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        ComposeView(requireContext()).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            setContent { GpTheme { Formulario() } }
        }

    @Composable
    private fun Formulario() {
        val config = ConfigManager.getInstance(requireContext())
        var nombre by rememberSaveable { mutableStateOf(config.nombreDispositivo) }
        var error by rememberSaveable { mutableStateOf<String?>(null) }
        GpCard {
            Text("Nombre del camión", style = GpType.title, color = GpColor.Foreground)
            Text("Identifica al camión que envía las posiciones mientras la web no asigne uno.",
                style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.padding(top = GpSpace.xs, bottom = GpSpace.lg))
            GpInput(nombre, { nombre = it.uppercase().take(MAXIMO); error = null }, "Nombre", placeholder = "Ej. CAMION 3",
                helper = "Letras, números, espacio o guion. Máximo $MAXIMO caracteres.", error = error,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters))
            Row(Modifier.padding(top = GpSpace.xl), horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                GpButton("Cancelar", { dismiss() }, Modifier.weight(1f), variant = GpButtonVariant.Outline)
                GpButton("Guardar", {
                    if (nombre.isBlank()) error = "Escribe un nombre para identificar el camión."
                    else {
                        config.nombreDispositivo = nombre.trim()
                        alGuardar?.invoke()
                        dismiss()
                    }
                }, Modifier.weight(1f))
            }
        }
    }

    override fun onStart() {
        super.onStart()
        dialog?.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout((resources.displayMetrics.widthPixels * 0.92).toInt(), ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    companion object {
        const val TAG = "VehicleAssignmentDialog"
        private const val MAXIMO = 15

        fun newInstance(onSaved: () -> Unit) = VehicleAssignmentDialog().apply { alGuardar = onSaved }
    }
}
