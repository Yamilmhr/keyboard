// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai.snippets

import helium314.keyboard.latin.RichInputConnection

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import helium314.keyboard.latin.utils.prefs
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TextSnippet(
    val id: String,
    val shortcut: String,
    val expansion: String,
    val label: String
)

class SnippetManager(private val context: Context) {
    private val prefs: SharedPreferences = context.prefs()

    fun getAllSnippets(): List<TextSnippet> {
        val raw = prefs.getString(PREF_SNIPPETS_JSON, null)
        if (raw.isNullOrBlank()) {
            return getDefaultSnippets()
        }
        return try {
            val array = JSONArray(raw)
            val list = mutableListOf<TextSnippet>()
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    TextSnippet(
                        id = obj.optString("id", System.currentTimeMillis().toString()),
                        shortcut = obj.getString("shortcut"),
                        expansion = obj.getString("expansion"),
                        label = obj.optString("label", obj.getString("shortcut"))
                    )
                )
            }
            if (list.isEmpty()) getDefaultSnippets() else list
        } catch (_: Exception) {
            getDefaultSnippets()
        }
    }

    fun saveSnippets(snippets: List<TextSnippet>) {
        val array = JSONArray()
        for (s in snippets) {
            val obj = JSONObject()
            obj.put("id", s.id)
            obj.put("shortcut", s.shortcut.trim())
            obj.put("expansion", s.expansion)
            obj.put("label", s.label.trim())
            array.put(obj)
        }
        prefs.edit { putString(PREF_SNIPPETS_JSON, array.toString()) }
    }

    fun addSnippet(shortcut: String, expansion: String, label: String = "") {
        val list = getAllSnippets().toMutableList()
        val s = shortcut.trim()
        val lbl = label.trim().ifBlank { s }
        list.removeAll { it.shortcut.equals(s, ignoreCase = true) }
        list.add(TextSnippet(System.currentTimeMillis().toString(), s, expansion, lbl))
        saveSnippets(list)
    }

    fun deleteSnippet(id: String) {
        val list = getAllSnippets().filterNot { it.id == id }
        saveSnippets(list)
    }

    fun resolvePlaceholders(template: String): String {
        var result = template
        if (result.contains("{date}")) {
            val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            result = result.replace("{date}", dateStr)
        }
        if (result.contains("{time}")) {
            val timeStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
            result = result.replace("{time}", timeStr)
        }
        if (result.contains("{shamsi}")) {
            val shamsiStr = PersianCalendarHelper.getTodayPersianDate()
            result = result.replace("{shamsi}", shamsiStr)
        }
        if (result.contains("{clipboard}")) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            val clipText = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
            result = result.replace("{clipboard}", clipText)
        }
        return result
    }

    fun matchSnippet(textBeforeCursor: String): Pair<TextSnippet, String>? {
        if (textBeforeCursor.isBlank()) return null
        val snippets = getAllSnippets()
        for (snippet in snippets) {
            if (snippet.shortcut.isNotBlank() && textBeforeCursor.endsWith(snippet.shortcut)) {
                val expanded = resolvePlaceholders(snippet.expansion)
                return Pair(snippet, expanded)
            }
        }
        return null
    }

    companion object {
        const val PREF_SNIPPETS_JSON = "pref_snippets_json"
        const val PREF_AUTO_EXPAND_SNIPPETS = "pref_auto_expand_snippets"

        fun getDefaultSnippets(): List<TextSnippet> = listOf(
            TextSnippet("1", ";date", "{date}", "Current Date"),
            TextSnippet("2", ";time", "{time}", "Current Time"),
            TextSnippet("3", ";shamsi", "{shamsi}", "تاریخ شمسی"),
            TextSnippet("4", ";clip", "{clipboard}", "Paste Clipboard"),
            TextSnippet("5", ";thanks", "Thank you very much!", "Thanks"),
            TextSnippet("6", ";mamnoon", "خیلی ممنون و سپاسگزارم.", "تشکر فارسی")
        )
        fun isAutoExpandEnabled(context: Context): Boolean =
            context.prefs().getBoolean(PREF_AUTO_EXPAND_SNIPPETS, true)

        @JvmStatic
        fun matchesPendingWord(connection: RichInputConnection, context: Context, composingWord: String): Boolean {
            if (!isAutoExpandEnabled(context) || composingWord.isBlank()) return false
            val before = connection.getTextBeforeCursor(40, 0)?.toString().orEmpty()
            val candidate = before + composingWord
            return SnippetManager(context).getAllSnippets().any {
                it.shortcut.isNotBlank() && candidate.endsWith(it.shortcut)
            }
        }

        @JvmStatic
        fun tryExpand(connection: RichInputConnection, context: Context): Boolean {
            if (!isAutoExpandEnabled(context)) return false
            val before = connection.getTextBeforeCursor(40, 0)?.toString() ?: return false
            val mgr = SnippetManager(context)
            val match = mgr.matchSnippet(before) ?: return false
            val (snippet, expanded) = match
            connection.deleteTextBeforeCursor(snippet.shortcut.length)
            connection.commitText(expanded, 1)
            return true
        }
    }
}
