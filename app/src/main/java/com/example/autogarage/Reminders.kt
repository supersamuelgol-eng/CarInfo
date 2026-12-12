package com.example.autogarage

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import org.json.JSONArray
import org.json.JSONObject

/**
 * Promemoria delle scadenze. La pagina web invia l'elenco completo degli avvisi futuri
 * (syncReminders); qui lo salviamo e lo programmiamo con AlarmManager. L'elenco salvato
 * serve anche a riprogrammare tutto dopo il riavvio del telefono.
 */
object Reminders {
    const val CH_REMINDER = "reminders"
    const val CH_ALARM = "alarms"
    private const val PREFS = "reminders"
    private const val KEY = "list"

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_REMINDER, "Promemoria scadenze", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val alarm = NotificationChannel(CH_ALARM, "Sveglie scadenze", NotificationManager.IMPORTANCE_HIGH).apply {
            setSound(
                RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            enableVibration(true)
        }
        nm.createNotificationChannel(alarm)
    }

    private fun stored(context: Context): JSONArray =
        runCatching {
            JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]"))
        }.getOrDefault(JSONArray())

    fun sync(context: Context, json: String) {
        val list = runCatching { JSONArray(json) }.getOrNull() ?: return
        cancelAll(context)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, list.toString()).apply()
        scheduleAll(context)
    }

    fun scheduleAll(context: Context) {
        val list = stored(context)
        for (i in 0 until list.length()) schedule(context, list.getJSONObject(i))
    }

    private fun cancelAll(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java)
        val list = stored(context)
        for (i in 0 until list.length()) {
            val id = list.getJSONObject(i).optString("id")
            val pi = PendingIntent.getBroadcast(
                context, id.hashCode(), Intent(context, ReminderReceiver::class.java),
                PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
            )
            if (pi != null) {
                am.cancel(pi)
                pi.cancel()
            }
        }
    }

    private fun schedule(context: Context, o: JSONObject) {
        val whenMs = o.optLong("when")
        if (whenMs <= System.currentTimeMillis()) return
        val id = o.optString("id")
        val alarm = o.optBoolean("alarm")
        val intent = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", id)
            .putExtra("title", o.optString("title"))
            .putExtra("text", o.optString("text"))
            .putExtra("alarm", alarm)
        val pi = PendingIntent.getBroadcast(
            context, id.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val am = context.getSystemService(AlarmManager::class.java)
        if (alarm) {
            // Sveglia vera: compare nell'orologio di sistema e non richiede permessi speciali.
            val show = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
            )
            am.setAlarmClock(AlarmManager.AlarmClockInfo(whenMs, show), pi)
        } else {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, whenMs, pi)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.createChannels(context)
        val alarm = intent.getBooleanExtra("alarm", false)
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, if (alarm) Reminders.CH_ALARM else Reminders.CH_REMINDER)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(intent.getStringExtra("title") ?: "Scadenza")
            .setContentText(intent.getStringExtra("text"))
            .setPriority(if (alarm) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(if (alarm) NotificationCompat.CATEGORY_ALARM else NotificationCompat.CATEGORY_REMINDER)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            context.getSystemService(NotificationManager::class.java)
                .notify((intent.getStringExtra("id") ?: "").hashCode(), n)
        } catch (_: SecurityException) {
        }
    }
}

/** Dopo il riavvio o l'aggiornamento dell'app, riprogramma gli avvisi salvati. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Reminders.scheduleAll(context.applicationContext)
        WidgetData.updateAll(context.applicationContext)
    }
}
