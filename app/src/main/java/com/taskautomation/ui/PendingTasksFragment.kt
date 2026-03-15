package com.taskautomation.ui

import android.app.AlertDialog
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textfield.TextInputEditText
import com.taskautomation.R
import com.taskautomation.database.TaskEntity

class PendingTasksFragment : Fragment() {

    private val viewModel: TaskViewModel by activityViewModels()
    private lateinit var adapter: TaskAdapter

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View =
        inflater.inflate(R.layout.fragment_tasks, container, false)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val recyclerView = view.findViewById<RecyclerView>(R.id.recyclerTasks)
        val tvEmpty = view.findViewById<TextView>(R.id.tvEmpty)
        val fab = view.findViewById<FloatingActionButton>(R.id.fabAddTask)

        adapter = TaskAdapter(
            displayMode = TaskDisplayMode.PENDING,
            onCompleteClick = { viewModel.completeTask(it.id) },
            onEditClick = { showEditDialog(it) },
            onDeleteClick = { showDeleteDialog(it) }
        )
        recyclerView.layoutManager = LinearLayoutManager(requireContext())
        recyclerView.adapter = adapter

        fab.visibility = View.VISIBLE
        fab.setOnClickListener { showAddTaskDialog() }

        viewModel.pendingTasks.observe(viewLifecycleOwner) { tasks ->
            adapter.submitList(tasks)
            tvEmpty.visibility = if (tasks.isEmpty()) View.VISIBLE else View.GONE
            recyclerView.visibility = if (tasks.isEmpty()) View.GONE else View.VISIBLE
        }
        viewModel.checkExpiredTasks()
    }

    private fun showEditDialog(task: TaskEntity) {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_edit_task, null)
        val etName = dialogView.findViewById<TextInputEditText>(R.id.etTaskName)
        val etDeadline = dialogView.findViewById<TextInputEditText>(R.id.etDeadline)
        val rgUrgency = dialogView.findViewById<RadioGroup>(R.id.rgUrgency)

        etName.setText(task.taskText)
        etDeadline.setText(task.deadline ?: "")
        when (task.urgency?.lowercase()) { "high" -> rgUrgency.check(R.id.rbHigh); "medium" -> rgUrgency.check(R.id.rbMedium); else -> rgUrgency.check(R.id.rbLow) }

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.edit_task_title).setView(dialogView)
            .setPositiveButton(R.string.edit_save, null)
            .setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text?.toString()?.trim()
                if (name.isNullOrBlank()) { Toast.makeText(requireContext(), R.string.edit_task_name_required, Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val deadline = etDeadline.text?.toString()?.trim()?.ifBlank { null }
                val urgency = when (rgUrgency.checkedRadioButtonId) { R.id.rbHigh -> "High"; R.id.rbMedium -> "Medium"; else -> "Low" }
                viewModel.updateTask(task.id, name, deadline, urgency)
                Toast.makeText(requireContext(), R.string.task_updated, Toast.LENGTH_SHORT).show(); dialog.dismiss()
            }
        }
        dialog.show()
    }

    private fun showDeleteDialog(task: TaskEntity) {
        AlertDialog.Builder(requireContext())
            .setTitle(R.string.delete_task_title).setMessage(R.string.delete_task_message)
            .setPositiveButton(R.string.delete_task_confirm) { _, _ -> viewModel.deleteTask(task.id); Toast.makeText(requireContext(), R.string.task_deleted, Toast.LENGTH_SHORT).show() }
            .setNegativeButton(android.R.string.cancel, null).show()
    }

    private fun showAddTaskDialog() {
        val dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_edit_task, null)
        val etName = dialogView.findViewById<TextInputEditText>(R.id.etTaskName)
        val etDeadline = dialogView.findViewById<TextInputEditText>(R.id.etDeadline)
        val rgUrgency = dialogView.findViewById<RadioGroup>(R.id.rgUrgency)
        rgUrgency.check(R.id.rbLow)

        val dialog = AlertDialog.Builder(requireContext())
            .setTitle(R.string.add_task_title).setView(dialogView)
            .setPositiveButton(R.string.edit_save, null)
            .setNegativeButton(android.R.string.cancel, null).create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val name = etName.text?.toString()?.trim()
                if (name.isNullOrBlank()) { Toast.makeText(requireContext(), R.string.edit_task_name_required, Toast.LENGTH_SHORT).show(); return@setOnClickListener }
                val deadline = etDeadline.text?.toString()?.trim()?.ifBlank { null }
                val urgency = when (rgUrgency.checkedRadioButtonId) { R.id.rbHigh -> "High"; R.id.rbMedium -> "Medium"; else -> "Low" }
                viewModel.insertManualTask(name, deadline, urgency)
                Toast.makeText(requireContext(), R.string.task_added, Toast.LENGTH_SHORT).show(); dialog.dismiss()
            }
        }
        dialog.show()
    }
}
