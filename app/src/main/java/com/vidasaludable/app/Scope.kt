package com.vidasaludable.app

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Decide qué apps puede mirar el guardián: solo navegadores, juegos y las pantallas de Ajustes
 * que sirven para apagar la protección. Android no le entrega al guardián nada de otras apps,
 * así que bancos, billeteras y tarjetas quedan fuera por completo.
 */
object Scope {

    val SETTINGS_PACKAGES = setOf(
        "com.android.settings", "com.coloros.settings", "com.oplus.settings",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.coloros.safecenter", "com.oplus.safecenter",
        "com.coloros.securitypermission", "com.oplus.securitypermission",
        "com.android.vpndialogs",
    )

    /** Palabras en el nombre del paquete que delatan una app financiera: nunca se vigila. */
    private val FINANCE_HINTS = listOf(
        "bank", "banco", "bancolombia", "davivienda", "bbva", "nequi", "daviplata", "nubank",
        "lulo", "scotiabank", "itau", "colpatria", "falabella", "rappipay", "movii", "dale",
        "pay", "wallet", "finanz", "financ", "credit", "credito", "tarjeta", "card", "visa",
        "mastercard", "paypal", "binance", "crypto", "coinbase", "bolsa", "invest", "trading",
    )

    /** Bancos y billeteras cuyo paquete no lleva palabras como "bank" (p. ej. Bancolombia = com.todo1.mobile). */
    private val FINANCE_PACKAGES = setOf(
        "com.todo1.mobile", "com.todo1.davivienda.mobileapp", "com.nu.production", "com.nequi.mobileapp",
        "com.grupoavaloc1.bancamovil", "com.avvillas.avmovil", "com.bancodebogota.bancamovil",
        "com.bancodeoccidente.occimovil", "com.bancopopular.portal", "com.cajasocial.mobile",
        "com.mercadopago.wallet", "com.mercadolibre", "com.rappi.pay", "com.tpaga.app", "com.efecty.app",
        "com.google.android.apps.walletnfcrel", "com.samsung.android.spay", "com.coloros.wallet", "com.finshell.wallet",
        "com.oplus.wallet", "com.heytap.wallet", "co.com.bbva.mb", "com.ualabank", "com.uala",
    )
    private val FINANCE_EXTRA_HINTS = listOf("banca", "banc", "todo1", "fintech", "cooperativ", "fiduc")

    fun isFinance(pkg: String): Boolean {
        val p = pkg.lowercase()
        return p in FINANCE_PACKAGES || FINANCE_HINTS.any { p.contains(it) } || FINANCE_EXTRA_HINTS.any { p.contains(it) }
    }

    /** Apps financieras instaladas: no pasan por la VPN ni el guardián las mira. */
    @Suppress("DEPRECATION")
    fun installedFinance(context: Context): Set<String> = try {
        context.packageManager.getInstalledApplications(0).map { it.packageName }
            .filter { isFinance(it) && it !in GuardAccessibilityService.LOAN_APPS && GuardAccessibilityService.LOAN_HINTS.none { h -> it.lowercase().contains(h) } }
            .toSet()
    } catch (_: Exception) { emptySet() }

    /** Navegadores instalados: apps que abren cualquier enlace web, más los conocidos. */
    fun browsers(context: Context): Set<String> {
        val pm = context.packageManager
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("http://vida-saludable-prueba.invalid/"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        val found = pm.queryIntentActivities(probe, PackageManager.MATCH_ALL)
            .map { it.activityInfo.packageName }
            .toMutableSet()
        found += installed(context).filter { it in GuardAccessibilityService.BROWSERS }
        return found.filterNot { isFinance(it) }.toSet()
    }

    /** Juegos instalados (los que Android marca como juego). */
    @Suppress("DEPRECATION")
    fun games(context: Context): Set<String> =
        context.packageManager.getInstalledApplications(0)
            .filter {
                it.category == ApplicationInfo.CATEGORY_GAME ||
                    (it.flags and ApplicationInfo.FLAG_IS_GAME) != 0
            }
            .map { it.packageName }
            .filterNot { isFinance(it) }
            .toSet()

    fun privateOnly(context: Context): Set<String> =
        installed(context).filter { it in GuardAccessibilityService.PRIVATE_ONLY_APPS }.toSet()

    /** Todo lo que el guardián vigila. */
    fun watched(context: Context): Set<String> =
        browsers(context) + games(context) + privateOnly(context) + SETTINGS_PACKAGES +
            installed(context).filter {
                it in GuardAccessibilityService.SOCIAL_APPS || it in GuardAccessibilityService.DATING_APPS ||
                    it in GuardAccessibilityService.SEARCH_APPS ||
                    it in GuardAccessibilityService.LOAN_APPS ||
                    GuardAccessibilityService.DATING_HINTS.any { h -> it.lowercase().contains(h) } ||
                    GuardAccessibilityService.LOAN_HINTS.any { h -> it.lowercase().contains(h) }
            }

    fun label(context: Context, pkg: String): String = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    } catch (_: Exception) { pkg }

    private fun installed(context: Context): Set<String> =
        context.packageManager.getInstalledApplications(0).map { it.packageName }.toSet()
}
