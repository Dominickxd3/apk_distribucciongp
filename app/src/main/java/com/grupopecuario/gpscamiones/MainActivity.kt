package com.grupopecuario.gpscamiones

import com.grupopecuario.gpscamiones.ui.ds.GpDialogo
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.databinding.ActivityMainBinding
import com.grupopecuario.gpscamiones.ui.AdminFragment
import com.grupopecuario.gpscamiones.ui.DashboardFragment
import com.grupopecuario.gpscamiones.ui.HistoryFragment
import com.grupopecuario.gpscamiones.ui.LoginDialogFragment
import com.grupopecuario.gpscamiones.ui.MapFragment
import com.grupopecuario.gpscamiones.ui.gp.AlertasFragment
import com.grupopecuario.gpscamiones.ui.gp.InicioFragment
import com.grupopecuario.gpscamiones.ui.gp.MiRutaFragment
import com.grupopecuario.gpscamiones.ui.gp.PerfilFragment
import com.grupopecuario.gpscamiones.ui.gp.PantallaCarga
import com.grupopecuario.gpscamiones.ui.gp.EstadoOperativo
import com.grupopecuario.gpscamiones.ui.gp.Refrescable
import com.grupopecuario.gpscamiones.auth.AuthManager as Sesiones
import com.grupopecuario.gpscamiones.auth.PermisosSistemas
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val handler = Handler(Looper.getMainLooper())
    private var esperandoAjustesBackground = false
    private var intentoActualizacionMs = -900_000L
    private var versionAvisada = 0

    // Módulos operativos de GP Rutas
    private val inicioFragment by lazy { InicioFragment() }
    private val rutaFragment by lazy { MiRutaFragment() }
    private val alertasFragment by lazy { AlertasFragment() }
    private val perfilFragment by lazy { PerfilFragment() }
    private val mapFragment by lazy { MapFragment() }

    // Sección técnica restringida a Sistemas (pantallas anteriores de GPSCamiones)
    private val dashboardFragment by lazy { DashboardFragment() }
    private val historyFragment by lazy { HistoryFragment() }
    private val adminFragment by lazy { AdminFragment() }

    private var enSistemas = false

    private var activeFragment: Fragment? = null
    private val red by lazy { getSystemService(ConnectivityManager::class.java) }
    private var observandoRed = false
    private val cambiosRed = object : ConnectivityManager.NetworkCallback() {
        private var ultimoEstado: Boolean? = null

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val validada = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (validada == ultimoEstado) return
            ultimoEstado = validada
            CambiosOperativos.notificar()
        }

        override fun onLost(network: Network) {
            ultimoEstado = null
            CambiosOperativos.notificar()
        }
    }
    private var leyendoInsignia = false
    private var cambioProgramado = false
    private val refrescarPorCambio = Runnable {
        cambioProgramado = false
        actualizarInsigniaAlertas()
        val visible = activeFragment
        (visible as? Refrescable)?.refrescar()
        (visible as? MapFragment)?.actualizarMapaConDatosSQLite()
    }

    // Respaldo para antigüedad de lecturas y pantallas técnicas que siguen consultando periódicamente.
    private val actualizadorPeriodico = object : Runnable {
        override fun run() {
            refrescarPantallaActiva()
            com.grupopecuario.gpscamiones.checklist.AvisosSupervisor.enSegundoPlano(this@MainActivity)
            handler.postDelayed(this, 10_000L)
        }
    }

    // Contrato para permisos de ubicación en primer plano
    private var avisoUbicacionMostrado = false
    private var avisoBateriaMostrado = false
    private val ajustesUbicacion = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) {
        refrescarPantallaActiva()
    }

    private val permisosGPS = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { resultados ->
        val fino = resultados[Manifest.permission.ACCESS_FINE_LOCATION] ?: false
        val aproximado = resultados[Manifest.permission.ACCESS_COARSE_LOCATION] ?: false

        if (fino) {
            evaluarPermisoSegundoPlanoEIniciar()
        } else if (aproximado) {
            mostrarDialogoExplicativo(
                "Ubicación precisa necesaria",
                "Activa la ubicación precisa para registrar correctamente el recorrido del camión.",
                abrirAjustes = true
            )
        } else {
            mostrarDialogoExplicativo(
                "Permiso de Ubicación Necesario",
                "GPSCamiones necesita acceso a la ubicación precisa para registrar el recorrido del camión.",
                abrirAjustes = true
            )
        }
    }

    // Contrato para permiso de ubicación en segundo plano (Android 10+)
    private val permisoBackground = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        Log.i("GPSCamiones", "Resultado permiso ACCESS_BACKGROUND_LOCATION: $concedido")
        activarSeguimientoDirecto()
    }

    // Contrato para permiso de notificaciones (Android 13+)
    private val permisoNotificacion = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { concedido ->
        if (!concedido) {
            Log.w("GPSCamiones", "Permiso de notificaciones denegado por el usuario")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        configurarVentanaEInsets()
        configurarNavegacion()
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                CambiosOperativos.flujo.collect {
                    if (!cambioProgramado) {
                        cambioProgramado = true
                        handler.postDelayed(refrescarPorCambio, 80L)
                    }
                }
            }
        }
        solicitarPermisoNotificaciones()
        // El supervisor recibe avisos aunque su celular no tenga activo el seguimiento GPS.
        if (com.grupopecuario.gpscamiones.checklist.AvisosSupervisor.aplica(this)) VigilanteGPS.programar(this)
        procesarIntentoAutoInicio(intent)
        exigirSesionIniciada()
        if (savedInstanceState == null && AuthManager.getInstance(this).isUserLoggedIn) {
            val app = applicationContext
            PantallaCarga.mostrar(this, PantallaCarga.primerNombre(AuthManager.getInstance(this).getCurrentSession().displayName)) {
                // Abre SQLite y lee la jornada antes de mostrar Inicio
                EstadoOperativo.cargar(app)
                com.grupopecuario.gpscamiones.datos.RegistroOperativo.getInstance(app).paradasConAlerta()
            }
        }
    }

    /**
     * Verifica sesión al retomar la activity (ej. después de cerrar sesión desde Admin).
     * Si no hay sesión válida, redirige al LoginActivity.
     */
    fun exigirSesionIniciada() {
        if (AuthManager.getInstance(this).isUserLoggedIn) return
        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    /** Refresca la pantalla visible después de un login correcto. */
    fun sesionIniciada() {
        refrescarPantallaActiva()
    }

    private fun configurarVentanaEInsets() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.statusBarColor = ContextCompat.getColor(this, R.color.ds_surface)
            window.navigationBarColor = ContextCompat.getColor(this, R.color.ds_surface)
        }

        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true // Iconos oscuros sobre fondo claro minimalista
            isAppearanceLightNavigationBars = true // Iconos oscuros en barra de navegación clara
        }

        ViewCompat.setOnApplyWindowInsetsListener(binding.rootLayout) { _, insets ->
            val statusBar = insets.getInsets(WindowInsetsCompat.Type.statusBars())
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())

            val topInset = maxOf(statusBar.top, cutout.top)
            val bottomInset = maxOf(navBar.bottom, cutout.bottom)

            // Espaciado dinámico superior para no superponer la barra de estado o notch
            binding.navHostContainer.setPadding(0, topInset, 0, 0)

            // Espaciado dinámico inferior para no superponer la píldora de gestos de Android
            binding.bottomNavigation.setPadding(0, 0, 0, bottomInset)

            insets
        }
    }

    private fun configurarNavegacion() {
        // Se empieza en Inicio. Las otras pestañas se crean al abrirlas.
        val anteriores = supportFragmentManager.fragments
        supportFragmentManager.beginTransaction()
            .setReorderingAllowed(true)
            .apply { anteriores.forEach { remove(it) } }
            .add(R.id.nav_host_container, inicioFragment, "inicio")
            .commitNow()
        activeFragment = inicioFragment

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                when {
                    enSistemas -> salirDeSistemas()
                    activeFragment != inicioFragment -> binding.bottomNavigation.selectedItemId = R.id.menu_inicio
                    else -> { isEnabled = false; onBackPressedDispatcher.onBackPressed(); isEnabled = true }
                }
            }
        })

        binding.bottomNavigation.setOnItemSelectedListener { item ->
            if (enSistemas && !tieneAccesoTecnico()) {
                salirDeSistemas()
                return@setOnItemSelectedListener false
            }
            when (item.itemId) {
                R.id.menu_inicio -> { cambiarFragmento(inicioFragment); true }
                R.id.menu_ruta -> { cambiarFragmento(rutaFragment); true }
                R.id.menu_alertas -> { cambiarFragmento(alertasFragment); true }
                R.id.menu_perfil -> { cambiarFragmento(perfilFragment); true }
                R.id.menu_salir_sistemas -> { salirDeSistemas(); false }
                R.id.menu_dashboard -> {
                    cambiarFragmento(dashboardFragment)
                    true
                }
                R.id.menu_map -> {
                    cambiarFragmento(mapFragment)
                    true
                }
                R.id.menu_history -> {
                    cambiarFragmento(historyFragment)
                    true
                }
                R.id.menu_admin -> {
                    cambiarFragmento(adminFragment)
                    true
                }
                else -> false
            }
        }
    }

    private fun cambiarFragmento(nuevo: Fragment) {
        if (activeFragment == nuevo) return

        val transaction = supportFragmentManager.beginTransaction().setReorderingAllowed(true)
            .setCustomAnimations(R.anim.gp_pestana_entrar, R.anim.gp_pestana_salir)
        activeFragment?.let { transaction.hide(it).setMaxLifecycle(it, Lifecycle.State.STARTED) }
        if (nuevo.isAdded) transaction.show(nuevo)
        else transaction.add(R.id.nav_host_container, nuevo, nuevo.javaClass.name)
        transaction.setMaxLifecycle(nuevo, Lifecycle.State.RESUMED).commitNow()
        activeFragment = nuevo

        actualizarInsigniaAlertas()
    }

    fun navegarAMapa() {
        binding.bottomNavigation.selectedItemId = R.id.menu_map
    }

    fun irAAlertas() {
        binding.bottomNavigation.selectedItemId = R.id.menu_alertas
    }

    companion object {
        private const val EXTRA_VER_RUTA = "ver_ruta"
        /** Vuelve a la lista de pedidos, sin importar desde qué pantalla se abrió el detalle. */
        fun abrirMiRuta(context: android.content.Context) = context.startActivity(
            Intent(context, MainActivity::class.java).putExtra(EXTRA_VER_RUTA, true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
    }

    fun irAMiRuta() {
        binding.bottomNavigation.selectedItemId = R.id.menu_ruta
    }

    private fun tieneAccesoTecnico(): Boolean =
        PermisosSistemas.puedeAbrirConfiguracionTecnica(Sesiones.getInstance(this).getCurrentSession())

    fun entrarASistemas() {
        if (!tieneAccesoTecnico()) {
            Toast.makeText(this, "Configuración técnica disponible solo para administradores.", Toast.LENGTH_LONG).show()
            return
        }
        enSistemas = true
        binding.bottomNavigation.menu.clear()
        binding.bottomNavigation.inflateMenu(R.menu.menu_sistemas)
        binding.bottomNavigation.selectedItemId = R.id.menu_dashboard
        cambiarFragmento(dashboardFragment)
    }

    /** Cerrar sesión: disponible para todos, con confirmación (el GPS sigue registrando en el celular). */
    fun cerrarSesion() {
        val sesion = Sesiones.getInstance(this).getCurrentSession()
        GpDialogo.Builder(this)
            .setTitle("¿Cerrar sesión?")
            .setMessage("Se cerrará la sesión de ${sesion.displayName.ifBlank { sesion.username }}. " +
                "El seguimiento GPS autorizado continuará guardando información en el dispositivo. " +
                "La sincronización se reanudará al iniciar sesión.")
            .setDestructivo(R.drawable.lucide_log_out)
            .setPositiveButton("Cerrar sesión") { _, _ ->
                Sesiones.getInstance(this).logout()
                exigirSesionIniciada()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    fun salirDeSistemas() {
        enSistemas = false
        binding.bottomNavigation.menu.clear()
        binding.bottomNavigation.inflateMenu(R.menu.menu_gp)
        binding.bottomNavigation.selectedItemId = R.id.menu_perfil
        cambiarFragmento(perfilFragment)
    }

    private fun actualizarInsigniaAlertas() {
        if (enSistemas || leyendoInsignia) return
        leyendoInsignia = true
        Thread {
            val n = try {
                com.grupopecuario.gpscamiones.datos.RegistroOperativo.getInstance(this).contarAlertasSinResponder()
            } catch (e: Exception) { 0 }
            runOnUiThread {
                leyendoInsignia = false
                if (enSistemas || isFinishing) return@runOnUiThread
                if (n > 0) binding.bottomNavigation.getOrCreateBadge(R.id.menu_alertas).number = n
                else binding.bottomNavigation.removeBadge(R.id.menu_alertas)
            }
        }.start()
    }

    fun abrirDialogoLogin() {
        val dialog = LoginDialogFragment.newInstance(
            onSuccess = {
                refrescarPantallaActiva()
                adminFragment.refrescar()
                Toast.makeText(this, "Autenticación exitosa", Toast.LENGTH_SHORT).show()
            }
        )
        dialog.show(supportFragmentManager, LoginDialogFragment.TAG)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        procesarIntentoAutoInicio(intent)
    }

    private fun procesarIntentoAutoInicio(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_VER_RUTA, false) == true) {
            intent.removeExtra(EXTRA_VER_RUTA)
            irAMiRuta()
        }
        val autoIniciar = intent?.getBooleanExtra("auto_iniciar", false) ?: false
        if (autoIniciar) {
            Log.i("GPSCamiones", "MainActivity abierta desde aviso de recuperación. Intentando auto-inicio.")
            if (tienePermisoUbicacion()) {
                activarSeguimientoDirecto()
            } else {
                solicitarInicioSeguimiento()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        com.grupopecuario.gpscamiones.operacion.EscuchaCambios.iniciar(this, "pantalla")
        handler.post(actualizadorPeriodico)
        try {
            red?.registerDefaultNetworkCallback(cambiosRed)
            observandoRed = red != null
        } catch (e: RuntimeException) {
            Log.w("GPSCamiones", "No se pudo observar la conexión en pantalla", e)
        }
    }

    override fun onResume() {
        super.onResume()
        val contexto = applicationContext
        Thread {
            EstadoUbicacionMovil.registrar(contexto)
            if (OperacionRepository.hayInternet(contexto)) {
                GPSSyncClient(contexto).sincronizarEstadosUbicacion()
            }
        }.start()
        if (enSistemas && !tieneAccesoTecnico()) salirDeSistemas()
        val prefs = getSharedPreferences(GPSLocationService.PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(GPSLocationService.KEY_ENABLED, false) &&
            (!tienePermisoUbicacion() || !tienePermisoBackground() || !tienePermisoNotificaciones())
        ) {
            esperandoAjustesBackground = false
            mostrarDialogoExplicativo(
                "Revisa los permisos de seguimiento",
                "En Ajustes, activa Ubicación precisa, Permitir todo el tiempo para reanudar después de reiniciar y las Notificaciones para ver los avisos del GPS.",
                abrirAjustes = true
            )
            return
        }
        // Sin esta excepción Samsung/Android pueden dormir o cerrar el GPS cuando
        // nadie abre la app. Se pide una vez por apertura hasta que se conceda.
        if (prefs.getBoolean(GPSLocationService.KEY_ENABLED, false) && !avisoBateriaMostrado &&
            !VigilanteGPS.sinRestriccionDeBateria(this)
        ) {
            avisoBateriaMostrado = true
            GpDialogo.Builder(this)
                .setTitle("Permitir GPS sin restricción de batería")
                .setIcono(R.drawable.lucide_locate_fixed)
                .setMessage(
                    "Para que el camión siga enviando su ubicación aunque nadie abra la app, " +
                        "el celular debe permitir que GPSCamiones funcione sin restricción de batería.\n\n" +
                        "En la siguiente pantalla elige \"Permitir\"."
                )
                .setPositiveButton("Continuar") { _, _ ->
                    try {
                        startActivity(
                            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                                .setData(Uri.parse("package:$packageName"))
                        )
                    } catch (e: Exception) {
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
                .setNegativeButton("Ahora no", null)
                .show()
            return
        }
        if (esperandoAjustesBackground) {
            esperandoAjustesBackground = false
            activarSeguimientoDirecto()
        } else if (GPSLocationService.ubicacionActivada(this)) {
            avisoUbicacionMostrado = false
        } else if (prefs.getBoolean(GPSLocationService.KEY_ENABLED, false) && !avisoUbicacionMostrado) {
            solicitarActivarUbicacion()
        } else {
            revisarActualizacion()
        }
    }

    private fun revisarActualizacion() {
        if (BuildConfig.DEBUG || !Sesiones.getInstance(this).getCurrentSession().isAuthenticated ||
            !OperacionRepository.hayInternet(this)) return
        val ahora = android.os.SystemClock.elapsedRealtime()
        if (ahora - intentoActualizacionMs < 900_000L) return
        intentoActualizacionMs = ahora
        val base = OperacionRepository.urlBase(ConfigManager.getInstance(this))
        Thread {
            val version = ActualizacionApp.buscar(base) ?: return@Thread
            runOnUiThread {
                if (isFinishing || isDestroyed || !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                    || version.codigo <= versionAvisada) return@runOnUiThread
                versionAvisada = version.codigo
                GpDialogo.Builder(this)
                    .setTitle("Actualización disponible")
                    .setMessage("La versión ${version.nombre} de RUTAS GP está disponible.")
                    .setNegativeButton("Más tarde", null)
                    .setPositiveButton("Descargar") { _, _ ->
                        try {
                            startActivity(Intent(Intent.ACTION_VIEW, version.descarga))
                        } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(this, "No se encontró un navegador para descargar la actualización.", Toast.LENGTH_LONG).show()
                        }
                    }
                    .show()
            }
        }.start()
    }

    override fun onStop() {
        com.grupopecuario.gpscamiones.operacion.EscuchaCambios.detener("pantalla")
        handler.removeCallbacks(actualizadorPeriodico)
        handler.removeCallbacks(refrescarPorCambio)
        cambioProgramado = false
        if (observandoRed) {
            red?.unregisterNetworkCallback(cambiosRed)
            observandoRed = false
        }
        super.onStop()
    }

    private fun refrescarPantallaActiva() {
        actualizarInsigniaAlertas()
        (activeFragment as? Refrescable)?.refrescar()
    }

    // Verificación de Permisos
    fun tienePermisoUbicacion(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun tienePermisoBackground(): Boolean {
        return if (Build.VERSION.SDK_INT >= 29) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.ACCESS_BACKGROUND_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun tienePermisoNotificaciones(): Boolean {
        return if (Build.VERSION.SDK_INT >= 33) {
            ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun solicitarPermisoNotificaciones() {
        if (Build.VERSION.SDK_INT >= 33 && !tienePermisoNotificaciones()) {
            permisoNotificacion.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // Flujo de inicio de seguimiento
    fun solicitarInicioSeguimiento() {
        if (tienePermisoUbicacion()) {
            if (GPSLocationService.isServiceRunning && !GPSLocationService.ubicacionActivada(this)) {
                solicitarActivarUbicacion()
            } else {
                evaluarPermisoSegundoPlanoEIniciar()
            }
        } else {
            permisosGPS.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    private fun evaluarPermisoSegundoPlanoEIniciar() {
        if (Build.VERSION.SDK_INT >= 29 && !tienePermisoBackground()) {
            GpDialogo.Builder(this)
                .setTitle("Recuperación y Rastreo Continuo")
                .setMessage(
                    "Para que el rastreo continúe con la pantalla bloqueada o tras un reinicio del camión, se recomienda autorizar la ubicación 'Permitir todo el tiempo'.\n\n¿Deseas configurarlo ahora?"
                )
                .setPositiveButton("Configurar") { _, _ ->
                    if (Build.VERSION.SDK_INT == 29) {
                        permisoBackground.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
                    } else {
                        esperandoAjustesBackground = true
                        startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                        )
                    }
                }
                .setNegativeButton("Continuar en primer plano") { _, _ ->
                    activarSeguimientoDirecto()
                }
                .setCancelable(false)
                .show()
        } else {
            activarSeguimientoDirecto()
        }
    }

    private fun solicitarActivarUbicacion() {
        avisoUbicacionMostrado = true
        val solicitud = LocationSettingsRequest.Builder()
            .addLocationRequest(LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10000L).build())
            .build()
        LocationServices.getSettingsClient(this).checkLocationSettings(solicitud)
            .addOnFailureListener(this) { error ->
                if (GPSLocationService.ubicacionActivada(this)) return@addOnFailureListener
                if (error is ResolvableApiException) {
                    ajustesUbicacion.launch(IntentSenderRequest.Builder(error.resolution).build())
                } else {
                    GpDialogo.Builder(this)
                        .setTitle(GPSLocationService.MENSAJE_UBICACION_DESACTIVADA)
                        .setPositiveButton("Abrir ajustes") { _, _ ->
                            startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                }
            }
    }

    private fun activarSeguimientoDirecto() {
        val prefs = getSharedPreferences(GPSLocationService.PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(GPSLocationService.KEY_ENABLED, true)
            .putString(GPSLocationService.KEY_ESTADO, GPSLocationService.ESTADO_INICIANDO)
            .putString(GPSLocationService.KEY_ESTADO_DETALLE, "Inicio solicitado por el usuario")
            .putLong(GPSLocationService.KEY_ULTIMO_CAMBIO_ESTADO_MS, System.currentTimeMillis())
            .apply()

        try {
            val intent = Intent(this, GPSLocationService::class.java).apply {
                action = GPSLocationService.ACTION_START
            }
            ContextCompat.startForegroundService(this, intent)
            if (!GPSLocationService.ubicacionActivada(this)) {
                solicitarActivarUbicacion()
            }
        } catch (error: Exception) {
            Log.e("GPSCamiones", "Error al iniciar Foreground Service", error)
            prefs.edit()
                .putBoolean(GPSLocationService.KEY_ENABLED, false)
                .putString(GPSLocationService.KEY_ESTADO, GPSLocationService.ESTADO_ERROR_RECUPERACION)
                .putString(GPSLocationService.KEY_ESTADO_DETALLE, "Error al iniciar: ${error.message}")
                .putLong(GPSLocationService.KEY_ULTIMO_CAMBIO_ESTADO_MS, System.currentTimeMillis())
                .apply()
            Toast.makeText(this, "Error al iniciar servicio: ${error.message}", Toast.LENGTH_LONG).show()
        }
        refrescarPantallaActiva()
    }

    // Detención autorizada del servicio
    fun confirmarYDetenerSeguimiento() {
        GpDialogo.Builder(this)
            .setTitle("¿Detener el seguimiento GPS?")
            .setDestructivo(R.drawable.lucide_pause)
            .setMessage("¿Estás seguro de que deseas detener la telemetría del camión? Se pausará el guardado de posiciones en la base de datos.")
            .setPositiveButton("Detener") { _, _ ->
                ejecutarDetencionSeguimiento()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    fun mostrarDialogoAutorizacionDetencion() {
        GpDialogo.Builder(this)
            .setTitle("Autorización Requerida")
            .setMessage("Para evitar interrupciones de telemetría no autorizadas por conductores o terceros, se requiere autorización de Supervisor o Administrador para detener el rastreo.")
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun ejecutarDetencionSeguimiento() {
        val prefs = getSharedPreferences(GPSLocationService.PREFS, Context.MODE_PRIVATE)
        prefs.edit()
            .putBoolean(GPSLocationService.KEY_ENABLED, false)
            .putString(GPSLocationService.KEY_ESTADO, GPSLocationService.ESTADO_DETENIDO)
            .putString(GPSLocationService.KEY_ESTADO_DETALLE, "Detenido por usuario autorizado")
            .putLong(GPSLocationService.KEY_ULTIMO_CAMBIO_ESTADO_MS, System.currentTimeMillis())
            .apply()

        val stopIntent = Intent(this, GPSLocationService::class.java).apply {
            action = GPSLocationService.ACTION_STOP
        }

        try {
            startService(stopIntent)
        } catch (e: Exception) {
            stopService(stopIntent)
        }

        Toast.makeText(this, "Seguimiento GPS detenido", Toast.LENGTH_SHORT).show()
        refrescarPantallaActiva()
    }

    private fun mostrarDialogoExplicativo(
        titulo: String,
        mensaje: String,
        abrirAjustes: Boolean = false
    ) {
        val builder = GpDialogo.Builder(this)
            .setTitle(titulo)
            .setMessage(mensaje)
            .setPositiveButton("Aceptar") { _, _ ->
                if (abrirAjustes) {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", packageName, null)
                    }
                    startActivity(intent)
                }
            }

        if (abrirAjustes) {
            builder.setNegativeButton("Cancelar", null)
        }
        builder.show()
    }

    override fun onDestroy() {
        handler.removeCallbacks(actualizadorPeriodico)
        super.onDestroy()
    }
}
