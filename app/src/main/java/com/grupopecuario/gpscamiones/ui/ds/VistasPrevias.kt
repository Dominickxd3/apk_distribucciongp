package com.grupopecuario.gpscamiones.ui.ds

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.grupopecuario.gpscamiones.R

/* Catálogo para Compose Preview: valida cada componente del sistema sin instalar la app. */

@Composable
private fun Lienzo(content: @Composable () -> Unit) = GpTheme {
    Column(
        Modifier.background(GpColor.Background).padding(GpSpace.lg),
        verticalArrangement = Arrangement.spacedBy(GpSpace.md)
    ) { content() }
}

@Preview(name = "Botones", widthDp = 360)
@Composable
private fun PreviaBotones() = Lienzo {
    GpButton("Iniciar navegación", {}, icon = R.drawable.lucide_navigation, fullWidth = true, size = GpButtonSize.Lg)
    Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        GpButton("Secundario", {}, variant = GpButtonVariant.Secondary)
        GpButton("Contorno", {}, variant = GpButtonVariant.Outline)
        GpButton("Fantasma", {}, variant = GpButtonVariant.Ghost)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        GpButton("Rechazar", {}, variant = GpButtonVariant.Destructive, size = GpButtonSize.Sm)
        GpButton("Guardando", {}, loading = true, size = GpButtonSize.Sm)
        GpButton("Inactivo", {}, enabled = false, size = GpButtonSize.Sm)
    }
    Row { GpIconButton(R.drawable.lucide_bell, "Notificaciones", {}, badge = 3); GpIconButton(R.drawable.lucide_refresh_cw, "Actualizar", {}) }
}

@Preview(name = "Badges y estados", widthDp = 360)
@Composable
private fun PreviaBadges() = Lienzo {
    Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        GpBadge("Activo", GpBadgeVariant.Default)
        GpBadge("Pendiente")
        GpBadge("Borrador", GpBadgeVariant.Outline)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
        GpBadge("Entregado", GpBadgeVariant.Success, dot = true)
        GpBadge("Parcial", GpBadgeVariant.Warning, dot = true)
        GpBadge("Rechazado", GpBadgeVariant.Danger, dot = true)
        GpBadge("Siguiente", GpBadgeVariant.Info, dot = true)
    }
    GpAlert("Seguimiento GPS inactivo", description = "Actívelo para registrar el recorrido.", tone = GpTone.Danger, icon = R.drawable.lucide_triangle_alert)
    GpAlert("2 alertas por responder", description = "Indique el motivo de la parada.", tone = GpTone.Warning, icon = R.drawable.lucide_bell, onClick = {})
}

@Preview(name = "Tarjeta y lista", widthDp = 360)
@Composable
private fun PreviaTarjeta() = Lienzo {
    GpCard {
        GpSectionHeader("Despacho DES-0012") { GpBadge("En curso", GpBadgeVariant.Success, dot = true) }
        GpProgress(0.4f, Modifier.padding(vertical = GpSpace.md))
        Row {
            GpStat("12", "Clientes", Modifier.weight(1f))
            GpStat("5", "Atendidos", Modifier.weight(1f))
            GpStat("7", "Pendientes", Modifier.weight(1f))
        }
    }
    GpCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
        GpListItem("Bodega San Martín", subtitle = "Av. Los Olivos 120", leading = { GpIconBox(R.drawable.lucide_map_pin) },
            trailing = { GpBadge("Pendiente") }, onClick = {})
        GpSeparator()
        GpListItem("Mercado Mayorista", subtitle = "Puesto 45", leading = { GpIconBox(R.drawable.lucide_check, tone = GpTone.Success) },
            trailing = { GpBadge("Entregado", GpBadgeVariant.Success) }, onClick = {})
    }
}

@Preview(name = "Inputs y tabs", widthDp = 360)
@Composable
private fun PreviaInputs() = Lienzo {
    var t by remember { mutableIntStateOf(0) }
    var u by remember { mutableStateOf("dortiz") }
    GpTabs(listOf("Todos", "Pendientes", "Atendidos"), t, { t = it })
    GpInput(u, { u = it }, "Usuario", leadingIcon = R.drawable.lucide_user, helper = "Usuario del ERP")
    GpInput("", {}, "Contraseña", password = true, leadingIcon = R.drawable.lucide_lock, error = "La contraseña es obligatoria")
    Row { Text("Datos de demostración", Modifier.weight(1f)); GpSwitch(true, {}) }
}

@Preview(name = "Barra y vacío", widthDp = 360)
@Composable
private fun PreviaVacio() = Lienzo {
    GpTopBar("Notificaciones", subtitle = "Sin pendientes", onBack = {})
    GpCard { GpEmptyState(R.drawable.lucide_inbox, "Sin notificaciones", "Aquí verás cambios de camión, rutas y avisos de Distribución.") }
}
