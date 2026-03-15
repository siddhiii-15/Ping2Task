package com.taskautomation.ui

import android.graphics.drawable.GradientDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.ImageButton
import android.widget.TextView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.taskautomation.R
import com.taskautomation.database.TaskEntity

enum class TaskDisplayMode {
    PENDING,
    COMPLETED,
    EXPIRED
}

class TaskAdapter(
    private val displayMode: TaskDisplayMode,
    private val onCompleteClick: ((TaskEntity) -> Unit)? = null,
    private val onUncompleteClick: ((TaskEntity) -> Unit)? = null,
    private val onEditClick: ((TaskEntity) -> Unit)? = null,
    private val onDeleteClick: ((TaskEntity) -> Unit)? = null
) : ListAdapter<TaskEntity, TaskAdapter.TaskViewHolder>(TaskDiffCallback()) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TaskViewHolder {
        val view = LayoutInflater.from(parent.context).inflate(R.layout.item_task_card, parent, false)
        return TaskViewHolder(view)
    }

    override fun onBindViewHolder(holder: TaskViewHolder, position: Int) {
        holder.bind(getItem(position), displayMode, onCompleteClick, onUncompleteClick, onEditClick, onDeleteClick)
    }

    class TaskViewHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
        private val urgencyStrip: View = itemView.findViewById(R.id.urgencyStrip)
        private val tvTaskTitle: TextView = itemView.findViewById(R.id.tvTaskTitle)
        private val tvSourceName: TextView = itemView.findViewById(R.id.tvSourceName)
        private val tvDeadline: TextView = itemView.findViewById(R.id.tvDeadline)
        private val tvUrgency: TextView = itemView.findViewById(R.id.tvUrgency)
        private val tvExpiredLabel: TextView = itemView.findViewById(R.id.tvExpiredLabel)
        private val cbComplete: CheckBox = itemView.findViewById(R.id.cbComplete)
        private val tvCompletedMark: TextView = itemView.findViewById(R.id.tvCompletedMark)
        private val btnEdit: ImageButton = itemView.findViewById(R.id.btnEdit)
        private val btnDelete: ImageButton = itemView.findViewById(R.id.btnDelete)

        fun bind(
            task: TaskEntity,
            mode: TaskDisplayMode,
            onCompleteClick: ((TaskEntity) -> Unit)?,
            onUncompleteClick: ((TaskEntity) -> Unit)?,
            onEditClick: ((TaskEntity) -> Unit)?,
            onDeleteClick: ((TaskEntity) -> Unit)?
        ) {
            // Line 1: Task title (bold)
            tvTaskTitle.text = task.taskText

            // Line 2: Source / sender name (smaller text, same size as deadline)
            if (!task.sourceName.isNullOrBlank()) {
                tvSourceName.text = task.sourceName
                tvSourceName.visibility = View.VISIBLE
            } else {
                tvSourceName.visibility = View.GONE
            }

            // Line 3: Deadline
            if (!task.deadline.isNullOrBlank()) {
                tvDeadline.text = itemView.context.getString(R.string.deadline_label, task.deadline)
                tvDeadline.visibility = View.VISIBLE
            } else {
                tvDeadline.visibility = View.GONE
            }

            // Urgency color
            val urgencyColor = when (task.urgency?.lowercase()) {
                "high" -> 0xFFE53935.toInt()
                "medium" -> 0xFFFB8C00.toInt()
                else -> 0xFF43A047.toInt()
            }
            urgencyStrip.setBackgroundColor(urgencyColor)

            if (!task.urgency.isNullOrBlank()) {
                tvUrgency.text = itemView.context.getString(R.string.urgency_label, task.urgency)
                tvUrgency.setTextColor(urgencyColor)
                val bg = GradientDrawable().apply { cornerRadius = 16f; setColor(urgencyColor and 0x33FFFFFF) }
                tvUrgency.background = bg
                tvUrgency.visibility = View.VISIBLE
            } else {
                tvUrgency.visibility = View.GONE
            }

            // Edit / Delete
            btnEdit.setOnClickListener { onEditClick?.invoke(task) }
            btnDelete.setOnClickListener { onDeleteClick?.invoke(task) }

            when (mode) {
                TaskDisplayMode.PENDING -> {
                    cbComplete.visibility = View.VISIBLE
                    tvCompletedMark.visibility = View.GONE
                    tvExpiredLabel.visibility = View.GONE
                    cbComplete.isChecked = false
                    cbComplete.setOnClickListener { onCompleteClick?.invoke(task) }
                }
                TaskDisplayMode.COMPLETED -> {
                    cbComplete.visibility = View.VISIBLE
                    cbComplete.isChecked = true
                    tvCompletedMark.visibility = View.GONE
                    tvExpiredLabel.visibility = View.GONE
                    cbComplete.setOnClickListener { onUncompleteClick?.invoke(task) }
                }
                TaskDisplayMode.EXPIRED -> {
                    cbComplete.visibility = View.VISIBLE
                    tvCompletedMark.visibility = View.GONE
                    tvExpiredLabel.visibility = View.VISIBLE
                    cbComplete.isChecked = false
                    cbComplete.setOnClickListener { onCompleteClick?.invoke(task) }
                }
            }
        }
    }

    class TaskDiffCallback : DiffUtil.ItemCallback<TaskEntity>() {
        override fun areItemsTheSame(oldItem: TaskEntity, newItem: TaskEntity) = oldItem.id == newItem.id
        override fun areContentsTheSame(oldItem: TaskEntity, newItem: TaskEntity) = oldItem == newItem
    }
}
