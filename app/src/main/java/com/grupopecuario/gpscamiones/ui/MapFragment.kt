package com.grupopecuario.gpscamiones.ui

import com.grupopecuario.gpscamiones.ui.ds.GpDialogo
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.location.Location
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.grupopecuario.gpscamiones.GPSDatabaseHelper
import com.grupopecuario.gpscamiones.R
import com.grupopecuario.gpscamiones.UltimaUbicacion
import com.grupopecuario.gpscamiones.databinding.FragmentMapBinding
import com.grupopecuario.gpscamiones.despacho.Destino
import com.grupopecuario.gpscamiones.despacho.EstadoDespacho
import com.grupopecuario.gpscamiones.despacho.EstadoDestino
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import com.grupopecuario.gpscamiones.ui.gp.EstadoOperativo
import com.grupopecuario.gpscamiones.ui.gp.Formato
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import java.util.concurrent.Executors

/**
 * Mapa de ruta: ubicación del vehículo (este celular), destinos numerados del
 * despacho y panel inferior con el próximo cliente.
 *
 * Rendimiento: el mapa se crea una sola vez. El vehículo y los destinos son dos
 * fuentes GeoJSON con una capa de símbolos cada una; en cada ciclo solo se
 * reemplaza el punto del vehículo, y los destinos solo cuando cambia su estado.
 * No se dibuja ninguna línea de ruta: la web aún no envía la geometría por calles,
 * y unir los clientes con rectas sería inventar el recorrido.
 */
class MapFragment : Fragment() {

    companion object {
        private const val INTERVALO_MS = 3_000L
        /** Cada cuántos ciclos se relee el despacho y el estado del GPS (~12 s). */
        private const val CICLOS_DESPACHO = 4
        private const val SENAL_VIEJA_MS = 60_000L
        private const val SIN_SENAL_MS = 120_000L
        private const val ZOOM_INICIAL = 16.0

        // Orientación: solo si el vehículo avanza y las dos posiciones son buenas
        private const val VELOCIDAD_RUMBO_MPS = 2.8f      // ~10 km/h
        private const val PRECISION_RUMBO_M = 25f
        private const val DISTANCIA_RUMBO_M = 8f
        private const val SEPARACION_RUMBO_MS = 30_000L

        private const val FUENTE_VEHICULO = "gp-vehiculo"
        private const val FUENTE_DESTINOS = "gp-destinos"
        private const val CAPA_VEHICULO = "gp-vehiculo-capa"
        private const val CAPA_DESTINOS = "gp-destinos-capa"
        private const val IMG_PUNTO = "gp-veh-punto"
        private const val IMG_FLECHA = "gp-veh-flecha"
        private const val IMG_SIMULADA = "gp-veh-simulada"

        private const val ESTILO = "https://tiles.openfreemap.org/styles/liberty"
        private const val PAQUETE_GOOGLE_MAPS = "com.google.android.apps.maps"
        private const val PAQUETE_WAZE = "com.waze"
    }

    /** Cómo se dibuja cada destino. El orden define qué marcador queda encima. */
    private enum class Tipo(val prioridad: Int) { ATENDIDO(1), PENDIENTE(2), INCIDENCIA(3), SIGUIENTE(4) }

    private var _binding: FragmentMapBinding? = null
    private val binding get() = _binding!!

    private var mapa: MapLibreMap? = null
    private var estilo: Style? = null
    private val lector = Executors.newSingleThreadExecutor()
    private val principal = Handler(Looper.getMainLooper())
    private lateinit var panel: BottomSheetBehavior<View>

    private var ultima: UltimaUbicacion? = null
    private var rumbo: Float? = null
    private var estado: EstadoOperativo? = null
    private var firmaDestinos = ""
    private var firmaVehiculo = ""
    private var proximo: Destino? = null
    private var seguir = true
    private var primeraVez = true
    private var encuadrado = false
    private var ciclo = 0
    private var leyendo = false
    private var refrescoPendiente = false
    private var pulso: ObjectAnimator? = null

