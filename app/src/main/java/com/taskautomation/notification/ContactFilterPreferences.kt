package com.taskautomation.notification

import android.content.Context
import android.provider.ContactsContract

object ContactFilterPreferences {
    private const val PREFS_NAME = "task_auto_contact_filters"
    private const val KEY_BLOCKED_CONTACTS = "blocked_contacts"
    private const val KEY_FILTER_ENABLED = "contact_filter_enabled"

    data class ContactItem(val name: String)

    fun getDeviceContacts(context: Context): List<ContactItem> {
        val contacts = mutableListOf<ContactItem>()
        val cursor = context.contentResolver.query(
            ContactsContract.Contacts.CONTENT_URI,
            arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
            null, null,
            "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
        )
        cursor?.use {
            val nameIndex = it.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            while (it.moveToNext()) {
                val name = if (nameIndex >= 0) it.getString(nameIndex) else null
                if (!name.isNullOrBlank()) contacts.add(ContactItem(name))
            }
        }
        return contacts.distinctBy { it.name.lowercase() }
    }

    fun isFilterEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_FILTER_ENABLED, false)

    fun getBlockedContacts(context: Context): Set<String> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_BLOCKED_CONTACTS, emptySet())?.toSet() ?: emptySet()

    fun saveBlockedContacts(context: Context, contactNames: Set<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_FILTER_ENABLED, true)
            .putStringSet(KEY_BLOCKED_CONTACTS, contactNames)
            .apply()
    }

    fun clearFilter(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_FILTER_ENABLED, false)
            .putStringSet(KEY_BLOCKED_CONTACTS, emptySet())
            .apply()
    }

    fun isContactBlocked(context: Context, title: String?, text: String?): Boolean {
        if (!isFilterEnabled(context)) return false
        val blocked = getBlockedContacts(context)
        if (blocked.isEmpty()) return false
        val combined = buildString {
            if (!title.isNullOrBlank()) append(title.lowercase())
            append(" ")
            if (!text.isNullOrBlank()) append(text.lowercase())
        }
        return blocked.any { contactName -> combined.contains(contactName.lowercase()) }
    }
}
