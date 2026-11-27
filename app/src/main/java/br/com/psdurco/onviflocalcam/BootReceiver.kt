package br.com.psdurco.onviflocalcam

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Inicialização automática após o boot, quando habilitada nas configurações.
 * O componente fica desabilitado por padrão no AndroidManifest e só é ativado
 * quando o usuário opta por iniciar o aplicativo com o sistema.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val relevant = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        if (!relevant) return
        val store = Store(context)
        if (!store.isAutostart()) return
        runCatching {
            val launch = Intent(context, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(launch)
        }
    }
}