    private val repetir = object : Runnable {
        override fun run() {
            leer()
            principal.postDelayed(this, INTERVALO_MS)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMapBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        configurarPanel()
        binding.btnSeguir.setOnClickListener {
            seguir = !seguir
            mostrarSeguimiento()
            if (seguir) centrar(animar = true)
        }
        binding.fabRecenter.setOnClickListener { centrar(animar = true) }
        binding.btnNavegar.setOnClickListener { proximo?.let { elegirNavegador(it) } }
        mostrarSeguimiento()
        mostrarAntiguedad()
        mostrarPanel()

        binding.mapView.onCreate(savedInstanceState)
        binding.mapView.getMapAsync { map ->
            mapa = map
            map.uiSettings.isRotateGesturesEnabled = false
            map.uiSettings.isTiltGesturesEnabled = false
            map.uiSettings.isCompassEnabled = false
            map.setStyle(Style.Builder().fromUri(ESTILO)) { style ->
                estilo = style
                prepararCapas(style)
                _binding?.tvMapSinInternet?.visibility = View.GONE
                firmaDestinos = ""
                firmaVehiculo = ""
                dibujarDestinos()
                dibujarVehiculo()
                acomodarAtribucion()
            }
            // Si la persona mueve el mapa con el dedo, se deja de seguir al vehículo
            map.addOnCameraMoveStartedListener { motivo ->
                if (motivo == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE && seguir) {
                    seguir = false
                    mostrarSeguimiento()
                }
            }
            binding.mapView.addOnDidFailLoadingMapListener { error ->
                Log.w("GPSCamiones", "No se pudo cargar el mapa: $error")
                principal.post { _binding?.tvMapSinInternet?.visibility = View.VISIBLE }
            }
        }
    }

    /** Compatibilidad: MainActivity la llama al volver a esta pestaña. */
    fun actualizarMapaConDatosSQLite() = leer(forzarDespacho = true)

    // ---------- Lectura de datos (en segundo plano) ----------

    private fun leer(forzarDespacho: Boolean = false) {
        if (_binding == null || !isResumed || isHidden) return
        val ctx = context?.applicationContext ?: return
        if (leyendo) {
            refrescoPendiente = refrescoPendiente || forzarDespacho
            return
        }
        leyendo = true
        val conDespacho = forzarDespacho || ciclo % CICLOS_DESPACHO == 0 || estado == null
        ciclo++
        lector.execute {
            val posiciones = try {
                GPSDatabaseHelper.getInstance(ctx).obtenerUbicacionesRecientes(2)
            } catch (e: Exception) {
                Log.e("GPSCamiones", "No se pudo leer la ubicación del celular", e); emptyList()
            }
            val nuevoEstado = if (conDespacho) {
                try { EstadoOperativo.cargar(ctx) } catch (e: Exception) {
                    Log.e("GPSCamiones", "No se pudo leer el despacho para el mapa", e); null
                }
            } else null
            val sinInternet = !OperacionRepository.hayInternet(ctx)
            val nuevoRumbo = calcularRumbo(posiciones)
            principal.post {
                leyendo = false
                val necesitaRefresco = refrescoPendiente
                refrescoPendiente = false
                if (_binding == null || !isResumed || isHidden) return@post
                ultima = posiciones.firstOrNull()
                rumbo = nuevoRumbo
                if (nuevoEstado != null) estado = nuevoEstado
                binding.tvMapSinInternet.visibility = if (sinInternet) View.VISIBLE else View.GONE
                mostrarAntiguedad()
                mostrarEstadoGps()
                if (nuevoEstado != null) {
                    mostrarPanel()
                    dibujarDestinos()
                }
                dibujarVehiculo()
                if (necesitaRefresco) leer(forzarDespacho = true)
            }
        }
    }

    /**
     * Rumbo en grados a partir de las dos últimas posiciones guardadas. Solo se
     * devuelve si es confiable: el vehículo avanza, ambas lecturas son precisas,
     * recientes entre sí y separadas lo suficiente. Si no, se muestra solo el punto.
     */
    private fun calcularRumbo(p: List<UltimaUbicacion>): Float? {
        if (p.size < 2) return null
        val (a, b) = p[0] to p[1]
        if (a.esSimulada || b.esSimulada) return null
        if ((a.velocidad ?: 0f) < VELOCIDAD_RUMBO_MPS) return null
        if (a.precision > PRECISION_RUMBO_M || b.precision > PRECISION_RUMBO_M) return null
        if (a.fechaGPS - b.fechaGPS !in 1..SEPARACION_RUMBO_MS) return null
        val r = FloatArray(2)
        Location.distanceBetween(b.latitud, b.longitud, a.latitud, a.longitud, r)
        if (r[0] < DISTANCIA_RUMBO_M) return null
        return (r[1] + 360f) % 360f
    }

    // ---------- Encabezado y chip de antigüedad ----------

    private fun mostrarEstadoGps() {
        val e = estado ?: return
        val p = ultima
        val ahora = System.currentTimeMillis()
        binding.tvPlaca.text = e.placa.ifBlank { "Sin vehículo asignado" }
        val (texto, color, fondo) = when {
            !e.seguimientoActivo -> Triple(e.motivoGpsInactivo ?: "GPS inactivo", R.color.mapa_peligro, R.color.mapa_peligro_suave)
            p?.esSimulada == true -> Triple("Ubicación simulada", R.color.mapa_peligro, R.color.mapa_peligro_suave)
            p == null || ahora - p.fechaGPS > SIN_SENAL_MS -> Triple("Sin señal GPS", R.color.mapa_alerta, R.color.mapa_alerta_suave)
            e.conexion == EstadoOperativo.Conexion.SIN_INTERNET -> Triple("Sin internet", R.color.mapa_alerta, R.color.mapa_alerta_suave)
            e.conexion == EstadoOperativo.Conexion.ENVIO_DETENIDO -> Triple("Envío detenido", R.color.mapa_peligro, R.color.mapa_peligro_suave)
            else -> Triple("GPS activo", R.color.mapa_exito, R.color.mapa_exito_suave)
        }
        val ctx = requireContext()
        binding.tvGps.text = texto
        binding.tvGps.setTextColor(ContextCompat.getColor(ctx, color))
        binding.puntoGps.background.mutate().setTint(ContextCompat.getColor(ctx, color))
        binding.chipGps.backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, fondo))
        binding.chipGps.contentDescription = "Estado del GPS: $texto"
    }

    private fun mostrarAntiguedad() {
        val p = ultima
        val ahora = System.currentTimeMillis()
        val (texto, color, vivo) = when {
            p == null -> Triple("Buscando señal GPS…", R.color.mapa_texto_sec, false)
            p.esSimulada -> Triple("Ubicación simulada", R.color.mapa_peligro, false)
            ahora - p.fechaGPS <= SENAL_VIEJA_MS -> Triple("En vivo · ${hace(ahora - p.fechaGPS)}", R.color.mapa_exito, true)
            else -> Triple("Última ubicación ${hace(ahora - p.fechaGPS)}", R.color.mapa_alerta, false)
        }
        binding.tvMapEstado.text = texto
        binding.puntoVivo.background.mutate().setTint(ContextCompat.getColor(requireContext(), color))
        animarPulso(false) // el chip de antigüedad está oculto: sin animación
    }

    private fun hace(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return when {
            s < 5 -> "ahora"
            s < 60 -> "hace $s s"
            s < 3600 -> "hace ${s / 60} min"
            else -> "a las ${Formato.hora(System.currentTimeMillis() - ms)}"
        }
    }

    private fun animarPulso(activo: Boolean) {
        val punto = _binding?.puntoVivo ?: return
        if (activo && pulso == null) {
            pulso = ObjectAnimator.ofFloat(punto, View.ALPHA, 1f, 0.3f).apply {
                duration = 900
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                start()
            }
        } else if (!activo && pulso != null) {
            pulso?.cancel()
            pulso = null
            punto.alpha = 1f
        }
    }

    private fun mostrarSeguimiento() {
        val ctx = context ?: return
        binding.btnSeguir.imageTintList = ColorStateList.valueOf(
            ContextCompat.getColor(ctx, if (seguir) R.color.mapa_superficie else R.color.mapa_primario)
        )
        binding.btnSeguir.backgroundTintList = ColorStateList.valueOf(
            ContextCompat.getColor(ctx, if (seguir) R.color.mapa_acento else R.color.mapa_superficie)
        )
        binding.btnSeguir.contentDescription =
            if (seguir) "Seguimiento de cámara activado. Toca para desactivar" else "Seguimiento de cámara desactivado. Toca para activar"
    }

    // ---------- Panel inferior ----------

    private fun configurarPanel() {
        panel = BottomSheetBehavior.from(binding.panel)
        panel.isHideable = false
        panel.isFitToContents = true
        panel.state = BottomSheetBehavior.STATE_COLLAPSED
        panel.addBottomSheetCallback(object : BottomSheetBehavior.BottomSheetCallback() {
            override fun onStateChanged(hoja: View, nuevo: Int) {
                acomodarControles()
                if (nuevo == BottomSheetBehavior.STATE_COLLAPSED || nuevo == BottomSheetBehavior.STATE_EXPANDED) {
                    acomodarAtribucion()
                }
            }

            override fun onSlide(hoja: View, desplazamiento: Float) = acomodarControles()
        })
        // El panel se reubica después de su layout (BottomSheetBehavior lo desplaza),
        // por eso se mide en el siguiente cuadro y no dentro del propio layout.
        binding.panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            binding.panel.post {
                acomodarControles()
                acomodarAtribucion()
            }
        }
        binding.filaTitulo.setOnClickListener {
            if (panel.isDraggable) {
                panel.state = if (panel.state == BottomSheetBehavior.STATE_EXPANDED)
                    BottomSheetBehavior.STATE_COLLAPSED else BottomSheetBehavior.STATE_EXPANDED
            }
        }
    }

    /** Altura del panel colapsado = asa + bloque principal (se recalcula al cambiar el contenido). */
    private fun ajustarAlturaPanel() {
        binding.panel.post {
            val b = _binding ?: return@post
            val asa = if (b.asa.visibility == View.VISIBLE) b.asa.height else 0
            panel.peekHeight = asa + b.bloqueColapsado.height
            if (!panel.isDraggable) panel.state = BottomSheetBehavior.STATE_COLLAPSED
            acomodarControles()
            acomodarAtribucion()
        }
    }

    /** Los botones flotantes quedan siempre justo encima del panel. */
    private fun acomodarControles() {
        val b = _binding ?: return
        val alto = b.raizMapa.height
        if (alto == 0) return
        b.controles.translationY = (b.panel.top - alto).toFloat().coerceAtMost(0f)
        // Con el panel expandido, los botones se desvanecen para no tapar el encabezado del mapa
        val recorrido = (alto - panel.peekHeight).toFloat()
        val subido = if (recorrido <= 0f) 0f else ((alto - b.panel.top) - panel.peekHeight) / recorrido
        val alfa = (1f - subido.coerceIn(0f, 1f) * 2.5f).coerceIn(0f, 1f)
        b.controles.alpha = alfa
        b.controles.visibility = if (alfa < 0.05f) View.INVISIBLE else View.VISIBLE
    }

    /** La atribución de OpenStreetMap/MapLibre se mantiene visible sobre el panel. */
    private fun acomodarAtribucion() {
        val b = _binding ?: return
        val map = mapa ?: return
        val ui = map.uiSettings
        // Los botones flotantes van en columna a la derecha: el logo queda a la izquierda,
        // justo encima del panel y alineado con el botón inferior.
        val abajo = (b.raizMapa.height - b.panel.top).coerceAtLeast(0) + dp(10)
        ui.setLogoMargins(ui.logoMarginLeft, ui.logoMarginTop, ui.logoMarginRight, abajo)
        ui.setAttributionMargins(ui.attributionMarginLeft, ui.attributionMarginTop, ui.attributionMarginRight, abajo)
    }

    private fun mostrarPanel() {
        val ctx = context ?: return
        val e = estado
        val d = e?.despacho
        val destinos = (d as? EstadoDespacho.Disponible)?.despacho?.destinos.orEmpty().sortedBy { it.orden }
        val sig = e?.resumen?.proximo
        proximo = sig

        when {
            d is EstadoDespacho.Disponible && destinos.isNotEmpty() && sig != null -> {
                val est = e.estados[sig.id] ?: EstadoDestino.PENDIENTE
                binding.icPanel.setImageResource(R.drawable.lucide_map_pin)
                binding.icPanel.imageTintList = color(R.color.mapa_acento)
                binding.tvPanelAntetitulo.visibility = View.VISIBLE
                binding.tvPanelAntetitulo.text = "Próximo destino · %02d de %02d".format(sig.orden, destinos.size)
                binding.tvPanelTitulo.text = sig.clienteNombre
                binding.icEstadoPanel.visibility = View.GONE
                binding.tvPanelMensaje.visibility = View.GONE
                binding.btnNavegar.visibility = View.VISIBLE

                binding.tvDireccion.text = sig.direccion ?: "Dirección no registrada"
                binding.tvCarga.text = carga(sig)
                val (c, f) = coloresEstado(est)
                binding.tvEstadoDestino.text = if (est == EstadoDestino.SIGUIENTE) "Pendiente" else est.etiqueta
                binding.tvEstadoDestino.setTextColor(ContextCompat.getColor(ctx, c))
                binding.tvEstadoDestino.backgroundTintList = color(f)

                val despues = destinos.filter { it.orden > sig.orden && !(e.estados[it.id] ?: EstadoDestino.PENDIENTE).atendido }.take(3)
                binding.tvDespuesTitulo.visibility = if (despues.isEmpty()) View.GONE else View.VISIBLE
                binding.listaDespues.removeAllViews()
                despues.forEach { binding.listaDespues.addView(filaDespues(ctx, it)) }
                habilitarDetalle(true)
            }
            d is EstadoDespacho.Disponible && (e.resumen?.pendientes ?: 0) > 0 -> {
                binding.icPanel.setImageResource(R.drawable.lucide_map_pin)
                binding.icPanel.imageTintList = color(R.color.mapa_acento)
                binding.tvPanelAntetitulo.visibility = View.VISIBLE
                binding.tvPanelAntetitulo.text = d.despacho.etiqueta
                binding.tvPanelTitulo.text = "${e.resumen?.pendientes} por entregar"
                binding.icEstadoPanel.visibility = View.GONE
                binding.tvPanelMensaje.visibility = View.VISIBLE
                val sinUbicar = destinos.count { !it.tieneCoordenadas }
                binding.tvPanelMensaje.text = "Elige el pedido en Mi ruta." +
                    if (sinUbicar == 0) "" else " $sinUbicar sin ubicación en el mapa: usa su dirección."
                binding.btnNavegar.visibility = View.GONE
                habilitarDetalle(false)
            }
            d is EstadoDespacho.Disponible && destinos.isNotEmpty() -> {
                binding.icPanel.setImageResource(R.drawable.lucide_circle_check)
                binding.icPanel.imageTintList = color(R.color.mapa_exito)
                binding.tvPanelAntetitulo.visibility = View.VISIBLE
                binding.tvPanelAntetitulo.text = d.despacho.etiqueta
                binding.tvPanelTitulo.text = "Ruta completada"
                binding.icEstadoPanel.visibility = View.GONE
                binding.tvPanelMensaje.visibility = View.VISIBLE
                binding.tvPanelMensaje.text = "Todos los pedidos de tu camión están cerrados."
                binding.btnNavegar.visibility = View.GONE
                habilitarDetalle(false)
            }
            else -> {
                binding.icPanel.setImageResource(R.drawable.lucide_truck)
                binding.icPanel.imageTintList = color(R.color.mapa_primario)
                binding.tvPanelAntetitulo.visibility = View.GONE
                binding.tvPanelTitulo.text = "Ubicación del vehículo"
                binding.tvPanelMensaje.visibility = View.VISIBLE
                binding.tvPanelMensaje.text = when (d) {
                    is EstadoDespacho.Error -> d.mensaje
                    is EstadoDespacho.SinVehiculo -> "Sin vehículo asignado. Comuníquese con Distribución."
                    else -> "Sin ruta asignada. Los destinos aparecerán cuando Distribución publique tu despacho."
                }
                binding.icEstadoPanel.visibility = View.GONE
                binding.btnNavegar.visibility = View.GONE
                habilitarDetalle(false)
            }
        }
        ajustarAlturaPanel()
    }

    private fun habilitarDetalle(si: Boolean) {
        binding.bloqueDetalle.visibility = if (si) View.VISIBLE else View.GONE
        binding.asa.visibility = if (si) View.VISIBLE else View.GONE
        panel.isDraggable = si
        if (!si) panel.state = BottomSheetBehavior.STATE_COLLAPSED
    }

    private fun carga(d: Destino): String = buildList {
        if (d.guias.isNotEmpty()) add("${d.guias.size} ${if (d.guias.size == 1) "guía" else "guías"}")
        else if (d.pedidos.isNotEmpty()) add("${d.pedidos.size} ${if (d.pedidos.size == 1) "pedido" else "pedidos"}")
        if (d.pesoKg > 0) add(Formato.kg(d.pesoKg))
    }.joinToString(" · ").ifBlank { "Sin carga registrada" }

    private fun filaDespues(ctx: Context, d: Destino): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(40)
        addView(TextView(ctx).apply {
            text = "%02d".format(d.orden)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ContextCompat.getColor(ctx, R.color.mapa_primario))
            gravity = Gravity.CENTER
            background = ContextCompat.getDrawable(ctx, R.drawable.bg_mapa_pildora)
            backgroundTintList = ColorStateList.valueOf(ContextCompat.getColor(ctx, R.color.mapa_fondo))
            layoutParams = LinearLayout.LayoutParams(dp(32), dp(26))
        })
        addView(TextView(ctx).apply {
            text = d.clienteNombre
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(ContextCompat.getColor(ctx, R.color.mapa_primario))
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = dp(10) }
        })
    }

    private fun coloresEstado(e: EstadoDestino): Pair<Int, Int> = when (tipo(e)) {
        Tipo.ATENDIDO -> R.color.mapa_exito to R.color.mapa_exito_suave
        Tipo.INCIDENCIA -> R.color.mapa_peligro to R.color.mapa_peligro_suave
        Tipo.SIGUIENTE -> R.color.mapa_acento to R.color.mapa_acento_suave
        Tipo.PENDIENTE -> R.color.mapa_texto_sec to R.color.mapa_fondo
    }

    // ---------- Navegación externa ----------

    private fun elegirNavegador(d: Destino) {
        val ctx = context ?: return
        val pm = ctx.packageManager
        val apps = listOf("Google Maps" to PAQUETE_GOOGLE_MAPS, "Waze" to PAQUETE_WAZE).filter { (_, paquete) ->
            pm.getLaunchIntentForPackage(paquete) != null
        }
        when (apps.size) {
            0 -> abrir(Intent(Intent.ACTION_VIEW, uriGeo(d)))
            1 -> abrir(intentNavegacion(d, apps[0].second))
            else -> GpDialogo.Builder(ctx)
                .setTitle("Navegar con")
                .setItems(apps.map { it.first }.toTypedArray()) { _, i -> abrir(intentNavegacion(d, apps[i].second)) }
                .setNegativeButton("Cancelar", null)
                .show()
        }
    }

    private fun intentNavegacion(d: Destino, paquete: String): Intent {
        val lat = d.latitud
        val lon = d.longitud
        val dir = Uri.encode(d.direccion ?: d.clienteNombre)
        val uri = if (paquete == PAQUETE_WAZE) {
            if (lat != null && lon != null) Uri.parse("https://waze.com/ul?ll=$lat,$lon&navigate=yes")
            else Uri.parse("https://waze.com/ul?q=$dir&navigate=yes")
        } else {
            if (lat != null && lon != null) Uri.parse("google.navigation:q=$lat,$lon&mode=d")
            else Uri.parse("google.navigation:q=$dir&mode=d")
        }
        return Intent(Intent.ACTION_VIEW, uri).setPackage(paquete)
    }

    private fun uriGeo(d: Destino): Uri {
        val lat = d.latitud
        val lon = d.longitud
        return if (lat != null && lon != null) Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(d.clienteNombre)})")
        else Uri.parse("geo:0,0?q=${Uri.encode(d.direccion ?: d.clienteNombre)}")
    }

    private fun abrir(intent: Intent) {
        try {
            startActivity(intent)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(requireContext(), "No hay una aplicación de navegación instalada.", Toast.LENGTH_LONG).show()
        }
    }

    // ---------- Capas del mapa ----------

    private fun prepararCapas(style: Style) {
        val ctx = requireContext()
        style.addImage(IMG_PUNTO, iconoVehiculo(ctx, conFlecha = false, simulada = false))
        style.addImage(IMG_FLECHA, iconoVehiculo(ctx, conFlecha = true, simulada = false))
        style.addImage(IMG_SIMULADA, iconoVehiculo(ctx, conFlecha = false, simulada = true))
        style.addSource(GeoJsonSource(FUENTE_DESTINOS, FeatureCollection.fromFeatures(emptyList())))
        style.addSource(GeoJsonSource(FUENTE_VEHICULO, FeatureCollection.fromFeatures(emptyList())))
        style.addLayer(
            SymbolLayer(CAPA_DESTINOS, FUENTE_DESTINOS).withProperties(
                PropertyFactory.iconImage(Expression.get("img")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
                PropertyFactory.symbolSortKey(Expression.get("z"))
            )
        )
        style.addLayer(
            SymbolLayer(CAPA_VEHICULO, FUENTE_VEHICULO).withProperties(
                PropertyFactory.iconImage(Expression.get("img")),
                PropertyFactory.iconRotate(Expression.get("rumbo")),
                PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true)
            )
        )
    }

    /** Mueve el vehículo reemplazando un único punto (no recrea el mapa ni las capas). */
    private fun dibujarVehiculo() {
        val style = estilo ?: return
        if (!style.isFullyLoaded) return
        val p = ultima ?: return
        val r = rumbo
        val img = when {
            p.esSimulada -> IMG_SIMULADA
            r != null -> IMG_FLECHA
            else -> IMG_PUNTO
        }
        val firma = "${p.latitud},${p.longitud},$img,${r?.toInt()}"
        if (firma != firmaVehiculo) {
            firmaVehiculo = firma
            val f = Feature.fromGeometry(Point.fromLngLat(p.longitud, p.latitud)).apply {
                addStringProperty("img", img)
                addNumberProperty("rumbo", r ?: 0f)
            }
            style.getSourceAs<GeoJsonSource>(FUENTE_VEHICULO)?.setGeoJson(f)
        }
        if (primeraVez) {
            primeraVez = false
            centrar(animar = false)
        } else if (seguir) {
            centrar(animar = true)
        }
    }

    /** Redibuja los destinos solo cuando cambia el despacho o el estado de algún cliente. */
    private fun dibujarDestinos() {
        val style = estilo ?: return
        if (!style.isFullyLoaded) return
        val e = estado ?: return
        val destinos = (e.despacho as? EstadoDespacho.Disponible)?.despacho?.destinos.orEmpty()
            .filter { it.tieneCoordenadas }
        val firma = destinos.joinToString("|") { "${it.id}:${e.estados[it.id]}" }
        if (firma == firmaDestinos) return
        firmaDestinos = firma
        val ctx = requireContext()
        val features = destinos.map { d ->
            val t = tipo(e.estados[d.id] ?: EstadoDestino.PENDIENTE)
            val clave = "gp-dest-${t.name}-${d.orden}"
            if (style.getImage(clave) == null) style.addImage(clave, iconoDestino(ctx, t, d.orden))
            Feature.fromGeometry(Point.fromLngLat(d.longitud!!, d.latitud!!)).apply {
                addStringProperty("img", clave)
                addNumberProperty("z", t.prioridad)
            }
        }
        style.getSourceAs<GeoJsonSource>(FUENTE_DESTINOS)?.setGeoJson(FeatureCollection.fromFeatures(features))
        encuadrarProximo()
    }

    /**
     * La primera vez que llega un despacho, muestra juntos el vehículo y el próximo
     * destino; luego el seguimiento conserva ese zoom.
     */
    private fun encuadrarProximo() {
        if (encuadrado) return
        val map = mapa ?: return
        val b = _binding ?: return
        val p = ultima ?: return
        val sig = proximo ?: return
        val lat = sig.latitud ?: return
        val lon = sig.longitud ?: return
        encuadrado = true
        // Encuadre simétrico alrededor del vehículo: al seguirlo (centrado) el destino sigue visible
        val limites = LatLngBounds.Builder()
            .include(LatLng(p.latitud, p.longitud))
            .include(LatLng(lat, lon))
            .include(LatLng(2 * p.latitud - lat, 2 * p.longitud - lon))
            .build()
        val margen = dp(64)
        val abajo = (b.raizMapa.height - b.panel.top).coerceAtLeast(0) + margen
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(limites, margen, margen, margen, abajo))
        primeraVez = false
    }

    private fun tipo(e: EstadoDestino): Tipo = when (e) {
        EstadoDestino.ENTREGADO -> Tipo.ATENDIDO
        EstadoDestino.PARCIAL, EstadoDestino.RECHAZADO, EstadoDestino.NO_REALIZADO -> Tipo.INCIDENCIA
        EstadoDestino.SIGUIENTE, EstadoDestino.LLEGADA_REGISTRADA -> Tipo.SIGUIENTE
        EstadoDestino.PENDIENTE -> Tipo.PENDIENTE
    }

    private fun centrar(animar: Boolean) {
        val map = mapa ?: return
        val p = ultima ?: return
        val b = _binding ?: return
        val zoom = if (map.cameraPosition.zoom < 9) ZOOM_INICIAL else map.cameraPosition.zoom
        // El centro visible queda por encima del panel inferior
        val abajo = (b.raizMapa.height - b.panel.top).coerceAtLeast(0).toDouble()
        val update = CameraUpdateFactory.newCameraPosition(
            CameraPosition.Builder()
                .target(LatLng(p.latitud, p.longitud))
                .zoom(zoom)
                .padding(0.0, 0.0, 0.0, abajo)
                .build()
        )
        if (animar) map.animateCamera(update, 600) else map.moveCamera(update)
    }

    // ---------- Íconos (se crean una sola vez y se guardan en el estilo) ----------

    private fun iconoVehiculo(ctx: Context, conFlecha: Boolean, simulada: Boolean): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val tam = (44 * d).toInt()
        val c = tam / 2f
        val bmp = Bitmap.createBitmap(tam, tam, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val base = ContextCompat.getColor(ctx, if (simulada) R.color.mapa_peligro else R.color.mapa_vehiculo)
        p.color = base
        p.alpha = 45
        canvas.drawCircle(c, c, c, p)
        p.color = android.graphics.Color.argb(50, 0, 0, 0)
        canvas.drawCircle(c, c + d, 12 * d, p)
        p.color = android.graphics.Color.WHITE
        canvas.drawCircle(c, c, 12 * d, p)
        p.color = base
        canvas.drawCircle(c, c, 9 * d, p)
        if (conFlecha) {
            p.color = android.graphics.Color.WHITE
            val flecha = Path().apply {
                moveTo(c, c - 5.5f * d)
                lineTo(c + 4.5f * d, c + 4.5f * d)
                lineTo(c, c + 2f * d)
                lineTo(c - 4.5f * d, c + 4.5f * d)
                close()
            }
            canvas.drawPath(flecha, p)
        }
        return bmp
    }

    private fun iconoDestino(ctx: Context, t: Tipo, orden: Int): Bitmap {
        val d = ctx.resources.displayMetrics.density
        val radio = (if (t == Tipo.SIGUIENTE) 17 else 14) * d
        val tam = ((radio + 6 * d) * 2).toInt()
        val c = tam / 2f
        val bmp = Bitmap.createBitmap(tam, tam, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val primario = ContextCompat.getColor(ctx, R.color.mapa_primario)
        val (relleno, borde, texto) = when (t) {
            Tipo.PENDIENTE -> Triple(android.graphics.Color.WHITE, primario, primario)
            Tipo.SIGUIENTE -> Triple(ContextCompat.getColor(ctx, R.color.mapa_acento), android.graphics.Color.WHITE, android.graphics.Color.WHITE)
            Tipo.ATENDIDO -> Triple(ContextCompat.getColor(ctx, R.color.mapa_exito), android.graphics.Color.WHITE, android.graphics.Color.WHITE)
            Tipo.INCIDENCIA -> Triple(ContextCompat.getColor(ctx, R.color.mapa_peligro), android.graphics.Color.WHITE, android.graphics.Color.WHITE)
        }
        if (t == Tipo.SIGUIENTE) {
            p.color = relleno
            p.alpha = 50
            canvas.drawCircle(c, c, radio + 6 * d, p)
        }
        p.color = android.graphics.Color.argb(55, 0, 0, 0)
        canvas.drawCircle(c, c + 1.5f * d, radio, p)
        p.color = borde
        canvas.drawCircle(c, c, radio, p)
        p.color = relleno
        canvas.drawCircle(c, c, radio - 2.5f * d, p)

        if (t == Tipo.ATENDIDO) {
            // Visto bueno: además del color, la forma indica "atendido"
            p.color = texto
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.6f * d
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            canvas.drawPath(Path().apply {
                moveTo(c - 5.5f * d, c + 0.5f * d)
                lineTo(c - 1.5f * d, c + 4.5f * d)
                lineTo(c + 6f * d, c - 4f * d)
            }, p)
        } else {
            p.style = Paint.Style.FILL
            p.color = texto
            p.typeface = Typeface.DEFAULT_BOLD
            p.textAlign = Paint.Align.CENTER
            p.textSize = (if (t == Tipo.SIGUIENTE) 14 else 12) * d
            val y = c - (p.descent() + p.ascent()) / 2
            canvas.drawText(orden.toString(), c, y, p)
        }
        if (t == Tipo.INCIDENCIA) {
            // Insignia "!" para no depender solo del color rojo
            val bx = c + radio * 0.72f
            val by = c - radio * 0.72f
            p.style = Paint.Style.FILL
            p.color = android.graphics.Color.WHITE
            canvas.drawCircle(bx, by, 6 * d, p)
            p.color = ContextCompat.getColor(ctx, R.color.mapa_peligro)
            canvas.drawCircle(bx, by, 4.6f * d, p)
            p.color = android.graphics.Color.WHITE
            p.textSize = 8 * d
            p.textAlign = Paint.Align.CENTER
            canvas.drawText("!", bx, by - (p.descent() + p.ascent()) / 2, p)
        }
        return bmp
    }

    private fun color(id: Int) = ColorStateList.valueOf(ContextCompat.getColor(requireContext(), id))
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    // ---------- Ciclo de vida obligatorio de MapView ----------

    override fun onStart() {
        super.onStart()
        binding.mapView.onStart()
    }

    override fun onResume() {
        super.onResume()
        binding.mapView.onResume()
        ciclo = 0
        principal.removeCallbacks(repetir)
        principal.post(repetir)
    }

    override fun onPause() {
        principal.removeCallbacks(repetir)
        animarPulso(false)
        binding.mapView.onPause()
        super.onPause()
    }

    override fun onStop() {
        binding.mapView.onStop()
        super.onStop()
    }

    override fun onLowMemory() {
        super.onLowMemory()
        binding.mapView.onLowMemory()
    }

    override fun onDestroyView() {
        principal.removeCallbacks(repetir)
        pulso?.cancel()
        pulso = null
        estilo = null
        mapa = null
        binding.mapView.onDestroy()
        super.onDestroyView()
        _binding = null
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        _binding?.mapView?.onSaveInstanceState(outState)
    }
}
