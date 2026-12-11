package com.grupopecuario.gpscamiones.ui.ds

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.grupopecuario.gpscamiones.R

/*
 * Biblioteca interna de componentes de GP Rutas (equivalente nativo de shadcn/ui).
 * Superficies planas con borde de 1 dp, sin sombras; negro para la acción principal;
 * color solo para estados. Cada componente cumple 48 dp de área táctil.
 */

// ───────────────────────────── Tonos semánticos ─────────────────────────────

enum class GpTone(val fg: Color, val bg: Color, val border: Color) {
    Neutral(GpColor.Foreground, GpColor.Muted, GpColor.Border),
    Success(GpColor.Success, GpColor.SuccessBg, GpColor.SuccessBorder),
    Warning(GpColor.Warning, GpColor.WarningBg, GpColor.WarningBorder),
    Danger(GpColor.Danger, GpColor.DangerBg, GpColor.DangerBorder),
    Info(GpColor.Info, GpColor.InfoBg, GpColor.InfoBorder)
}

/** Escala de presión compartida: respuesta táctil inmediata sin mover el diseño. */
@Composable
private fun escalaPresion(interaccion: MutableInteractionSource, activo: Boolean = true): Float {
    val presionado by interaccion.collectIsPressedAsState()
    val escala by animateFloatAsState(
        if (presionado && activo) 0.97f else 1f, tween(GpMotion.fast, easing = GpMotion.easing), label = "presion"
    )
    return escala
}

// ───────────────────────────── Botón ─────────────────────────────

enum class GpButtonVariant { Primary, Secondary, Outline, Ghost, Destructive }

enum class GpButtonSize(val height: Dp, val padH: Dp, val icon: Dp) {
    Sm(36.dp, 12.dp, 16.dp), Md(44.dp, 16.dp, 18.dp), Lg(52.dp, 20.dp, 20.dp)
}

@Composable
fun GpButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GpButtonVariant = GpButtonVariant.Primary,
    size: GpButtonSize = GpButtonSize.Md,
    @DrawableRes icon: Int? = null,
    @DrawableRes trailingIcon: Int? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    fullWidth: Boolean = false,
    iconTint: Color? = null
) {
    val (fondo, texto, borde) = when (variant) {
        GpButtonVariant.Primary -> Triple(GpColor.Primary, GpColor.OnPrimary, GpColor.Primary)
        GpButtonVariant.Secondary -> Triple(GpColor.Muted, GpColor.Foreground, GpColor.Muted)
        GpButtonVariant.Outline -> Triple(GpColor.Surface, GpColor.Foreground, GpColor.Border)
        GpButtonVariant.Ghost -> Triple(Color.Transparent, GpColor.Foreground, Color.Transparent)
        GpButtonVariant.Destructive -> Triple(GpColor.Danger, GpColor.Surface, GpColor.Danger)
    }
    val activo = enabled && !loading
    val interaccion = remember { MutableInteractionSource() }
    val forma = RoundedCornerShape(GpRadius.md)
    Row(
        modifier
            .minimumInteractiveComponentSize()
            .then(if (fullWidth) Modifier.fillMaxWidth() else Modifier)
            .heightIn(min = size.height)
            .scale(escalaPresion(interaccion, activo))
            .alpha(if (enabled) 1f else 0.5f)
            .clip(forma)
            .background(fondo, forma)
            .border(GpSize.stroke, borde, forma)
            .clickable(
                interactionSource = interaccion,
                indication = ripple(color = texto),
                enabled = activo,
                role = Role.Button,
                onClick = onClick
            )
            .padding(horizontal = size.padH),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loading) {
            CircularProgressIndicator(Modifier.size(size.icon - 2.dp), color = texto, strokeWidth = 2.dp)
            Spacer(Modifier.width(GpSpace.sm))
        } else if (icon != null) {
            Icon(painterResource(icon), null, tint = iconTint ?: texto, modifier = Modifier.size(size.icon))
            Spacer(Modifier.width(GpSpace.sm))
        }
        Text(
            text, style = GpType.label, color = texto,
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
        if (trailingIcon != null) {
            Spacer(Modifier.width(GpSpace.sm))
            Icon(painterResource(trailingIcon), null, tint = texto, modifier = Modifier.size(size.icon))
        }
    }
}

