package dz.rythme4x4

import android.app.*
import android.content.*
import android.graphics.Color
import android.icu.util.IslamicCalendar
import android.os.*
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONObject
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private var month = YearMonth.now()
    private lateinit var root: LinearLayout
    private val lang get() = prefs(this).getString("lang", "fr")!!
    private fun t(fr: String, en: String, ar: String) = when (lang) { "en" -> en; "ar" -> ar; else -> fr }
    private fun fmt(d: LocalDate, p: String) = d.format(DateTimeFormatter.ofPattern(p, Locale(lang, "DZ")))

    override fun attachBaseContext(base: Context) {
        val l = Locale(prefs(base).getString("lang", "fr")!!, "DZ")
        val cfg = android.content.res.Configuration(base.resources.configuration)
        cfg.setLocale(l); cfg.setLayoutDirection(l)
        super.attachBaseContext(base.createConfigurationContext(cfg))
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(16, 16, 16, 16) }
        setContentView(ScrollView(this).apply { fitsSystemWindows = true; addView(root) })
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        notes(this).forEach { schedule(this, it) }
        if (!prefs(this).contains("start")) pickStart()
    }

    override fun onResume() { super.onResume(); render() }

    private fun start() = LocalDate.ofEpochDay(prefs(this).getLong("start", LocalDate.now().toEpochDay()))
    private fun cycleDay(d: LocalDate) = Math.floorMod(d.toEpochDay() - start().toEpochDay(), 56L).toInt()
    private fun isWork(d: LocalDate) = cycleDay(d) < 28

    // Date hégirienne (Umm al-Qura) corrigée selon l'observation en Algérie
    private fun hijri(d: LocalDate): Pair<Int, Int> {
        val c = IslamicCalendar()
        c.calculationType = IslamicCalendar.CalculationType.ISLAMIC_UMALQURA
        c.timeInMillis = d.minusDays(prefs(this).getInt("offset", 0).toLong())
            .atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        return c.get(android.icu.util.Calendar.MONTH) to c.get(android.icu.util.Calendar.DAY_OF_MONTH)
    }

    private fun holiday(d: LocalDate): String? {
        when (d.monthValue * 100 + d.dayOfMonth) {
            101 -> return t("Nouvel An", "New Year", "رأس السنة الميلادية")
            112 -> return t("Yennayer", "Yennayer", "يناير - رأس السنة الأمازيغية")
            501 -> return t("Fête du Travail", "Labour Day", "عيد العمال")
            705 -> return t("Fête de l'Indépendance", "Independence Day", "عيد الاستقلال")
            1101 -> return t("Fête de la Révolution", "Revolution Day", "عيد الثورة")
        }
        val (m, day) = hijri(d)
        return when {
            m == 0 && day == 1 -> t("Awal Moharram", "Islamic New Year", "أول محرم")
            m == 0 && day == 10 -> t("Achoura", "Ashura", "عاشوراء")
            m == 2 && day == 12 -> t("Mawlid Ennabaoui", "Mawlid", "المولد النبوي الشريف")
            m == 9 && day <= 3 -> t("Aïd el-Fitr", "Eid al-Fitr", "عيد الفطر")
            m == 11 && day in 10..12 -> t("Aïd el-Adha", "Eid al-Adha", "عيد الأضحى")
            else -> null
        }
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label; isAllCaps = false; setOnClickListener { action() }
    }
    private fun label(s: String, size: Float = 16f) = TextView(this).apply {
        text = s; textSize = size; gravity = Gravity.CENTER; setPadding(4, 10, 4, 10)
    }
    private fun row(vararg v: View) = LinearLayout(this).apply {
        v.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f)) }
    }

    private fun render() {
        root.removeAllViews()
        val today = LocalDate.now()
        val left = 28 - cycleDay(today) % 28
        root.addView(label((if (isWork(today)) t("Travail", "Work", "عمل") else t("Congé", "Leave", "عطلة")) +
            " — " + t("changement dans $left j", "changes in $left days", "التغيير بعد $left يوم"), 22f))
        holiday(today)?.let { root.addView(label("★ " + it, 20f)) }
        (1L..400L).map { today.plusDays(it) }.firstOrNull { holiday(it) != null && holiday(it) != holiday(today) }?.let {
            val days = it.toEpochDay() - today.toEpochDay()
            root.addView(label(t("Prochaine fête", "Next holiday", "العيد القادم") + " : " + holiday(it) +
                "\n" + fmt(it, "d MMMM yyyy") + " · " + t("dans $days j", "in $days days", "بعد $days يوم")))
        }
        root.addView(row(
            button("‹") { month = month.minusMonths(1); render() },
            label(fmt(month.atDay(1), "LLLL yyyy"), 18f),
            button("›") { month = month.plusMonths(1); render() }))

        val first = month.atDay(1)
        val lead = first.dayOfWeek.value % 7 // semaine à partir du dimanche
        val noteDays = notes(this).map { dateOf(it) }.toSet()
        root.addView(row(*Array(7) { label(fmt(LocalDate.of(2023, 1, 1).plusDays(it.toLong()), "EEEEE")) }))
        for (w in 0 until (lead + month.lengthOfMonth() + 6) / 7) {
            root.addView(row(*Array(7) { i ->
                val n = w * 7 + i - lead + 1
                if (n < 1 || n > month.lengthOfMonth()) label("") else {
                    val d = month.atDay(n)
                    val marks = (if (holiday(d) != null) "★" else "") +
                        (if (hijri(d).first == 8) "☾" else "") + (if (d in noteDays) "•" else "")
                    label("$n\n$marks").apply {
                        setBackgroundColor(Color.parseColor(if (isWork(d)) "#FFD8A8" else "#B2F2BB"))
                        setTextColor(if (d == today) Color.BLUE else Color.BLACK)
                        if (d == today) paint.isFakeBoldText = true
                        setOnClickListener { showDay(d) }
                    }
                }
            }))
        }
        for (n in 1..month.lengthOfMonth()) {
            val d = month.atDay(n)
            holiday(d)?.let { root.addView(label("★ " + fmt(d, "EEEE d MMMM") + " : " + it, 15f)) }
        }
        root.addView(label(t("Orange : travail · Vert : congé\n★ fête · ☾ Ramadan · • note",
            "Orange: work · Green: leave\n★ holiday · ☾ Ramadan · • note",
            "برتقالي: عمل · أخضر: عطلة\n★ عيد · ☾ رمضان · • ملاحظة"), 14f))
        root.addView(button(t("Mes notes", "My notes", "ملاحظاتي")) { showAllNotes() })
        root.addView(button(t("Début du cycle de travail", "Work cycle start date", "تاريخ بداية العمل")) { pickStart() })
        root.addView(button(t("Ajuster les dates lunaires", "Adjust lunar dates", "تعديل التواريخ الهجرية")) { pickOffset() })
        root.addView(button(t("Calculatrice", "Calculator", "الآلة الحاسبة")) { openCalculator() })
        root.addView(button("Langue / Language / اللغة") { pickLanguage() })
    }

    private fun pickDate(initial: LocalDate, done: (LocalDate) -> Unit) = DatePickerDialog(this,
        { _, y, m, d -> done(LocalDate.of(y, m + 1, d)) },
        initial.year, initial.monthValue - 1, initial.dayOfMonth).show()

    private fun pickStart() {
        Toast.makeText(this, t("Choisissez le 1er jour de travail", "Pick your first work day", "اختر أول يوم عمل"), Toast.LENGTH_LONG).show()
        pickDate(start()) { prefs(this).edit().putLong("start", it.toEpochDay()).apply(); render() }
    }

    private fun pickOffset() {
        val values = intArrayOf(-2, -1, 0, 1, 2)
        AlertDialog.Builder(this).setTitle(t("Décalage (jours)", "Offset (days)", "الفرق بالأيام"))
            .setItems(values.map { "%+d".format(it) }.toTypedArray()) { _, i ->
                prefs(this).edit().putInt("offset", values[i]).apply(); render()
            }.show()
    }

    private fun pickLanguage() {
        val codes = arrayOf("fr", "en", "ar")
        AlertDialog.Builder(this).setItems(arrayOf("Français", "English", "العربية")) { _, i ->
            prefs(this).edit().putString("lang", codes[i]).apply(); recreate()
        }.show()
    }

    private fun dateOf(n: JSONObject) = Instant.ofEpochMilli(n.getLong("at")).atZone(ZoneId.systemDefault()).toLocalDate()

    private fun showDay(d: LocalDate) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        val (m, day) = hijri(d)
        val info = listOfNotNull(holiday(d), if (m == 8) t("Ramadan, jour $day", "Ramadan, day $day", "رمضان، اليوم $day") else null)
        box.addView(label(info.joinToString("\n")))
        val dialog = AlertDialog.Builder(this).setTitle(fmt(d, "EEEE d MMMM yyyy"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(t("Ajouter une note", "Add note", "إضافة ملاحظة")) { _, _ -> editNote(d, null) }
            .setNegativeButton(android.R.string.cancel, null).create()
        notes(this).filter { dateOf(it) == d }.sortedBy { it.getLong("at") }
            .forEach { box.addView(noteButton(it) { dialog.dismiss() }) }
        dialog.show()
    }

    private fun timeOf(n: JSONObject) = Instant.ofEpochMilli(n.getLong("at")).atZone(ZoneId.systemDefault()).toLocalTime()

    private fun noteButton(n: JSONObject, close: () -> Unit) = button(
        fmt(dateOf(n), "d MMM yyyy") + "  " + timeOf(n) + (if (n.getInt("lead") > 0) "  ⏳" else "") +
            "\n" + n.getString("text")) {
        AlertDialog.Builder(this).setTitle(n.getString("text"))
            .setItems(arrayOf(t("Modifier", "Edit", "تعديل"), t("Supprimer", "Delete", "حذف"))) { _, i ->
                if (i == 0) { close(); editNote(dateOf(n), n) }
                else AlertDialog.Builder(this).setTitle(t("Supprimer ?", "Delete?", "حذف؟"))
                    .setPositiveButton(android.R.string.ok) { _, _ ->
                        cancel(this, n)
                        saveNotes(this, notes(this).filter { it.getInt("id") != n.getInt("id") })
                        close(); render()
                    }.setNegativeButton(android.R.string.cancel, null).show()
            }.show()
    }

    private fun showAllNotes() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 8) }
        val dialog = AlertDialog.Builder(this).setTitle(t("Mes notes", "My notes", "ملاحظاتي"))
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(t("Ajouter", "Add", "إضافة")) { _, _ -> editNote(LocalDate.now(), null) }
            .setNegativeButton(android.R.string.cancel, null).create()
        val now = System.currentTimeMillis()
        val (future, past) = notes(this).sortedBy { it.getLong("at") }.partition { it.getLong("at") > now }
        if (future.isEmpty() && past.isEmpty()) box.addView(label(t("Aucune note", "No notes", "لا توجد ملاحظات")))
        for ((title, list) in listOf(t("À venir", "Upcoming", "القادمة") to future,
                t("Passées", "Past", "السابقة") to past.reversed())) {
            if (list.isEmpty()) continue
            box.addView(label(title, 18f))
            list.forEach { box.addView(noteButton(it) { dialog.dismiss() }) }
        }
        dialog.show()
    }

    private fun editNote(initial: LocalDate, old: JSONObject?) {
        var date = initial
        var time = old?.let { timeOf(it) } ?: LocalTime.of(8, 0)
        val dateButton = button(fmt(date, "EEEE d MMMM yyyy")) {}
        dateButton.setOnClickListener { pickDate(date) { date = it; dateButton.text = fmt(it, "EEEE d MMMM yyyy") } }
        val timeButton = button(time.toString()) {}
        timeButton.setOnClickListener {
            TimePickerDialog(this, { _, h, m -> time = LocalTime.of(h, m); timeButton.text = time.toString() },
                time.hour, time.minute, true).show()
        }
        val oldLead = old?.getInt("lead") ?: 0
        val unitIndex = if (oldLead > 0 && oldLead % 1440 == 0) 2 else if (oldLead > 0 && oldLead % 60 == 0) 1 else 0
        val factors = intArrayOf(1, 60, 1440)
        val input = EditText(this).apply {
            hint = t("Votre note", "Your note", "ملاحظتك"); setText(old?.getString("text") ?: "")
        }
        val amount = EditText(this).apply {
            hint = t("Me prévenir avant (vide = non)", "Notify me before (empty = no)", "نبهني قبل (فارغ = لا)")
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            if (oldLead > 0) setText((oldLead / factors[unitIndex]).toString())
        }
        val unit = Spinner(this)
        unit.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, arrayOf(
            t("minutes", "minutes", "دقائق"), t("heures", "hours", "ساعات"), t("jours", "days", "أيام")))
        unit.setSelection(unitIndex)
        val preAlarm = CheckBox(this).apply {
            text = t("Alarme sonore au rappel anticipé", "Ring at the early reminder", "منبه صوتي عند التنبيه المسبق")
            isChecked = old?.optBoolean("preAlarm", false) ?: true
        }
        val alarm = CheckBox(this).apply {
            text = t("Alarme sonore à l'heure exacte", "Ring at the exact time", "منبه صوتي في الوقت المحدد")
            isChecked = old?.optBoolean("alarm", true) ?: true
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(32, 16, 32, 0)
            listOf(dateButton, timeButton, input, amount, unit, preAlarm, alarm).forEach { addView(it) }
        }
        AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val at = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val lead = ((amount.text.toString().toLongOrNull() ?: 0L).coerceIn(0L, 525600L) *
                    factors[unit.selectedItemPosition]).coerceAtMost(525600L).toInt()
                val now = System.currentTimeMillis()
                if (at <= now && at != old?.getLong("at")) {
                    toast(t("Heure déjà passée, rien n'a été enregistré", "Time has passed, nothing saved",
                        "الوقت فات، لم يتم الحفظ"))
                } else {
                    if (at > now && lead > 0 && at - lead * 60_000L <= now) toast(t(
                        "Rappel anticipé déjà passé", "Early reminder already passed", "وقت التنبيه المسبق فات"))
                    val id = old?.getInt("id") ?: prefs(this).getInt("nextId", 1)
                    if (old == null) prefs(this).edit().putInt("nextId", id + 1).apply() else cancel(this, old)
                    val n = JSONObject().put("id", id).put("at", at).put("lead", lead)
                        .put("preAlarm", preAlarm.isChecked).put("alarm", alarm.isChecked)
                        .put("text", input.text.toString().ifBlank { t("Rappel", "Reminder", "تذكير") })
                    saveNotes(this, notes(this).filter { it.getInt("id") != id } + n)
                    schedule(this, n); render()
                }
            }.setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun openCalculator() {
        val expr = label("", 26f)
        val result = label("", 34f)
        val history = label(prefs(this).getString("history", "")!!, 14f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; layoutDirection = View.LAYOUT_DIRECTION_LTR; setPadding(16, 16, 16, 16)
        }
        listOf(history, expr, result).forEach { it.textDirection = View.TEXT_DIRECTION_LTR; box.addView(it) }
        listOf("C()⌫", "789÷", "456×", "123-", "%0.+", "=").forEach { keys ->
            box.addView(row(*keys.map { k ->
                button(k.toString()) {
                    val e = expr.text.toString()
                    when (k) {
                        'C' -> expr.text = ""
                        '⌫' -> expr.text = e.dropLast(1)
                        '=' -> {
                            val r = evaluate(e)
                            if (r != null) {
                                val h = (history.text.toString().lines() + "$e = $r")
                                    .filter { it.isNotBlank() }.takeLast(3).joinToString("\n")
                                history.text = h; prefs(this).edit().putString("history", h).apply()
                                expr.text = r
                            }
                        }
                        else -> expr.append(k.toString())
                    }
                    val now = expr.text.toString()
                    result.text = if (now.isEmpty()) "" else evaluate(now)
                        ?: if (k == '=') t("Erreur", "Error", "خطأ") else ""
                }.apply { textSize = 22f }
            }.toTypedArray()))
        }
        AlertDialog.Builder(this).setView(ScrollView(this).apply { addView(box) }).show()
    }

    private fun evaluate(s: String): String? = try {
        val c = Calc(s)
        val v = c.expr()
        if (!c.done() || !v.isFinite()) null
        else v.toBigDecimal().round(java.math.MathContext(12)).stripTrailingZeros().toPlainString()
    } catch (_: NumberFormatException) { null }
}

// Priorité des opérations, parenthèses, pourcentage et nombres négatifs
private class Calc(private val s: String) {
    private var i = 0
    fun done() = i == s.length
    private fun eat(c: Char) = (i < s.length && s[i] == c).also { if (it) i++ }

    fun expr(): Double {
        var v = term()
        while (true) v = if (eat('+')) v + term() else if (eat('-')) v - term() else return v
    }

    private fun term(): Double {
        var v = factor()
        while (true) v = if (eat('×')) v * factor() else if (eat('÷')) v / factor() else return v
    }

    private fun factor(): Double {
        if (eat('-')) return -factor()
        var v: Double
        if (eat('(')) { v = expr(); eat(')') } else {
            val from = i
            while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
            v = s.substring(from, i).toDouble()
        }
        while (eat('%')) v /= 100
        return v
    }
}
