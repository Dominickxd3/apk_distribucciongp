package com.grupopecuario.gpscamiones

import androidx.compose.foundation.Image
import com.grupopecuario.gpscamiones.ui.ds.*
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.credentials.CredentialManager
import androidx.credentials.CredentialManagerCallback
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.auth.AuthRepository
import com.grupopecuario.gpscamiones.auth.AuthResult
import com.grupopecuario.gpscamiones.ui.gp.BotonPrincipal
import com.grupopecuario.gpscamiones.ui.gp.GpColores
import com.grupopecuario.gpscamiones.ui.gp.GpTema

/**
 * Inicio de sesión de GP Rutas.
 *  - Usuario y contraseña del ERP (funciona hoy contra /api/mobile/auth/login).
 *  - Cuenta Google corporativa con Credential Manager: el idToken se envía a la web, que
 *    decide si la cuenta está autorizada y emite su propio JWT. El idToken no se guarda.
 * La sesión resultante se guarda cifrada (AuthManager / EncryptedSharedPreferences).
 */
class LoginActivity : AppCompatActivity() {

    private lateinit var authRepository: AuthRepository

    private val cargando = mutableStateOf(false)
    private val error = mutableStateOf<String?>(null)

    private val googleConfigurado get() = BuildConfig.GOOGLE_WEB_CLIENT_ID.isNotBlank()
    /** En release el botón solo aparece si Sistemas configuró el ID de cliente. */
    private val mostrarGoogle get() = googleConfigurado || BuildConfig.DEBUG

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Solo en desarrollo: "adb shell am start -n <app>/.LoginActivity --ez vista_previa true"
        // muestra la pantalla sin cerrar la sesión activa (para revisar el diseño).
        val vistaPrevia = BuildConfig.DEBUG && intent.getBooleanExtra("vista_previa", false)
        if (!vistaPrevia && AuthManager.getInstance(this).isUserLoggedIn) {
            irAlInicio()
            return
        }
        authRepository = AuthRepository(this)

        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true
        @Suppress("DEPRECATION")
        window.statusBarColor = ContextCompat.getColor(this, R.color.ds_surface)