@Composable
fun GpIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GpButtonVariant = GpButtonVariant.Outline,
    badge: Int = 0,
    iconModifier: Modifier = Modifier
) {
    val (fondo, tinte, borde) = when (variant) {
        GpButtonVariant.Primary -> Triple(GpColor.Primary, GpColor.OnPrimary, GpColor.Primary)
        GpButtonVariant.Ghost -> Triple(Color.Transparent, GpColor.Foreground, Color.Transparent)
        GpButtonVariant.Secondary -> Triple(GpColor.Muted, GpColor.Foreground, GpColor.Muted)
        else -> Triple(GpColor.Surface, GpColor.Foreground, GpColor.Border)
    }
    val interaccion = remember { MutableInteractionSource() }
    val forma = RoundedCornerShape(GpRadius.md)
    Box(modifier.size(GpSize.touch), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(40.dp)
                .scale(escalaPresion(interaccion))
                .clip(forma)
                .background(fondo, forma)
                .border(GpSize.stroke, borde, forma)
                .clickable(interactionSource = interaccion, indication = ripple(color = tinte), role = Role.Button, onClick = onClick)
                .semantics { this.contentDescription = if (badge > 0) "$contentDescription, $badge sin leer" else contentDescription },
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(icon), null, tint = tinte, modifier = iconModifier.size(GpSize.iconMd))
        }
        if (badge > 0) {
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = (-2).dp, y = 2.dp)
                    .heightIn(min = 18.dp).widthIn(min = 18.dp)
                    .background(GpColor.Danger, CircleShape)
                    .border(2.dp, GpColor.Surface, CircleShape)
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(if (badge > 9) "9+" else "$badge", style = GpType.micro.copy(fontSize = GpType.micro.fontSize * 0.85f), color = Color.White)
            }
        }
    }
}

// ───────────────────────────── Tarjeta ─────────────────────────────

@Composable
fun GpCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(GpSpace.lg),
    borderColor: Color = GpColor.Border,
    background: Color = GpColor.Surface,
    content: @Composable ColumnScope.() -> Unit
) {
    val forma = RoundedCornerShape(GpRadius.lg)
    val interaccion = remember { MutableInteractionSource() }
    val presionado by interaccion.collectIsPressedAsState()
    val borde by animateColorAsState(
        if (presionado) GpColor.Ring else borderColor, tween(GpMotion.fast), label = "borde"
    )
    Column(
        modifier.fillMaxWidth()
            .clip(forma)
            .background(background, forma)
            .border(GpSize.stroke, borde, forma)
            .then(
                if (onClick != null) Modifier.clickable(
                    interactionSource = interaccion, indication = ripple(color = GpColor.Foreground), role = Role.Button, onClick = onClick
                ) else Modifier
            )
            .padding(contentPadding),
        content = content
    )
}

// ───────────────────────────── Badge ─────────────────────────────

enum class GpBadgeVariant { Default, Secondary, Outline, Success, Warning, Danger, Info }

@Composable
fun GpBadge(text: String, variant: GpBadgeVariant = GpBadgeVariant.Secondary, dot: Boolean = false, modifier: Modifier = Modifier) {
    val (fg, bg, borde) = when (variant) {
        GpBadgeVariant.Default -> Triple(GpColor.OnPrimary, GpColor.Primary, GpColor.Primary)
        GpBadgeVariant.Secondary -> Triple(GpColor.Foreground, GpColor.Muted, GpColor.Muted)
        GpBadgeVariant.Outline -> Triple(GpColor.Foreground, GpColor.Surface, GpColor.Border)
        GpBadgeVariant.Success -> Triple(GpTone.Success.fg, GpTone.Success.bg, GpTone.Success.border)
        GpBadgeVariant.Warning -> Triple(GpTone.Warning.fg, GpTone.Warning.bg, GpTone.Warning.border)
        GpBadgeVariant.Danger -> Triple(GpTone.Danger.fg, GpTone.Danger.bg, GpTone.Danger.border)
        GpBadgeVariant.Info -> Triple(GpTone.Info.fg, GpTone.Info.bg, GpTone.Info.border)
    }
    val forma = RoundedCornerShape(GpRadius.sm)
    Row(
        modifier.background(bg, forma).border(GpSize.stroke, borde, forma).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).background(fg, CircleShape))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = GpType.micro, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ───────────────────────────── Punto de estado (con pulso opcional) ─────────────────────────────

