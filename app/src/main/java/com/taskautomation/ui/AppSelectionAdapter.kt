package com.taskautomation.ui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.taskautomation.R
import com.taskautomation.notification.AppFilterPreferences

class AppSelectionAdapter(
    apps: List<AppFilterPreferences.FilterableApp>,
    selectedPackages: Set<String>
) : RecyclerView.Adapter<AppSelectionAdapter.AppSelectionViewHolder>() {

    private val items = apps.toList()
    private val checkedPackages = selectedPackages.toMutableSet()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AppSelectionViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_filter_app, parent, false)
        return AppSelectionViewHolder(view)
    }

    override fun onBindViewHolder(holder: AppSelectionViewHolder, position: Int) = holder.bind(items[position])
    override fun getItemCount(): Int = items.size
    fun getSelectedPackages(): Set<String> = checkedPackages.toSet()

    inner class AppSelectionViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val nameView: TextView = itemView.findViewById(R.id.tvAppName)
        private val checkBox: CheckBox = itemView.findViewById(R.id.cbAppSelected)

        fun bind(app: AppFilterPreferences.FilterableApp) {
            nameView.text = app.label
            checkBox.setOnCheckedChangeListener(null)
            checkBox.isChecked = app.packageName in checkedPackages
            itemView.setOnClickListener { checkBox.isChecked = !checkBox.isChecked; updateSelection(app.packageName, checkBox.isChecked) }
            checkBox.setOnClickListener { updateSelection(app.packageName, checkBox.isChecked) }
        }
    }

    private fun updateSelection(pkg: String, checked: Boolean) {
        if (checked) checkedPackages.add(pkg) else checkedPackages.remove(pkg)
    }
}
