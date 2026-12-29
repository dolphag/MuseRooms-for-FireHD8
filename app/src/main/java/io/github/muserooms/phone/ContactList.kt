package io.github.muserooms.phone

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.ContactsContract.CommonDataKinds.Phone
import io.github.muserooms.muse.protocol.CommandFailure
import org.json.JSONArray
import org.json.JSONObject

/** The phone's contacts for Muse, once the owner has let it look: only those that match what it looks for. */
internal class ContactList(private val context: Context) {
    val allowed: Boolean get() = context.checkSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED

    fun find(query: String): List<Contact> {
        val all = read()
        if (all.isEmpty()) throw CommandFailure("unavailable", "No contacts are here now: the iPhone is not connected, or " +
            "Sync Contacts is off for the Echo Show in its Bluetooth settings.")
        return ContactSearch.find(all, query)
    }

    fun findJson(query: String, max: Int): JSONObject {
        val found = find(query)
        return JSONObject().put("count", found.size).put("contacts", JSONArray().apply {
            found.take(max).forEach { c ->
                put(JSONObject().put("name", c.name).apply { if (c.reading.isNotEmpty()) put("reading", c.reading) }
                    .put("numbers", JSONArray().apply {
                        c.numbers.forEach { (number, kind) -> put(JSONObject().put("number", number).put("kind", kind)) }
                    }))
            }
        })
    }

    /** Names by their numbers' digits; none where the contacts are not here. */
    fun names(): Map<String, String> = if (allowed) ContactSearch.names(read()) else emptyMap()

    private fun read(): List<ContactNumber> {
        val columns = arrayOf(Phone.CONTACT_ID, Phone.DISPLAY_NAME, Phone.PHONETIC_NAME, Phone.NUMBER, Phone.TYPE)
        return context.contentResolver.query(Phone.CONTENT_URI, columns, null, null, null)?.use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(ContactNumber(c.getLong(0), c.getString(1).orEmpty(), c.getString(2).orEmpty(), CallerNumber.of(c.getString(3)), kind(c.getInt(4))))
                }
            }.filter { it.number.isNotEmpty() }
        } ?: throw CommandFailure("unavailable", "The contacts cannot be read now. Try again shortly.")
    }

    private fun kind(type: Int) = when (type) {
        Phone.TYPE_MOBILE -> "mobile"
        Phone.TYPE_HOME -> "home"
        Phone.TYPE_WORK, Phone.TYPE_WORK_MOBILE -> "work"
        else -> "other"
    }
}