@Composable
fun GpStatusDot(color: Color, pulse: Boolean = false, size: Dp = 8.dp) {
    Box(Modifier.size(size * 2), contentAlignment = Alignment.Center) {
        if (pulse) {
            val t = rememberInfiniteTransition(label = "pulso")
            val f by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400, easing = GpMotion.easing), RepeatMode.Restart), label = "f")
            Box(Modifier.size(size * (1f + f)).alpha(0.35f * (1f - f)).background(color, CircleShape))
        }
        Box(Modifier.size(size).background(color, CircleShape))
    }
}

// ───────────────────────────── Input ─────────────────────────────

@Composable
fun GpInput(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    helper: String? = null,
    error: String? = null,
    @DrawableRes leadingIcon: Int? = null,
    password: Boolean = false,
    enabled: Boolean = true,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default
) {
    val interaccion = remember { MutableInteractionSource() }
    val enfocado by interaccion.collectIsFocusedAsState()
    var visible by remember { mutableStateOf(false) }
    val borde by animateColorAsState(
        when { error != null -> GpColor.Danger; enfocado -> GpColor.Foreground; else -> GpColor.Border },
        tween(GpMotion.fast), label = "bordeInput"
    )
    val forma = RoundedCornerShape(GpRadius.md)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = GpType.label, color = GpColor.Foreground)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            singleLine = singleLine,
            textStyle = GpType.body.copy(color = GpColor.Foreground),
            cursorBrush = SolidColor(GpColor.Foreground),
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            interactionSource = interaccion,
            visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
            decorationBox = { campo ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = GpSize.touch)
                        .background(if (enabled) GpColor.Surface else GpColor.Muted, forma)
                        .border(if (enfocado) 1.5.dp else GpSize.stroke, borde, forma)
                        .padding(start = 12.dp, end = if (password) 4.dp else 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (leadingIcon != null) {
                        Icon(painterResource(leadingIcon), null, tint = GpColor.MutedForeground, modifier = Modifier.size(GpSize.iconSm + 2.dp))
                        Spacer(Modifier.width(10.dp))
                    }
                    Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) {
                            Text(placeholder, style = GpType.body, color = GpColor.MutedForeground, maxLines = 1)
                        }
                        campo()
                    }
                    if (password) {
                        GpIconButton(
                            if (visible) R.drawable.lucide_eye_off else R.drawable.lucide_eye,
                            if (visible) "Ocultar contraseña" else "Mostrar contraseña",
                            onClick = { visible = !visible }, variant = GpButtonVariant.Ghost
                        )
                    }
                }
            }
        )
        when {
            error != null -> Text(error, style = GpType.caption, color = GpColor.Danger)
            helper != null -> Text(helper, style = GpType.caption, color = GpColor.MutedForeground)
        }
    }
}

// ───────────────────────────── Tabs (segmentadas, indicador animado) ─────────────────────────────

@Composable
fun GpTabs(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val forma = RoundedCornerShape(GpRadius.md + 2.dp)
    BoxWithConstraints(
        modifier.fillMaxWidth().background(GpColor.Muted, forma).padding(3.dp)
    ) {
        val ancho = maxWidth / options.size
        val desplazamiento by animateDpAsState(ancho * selected, tween(GpMotion.base, easing = GpMotion.easing), label = "tab")
        Box(
            Modifier.offset(x = desplazamiento).width(ancho).height(42.dp)
                .background(GpColor.Surface, RoundedCornerShape(GpRadius.md))
                .border(GpSize.stroke, GpColor.Border, RoundedCornerShape(GpRadius.md))
        )
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, texto ->
                val elegido = i == selected
                val color by animateColorAsState(
                    if (elegido) GpColor.Foreground else GpColor.MutedForeground, tween(GpMotion.base), label = "tabColor"
                )
                Box(
                    Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(GpRadius.md))
                        .clickable(role = Role.Tab) { onSelect(i) }
                        .semantics { this.selected = elegido },
                    contentAlignment = Alignment.Center
                ) {
                    Text(texto, style = GpType.label, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ───────────────────────────── Separador, sección, lista ─────────────────────────────

@Composable
fun GpSeparator(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(GpSize.stroke).background(GpColor.Border))
}

@Composable
fun GpSectionHeader(title: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = GpType.heading, color = GpColor.Foreground, modifier = Modifier.weight(1f))
        trailing()
    }
}

