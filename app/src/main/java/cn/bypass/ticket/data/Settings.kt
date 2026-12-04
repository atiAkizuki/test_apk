package cn.bypass.ticket.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 本地配置。代理留空表示直连；对应 PC 版 Bypass 的“分流代理”入口，
 * 但原版的票据换取协议没有复刻，这里只做标准 SOCKS5 / HTTP 代理。
 */
object Settings {

    private const val PREF = "bypass_ticket"
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
    }

    var proxyType: String
        get() = sp.getString("proxy_type", "socks") ?: "socks"
        set(v) = sp.edit().putString("proxy_type", v).apply()

    var proxyHost: String
        get() = sp.getString("proxy_host", "") ?: ""
        set(v) = sp.edit().putString("proxy_host", v).apply()

    var proxyPort: Int
        get() = sp.getInt("proxy_port", 0)
        set(v) = sp.edit().putInt("proxy_port", v).apply()

    var proxyUser: String
        get() = sp.getString("proxy_user", "") ?: ""
        set(v) = sp.edit().putString("proxy_user", v).apply()

    var proxyPass: String
        get() = sp.getString("proxy_pass", "") ?: ""
        set(v) = sp.edit().putString("proxy_pass", v).apply()

    /** 轮询间隔（秒） */
    var intervalSec: Int
        get() = sp.getInt("interval", 5)
        set(v) = sp.edit().putInt("interval", v).apply()

    /** 监控的席别，逗号分隔，留空表示全部 */
    var seatFilter: String
        get() = sp.getString("seats", "") ?: ""
        set(v) = sp.edit().putString("seats", v).apply()

    var lastFrom: String
        get() = sp.getString("last_from", "北京南") ?: ""
        set(v) = sp.edit().putString("last_from", v).apply()

    var lastTo: String
        get() = sp.getString("last_to", "上海虹桥") ?: ""
        set(v) = sp.edit().putString("last_to", v).apply()

    fun seatFilterSet(): Set<String> =
        seatFilter.split(',', '，').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
}
