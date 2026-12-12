package com.example.autogarage

import android.app.Activity
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.RemoteViews
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Dati per i widget: la pagina li invia a ogni modifica (syncWidgets) e qui li teniamo salvati. */
object WidgetData {
    private const val PREFS = "widgets"

    data class Vehicle(val id: String, val name: String, val plate: String, val make: String, val model: String, val km: Long)
    data class Deadline(val id: String, val vehicleId: String, val title: String, val type: String, val due: LocalDate) {
        val days: Long get() = ChronoUnit.DAYS.between(LocalDate.now(), due)
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun save(context: Context, json: String) {
        if (runCatching { JSONObject(json) }.isFailure) return
        prefs(context).edit().putString("json", json).apply()
        updateAll(context)
    }

    private fun root(c: Context): JSONObject =
        runCatching { JSONObject(prefs(c).getString("json", "{}") ?: "{}") }.getOrDefault(JSONObject())

    fun vehicles(c: Context): List<Vehicle> {
        val a = root(c).optJSONArray("vehicles") ?: JSONArray()
        return (0 until a.length()).map {
            val o = a.getJSONObject(it)
            Vehicle(o.optString("id"), o.optString("name"), o.optString("plate"), o.optString("make"), o.optString("model"), o.optLong("km"))
        }
    }

    /** Scadenze non completate, dalla più vicina. */
    fun deadlines(c: Context): List<Deadline> {
        val a = root(c).optJSONArray("deadlines") ?: JSONArray()
        return (0 until a.length()).mapNotNull {
            val o = a.getJSONObject(it)
            val due = runCatching { LocalDate.parse(o.optString("due")) }.getOrNull() ?: return@mapNotNull null
            Deadline(o.optString("id"), o.optString("vid"), o.optString("title"), o.optString("type"), due)
        }.sortedBy { it.due }
    }

    fun vehicleName(c: Context, id: String) = vehicles(c).firstOrNull { it.id == id }?.name ?: ""

    fun chosenVehicle(c: Context, widgetId: Int): String? = prefs(c).getString("veh_$widgetId", null)
    fun chooseVehicle(c: Context, widgetId: Int, vehicleId: String) =
        prefs(c).edit().putString("veh_$widgetId", vehicleId).apply()
    fun forget(c: Context, ids: IntArray) {
        val e = prefs(c).edit(); ids.forEach { e.remove("veh_$it") }; e.apply()
    }

