package com.philip.tasky.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.Task
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

class CalendarViewModel(
    private val userId: String,
    private val classCode: String,
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    private val _selectedDate = MutableStateFlow(System.currentTimeMillis())
    val selectedDate: StateFlow<Long> = _selectedDate

    private val _selectedFilter = MutableStateFlow("All") // "All", "To Do", "Complete", "In Progress"
    val selectedFilter: StateFlow<String> = _selectedFilter

    private val allTasks: StateFlow<List<Task>> = repository.getClassAndGroupTasks(classCode)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val joinedGroupIds: StateFlow<Set<String>> = repository.getJoinedGroups(userId)
        .map { list -> list.map { it.id }.toSet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptySet())

    val groupTasks: StateFlow<List<Task>> = combine(allTasks, joinedGroupIds) { tasks, groupIds ->
        tasks.filter { 
            it.type == "class" || 
            (it.type == "group" && it.groupId.isBlank()) || 
            (it.type == "group" && groupIds.contains(it.groupId))
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val individualTasks: StateFlow<List<Task>> = repository.getIndividualTasks(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Combined filtered task list
    val filteredTasks: StateFlow<List<Task>> = combine(
        groupTasks,
        individualTasks,
        _selectedDate,
        _selectedFilter
    ) { group, individual, date, filter ->
        val allTasks = group + individual
        
        // Filter by selected date (day, month, year matches)
        val filteredByDate = allTasks.filter { task ->
            isSameDay(task.deadline, date)
        }

        // Filter by completion status
        val result = when (filter) {
            "To Do" -> filteredByDate.filter { !it.completedBy.contains(userId) }
            "Complete" -> filteredByDate.filter { it.completedBy.contains(userId) }
            "In Progress" -> {
                // Not completed, and deadline is in the future
                filteredByDate.filter { !it.completedBy.contains(userId) && it.deadline > System.currentTimeMillis() }
            }
            else -> filteredByDate // "All"
        }
        
        result.sortedBy { it.deadline }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun selectDate(timestamp: Long) {
        _selectedDate.value = timestamp
    }

    fun selectFilter(filter: String) {
        _selectedFilter.value = filter
    }

    fun toggleTaskCompletion(taskId: String, isCompleted: Boolean) {
        viewModelScope.launch {
            try {
                repository.toggleTaskCompletion(taskId, userId, isCompleted)
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    private fun isSameDay(time1: Long, time2: Long): Boolean {
        val cal1 = Calendar.getInstance().apply { timeInMillis = time1 }
        val cal2 = Calendar.getInstance().apply { timeInMillis = time2 }
        return cal1.get(Calendar.YEAR) == cal2.get(Calendar.YEAR) &&
               cal1.get(Calendar.DAY_OF_YEAR) == cal2.get(Calendar.DAY_OF_YEAR)
    }
}