@Composable
fun GpListItem(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    titleMaxLines: Int = 1
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 56.dp)
            .padding(horizontal = GpSpace.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(GpSpace.md))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = GpType.subheading, color = GpColor.Foreground, maxLines = titleMaxLines, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) {
            Spacer(Modifier.width(GpSpace.md))
            trailing()
        }
    }
}

/** Fila etiqueta / valor para fichas de datos. */
@Composable
fun GpKeyValue(label: String, value: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(label, style = GpType.bodySm, color = GpColor.MutedForeground, modifier = Modifier.weight(1f))
        Text(value, style = GpType.bodySm, color = GpColor.Foreground, textAlign = TextAlign.End,
            modifier = Modifier.padding(start = GpSpace.md).weight(1f, fill = false))
    }
}

// ───────────────────────────── Ícono en caja ─────────────────────────────

@Composable
fun GpIconBox(@DrawableRes icon: Int, modifier: Modifier = Modifier, tone: GpTone? = null, size: Dp = 40.dp) {
    val forma = RoundedCornerShape(GpRadius.md)
    Box(
        modifier.size(size)
            .background(tone?.bg ?: GpColor.Surface, forma)
            .border(GpSize.stroke, tone?.border ?: GpColor.Border, forma),
        contentAlignment = Alignment.Center
    ) {
        Icon(painterResource(icon), null, tint = tone?.fg ?: GpColor.Foreground, modifier = Modifier.size(size * 0.48f))
    }
}

// ───────────────────────────── Progreso y métricas ─────────────────────────────

@Composable
fun GpProgress(fraction: Float, modifier: Modifier = Modifier, color: Color = GpColor.Foreground) {
    val f by animateFloatAsState(fraction.coerceIn(0f, 1f), tween(GpMotion.slow, easing = GpMotion.easing), label = "progreso")
    Box(modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(GpColor.Muted)) {
        Box(Modifier.fillMaxWidth(f).height(6.dp).clip(CircleShape).background(color))
    }
}

@Composable
fun GpStat(value: String, label: String, modifier: Modifier = Modifier, valueColor: Color = GpColor.Foreground) {
    Column(modifier) {
        Text(value, style = GpType.metric.copy(fontSize = 20.sp, lineHeight = 26.sp), color = valueColor, maxLines = 1)
        Text(label, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ───────────────────────────── Alerta en línea ─────────────────────────────

@Composable
fun GpAlert(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    tone: GpTone = GpTone.Neutral,
    @DrawableRes icon: Int = R.drawable.lucide_info,
    onClick: (() -> Unit)? = null,
    action: (@Composable () -> Unit)? = null
) {
    GpCard(
        modifier, onClick = onClick,
        borderColor = if (tone == GpTone.Neutral) GpColor.Border else tone.border,
        background = if (tone == GpTone.Neutral) GpColor.Surface else tone.bg,
        contentPadding = PaddingValues(GpSpace.md + 2.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Icon(painterResource(icon), null, tint = tone.fg, modifier = Modifier.padding(top = 1.dp).size(GpSize.iconMd))
            Spacer(Modifier.width(GpSpace.md))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = GpType.subheading, color = tone.fg)
                if (description != null) Text(description, style = GpType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = GpColor.Foreground.copy(alpha = 0.75f))
            }
            if (onClick != null) {
                Icon(painterResource(R.drawable.lucide_chevron_right), null, tint = tone.fg, modifier = Modifier.padding(top = 1.dp).size(GpSize.iconMd))
            }
        }
        if (action != null) {
            Spacer(Modifier.height(GpSpace.md))
            action()
        }
    }
}

// ───────────────────────────── Estado vacío ─────────────────────────────

@Composable
fun GpEmptyState(
    @DrawableRes icon: Int,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null
) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = GpSpace.xl, vertical = GpSpace.xxl + 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(40.dp).background(GpColor.Muted, CircleShape), contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, tint = GpColor.Foreground, modifier = Modifier.size(GpSize.iconMd))
        }
        Spacer(Modifier.height(GpSpace.md))
        Text(title, style = GpType.subheading, color = GpColor.Foreground, textAlign = TextAlign.Center)
        Spacer(Modifier.height(GpSpace.xs))
        Text(description, style = GpType.caption.copy(fontSize = 13.sp, lineHeight = 18.sp), color = GpColor.MutedForeground,
            textAlign = TextAlign.Center)
        if (action != null) {
            Spacer(Modifier.height(GpSpace.lg))
            action()
        }
    }
}

