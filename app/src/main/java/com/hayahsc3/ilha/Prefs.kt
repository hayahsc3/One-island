package com.hayahsc3.ilha

import android.content.Context

/** Configurações salvas no aparelho. Nada sai do celular. */
object Prefs {
    const val HIDE_IDLE = "hideIdle"
    const val HOTSPOT = "hotspot"
    const val SHOW_MEDIA = "showMedia"
    const val SHOW_CALLS = "showCalls"
    const val SHOW_ONGOING = "showOngoing"
    const val SHOW_NOTIFS = "showNotifs"
    const val SHOW_CHARGING = "showCharging"
    const val OFFSET = "offsetDp"
    const val WIDTH = "widthDp"
    const val HEIGHT = "heightDp"
    const val LIVE_PACKAGES = "livePackages"
    const val IGNORE_PACKAGES = "ignorePackages"

    // Apps cujas notificações viram "atividade ao vivo" enquanto existirem
    private const val DEFAULT_LIVE = "com.ubercab,com.ubercab.eats,com.taxis99,br.com.brainweb.ifood"

    private fun sp(c: Context) =
        c.applicationContext.getSharedPreferences("ilha", Context.MODE_PRIVATE)

    fun bool(c: Context, k: String, d: Boolean): Boolean = sp(c).getBoolean(k, d)
    fun setBool(c: Context, k: String, v: Boolean) = sp(c).edit().putBoolean(k, v).apply()
    fun int(c: Context, k: String, d: Int): Int = sp(c).getInt(k, d)
    fun setInt(c: Context, k: String, v: Int) = sp(c).edit().putInt(k, v).apply()
    fun str(c: Context, k: String, d: String): String = sp(c).getString(k, d) ?: d
    fun setStr(c: Context, k: String, v: String) = sp(c).edit().putString(k, v).apply()

    fun hideIdle(c: Context) = bool(c, HIDE_IDLE, true)
    fun hotspot(c: Context) = bool(c, HOTSPOT, true)
    fun showMedia(c: Context) = bool(c, SHOW_MEDIA, true)
    fun showCalls(c: Context) = bool(c, SHOW_CALLS, true)
    fun showOngoing(c: Context) = bool(c, SHOW_ONGOING, true)
    fun showNotifs(c: Context) = bool(c, SHOW_NOTIFS, true)
    fun showCharging(c: Context) = bool(c, SHOW_CHARGING, true)

    /** Distância do topo da tela em dp (pode ser negativa para subir a pílula). */
    fun offset(c: Context) = int(c, OFFSET, 0)
    fun width(c: Context) = int(c, WIDTH, 180)
    fun height(c: Context) = int(c, HEIGHT, 32)

    fun defaultLive() = DEFAULT_LIVE

    fun livePackages(c: Context): Set<String> = parse(str(c, LIVE_PACKAGES, DEFAULT_LIVE))
    fun ignorePackages(c: Context): Set<String> = parse(str(c, IGNORE_PACKAGES, ""))

    private fun parse(s: String): Set<String> =
        s.split(',', ';', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
