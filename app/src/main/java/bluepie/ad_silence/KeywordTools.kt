package bluepie.ad_silence

import android.app.Activity
import android.app.AlertDialog
import android.app.Notification
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.TextView

internal fun parseKeywords(text: String): List<String> = text.split(",").map { it.trim() }.filter { it.isNotEmpty() }

/** Checks typed notification text with the keywords in the editor, before they are saved. */
internal fun Activity.previewKeywords(pkg: String, words: List<String>) {
    val view = layoutInflater.inflate(R.layout.dialog_keyword_preview, null)
    val dialog = AlertDialog.Builder(this).setView(view).create()
    val inputs = mapOf(
        Notification.EXTRA_TITLE to R.id.sample_title,
        Notification.EXTRA_TEXT to R.id.sample_text,
        Notification.EXTRA_SUB_TEXT to R.id.sample_sub,
        Notification.EXTRA_BIG_TEXT to R.id.sample_big
    ).mapValues { view.findViewById<EditText>(it.value) }
    val result = view.findViewById<TextView>(R.id.sample_result)

    view.findViewById<Button>(R.id.btn_cancel).setOnClickListener { dialog.dismiss() }
    view.findViewById<Button>(R.id.btn_check).setOnClickListener {
        val notification = Notification()
        inputs.forEach { (key, field) ->
            if (field.length() > 0) notification.extras.putCharSequence(key, field.text.toString())
        }
        val isAd = NotificationParser(AppNotification(this, notification, pkg), words).isAd()
        result.setText(if (isAd) R.string.diag_match else R.string.diag_clean)
        result.setTextColor(getColorFromTheme(
            if (isAd) android.R.attr.colorAccent else android.R.attr.textColorSecondary))
        result.visibility = View.VISIBLE
    }

    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    dialog.show()
}

/** The notification text of a Debug Log row. Rows written by Ad-silence itself have none. */
internal fun LogEntry.keywordChoices(): List<String> {
    if (appName == "AdSilence" || fromPlayer) return emptyList()
    val fields = listOf(title, text, subText)
    if (fields.all { it.isEmpty() }) return listOf("allow-keyword-empty")
    return fields.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
}

/** Turns the text of a Debug Log row into a keyword of [rule]. Nothing is saved until the editor is. */
internal fun Activity.captureKeyword(entry: LogEntry, rule: CustomApp, edit: (CustomApp) -> Unit): Boolean {
    val choices = entry.keywordChoices()
    if (choices.isEmpty()) return false
    showPlainDialog(R.string.pick_keyword, choices = choices.map { choice ->
        choice to {
            val dialog = showPlainDialog(R.string.review_keyword, input = choice,
                primary = DialogAction(R.string.review_rule))
            val input = dialog.findViewById<EditText>(R.id.dialog_input)
            // Stay open until the text is a single keyword.
            dialog.findViewById<Button>(R.id.btn_primary).setOnClickListener {
                val word = input.text.toString().trim()
                if (word.isEmpty() || ',' in word) input.error = getString(R.string.single_keyword)
                else {
                    dialog.dismiss()
                    edit(rule.copy(keywords = (rule.keywords + word).distinct()))
                }
            }
        }
    })
    return true
}
