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
    /** What to do, written for the current status. */
    val body: String,
    val status: CheckStatus,
    val level: CheckLevel,
    val actionLabel: String,
    val action: (Context) -> Unit,
)

val List<SetupCheck>.blocking get() = filter { it.level == CheckLevel.REQUIRED && it.status == CheckStatus.MISSING }

/** Things worth the user's attention: anything required or recommended that is not confirmed OK. */
val List<SetupCheck>.needsAttention
    get() = filter { it.level != CheckLevel.OPTIONAL && it.status != CheckStatus.OK }

private val XIAOMI = setOf("xiaomi", "redmi", "poco")
/** Brands known to block background starts or kill services, with no API to check it. */
private val RESTRICTIVE = setOf("oppo", "realme", "oneplus", "vivo", "iqoo", "huawei", "honor", "meizu", "asus", "tecno", "infinix")

object SetupChecks {

    fun run(context: Context): List<SetupCheck> = buildList {
        add(accessibility(context))
        val brand = Build.MANUFACTURER.lowercase()
        when {
            brand in XIAOMI -> {
                add(xiaomiAutostart(context))
                add(xiaomiPopups(context))
            }
            brand in RESTRICTIVE -> add(vendorManual(brand))
        }
        add(battery(context))
        add(usage(context))
    }

    private fun accessibility(context: Context): SetupCheck {
        val enabled = LaunchWatcherService.isEnabled(context)
        val running = LaunchWatcherService.running
        val (status, body) = when {
            enabled && running -> CheckStatus.OK to
                "Le service tourne : Halte voit quand une app s'ouvre."
            enabled -> CheckStatus.MISSING to
                "Le service est coché mais le téléphone l'a arrêté, souvent en fermant Halte depuis les apps récentes. " +
                "Règle d'abord les points ci-dessous (démarrage automatique, batterie), puis désactive et réactive le service."
            else -> CheckStatus.MISSING to
                "Sans lui, Halte ne peut pas savoir qu'une app s'ouvre. Dans la liste, ouvre « Applis téléchargées » puis Halte. " +
                "Si Android affiche « Paramètre restreint » : Paramètres, Applications, Halte, menu aux trois points en haut à droite, " +
                "« Autoriser les paramètres restreints », puis réessaie."
        }
        return SetupCheck(
            id = "accessibility",
            title = "Service d'accessibilité",
            body = body,
            status = status,
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir l'accessibilité",
            action = { open(it, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
        )
    }

    /**
     * MIUI / HyperOS: "Display pop-up windows while running in the background" (custom app op 10021).
     * Without it, the friction screen is silently not shown.
     */
    private fun xiaomiPopups(context: Context): SetupCheck {
        val allowed = xiaomiBackgroundStartAllowed(context)
        return SetupCheck(
            id = "xiaomi",
            title = "Fenêtres pop-up en arrière-plan",
            body = when (allowed) {
                true -> "Autorisé : Halte peut afficher la pause par-dessus l'app que tu ouvres."
                false -> "Sur Xiaomi, sans cette autorisation la pause ne s'affiche jamais. Active " +
                    "« Afficher des fenêtres pop-up lors de l'exécution en arrière-plan ». " +
                    "Dans les réglages de Halte, active aussi le « Démarrage automatique »."
                null -> "Halte n'arrive pas à le vérifier sur ce téléphone. Dans « Autres autorisations », active " +
                    "« Afficher des fenêtres pop-up lors de l'exécution en arrière-plan », et le « Démarrage automatique »."
            },
            status = when (allowed) { true -> CheckStatus.OK; false -> CheckStatus.MISSING; null -> CheckStatus.UNKNOWN },
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir les autorisations",
            action = ::openXiaomiPermissions,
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
                true -> "Autorisé : le téléphone relance Halte si tu le fermes depuis les apps récentes."
                false -> "Sur Xiaomi, sans lui, fermer Halte depuis les apps récentes arrête le service pour de bon. " +
                    "Active « Démarrage automatique » pour Halte."
                null -> "Halte n'arrive pas à le vérifier sur ce téléphone. Dans les infos de l'app, active « Démarrage automatique »."
            },
            status = when (allowed) { true -> CheckStatus.OK; false -> CheckStatus.MISSING; null -> CheckStatus.UNKNOWN },
            level = CheckLevel.REQUIRED,
            actionLabel = "Ouvrir le démarrage auto",
            action = ::openXiaomiAutostart,
        )
    }

    private fun vendorManual(brand: String) = SetupCheck(
        id = "vendor",
        title = "Autorisations du fabricant",
        body = "Sur ${brand.replaceFirstChar { it.uppercase() }}, le système peut empêcher Halte de s'afficher ou de tourner " +
            "en arrière-plan, et Halte ne peut pas le vérifier. Dans les infos de l'app, active ce qui ressemble à " +
            "« Lancement automatique », « Afficher par-dessus les autres apps » ou « Pop-up en arrière-plan ».",
        status = CheckStatus.UNKNOWN,
        level = CheckLevel.RECOMMENDED,
        actionLabel = "Ouvrir les infos de l'app",
        action = ::openAppDetails,
    )

    private fun battery(context: Context): SetupCheck {
        val pm = context.getSystemService(PowerManager::class.java)
        val ok = pm.isIgnoringBatteryOptimizations(context.packageName)
        return SetupCheck(
            id = "battery",
            title = "Batterie sans restriction",
            body = if (ok) "Le système ne coupera pas Halte pour économiser la batterie."
            else "Sinon le téléphone peut arrêter le service au bout d'un moment, et les apps s'ouvrent à nouveau sans pause. " +
                "Halte ne fait rien tant que tu n'ouvres pas une app surveillée.",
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
            body = if (ok) "Halte affiche le temps passé dans chaque app."
            else "Pour voir le temps passé dans chaque app, et le rappeler au moment de l'ouvrir.",
            status = if (ok) CheckStatus.OK else CheckStatus.MISSING,
            level = CheckLevel.OPTIONAL,
            actionLabel = "Autoriser",
            action = { open(it, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
        )
    }

    private fun xiaomiBackgroundStartAllowed(context: Context) = miuiOpAllowed(context, OP_BACKGROUND_START_ACTIVITY)

    /** null = could not read it (hidden API refused, or not MIUI after all). */
    private fun miuiOpAllowed(context: Context, op: Int): Boolean? = runCatching {
        val ops = context.getSystemService(AppOpsManager::class.java)
        val method = AppOpsManager::class.java.getMethod(
            "checkOpNoThrow", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, String::class.java
        )
        val mode = method.invoke(ops, op, Process.myUid(), context.packageName) as Int
        mode == AppOpsManager.MODE_ALLOWED
    }.getOrNull()

    private fun openXiaomiPermissions(context: Context) {
        val editor = Intent("miui.intent.action.APP_PERM_EDITOR")
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
            .putExtra("extra_pkgname", context.packageName)
        if (!open(context, editor)) openAppDetails(context)
    }

    private fun openXiaomiAutostart(context: Context) {
        val manager = Intent()
            .setClassName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity")
        if (!open(context, manager)) openAppDetails(context)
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