        // El login es obligatorio: Atrás no vuelve a ninguna pantalla
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() { moveTaskToBack(true) }
        })

        setContentView(ComposeView(this).apply { setContent { GpTema { Pantalla() } } })
    }

    @Composable
    private fun Pantalla() {
        var usuario by remember { mutableStateOf("") }
        var clave by remember { mutableStateOf("") }
        var mostrarRecuperacion by rememberSaveable { mutableStateOf(false) }
        var verClave by remember { mutableStateOf(false) }
        val foco = LocalFocusManager.current
        val ocupado = cargando.value

        fun ingresar() {
            foco.clearFocus()
            when {
                usuario.isBlank() -> error.value = "Ingrese su usuario."
                clave.isBlank() -> error.value = "Ingrese su contraseña."
                else -> {
                    error.value = null
                    cargando.value = true
                    authRepository.login(usuario, clave) { procesar(it) }
                }
            }
        }

        BoxWithConstraints(
            Modifier.fillMaxSize().background(GpColor.Surface)
                .statusBarsPadding().navigationBarsPadding().imePadding(),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 520.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                    .heightIn(min = maxHeight).padding(horizontal = 24.dp)
            ) {
                Spacer(Modifier.height(24.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Image(painterResource(R.drawable.logo_gp), null, modifier = Modifier.size(48.dp))
                    Column {
                        Text(getString(R.string.app_name), style = GpType.heading, color = GpColor.Foreground)
                        Text("Grupo Pecuario", style = GpType.bodySm, color = GpColor.MutedForeground)
                        Text("Distribución y entregas", style = GpType.caption, color = GpColor.MutedForeground)
                    }
                }
                Spacer(Modifier.height(20.dp))
                GpSeparator(Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.weight(0.4f))
                Text("Iniciar sesión", style = GpType.display, color = GpColor.Foreground,
                    textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(24.dp))

                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    GpInput(
                        value = usuario, onValueChange = { usuario = it; error.value = null },
                        label = "Usuario o correo", placeholder = "Ingresa tu usuario", enabled = !ocupado,
                        leadingIcon = R.drawable.lucide_user,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next)
                    )
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                        GpInput(
                            value = clave, onValueChange = { clave = it; error.value = null },
                            label = "Contraseña", placeholder = "Ingresa tu contraseña", password = true, enabled = !ocupado,
                            leadingIcon = R.drawable.lucide_lock,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { ingresar() })
                        )
                        TextButton(
                            onClick = { foco.clearFocus(); mostrarRecuperacion = true },
                            enabled = !ocupado
                        ) {
                            Text("¿Olvidaste tu contraseña?", style = GpType.bodySm)
                        }
                    }

                    error.value?.let {
                        GpAlert(it, tone = GpTone.Danger, icon = R.drawable.lucide_circle_alert)
                    }

                    Box(contentAlignment = Alignment.CenterEnd) {
                        GpButton(
                            if (ocupado) "Verificando acceso…" else "Ingresar", { ingresar() },
                            size = GpButtonSize.Lg, loading = ocupado, fullWidth = true
                        )
                        if (!ocupado) {
                            Icon(painterResource(R.drawable.lucide_arrow_right), null,
                                tint = GpColor.OnPrimary, modifier = Modifier.padding(end = 14.dp).size(16.dp))
                        }
                    }

                    if (mostrarGoogle) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            GpSeparator(Modifier.weight(1f))
                            Text("o", style = GpType.caption, color = GpColor.MutedForeground,
                                modifier = Modifier.padding(horizontal = 12.dp))
                            GpSeparator(Modifier.weight(1f))
                        }
                        BotonGoogle(habilitado = !ocupado) { ingresarConGoogle() }
                    }
                }

                Spacer(Modifier.height(24.dp))
                Spacer(Modifier.weight(0.6f))
                Text(
                    "Grupo Pecuario S.A.C. · Versión ${BuildConfig.VERSION_NAME}",
                    style = GpType.caption, color = GpColor.MutedForeground, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 18.dp)
                )
            }
        }

        if (mostrarRecuperacion) {
            DialogoRecuperacion(onDismiss = { mostrarRecuperacion = false })
        }
    }

    @Composable
    private fun DialogoRecuperacion(onDismiss: () -> Unit) {
        val verde = Color(0xFF12843B)
        Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
            Column(
                Modifier.padding(horizontal = 16.dp).widthIn(max = 440.dp).fillMaxWidth()
                    .background(GpColor.Surface, RoundedCornerShape(GpRadius.md))
                    .verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("¿Olvidaste tu contraseña?", Modifier.weight(1f),
                        style = GpType.heading, color = GpColor.Foreground)
                    IconButton(onClick = onDismiss) {
                        Icon(painterResource(R.drawable.lucide_x), "Cerrar", tint = GpColor.MutedForeground)
                    }
                }
                Spacer(Modifier.height(16.dp))
                Box(Modifier.size(56.dp).background(Color(0xFFDCFCE7), CircleShape),
                    contentAlignment = Alignment.Center) {
                    Icon(painterResource(R.drawable.ic_whatsapp), null,
                        tint = verde, modifier = Modifier.size(26.dp))
                }
                Spacer(Modifier.height(12.dp))
                Text("Para recuperar tu contraseña, comunícate con el área de Sistemas por WhatsApp.",
                    style = GpType.bodySm, color = GpColor.MutedForeground, textAlign = TextAlign.Center)
                Spacer(Modifier.height(10.dp))
                Text("+51 922 386 045", style = GpType.display, color = GpColor.Foreground, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { abrirWhatsAppSistemas() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(GpRadius.md),
                    colors = ButtonDefaults.buttonColors(containerColor = verde, contentColor = Color.White)
                ) {
                    Icon(painterResource(R.drawable.ic_whatsapp), null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Escribir por WhatsApp", style = GpType.label, textAlign = TextAlign.Center)
                }
            }
        }
    }

    private fun abrirWhatsAppSistemas() {
        val mensaje = "Hola, necesito ayuda para recuperar mi contraseña de Rutas GP."
        val enlace = Uri.parse("https://wa.me/51922386045").buildUpon()
            .appendQueryParameter("text", mensaje)
            .build()
        try {
            startActivity(Intent(Intent.ACTION_VIEW, enlace))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, "No se pudo abrir el enlace de WhatsApp.", Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun BotonGoogle(habilitado: Boolean, alPulsar: () -> Unit) {
        GpButton(
            "Ingresar con Google", alPulsar, variant = GpButtonVariant.Outline, size = GpButtonSize.Lg,
            icon = com.google.android.gms.base.R.drawable.googleg_standard_color_18,
            enabled = habilitado, fullWidth = true, iconTint = androidx.compose.ui.graphics.Color.Unspecified
        )
    }

    private fun ingresarConGoogle() {
        if (!googleConfigurado) {
            error.value = "El acceso con Google aún no está configurado en esta versión (falta el ID de cliente de Google). " +
                "Ingrese con su usuario del ERP."
            return
        }
        error.value = null
        cargando.value = true
        val opcion = GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
        val solicitud = GetCredentialRequest.Builder().addCredentialOption(opcion).build()
        CredentialManager.create(this).getCredentialAsync(
            this, solicitud, null, ContextCompat.getMainExecutor(this),
            object : CredentialManagerCallback<GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    val credencial = result.credential
                    if (credencial is CustomCredential &&
                        credencial.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        val google = try { GoogleIdTokenCredential.createFrom(credencial.data) } catch (e: Exception) { null }
                        if (google == null) {
                            fallarGoogle("No se pudo leer la cuenta de Google.")
                        } else {
                            authRepository.loginGoogle(google.idToken) { procesar(it) }
                        }
                    } else {
                        fallarGoogle("Tipo de cuenta no admitido.")
                    }
                }

                override fun onError(e: GetCredentialException) {
                    android.util.Log.w("GPRutas", "Google: ${e.javaClass.simpleName} type=${e.type} msg=${e.message}")
                    val detalle = "${e.type} ${e.message}"
                    when {
                        // Google rechaza la app: falta el cliente Android (paquete + SHA-1) en Google Cloud.
                        detalle.contains("28444") || detalle.contains("Developer console", ignoreCase = true) ->
                            fallarGoogle("Google no reconoce esta versión de la app (falta registrar su huella SHA-1 en Google Cloud). " +
                                "Comuníquese con Sistemas o use su usuario del ERP.")
                        e is NoCredentialException -> fallarGoogle("No hay una cuenta de Google disponible en este celular.")
                        e is GetCredentialCancellationException -> cargando.value = false
                        else -> fallarGoogle("No se pudo iniciar sesión con Google (${e.javaClass.simpleName}). " +
                            "Intente de nuevo o use su usuario del ERP.")
                    }
                }
            }
        )
    }

    private fun fallarGoogle(mensaje: String) {
        cargando.value = false
        error.value = mensaje
    }

    private fun procesar(resultado: AuthResult) {
        cargando.value = false
        when (resultado) {
            is AuthResult.Success -> irAlInicio()
            is AuthResult.Failure -> error.value = resultado.errorMessage
            is AuthResult.BackendUnavailable -> error.value = resultado.detalle
            is AuthResult.Loading -> Unit
        }
    }

    private fun irAlInicio() {
        startActivity(Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        })
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        finish()
    }
}
