package bluepie.ad_silence

import android.app.Activity
import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The debug log dialog expands a row when it is tapped. */
class LogAdapter(private val activity: Activity, private var logs: List<LogEntry>) : BaseAdapter() {
    private val clock = SimpleDateFormat("h:mm:ss a", Locale.getDefault())
    private val adColor = activity.getColorFromTheme(android.R.attr.colorAccent)
    private val normalColor = activity.getColorFromTheme(android.R.attr.textColorSecondary)

    override fun getCount(): Int = logs.size

    override fun getItem(position: Int): LogEntry = logs[position]

    override fun getItemId(position: Int): Long = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
        val view = convertView ?: LayoutInflater.from(parent.context).inflate(R.layout.item_log, parent, false)
        val log = getItem(position)
        fun text(id: Int) = view.findViewById<TextView>(id)

        text(R.id.log_headline).text = listOf(log.title, log.text, log.subText).firstOrNull { it.isNotBlank() }
            ?: activity.getString(R.string.log_empty)
        text(R.id.log_source).text = "${log.appName} · ${clock.format(Date(log.timestamp))}"
        text(R.id.status_text).run {
            setText(when {
                log.appName == "AdSilence" -> R.string.log_service
                log.isAd -> R.string.diag_match
                else -> R.string.log_not_ad
            })
            setTextColor(if (log.isAd && log.appName != "AdSilence") adColor else normalColor)
        }

        // Keep the field names: they match the keyword guide and bug reports.
        text(R.id.log_details).run {
            text = listOfNotNull("Title: ${log.title}", "Text: ${log.text}", "SubText: ${log.subText}", when {
                log.isEmptyMatch -> "Muted due to: Empty Title, Text & Subtext"
                !log.matchedText.isNullOrEmpty() -> "Checked Text: ${log.matchedText}"
                else -> null
            }).joinToString("\n")
            visibility = if (log.isExpanded) View.VISIBLE else View.GONE
        }
        view.findViewById<ImageView>(R.id.expand_icon)
            .setImageResource(if (log.isExpanded) R.drawable.ic_collapse else R.drawable.ic_expand)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.stateDescription = activity.getString(if (log.isExpanded) R.string.expanded else R.string.collapsed)
        }
        return view
    }

    fun updateLogs(newLogs: List<LogEntry>) {
        logs = newLogs
        notifyDataSetChanged()
    }
}