    fun updateAll(context: Context) {
        val mgr = AppWidgetManager.getInstance(context)
        listOf(UpcomingWidget::class.java, NextWidget::class.java, VehicleWidget::class.java).forEach { cls ->
            val ids = mgr.getAppWidgetIds(ComponentName(context, cls))
            if (ids.isNotEmpty()) context.sendBroadcast(
                Intent(context, cls).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
            )
        }
    }
}

private val DAY_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMM", Locale.ITALY)
private const val ORANGE = "#FF7A1A"

private fun daysText(d: Long): String = when {
    d < 0 -> "scaduta"
    d == 0L -> "oggi"
    d == 1L -> "domani"
    else -> "$d gg"
}

private fun daysColor(d: Long): Int = Color.parseColor(
    when {
        d < 0 -> "#FF8F86"
        d <= 14 -> "#F0B35A"
        else -> "#69C48D"
    }
)

private fun typeColor(type: String): Int = Color.parseColor(
    when (type) {
        "Bollo" -> "#16A34A"
        "Assicurazione" -> "#6366F1"
        "Revisione" -> "#0D9488"
        "Tagliando" -> "#F97316"
        "Gomme" -> "#9CA3AF"
        "Evento" -> "#EC4899"
        else -> "#8B5CF6"
    }
)

/** Apre l'app, e se serve la pagina di un'auto (hash). */
private fun openApp(context: Context, request: Int, hash: String? = null): PendingIntent {
    val i = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    if (hash != null) i.putExtra("hash", hash)
    return PendingIntent.getActivity(context, request, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

private fun carHash(vehicleId: String) = if (vehicleId.isBlank()) null else "auto-$vehicleId"

abstract class BaseWidget : AppWidgetProvider() {
    abstract fun build(context: Context, widgetId: Int): RemoteViews

    override fun onUpdate(context: Context, mgr: AppWidgetManager, ids: IntArray) {
        ids.forEach { mgr.updateAppWidget(it, build(context, it)) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, mgr: AppWidgetManager, id: Int, newOptions: Bundle) {
        mgr.updateAppWidget(id, build(context, id))
    }

    override fun onDeleted(context: Context, ids: IntArray) = WidgetData.forget(context, ids)
}

/** 1) Elenco delle prossime scadenze. */
class UpcomingWidget : BaseWidget() {
    override fun build(context: Context, widgetId: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_upcoming)
        rv.setOnClickPendingIntent(R.id.root, openApp(context, widgetId * 100 + 99))
        rv.removeAllViews(R.id.list)
        val opts = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId)
        val heightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
        val max = ((heightDp - 60) / 44).coerceIn(1, 6)
        val list = WidgetData.deadlines(context).take(max)
        rv.setViewVisibility(R.id.empty, if (list.isEmpty()) android.view.View.VISIBLE else android.view.View.GONE)
        list.forEachIndexed { i, d ->
            val row = RemoteViews(context.packageName, R.layout.widget_upcoming_row)
            row.setTextViewText(R.id.title, d.title)
            row.setTextColor(R.id.dot, typeColor(d.type))
            row.setTextViewText(R.id.sub, WidgetData.vehicleName(context, d.vehicleId) + " · " + d.due.format(DAY_FMT))
            row.setTextViewText(R.id.days, daysText(d.days))
            row.setTextColor(R.id.days, daysColor(d.days))
            row.setOnClickPendingIntent(R.id.row, openApp(context, widgetId * 100 + i, carHash(d.vehicleId)))
            rv.addView(R.id.list, row)
        }
        return rv
    }
}

/** 2) La prossima scadenza, con il conto alla rovescia. */
class NextWidget : BaseWidget() {
    override fun build(context: Context, widgetId: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_next)
        val d = WidgetData.deadlines(context).firstOrNull()
        if (d == null) {
            rv.setInt(R.id.root, "setBackgroundResource", R.drawable.widget_bg)
            rv.setTextViewText(R.id.num, "—")
            rv.setTextViewText(R.id.unit, "nessuna scadenza")
            rv.setTextViewText(R.id.title, "Tutto in regola")
            rv.setTextViewText(R.id.sub, "Aggiungi scadenze nell'app")
            rv.setOnClickPendingIntent(R.id.root, openApp(context, widgetId))
            return rv
        }
        val days = d.days
        rv.setInt(
            R.id.root, "setBackgroundResource",
            when {
                days < 0 -> R.drawable.widget_bg_bad
                days <= 14 -> R.drawable.widget_bg_warn
                else -> R.drawable.widget_bg_ok
            }
        )
        rv.setTextViewText(R.id.num, if (days < 0) (-days).toString() else if (days == 0L) "Oggi" else days.toString())
        rv.setTextViewText(
            R.id.unit,
            when {
                days < 0 -> if (days == -1L) "giorno di ritardo" else "giorni di ritardo"
                days == 0L -> "scade oggi"
                days == 1L -> "giorno rimasto"
                else -> "giorni rimasti"
            }
        )
        rv.setTextViewText(R.id.title, d.title)
        rv.setTextViewText(R.id.sub, WidgetData.vehicleName(context, d.vehicleId) + " · " + d.due.format(DAY_FMT))
        rv.setOnClickPendingIntent(R.id.root, openApp(context, widgetId, carHash(d.vehicleId)))
        return rv
    }
}

/** 3) Una sola auto, scelta dall'utente. */
class VehicleWidget : BaseWidget() {
    override fun build(context: Context, widgetId: Int): RemoteViews {
        val rv = RemoteViews(context.packageName, R.layout.widget_vehicle)
        val vid = WidgetData.chosenVehicle(context, widgetId)
        val v = WidgetData.vehicles(context).firstOrNull { it.id == vid }
        if (v == null) {
            rv.setTextViewText(R.id.plate, "CarInfo")
            rv.setTextViewText(R.id.name, "Scegli un'auto")
            rv.setTextViewText(R.id.meta, "Tocca per configurare")
            rv.setTextViewText(R.id.next, "")
            val cfg = Intent(context, VehicleWidgetConfig::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
            rv.setOnClickPendingIntent(
                R.id.root,
                PendingIntent.getActivity(context, widgetId, cfg, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            )
            return rv
        }
        rv.setTextViewText(R.id.plate, v.plate.ifBlank { "—" }.uppercase())
        rv.setTextViewText(R.id.name, v.name)
        val km = String.format(Locale.ITALY, "%,d km", v.km)
        rv.setTextViewText(R.id.meta, listOf((v.make + " " + v.model).trim(), km).filter { it.isNotBlank() }.joinToString(" · "))
        val d = WidgetData.deadlines(context).firstOrNull { it.vehicleId == v.id }
        if (d == null) {
            rv.setTextViewText(R.id.next, "Nessuna scadenza")
            rv.setTextColor(R.id.next, Color.parseColor("#9AA8B3"))
        } else {
            rv.setTextViewText(R.id.next, d.title + " · " + daysText(d.days))
            rv.setTextColor(R.id.next, daysColor(d.days))
        }
        rv.setOnClickPendingIntent(R.id.root, openApp(context, widgetId, carHash(v.id)))
        return rv
    }
}

/** Schermata di scelta dell'auto, mostrata quando aggiungi (o riconfiguri) il widget. */
class VehicleWidgetConfig : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        val id = intent?.extras?.getInt(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
            ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        val vehicles = WidgetData.vehicles(this)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 40, 48, 24) }
        box.addView(TextView(this).apply {
            text = "Scegli l'auto del widget"
            textSize = 18f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
        })
        if (vehicles.isEmpty()) {
            box.addView(TextView(this).apply {
                text = "Non ci sono ancora auto. Apri CarInfo, aggiungi un veicolo e poi riprova."
                setPadding(0, 24, 0, 24)
                gravity = Gravity.START
            })
        } else {
            val lv = ListView(this)
            lv.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, vehicles.map {
                if (it.plate.isBlank()) it.name else "${it.name} · ${it.plate.uppercase()}"
            })
            lv.setOnItemClickListener { _, _, pos, _ ->
                WidgetData.chooseVehicle(this, id, vehicles[pos].id)
                val mgr = AppWidgetManager.getInstance(this)
                mgr.updateAppWidget(id, VehicleWidget().build(this, id))
                setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id))
                finish()
            }
            box.addView(lv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(box)
    }
}
