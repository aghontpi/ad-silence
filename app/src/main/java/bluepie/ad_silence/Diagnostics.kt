package bluepie.ad_silence

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.text.Html
import android.text.format.DateFormat
import android.text.method.LinkMovementMethod
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.LinkedList

/** Remembers the last decisions, without any notification text. */
internal class Diagnostics {
    private data class Event(val time: Long, val pkg: String, val reason: Int, val count: Int = 1)
    private val events = LinkedList<Event>()
    val reasons get() = events.map { it.reason }
    var lastReason: Int? = null
        private set

    fun record(reason: Int, pkg: String = "") {
        lastReason = reason
        // Players repost the same notification often. Repeats share one entry so they cannot push ads out.
        val last = events.firstOrNull()
        val repeat = last != null && last.reason == reason && last.pkg == pkg
        if (repeat) events.removeFirst()
        else if (events.size == LIMIT) {
            // Two players can alternate, so drop normal playback before anything about ads.
            val normal = events.indexOfLast { it.reason == R.string.diag_playing }
            if (normal >= 0) events.removeAt(normal) else events.removeLast()
        }
        events.addFirst(Event(System.currentTimeMillis(), pkg, reason, if (repeat) last!!.count + 1 else 1))
    }

    fun show(activity: Activity) {
        val clock = DateFormat.getTimeFormat(activity)
        val status = activity.getString(ListenerHealth.status(activity))
        val shown = events.toList()
        fun source(event: Event) = listOf(event.pkg, if (event.count > 1) "×${event.count}" else "")
            .filter { it.isNotEmpty() }.joinToString("  ")

        val dialog = activity.showPlainDialog(R.string.diagnostics,
            message = if (shown.isEmpty()) status + "\n\n" + activity.getString(R.string.no_events) else status,
            secondary = DialogAction(R.string.copy_report),
            primary = DialogAction(R.string.close))

        val list = dialog.findViewById<LinearLayout>(R.id.dialog_choices)
        for (event in shown) {
            val row = activity.layoutInflater.inflate(R.layout.item_diagnostic, list, false)
            row.findViewById<TextView>(R.id.event_reason).run {
                setText(event.reason)
                if (event.reason in HIGHLIGHTED) setTextColor(activity.getColorFromTheme(android.R.attr.colorAccent))
            }
            row.findViewById<TextView>(R.id.event_time).text = clock.format(event.time)
            row.findViewById<TextView>(R.id.event_source).run {
                text = source(event)
                visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
            }
            list.addView(row)
        }

        val help = activity.layoutInflater.inflate(R.layout.dialog_help_link, list, false) as TextView
        @Suppress("DEPRECATION")
        help.text = Html.fromHtml(activity.getString(R.string.diagnostics_help))
        help.movementMethod = LinkMovementMethod.getInstance()
        list.addView(help)

        val copy = dialog.findViewById<Button>(R.id.btn_cancel)
        if (shown.isEmpty()) copy.visibility = View.GONE
        // Copying keeps the dialog open.
        copy.setOnClickListener {
            val report = listOf("Ad-silence ${BuildConfig.VERSION_NAME}, Android ${Build.VERSION.RELEASE}, " +
                "${Build.MANUFACTURER} ${Build.MODEL}", status) + shown.map {
                listOf(clock.format(it.time), activity.getString(it.reason), source(it))
                    .filter { part -> part.isNotEmpty() }.joinToString("  ")
            }
            (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                .setPrimaryClip(ClipData.newPlainText("Ad-silence", report.joinToString("\n")))
            Toast.makeText(activity, R.string.report_copied, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val LIMIT = 20
        val HIGHLIGHTED = setOf(R.string.diag_match, R.string.diag_delay, R.string.diag_muted,
            R.string.diag_blocked, R.string.diag_unmute_blocked)
    }
}
