package com.taskautomation.ui

import android.Manifest
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.taskautomation.R
import com.taskautomation.notification.AppFilterPreferences
import com.taskautomation.notification.ContactFilterPreferences

class MainActivity : AppCompatActivity() {

    private lateinit var taskViewModel: TaskViewModel
    private lateinit var bottomNav: BottomNavigationView
    private lateinit var mainContent: LinearLayout
    private lateinit var permissionBanner: LinearLayout

    private val requestContactsPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) showContactFilterDialog()
            else Toast.makeText(this, R.string.contact_permission_needed, Toast.LENGTH_SHORT).show()
        }

    // Request POST_NOTIFICATIONS permission for reminder notifications (Android 13+)
    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
            // Permission result handled — no special action needed
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        taskViewModel = ViewModelProvider(this)[TaskViewModel::class.java]
        bottomNav = findViewById(R.id.bottomNav)
        mainContent = findViewById(R.id.mainContent)
        permissionBanner = findViewById(R.id.permissionBanner)

        findViewById<MaterialButton>(R.id.btnGrantAccess).setOnClickListener { openNotificationAccessSettings() }
        findViewById<MaterialButton>(R.id.btnDeleteAll).setOnClickListener { showDeleteAllConfirmation() }
        findViewById<MaterialButton>(R.id.btnFilterApps).setOnClickListener { showAppFilterDialog() }
        findViewById<MaterialButton>(R.id.btnFilterContacts).setOnClickListener { onFilterContactsClicked() }

        bottomNav.setOnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_pending -> { loadFragment(PendingTasksFragment()); true }
                R.id.nav_completed -> { loadFragment(CompletedTasksFragment()); true }
                R.id.nav_expired -> { loadFragment(ExpiredTasksFragment()); true }
                else -> false
            }
        }
        if (savedInstanceState == null) bottomNav.selectedItemId = R.id.nav_pending

        // Request POST_NOTIFICATIONS permission (for reminder notifications)
        requestPostNotificationsPermission()
    }

    override fun onResume() {
        super.onResume()
        updatePermissionUI()
        taskViewModel.checkExpiredTasks()
    }

    private fun updatePermissionUI() {
        if (isNotificationAccessGranted()) {
            permissionBanner.visibility = View.GONE; mainContent.visibility = View.VISIBLE
        } else {
            permissionBanner.visibility = View.VISIBLE; mainContent.visibility = View.GONE
        }
    }

    private fun isNotificationAccessGranted(): Boolean {
        val cn = ComponentName(this, com.taskautomation.notification.NotificationListener::class.java)
        val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
        return flat != null && flat.contains(cn.flattenToString())
    }

    private fun openNotificationAccessSettings() {
        try { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        catch (_: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
    }

    private fun loadFragment(fragment: Fragment) {
        supportFragmentManager.beginTransaction().replace(R.id.fragmentContainer, fragment).commit()
    }

    private fun showDeleteAllConfirmation() {
        AlertDialog.Builder(this)
            .setTitle(R.string.delete_all_title).setMessage(R.string.delete_all_message)
            .setPositiveButton(R.string.delete_all_confirm) { _, _ -> taskViewModel.deleteAllTasks(); Toast.makeText(this, R.string.delete_all_success, Toast.LENGTH_SHORT).show() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun showAppFilterDialog() {
        val apps = AppFilterPreferences.getInstalledApps(this)
        if (apps.isEmpty()) { Toast.makeText(this, R.string.filter_no_apps, Toast.LENGTH_SHORT).show(); return }

        val currentSelection = if (AppFilterPreferences.isFilterEnabled(this)) AppFilterPreferences.getSelectedPackages(this)
        else apps.map { it.packageName }.toSet()

        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_app_filter, null)
        val recyclerView = dialogView.findViewById<RecyclerView>(R.id.recyclerFilterApps)
        val adapter = AppSelectionAdapter(apps, currentSelection)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.filter_dialog_title).setView(dialogView)
            .setPositiveButton(R.string.filter_save, null)
            .setNeutralButton(R.string.filter_allow_all) { _, _ -> AppFilterPreferences.clearFilter(this); Toast.makeText(this, R.string.filter_allow_all_saved, Toast.LENGTH_SHORT).show() }
            .setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val selected = adapter.getSelectedPackages()
                if (selected.isEmpty()) { Toast.makeText(this, R.string.filter_select_one, Toast.LENGTH_SHORT).show() }
                else { AppFilterPreferences.saveSelectedPackages(this, selected); Toast.makeText(this, R.string.filter_saved, Toast.LENGTH_SHORT).show(); dialog.dismiss() }
            }
        }
        dialog.show()
    }

    private fun onFilterContactsClicked() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) showContactFilterDialog()
        else requestContactsPermission.launch(Manifest.permission.READ_CONTACTS)
    }

    private fun showContactFilterDialog() {
        val contacts = ContactFilterPreferences.getDeviceContacts(this)
        if (contacts.isEmpty()) { Toast.makeText(this, R.string.contact_filter_no_contacts, Toast.LENGTH_SHORT).show(); return }

        val currentBlocked = ContactFilterPreferences.getBlockedContacts(this)
        val dialogView = LayoutInflater.from(this).inflate(R.layout.dialog_contact_filter, null)
        val recyclerView = dialogView.findViewById<RecyclerView>(R.id.recyclerFilterContacts)
        val adapter = ContactSelectionAdapter(contacts, currentBlocked)
        recyclerView.layoutManager = LinearLayoutManager(this)
        recyclerView.adapter = adapter

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.contact_filter_title).setView(dialogView)
            .setPositiveButton(R.string.filter_save, null)
            .setNeutralButton(R.string.contact_filter_clear) { _, _ -> ContactFilterPreferences.clearFilter(this); Toast.makeText(this, R.string.contact_filter_cleared, Toast.LENGTH_SHORT).show() }
            .setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                ContactFilterPreferences.saveBlockedContacts(this, adapter.getBlockedContacts())
                Toast.makeText(this, R.string.contact_filter_saved, Toast.LENGTH_SHORT).show(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    /**
     * Request POST_NOTIFICATIONS permission on Android 13+ so that
     * reminder notifications can be shown to the user.
     */
    private fun requestPostNotificationsPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            when {
                ContextCompat.checkSelfPermission(
                    this, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED -> { /* Already granted */ }
                else -> {
                    requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        }
    }
}
