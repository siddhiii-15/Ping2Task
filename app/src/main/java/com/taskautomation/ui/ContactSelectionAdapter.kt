package com.taskautomation.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.taskautomation.R
import com.taskautomation.notification.ContactFilterPreferences

class ContactSelectionAdapter(
    contacts: List<ContactFilterPreferences.ContactItem>,
    blockedContacts: Set<String>
) : RecyclerView.Adapter<ContactSelectionAdapter.ContactViewHolder>() {

    private val items = contacts.toList()
    private val checkedNames = blockedContacts.toMutableSet()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ContactViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_filter_contact, parent, false)
        return ContactViewHolder(view)
    }

    override fun onBindViewHolder(holder: ContactViewHolder, position: Int) = holder.bind(items[position])
    override fun getItemCount(): Int = items.size
    fun getBlockedContacts(): Set<String> = checkedNames.toSet()

    inner class ContactViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val nameView: TextView = itemView.findViewById(R.id.tvContactName)
        private val checkBox: CheckBox = itemView.findViewById(R.id.cbContactBlocked)

        fun bind(contact: ContactFilterPreferences.ContactItem) {
            nameView.text = contact.name
            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = contact.name in checkedNames
            itemView.setOnClickListener { checkBox.isChecked = !checkBox.isChecked; updateSelection(contact.name, checkBox.isChecked) }
            checkBox.setOnClickListener { updateSelection(contact.name, checkBox.isChecked) }
        }
    }

    private fun updateSelection(name: String, checked: Boolean) {
        if (checked) checkedNames.add(name) else checkedNames.remove(name)
    }
}