// ───────────────────────────── Avatar, grupos y filas de configuración ─────────────────────────────

@Composable
fun GpAvatar(name: String, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    val partes = name.split(' ', ',').filter { it.isNotBlank() }
    val iniciales = when {
        partes.isEmpty() -> "?"
        partes.size == 1 -> partes[0].take(2)
        else -> "${partes[0].first()}${partes[1].first()}"
    }.uppercase()
    Box(modifier.size(size).background(GpColor.Foreground, CircleShape), contentAlignment = Alignment.Center) {
        Text(iniciales, style = GpType.label.copy(fontWeight = FontWeight.SemiBold), color = GpColor.Surface)
    }
}

/** Título de grupo en mayúsculas pequeñas (OPERACIÓN, CONFIGURACIÓN). */
@Composable
fun GpOverline(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = GpType.overline, color = GpColor.MutedForeground,
        modifier = modifier.padding(start = GpSpace.xs, top = GpSpace.md, bottom = GpSpace.xs))
}

/** Fila de configuración: ícono, título, valor opcional (con tono) y flecha si navega. */
@Composable
fun GpSettingsRow(
    @DrawableRes icon: Int,
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    value: String? = null,
    valueTone: GpTone? = null,
    tint: Color = GpColor.Foreground,
    onClick: (() -> Unit)? = null
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 52.dp)
            .padding(horizontal = GpSpace.lg, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(18.dp))
        Column(Modifier.weight(1f).padding(start = GpSpace.md)) {
            if (subtitle != null) Text(subtitle, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1)
            Text(title, style = if (subtitle != null) GpType.subheading else GpType.bodySm, color = tint,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (value != null) {
            Text(value, style = GpType.micro, color = valueTone?.fg ?: GpColor.MutedForeground, maxLines = 1,
                modifier = Modifier.padding(start = GpSpace.sm))
        }
        if (onClick != null) {
            Icon(painterResource(R.drawable.lucide_chevron_right), null, tint = GpColor.MutedForeground,
                modifier = Modifier.padding(start = GpSpace.sm).size(16.dp))
        }
    }
}

// ───────────────────────────── Barra superior compacta ─────────────────────────────

@Composable
fun GpTopBar(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Column(modifier.fillMaxWidth().background(GpColor.Surface)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp)
                .padding(start = if (onBack != null) GpSpace.xs else GpSpace.gutter, end = GpSpace.sm, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (onBack != null) {
                GpIconButton(R.drawable.lucide_arrow_left, "Volver", onBack, variant = GpButtonVariant.Ghost)
                Spacer(Modifier.width(GpSpace.xs))
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = GpType.title, color = GpColor.Foreground,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) Text(subtitle, style = GpType.caption, color = GpColor.MutedForeground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            actions()
        }
        GpSeparator()
    }
}

// ───────────────────────────── Switch ─────────────────────────────

@Composable
fun GpSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Switch(
        checked = checked, onCheckedChange = onCheckedChange, modifier = modifier,
        colors = SwitchDefaults.colors(
            checkedThumbColor = GpColor.Surface, checkedTrackColor = GpColor.Foreground, checkedBorderColor = GpColor.Foreground,
            uncheckedThumbColor = GpColor.Surface, uncheckedTrackColor = GpColor.BorderStrong, uncheckedBorderColor = GpColor.BorderStrong
        ),
        thumbContent = null
    )
}

