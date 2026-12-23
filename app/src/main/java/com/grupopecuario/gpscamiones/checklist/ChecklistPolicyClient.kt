package com.grupopecuario.gpscamiones.checklist

import android.content.Context
import com.grupopecuario.gpscamiones.auth.AuthManager
import com.grupopecuario.gpscamiones.config.ConfigManager
import com.grupopecuario.gpscamiones.operacion.OperacionRepository
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Read-only policy. Use the existing authenticated mobile API, never SQL credentials. */
class ChecklistPolicyClient(private val context: Context) {
    fun fetch(identity: ChecklistIdentity): Policy {
        val session=AuthManager.getInstance(context).getCurrentSession()
        check(session.isAuthenticated && !session.token.isNullOrBlank())
        val base=OperacionRepository.urlBase(ConfigManager.getInstance(context))
        val url=URL(base+"/api/mobile/checklist/config")
        check(url.protocol=="https") { "Se requiere HTTPS" }
        val conn=(url.openConnection() as HttpURLConnection).apply {
            connectTimeout=8000; readTimeout=8000
            instanceFollowRedirects=false
            setRequestProperty("Authorization","Bearer ${session.token}")
            setRequestProperty("Accept","application/json")
        }
        try {
            check(conn.responseCode==200) { "Configuración no disponible" }
            val json=JSONObject(conn.inputStream.bufferedReader().use{it.readText()})
            check(json.getInt("providerUnitId")==identity.unitId && json.getString("plate").equals(identity.plate,true))
            check(json.getString("operationalDate")==identity.date)
            check(json.getInt("catalogVersion")==ChecklistCatalog.VERSION)
            if(!json.getBoolean("configured")) return Policy()
            val items=json.optJSONArray("evidenceRequired")
            return Policy(json.getString("supervisor"),json.getBoolean("refrigeration"),json.getInt("padlocks"),
                if(json.isNull("minTemp"))null else json.getDouble("minTemp"),
                if(json.isNull("maxTemp"))null else json.getDouble("maxTemp"),
                if(items==null)emptySet() else (0 until items.length()).map{items.getInt(it)}.toSet())
        } finally { conn.disconnect() }
    }
}
