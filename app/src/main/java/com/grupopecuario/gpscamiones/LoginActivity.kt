package com.grupopecuario.gpscamiones

import android.content.Intent
import android.os.Bundle
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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

        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
        @Suppress("DEPRECATION")
        window.statusBarColor = ContextCompat.getColor(this, R.color.primary_petrol)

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

        Column(
            Modifier.fillMaxSize().background(GpColores.Fondo).verticalScroll(rememberScrollState()).imePadding()
        ) {
            // Cabecera de marca
            Column(
                Modifier.fillMaxWidth().background(GpColores.Petroleo).statusBarsPadding()
                    .padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 56.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.size(76.dp).background(Color.White.copy(alpha = .12f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(painterResource(R.drawable.ic_truck), null, tint = Color.White, modifier = Modifier.size(42.dp))
                }
                Spacer(Modifier.height(16.dp))
                Text("GP Rutas", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Grupo Pecuario · Distribución", fontSize = 15.sp, color = Color.White.copy(alpha = .8f))
            }

            // Tarjeta de acceso, superpuesta a la cabecera
            Column(
                Modifier.padding(horizontal = 18.dp).offset(y = (-32).dp)
                    .background(GpColores.Superficie, RoundedCornerShape(20.dp)).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Iniciar sesión", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = GpColores.Texto)
                Text("Use su cuenta corporativa asignada por Grupo Pecuario.", fontSize = 14.sp, color = GpColores.TextoSecundario)

                if (mostrarGoogle) {
                    BotonGoogle(habilitado = !ocupado) { ingresarConGoogle() }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        HorizontalDivider(Modifier.weight(1f), color = GpColores.Borde)
                        Text("  o con su usuario del ERP  ", fontSize = 13.sp, color = GpColores.TextoSecundario)
                        HorizontalDivider(Modifier.weight(1f), color = GpColores.Borde)
                    }
                }

                OutlinedTextField(
                    value = usuario, onValueChange = { usuario = it; error.value = null },
                    label = { Text("Usuario o correo") }, singleLine = true, enabled = !ocupado,
                    leadingIcon = { Icon(painterResource(R.drawable.ic_person), null, tint = GpColores.PetroleoClaro) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, imeAction = ImeAction.Next),
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = clave, onValueChange = { clave = it; error.value = null },
                    label = { Text("Contraseña") }, singleLine = true, enabled = !ocupado,
                    visualTransformation = if (verClave) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        TextButton(onClick = { verClave = !verClave }) {
                            Text(if (verClave) "Ocultar" else "Ver", color = GpColores.PetroleoClaro)
                        }
                    },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { ingresar() }),
                    shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()
                )

                error.value?.let {
                    Text(
                        it, fontSize = 14.sp, color = GpColores.Rojo,
                        modifier = Modifier.fillMaxWidth().background(GpColores.RojoFondo, RoundedCornerShape(10.dp)).padding(12.dp)
                    )
                }

                if (ocupado) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp), horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(24.dp), color = GpColores.Petroleo, strokeWidth = 3.dp)
                        Spacer(Modifier.width(12.dp))
                        Text("Verificando acceso…", fontSize = 15.sp, color = GpColores.TextoSecundario)
                    }
                } else {
                    BotonPrincipal("Ingresar") { ingresar() }
                }
            }

            Text(
                "Acceso solo para personal autorizado. La ubicación del vehículo se registra durante la jornada de distribución.",
                fontSize = 12.sp, color = GpColores.TextoSecundario, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp)
            )
            Text(
                "Versión ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = GpColores.TextoSecundario.copy(alpha = .7f),
                textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp)
            )
        }
    }

    @Composable
    private fun BotonGoogle(habilitado: Boolean, alPulsar: () -> Unit) {
        androidx.compose.material3.OutlinedButton(
            onClick = alPulsar, enabled = habilitado,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, GpColores.Borde)
        ) {
            Box(
                Modifier.size(24.dp).background(Color(0xFFF1F5F9), RoundedCornerShape(50)),
                contentAlignment = Alignment.Center
            ) { Text("G", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF4285F4)) }
            Spacer(Modifier.width(10.dp))
            Text("Continuar con Google", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = GpColores.Texto)
        }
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
                    when (e) {
                        is GetCredentialCancellationException -> cargando.value = false
                        is NoCredentialException -> fallarGoogle("No hay una cuenta de Google disponible en este celular.")
                        else -> fallarGoogle("No se pudo iniciar sesión con Google. Intente de nuevo o use su usuario del ERP.")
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
