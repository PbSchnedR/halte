package app.halte.setup

import android.annotation.SuppressLint
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import app.halte.data.UsageTime
import app.halte.service.LaunchWatcherService

enum class CheckStatus { OK, MISSING, UNKNOWN }

/** REQUIRED: Halte does nothing without it. RECOMMENDED: works, but may stop or miss openings. */
enum class CheckLevel { REQUIRED, RECOMMENDED, OPTIONAL }

data class SetupCheck(
    val id: String,
    val title: String,
    /** Why it matters, in one or two sentences, written for the current status. */
    val body: String,
    /** What to tap, in order, once the action button has opened the system page. */
    val steps: List<String>,
    val status: CheckStatus,
    val level: CheckLevel,
    val actionLabel: String,
    val action: (Context) -> Unit,
    /** The user said they did it. Only possible when Halte cannot read the setting itself (UNKNOWN). */
    val confirmed: Boolean = false,
) {
    val done get() = status == CheckStatus.OK || confirmed
}

val List<SetupCheck>.blocking get() = filter { it.level == CheckLevel.REQUIRED && it.status == CheckStatus.MISSING }

/** Things worth the user's attention: anything required or recommended that is not done. */
val List<SetupCheck>.needsAttention get() = filter { it.level != CheckLevel.OPTIONAL && !it.done }

private val XIAOMI = setOf("xiaomi", "redmi", "poco")
/** Brands known to block background starts or kill services, with no API to check it. */
private val RESTRICTIVE = setOf("oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor", "meizu", "asus", "tecno", "infinix")

object SetupChecks {

    val isXiaomi get() = Build.MANUFACTURER.lowercase() in XIAOMI

    /**
     * In the order the user should do them. The accessibility service comes after the vendor settings:
     * on Xiaomi a service that was killed only comes back once it is switched off and on again,
     * which is only worth doing once autostart and battery are sorted.
     */
    fun run(context: Context): List<SetupCheck> = buildList {
        val brand = Build.MANUFACTURER.lowercase()
        when {
            brand in XIAOMI -> {
                add(xiaomiAutostart(context))
                add(xiaomiPopups(context))
            }
            brand in RESTRICTIVE -> add(vendorManual(brand))
        }
        add(battery(context))
        add(accessibility(context))
        add(usage(context))
    }.map { if (it.status == CheckStatus.UNKNOWN && isConfirmed(context, it.id)) it.copy(confirmed = true) else it }

    /** For settings Halte cannot read: remember that the user did it, so the guide moves on. */
    fun confirm(context: Context, id: String) {
        prefs(context).edit().putBoolean(id, true).apply()
    }

    private fun isConfirmed(context: Context, id: String) = prefs(context).getBoolean(id, false)
    private fun prefs(context: Context) = context.getSharedPreferences("setup_confirmed", Context.MODE_PRIVATE)

