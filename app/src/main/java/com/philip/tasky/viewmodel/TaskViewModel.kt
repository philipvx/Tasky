package com.philip.tasky.viewmodel

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.Task
import com.philip.tasky.notification.NotificationReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Calendar

class TaskViewModel(
    private val userId: String,
    private val userName: String,
    private val classCode: String,
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    var title by mutableStateOf("")
    var description by mutableStateOf("")
    var taskType by mutableStateOf("individual") // "individual", "class", or "group"
    var eventType by mutableStateOf("TUGAS") // "ABSEN", "TUGAS", "PROJECT", "LAINNYA"

    var selectedGroupId by mutableStateOf("")
    var selectedGroupName by mutableStateOf("")
    var joinedGroups by mutableStateOf<List<com.philip.tasky.model.Group>>(emptyList())

    var deadlineYear by mutableStateOf(Calendar.getInstance().get(Calendar.YEAR))
    var deadlineMonth by mutableStateOf(Calendar.getInstance().get(Calendar.MONTH))
    var deadlineDay by mutableStateOf(Calendar.getInstance().get(Calendar.DAY_OF_MONTH))
    
    var deadlineHour by mutableStateOf(12)
    var deadlineMinute by mutableStateOf(0)

    private val _saveState = MutableStateFlow<SaveState>(SaveState.Idle)
    val saveState: StateFlow<SaveState> = _saveState.asStateFlow()

    init {
        loadJoinedGroups()
    }

    private fun loadJoinedGroups() {
        viewModelScope.launch {
            repository.getJoinedGroups(userId).collect {
                joinedGroups = it
                if (it.isNotEmpty() && selectedGroupId.isEmpty()) {
                    selectedGroupId = it[0].id
                    selectedGroupName = it[0].name
                }
            }
        }
    }

    fun saveTask(context: Context) {
        if (title.isBlank()) {
            _saveState.value = SaveState.Error("Title cannot be empty")
            return
        }

        val calendar = Calendar.getInstance().apply {
            set(Calendar.YEAR, deadlineYear)
            set(Calendar.MONTH, deadlineMonth)
            set(Calendar.DAY_OF_MONTH, deadlineDay)
            set(Calendar.HOUR_OF_DAY, deadlineHour)
            set(Calendar.MINUTE, deadlineMinute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val deadlineTimeMillis = calendar.timeInMillis

        if (deadlineTimeMillis < System.currentTimeMillis()) {
            _saveState.value = SaveState.Error("Deadline cannot be in the past")
            return
        }

        _saveState.value = SaveState.Loading

        viewModelScope.launch {
            try {
                val task = Task(
                    title = title,
                    description = description,
                    type = taskType,
                    eventType = if (taskType != "individual") eventType else "",
                    creatorId = userId,
                    creatorName = userName,
                    deadline = deadlineTimeMillis,
                    createdAt = System.currentTimeMillis(),
                    classCode = if (taskType == "class") classCode else "",
                    groupId = if (taskType == "group") selectedGroupId else "",
                    groupName = if (taskType == "group") selectedGroupName else ""
                )
                val newTaskId = repository.addTask(task)
                
                // Schedule local reminder alarm
                scheduleNotification(context, task.copy(id = newTaskId))
                
                _saveState.value = SaveState.Success
            } catch (e: Exception) {
                _saveState.value = SaveState.Error(e.localizedMessage ?: "Failed to add task")
            }
        }
    }

    private fun scheduleNotification(context: Context, task: Task) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, NotificationReceiver::class.java).apply {
            putExtra("TASK_ID", task.id)
            putExtra("USER_ID", userId)
            putExtra("TASK_TITLE", "Deadline: ${task.title}")
            putExtra("TASK_DESC", task.description.ifEmpty { "Reminder for your task." })
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            task.id.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // Schedule notification exactly at the deadline time
        val triggerTime = task.deadline

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
                    // Fallback to inexact alarm if permission is missing on Android 12+
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                } else {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
                }
            } else {
                alarmManager.set(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
            }
        } catch (e: SecurityException) {
            // Safe fallback if exact alarm permission throws exception
            alarmManager.set(AlarmManager.RTC_WAKEUP, triggerTime, pendingIntent)
        }
    }

    fun resetState() {
        _saveState.value = SaveState.Idle
    }
}

sealed interface SaveState {
    object Idle : SaveState
    object Loading : SaveState
    object Success : SaveState
    data class Error(val message: String) : SaveState
}
