package dz.rythme4x4

import android.app.*
import android.content.*
import android.media.AudioAttributes
import android.media.RingtoneManager
import org.json.JSONArray
import org.json.JSONObject

fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("app", Context.MODE_PRIVATE)

fun notes(c: Context): List<JSONObject> {
    val a = JSONArray(prefs(c).getString("notes", "[]"))
    return List(a.length()) { a.getJSONObject(it) }
}

fun saveNotes(c: Context, list: List<JSONObject>) =
    prefs(c).edit().putString("notes", JSONArray(list).toString()).apply()

// Chaque note a deux déclencheurs : le rappel anticipé (pre) et l'heure prévue
private fun code(n: JSONObject, pre: Boolean) = n.getInt("id") * 2 + if (pre) 0 else 1

private fun pending(c: Context, n: JSONObject, pre: Boolean): PendingIntent = PendingIntent.getBroadcast(
    c, code(n, pre),
    Intent(c, AlarmReceiver::class.java).putExtra("id", n.getInt("id")).putExtra("pre", pre),
    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

private fun openApp(c: Context) =
    PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

fun schedule(c: Context, n: JSONObject) {
    for (pre in listOf(true, false)) {
        if (pre && n.getInt("lead") <= 0) continue
        val trigger = n.getLong("at") - if (pre) n.getInt("lead") * 60_000L else 0L
        if (trigger <= System.currentTimeMillis()) continue
        try {
            c.getSystemService(AlarmManager::class.java)
                .setAlarmClock(AlarmManager.AlarmClockInfo(trigger, openApp(c)), pending(c, n, pre))
        } catch (_: SecurityException) { }
    }
}

fun cancel(c: Context, n: JSONObject) {
    for (pre in listOf(true, false)) {
        c.getSystemService(AlarmManager::class.java).cancel(pending(c, n, pre))
        c.getSystemService(NotificationManager::class.java).cancel(code(n, pre))
    }
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!i.hasExtra("id")) { notes(c).forEach { schedule(c, it) }; return }
        val n = notes(c).find { it.getInt("id") == i.getIntExtra("id", 0) } ?: return
        val pre = i.getBooleanExtra("pre", false)
        val ring = if (pre) n.optBoolean("preAlarm", false) else n.optBoolean("alarm", true)
        val nm = c.getSystemService(NotificationManager::class.java)
        val id = if (ring) "alarm" else "info"
        val channel = NotificationChannel(id, if (ring) "Alarmes" else "Rappels", NotificationManager.IMPORTANCE_HIGH)
        if (ring) channel.setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        channel.enableVibration(true)
        nm.createNotificationChannel(channel)
        val time = java.text.DateFormat.getDateTimeInstance(3, 3).format(java.util.Date(n.getLong("at")))
        val notif = Notification.Builder(c, id)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle((if (pre) "⏳ " else "⏰ ") + n.getString("text")).setContentText(time)
            .setContentIntent(openApp(c)).setAutoCancel(true).build()
        if (ring) notif.flags = notif.flags or Notification.FLAG_INSISTENT
        if (!pre) nm.cancel(code(n, true))
        nm.notify(code(n, pre), notif)
    }
}