    private fun accessibility(context: Context): SetupCheck {
        val enabled = LaunchWatcherService.isEnabled(context)
        val running = LaunchWatcherService.running
        val status = if (enabled && running) CheckStatus.OK else CheckStatus.MISSING
        val body: String
        val steps: List<String>
        when {
            enabled && running -> {
                body = "Le service tourne : Halte voit quand une app s'ouvre."
                steps = emptyList()
            }
            enabled -> {
                body = "Le service est coché, mais le téléphone l'a arrêté (souvent en fermant Halte depuis les apps récentes). " +
                    "Il faut le relancer à la main."
                steps = listOf(
                    "Touche le bouton : la liste d'accessibilité s'ouvre.",
                    "Ouvre « Applis téléchargées », puis Halte.",
                    "Désactive l'interrupteur.",
                    "Réactive-le et accepte.",
                    "Reviens ici avec le bouton retour.",
                )
            }
            else -> {
                body = "C'est ce qui permet à Halte de voir qu'une app s'ouvre. Sans lui, rien ne se déclenche."
                steps = listOf(
                    "Touche le bouton : la liste d'accessibilité s'ouvre.",
                    "Ouvre « Applis téléchargées », puis Halte.",
                    "Active l'interrupteur et accepte.",
                    "Si Android affiche « Paramètre restreint » : va dans Paramètres, Applications, Halte, " +
                        "touche le menu aux trois points en haut à droite, puis « Autoriser les paramètres restreints ». " +
                        "Ensuite recommence à l'étape 1.",
                    "Reviens ici avec le bouton retour.",
                )
            }
        }
        return SetupCheck(
            id = "accessibility",
            title = "Service d'accessibilité",
            body = body,
            steps = steps,
            status = status,
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir l'accessibilité",
            action = { open(it, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )
    }

    /**
     * MIUI / HyperOS "Autostart" (custom app op 10008). When it is denied, clearing Halte from the recent apps
     * kills the accessibility service and the system is not allowed to start it again: Settings then shows
     * the service as "not working" until it is toggled. Seen on a Redmi with HyperOS / Android 14.
     */
    private fun xiaomiAutostart(context: Context): SetupCheck {
        val allowed = miuiOpAllowed(context, OP_AUTO_START)
        return SetupCheck(
            id = "autostart",
            title = "Démarrage automatique",
            body = when (allowed) {
                true -> "Autorisé : le téléphone peut relancer Halte s'il l'arrête."
                false -> "Sur Xiaomi, sans lui, fermer Halte depuis les apps récentes arrête la surveillance pour de bon."
                null -> "Sur Xiaomi, sans lui, fermer Halte depuis les apps récentes arrête la surveillance pour de bon. " +
                    "Halte ne peut pas lire ce réglage : vérifie-le toi-même."
            },
            steps = listOf(
                "Touche le bouton : la liste « Démarrage automatique » s'ouvre.",
                "Trouve Halte et active son interrupteur.",
                "Si c'est la page de Halte qui s'ouvre à la place : active « Démarrage automatique ».",
                "Reviens ici avec le bouton retour.",
            ),
            status = when (allowed) { true -> CheckStatus.OK; false -> CheckStatus.MISSING; null -> CheckStatus.UNKNOWN },
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir le démarrage auto",
            action = ::openXiaomiAutostart,
        )
    }

    /**
     * MIUI / HyperOS: "Display pop-up windows while running in the background" (custom app op 10021).
     * Without it, the friction screen is silently not shown.
     */
    private fun xiaomiPopups(context: Context): SetupCheck {
        val allowed = miuiOpAllowed(context, OP_BACKGROUND_START_ACTIVITY)
        return SetupCheck(
            id = "xiaomi",
            title = "Pop-up en arrière-plan",
            body = when (allowed) {
                true -> "Autorisé : Halte peut afficher la pause par-dessus l'app que tu ouvres."
                false -> "Sur Xiaomi, sans cette autorisation, la pause ne s'affiche jamais."
                null -> "Sur Xiaomi, sans cette autorisation, la pause ne s'affiche jamais. " +
                    "Halte ne peut pas lire ce réglage : vérifie-le toi-même."
            },
            steps = listOf(
                "Touche le bouton : les autorisations de Halte s'ouvrent.",
                "Touche « Afficher des fenêtres pop-up lors de l'exécution en arrière-plan ».",
                "Choisis « Toujours autoriser ».",
                "Reviens ici avec le bouton retour.",
            ),
            status = when (allowed) { true -> CheckStatus.OK; false -> CheckStatus.MISSING; null -> CheckStatus.UNKNOWN },
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir les autorisations",
            action = ::openXiaomiPermissions,
        )
    }

    private fun vendorManual(brand: String) = SetupCheck(
        id = "vendor",
        title = "Autorisations du fabricant",
        body = "Sur ${brand.replaceFirstChar { it.uppercase() }}, le système peut empêcher Halte de s'afficher ou de tourner " +
            "en arrière-plan. Halte ne peut pas le vérifier : fais-le toi-même.",
        steps = listOf(
            "Touche le bouton : la page de Halte s'ouvre.",
            "Active tout ce qui ressemble à « Lancement automatique », « Démarrage automatique », " +
                "« Afficher par-dessus les autres apps » ou « Pop-up en arrière-plan ».",
            "Reviens ici avec le bouton retour.",
        ),
        status = CheckStatus.UNKNOWN,
        level = CheckLevel.RECOMMENDED,
        actionLabel = "Ouvrir la page de Halte",
        action = ::openAppDetails,
    )

    private fun battery(context: Context): SetupCheck {
        val pm = context.getSystemService(PowerManager::class.java)
        val ok = pm.isIgnoringBatteryOptimizations(context.packageName)
        return SetupCheck(
            id = "battery",
            title = "Batterie sans restriction",
            body = if (ok) "Le système ne coupera pas Halte pour économiser la batterie."
            else "Sinon le téléphone peut couper Halte au bout d'un moment, et tes apps s'ouvrent à nouveau sans pause. " +
                "Halte ne consomme rien tant que tu n'ouvres pas une app surveillée.",
            steps = listOf(
                "Touche le bouton.",
                "Dans la fenêtre qui s'ouvre, choisis « Autoriser ».",
                "Si c'est une liste qui s'ouvre : touche Halte, puis « Pas de restrictions ».",
            ),
            status = if (ok) CheckStatus.OK else CheckStatus.MISSING,
            level = CheckLevel.RECOMMENDED,
            actionLabel = "Autoriser",
            action = ::requestBatteryExemption,
        )
    }

    private fun usage(context: Context): SetupCheck {
        val ok = UsageTime.hasAccess(context)
        return SetupCheck(
            id = "usage",
            title = "Temps d'écran",
            body = if (ok) "Halte affiche le temps passé dans chaque app et repère mieux quand tu en sors."
            else "Pour voir le temps passé dans chaque app, et mieux repérer quand tu en sors et y reviens. Pas obligatoire, mais le blocage est plus fiable avec.",
            steps = listOf(
                "Touche le bouton : la liste « Accès aux données d'utilisation » s'ouvre.",
                "Trouve Halte et active « Autoriser l'accès ».",
                "Reviens ici avec le bouton retour.",
            ),
            status = if (ok) CheckStatus.OK else CheckStatus.MISSING,
            level = CheckLevel.OPTIONAL,
            actionLabel = "Autoriser",
            action = { open(it, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
        )
    }

    /** null = could not read it (hidden API refused, or not MIUI after all). */
    private fun miuiOpAllowed(context: Context, op: Int): Boolean? = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val method = AppOpsManager::class.java.getMethod(
            "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java
        )
        val mode = method.invoke(ops, op, Process.myUid(), context.packageName) as Int
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    private fun openXiaomiAutostart(context: Context) {
        val manager = Intent()
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        if (!open(context, manager)) openAppDetails(context)
    }

    private fun openXiaomiPermissions(context: Context) {
        val editor = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName)
        if (!open(context, editor)) openAppDetails(context)
    }

    @SuppressLint("BatteryLife") // Halte must keep running to be useful; not distributed on Play.
    private fun requestBatteryExemption(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
        if (!open(context, direct)) open(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
    }

    private fun openAppDetails(context: Context) {
        open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")))
    }

    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private const val OP_AUTO_START = 10008
    private const val OP_BACKGROUND_START_ACTIVITY = 10021
}