// ───────────────────────────── Diálogo ─────────────────────────────

/**
 * Diálogo del sistema: superficie blanca, radio 12, ícono semántico opcional
 * y botones del mismo ancho (Cancelar contorno + acción principal o destructiva).
 * Con [items] muestra una lista de opciones (p. ej. "Navegar con").
 */
@Composable
fun GpDialog(
    title: String,
    description: String?,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    dismissText: String? = "Cancelar",
    destructive: Boolean = false,
    @DrawableRes icon: Int? = null,
    tone: GpTone? = if (destructive) GpTone.Danger else null,
    dismissible: Boolean = true,
    onCancel: () -> Unit = onDismiss,
    items: List<String> = emptyList(),
    onItem: (Int) -> Unit = {}
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(dismissOnBackPress = dismissible, dismissOnClickOutside = dismissible)) {
        val forma = RoundedCornerShape(GpRadius.lg)
        Column(
            Modifier.fillMaxWidth().background(GpColor.Surface, forma).border(GpSize.stroke, GpColor.Border, forma).padding(GpSpace.xl)
        ) {
            if (icon != null) {
                GpIconBox(icon, tone = tone ?: GpTone.Neutral, size = 36.dp)
                Spacer(Modifier.height(GpSpace.lg))
            }
            Text(title, style = GpType.heading.copy(fontWeight = FontWeight.SemiBold), color = GpColor.Foreground)
            if (description != null) {
                Spacer(Modifier.height(6.dp))
                Text(description, style = GpType.caption.copy(fontSize = 13.sp, lineHeight = 19.sp), color = GpColor.MutedForeground)
            }
            if (items.isNotEmpty()) {
                Spacer(Modifier.height(GpSpace.md))
                Column(Modifier.clip(RoundedCornerShape(GpRadius.md)).gpBorde(GpRadius.md)) {
                    items.forEachIndexed { i, texto ->
                        if (i > 0) GpSeparator()
                        GpListItem(texto, trailing = {
                            Icon(painterResource(R.drawable.lucide_chevron_right), null, tint = GpColor.MutedForeground, modifier = Modifier.size(16.dp))
                        }, onClick = { onItem(i) })
                    }
                }
            }
            val hayBotones = dismissText != null || confirmText.isNotEmpty()
            if (hayBotones) {
                Spacer(Modifier.height(GpSpace.xl))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(GpSpace.sm)) {
                    if (dismissText != null) {
                        GpButton(dismissText, onCancel, Modifier.weight(1f), variant = GpButtonVariant.Outline, fullWidth = true)
                    }
                    if (confirmText.isNotEmpty()) {
                        GpButton(confirmText, onConfirm, Modifier.weight(1f),
                            variant = if (destructive) GpButtonVariant.Destructive else GpButtonVariant.Primary, fullWidth = true)
                    }
                }
            }
        }
    }
}

// ───────────────────────────── Bottom sheet ─────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpBottomSheet(onDismiss: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = GpRadius.xl, topEnd = GpRadius.xl),
        containerColor = GpColor.Surface,
        contentColor = GpColor.Foreground,
        tonalElevation = 0.dp,
        scrimColor = GpColor.Scrim,
        dragHandle = {
            Box(Modifier.padding(top = 10.dp, bottom = 6.dp).size(width = 36.dp, height = 4.dp).background(GpColor.BorderStrong, CircleShape))
        }
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = GpSpace.gutter).padding(bottom = GpSpace.xxl)) {
            if (title != null) {
                Text(title, style = GpType.heading, color = GpColor.Foreground, modifier = Modifier.padding(vertical = GpSpace.sm))
            }
            content()
        }
    }
}

/** Contenedor de borde estándar reutilizable por piezas propias de cada pantalla. */
fun Modifier.gpBorde(radio: Dp = GpRadius.lg, color: Color = GpColor.Border, fondo: Color = GpColor.Surface): Modifier {
    val forma = RoundedCornerShape(radio)
    return this.background(fondo, forma).border(BorderStroke(GpSize.stroke, color), forma)
}
