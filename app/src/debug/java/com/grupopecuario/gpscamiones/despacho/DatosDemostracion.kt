package com.grupopecuario.gpscamiones.despacho

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Despacho ilustrativo para revisar las pantallas. SOLO existe en la compilación
 * debug (src/debug); la release usa src/release/.../DatosDemostracion.kt, que no
 * contiene datos. Se activa desde Sistemas → "Datos de demostración".
 */
object DatosDemostracion {
    const val disponible = true

    fun despacho(placa: String): Despacho {
        val hoy = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val clientes = listOf(
            Triple("BODEGA LA ESQUINA DE DOÑA MARGARITA", "Av. Los Olivos 120, San Martín de Porres", -11.9890 to -77.0610),
            Triple("DISTRIBUIDORA DE PRODUCTOS AVICOLAS Y CARNICOS DEL NORTE CHICO SAC", "Av. Principal 1250, San Juan de Lurigancho", -11.9810 to -77.0050),
            Triple("MERCADO MAYORISTA PUESTO 145-B", "Jr. Los Pinos 450, Comas", -11.9450 to -77.0580),
            Triple("POLLERIA EL REY DEL CARBON", "Av. Industrial 830, Independencia", -11.9940 to -77.0540),
            Triple("MINIMARKET SAN JUAN BAUTISTA", "Calle Las Gardenias 215, Los Olivos", -11.9700 to -77.0700)
        )
        val destinos = clientes.mapIndexed { i, (nombre, direccion, coord) ->
            val n = i + 1
            val pedidos = (1..(if (n % 2 == 0) 2 else 1)).map { k ->
                Pedido(
                    id = "DEMO-P$n$k",
                    numero = String.format(Locale.US, "%05d", 4100 + n * 3 + k),
                    pesoKg = 35.0 + n * 12 + k * 8,
                    productos = listOf(
                        Producto("POLLO BENEFICIADO ENTERO CON MENUDENCIA", 10.0 + n, "UND"),
                        Producto("MOND-026 MONDONGO CONGELADO - SACO", k.toDouble(), "SACO")
                    )
                )
            }
            Destino(
                id = "DEMO-D$n",
                orden = n,
                clienteId = "DEMO-C$n",
                clienteNombre = nombre,
                direccion = direccion,
                latitud = coord.first,
                longitud = coord.second,
                pedidos = pedidos,
                guias = pedidos.mapIndexed { k, p ->
                    GuiaRemision(String.format(Locale.US, "T001-%06d", 1250 + n * 2 + k), p.pesoKg, p.id)
                }
            )
        }
        return Despacho(
            id = "DEMO-$hoy",
            fecha = hoy,
            placa = placa.ifBlank { "DEMO-000" },
            destinos = destinos,
            origen = OrigenDespacho.DEMOSTRACION
        )
    }
}
