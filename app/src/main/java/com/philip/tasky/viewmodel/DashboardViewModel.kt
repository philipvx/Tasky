package com.philip.tasky.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.Task
import com.philip.tasky.model.Habit
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class DashboardViewModel(
    private val userId: String,
    private val classCode: String,
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    // Fetch both class and group tasks in one listener
    private val allTasks: StateFlow<List<Task>> = repository.getClassAndGroupTasks(classCode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Filter for class tasks in memory
    val classTasks: StateFlow<List<Task>> = allTasks
        .map { list ->
            list.filter { it.type == "class" || (it.type == "group" && it.groupId.isBlank()) }
                .sortedBy { it.deadline }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Fetch joined group IDs to filter study group tasks
    private val joinedGroupIds: StateFlow<Set<String>> = repository.getJoinedGroups(userId)
        .map { list -> list.map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    // Combine tasks and group IDs to filter study group tasks in memory
    val studyGroupTasks: StateFlow<List<Task>> = combine(allTasks, joinedGroupIds) { tasks, groupIds ->
        tasks.filter { it.type == "group" && groupIds.contains(it.groupId) }
            .sortedBy { it.deadline }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val individualTasks: StateFlow<List<Task>> = repository.getIndividualTasks(userId)
        .map { list -> list.sortedBy { it.deadline } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // UI State for circular progress card combining all three categories
    val progressMetrics: StateFlow<ProgressMetrics> = combine(classTasks, studyGroupTasks, individualTasks) { classList, studyGroupList, individualList ->
        val totalIndividual = individualList.size
        val completedIndividual = individualList.count { it.completedBy.contains(userId) }

        val totalClass = classList.size
        val completedClass = classList.count { it.completedBy.contains(userId) }

        val totalStudyGroup = studyGroupList.size
        val completedStudyGroup = studyGroupList.count { it.completedBy.contains(userId) }

        val total = totalIndividual + totalClass + totalStudyGroup
        val completed = completedIndividual + completedClass + completedStudyGroup
        val percentage = if (total > 0) (completed.toFloat() / total.toFloat()) else 0.0f
        
        ProgressMetrics(
            totalTasks = total,
            completedTasks = completed,
            progressPercentage = percentage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProgressMetrics())

    fun toggleTaskCompletion(taskId: String, isCompleted: Boolean) {
        viewModelScope.launch {
            try {
                repository.toggleTaskCompletion(taskId, userId, isCompleted)
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            try {
                repository.deleteTask(taskId)
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    // Habit Operations
    val habits: StateFlow<List<Habit>> = repository.getHabits(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeHabitsToday: StateFlow<List<Habit>> = habits.map { habitList ->
        val today = Calendar.getInstance()
        habitList.filter { habit ->
            habit.active && when (habit.frequency) {
                "daily" -> true
                "weekly" -> {
                    val habitCal = Calendar.getInstance().apply { timeInMillis = habit.createdAt }
                    today.get(Calendar.DAY_OF_WEEK) == habitCal.get(Calendar.DAY_OF_WEEK)
                }
                "custom" -> {
                    val startCal = Calendar.getInstance().apply {
                        timeInMillis = habit.startDate
                        set(Calendar.HOUR_OF_DAY, 0)
                        set(Calendar.MINUTE, 0)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    val endCal = Calendar.getInstance().apply {
                        timeInMillis = habit.endDate
                        set(Calendar.HOUR_OF_DAY, 23)
                        set(Calendar.MINUTE, 59)
                        set(Calendar.SECOND, 59)
                        set(Calendar.MILLISECOND, 999)
                    }
                    System.currentTimeMillis() in startCal.timeInMillis..endCal.timeInMillis
                }
                else -> false
            }
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val habitMetrics: StateFlow<HabitMetrics> = activeHabitsToday.map { activeList ->
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val todayStr = sdf.format(Date())
        val total = activeList.size
        val completed = activeList.count { it.completedDates.contains(todayStr) }
        val percentage = if (total > 0) completed.toFloat() / total.toFloat() else 0.0f

        HabitMetrics(
            totalActive = total,
            completedCount = completed,
            progressPercentage = percentage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HabitMetrics())

    fun toggleHabitCompletion(habitId: String, completed: Boolean) {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
        val dateStr = sdf.format(Date())
        viewModelScope.launch {
            try {
                repository.toggleHabitCompletion(habitId, dateStr, completed)
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    fun addHabit(title: String, description: String, frequency: String, startDate: Long = 0L, endDate: Long = 0L) {
        viewModelScope.launch {
            try {
                val habit = Habit(
                    title = title,
                    description = description,
                    creatorId = userId,
                    frequency = frequency,
                    startDate = startDate,
                    endDate = endDate,
                    createdAt = System.currentTimeMillis()
                )
                repository.addHabit(habit)
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    fun deleteHabit(habitId: String) {
        viewModelScope.launch {
            try {
                repository.deleteHabit(habitId)
            } catch (e: Exception) {
                // handle error
            }
        }
    }
}

data class ProgressMetrics(
    val totalTasks: Int = 0,
    val completedTasks: Int = 0,
    val progressPercentage: Float = 0.0f
)

data class HabitMetrics(
    val totalActive: Int = 0,
    val completedCount: Int = 0,
    val progressPercentage: Float = 0.0f
)
