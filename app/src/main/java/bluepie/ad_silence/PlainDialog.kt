package bluepie.ad_silence

import android.app.Activity
import android.app.AlertDialog
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

internal class DialogAction(val label: Int, val run: () -> Unit = {})

/** Shows a message, choices or one input in the app's dialog style. Every action closes the dialog. */
internal fun Activity.showPlainDialog(
    title: Int,
    message: String? = null,
    choices: List<Pair<String, () -> Unit>> = emptyList(),
    input: String? = null,
    secondary: DialogAction = DialogAction(R.string.cancel),
    primary: DialogAction? = null
): AlertDialog {
    val view = layoutInflater.inflate(R.layout.dialog_plain, null)
    val dialog = AlertDialog.Builder(this).setView(view).create()

    fun Button.closeThen(run: () -> Unit) = setOnClickListener {
        dialog.dismiss()
        run()
    }

    view.findViewById<TextView>(R.id.tv_dialog_title).setText(title)
    if (message != null) view.findViewById<TextView>(R.id.tv_dialog_message).run {
        text = message
        visibility = View.VISIBLE
    }
    if (input != null) view.findViewById<EditText>(R.id.dialog_input).run {
        setText(input)
        visibility = View.VISIBLE
    }
    val list = view.findViewById<LinearLayout>(R.id.dialog_choices)
    // Short choices fit side by side.
    val inRow = choices.size in 1..3 && choices.all { it.first.length <= 12 }
    if (inRow) list.orientation = LinearLayout.HORIZONTAL
    choices.forEachIndexed { index, (label, run) ->
        val button = layoutInflater.inflate(R.layout.dialog_choice, list, false) as Button
        if (inRow) button.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply {
            if (index > 0) marginStart = (8 * resources.displayMetrics.density).toInt()
        }
        button.text = label
        button.closeThen(run)
        list.addView(button)
    }
    view.findViewById<Button>(R.id.btn_cancel).run {
        setText(secondary.label)
        closeThen(secondary.run)
    }
    if (primary != null) view.findViewById<Button>(R.id.btn_primary).run {
        setText(primary.label)
        closeThen(primary.run)
        visibility = View.VISIBLE
    }

    dialog.window?.setBackgroundDrawableResource(android.R.color.transparent)
    dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    dialog.show()
    return dialog
}

internal fun Activity.getColorFromTheme(attribute: Int): Int {
    val values = obtainStyledAttributes(intArrayOf(attribute))
    return values.getColor(0, 0).also { values.recycle() }
}
