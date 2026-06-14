package com.philip.tasky

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.SpeakerNotes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.compose.rememberNavController
import com.philip.tasky.ui.screens.AddTaskScreen
import com.philip.tasky.ui.screens.GroupListScreen
import com.philip.tasky.ui.screens.GroupChatScreen
import com.philip.tasky.ui.screens.PrivateAiChatScreen
import com.philip.tasky.ui.screens.CalendarScreen
import com.philip.tasky.ui.screens.DashboardScreen
import com.philip.tasky.ui.screens.LoginScreen
import com.philip.tasky.ui.screens.NotesScreen
import com.philip.tasky.ui.screens.ProfileScreen
import com.philip.tasky.ui.screens.RegisterScreen
import com.philip.tasky.ui.theme.TaskyTheme
import com.philip.tasky.viewmodel.AuthViewModel
import com.philip.tasky.viewmodel.CalendarViewModel
import com.philip.tasky.viewmodel.ChatViewModel
import com.philip.tasky.viewmodel.DashboardViewModel
import com.philip.tasky.viewmodel.NotesViewModel
import com.philip.tasky.viewmodel.TaskViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val currentTheme by com.philip.tasky.ui.theme.ThemeManager.themeState.collectAsState()
            TaskyTheme(theme = currentTheme) {
                val authViewModel: AuthViewModel = viewModel()
                val currentUser by authViewModel.currentUserState.collectAsState()
                
                val navController = rememberNavController()

                if (currentUser == null) {
                    // Authentication Flow
                    NavHost(navController = navController, startDestination = "login") {
                        composable("login") {
                            LoginScreen(
                                viewModel = authViewModel,
                                onLoginSuccess = { /* Navigated automatically via state check */ },
                                onNavigateToRegister = { navController.navigate("register") }
                            )
                        }
                        composable("register") {
                            RegisterScreen(
                                viewModel = authViewModel,
                                onRegisterSuccess = { /* Navigated automatically via state check */ },
                                onNavigateToLogin = { navController.navigate("login") }
                            )
                        }
                    }
                } else {
                    // Main App Flow
                    val user = currentUser!!
                    
                    // Instantiate child view models dynamically based on user session details
                    val dashboardViewModel = rememberDashboardViewModel(user.uid, user.classCode)
                    val calendarViewModel = rememberCalendarViewModel(user.uid, user.classCode)
                    val taskViewModel = rememberTaskViewModel(user.uid, user.name, user.classCode)
                    val notesViewModel = rememberNotesViewModel(user.uid, user.name)
                    val chatViewModel = rememberChatViewModel(user.uid, user.name)

                    Scaffold(
                        bottomBar = {
                            val navBackStackEntry by navController.currentBackStackEntryAsState()
                            val currentRoute = navBackStackEntry?.destination?.route
                            
                            // Hide bottom bar on fullscreen sub-screens
                            if (currentRoute != "add_task" && 
                                currentRoute != "private_chat" && 
                                currentRoute?.startsWith("group_chat") != true
                            ) {
                                CustomBottomBar(navController = navController, currentRoute = currentRoute)
                            }
                        }
                    ) { innerPadding ->
                        Box(modifier = Modifier.padding(innerPadding)) {
                            NavHost(navController = navController, startDestination = "dashboard") {
                                composable("dashboard") {
                                    DashboardScreen(
                                        user = user,
                                        viewModel = dashboardViewModel,
                                        onNavigateToNotifications = {
                                            navController.navigate("calendar") {
                                                popUpTo("dashboard") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        onNavigateToPrivateChat = { navController.navigate("private_chat") },
                                        onNavigateToGroupList = { navController.navigate("group_list") }
                                    )
                                }
                                composable("calendar") {
                                    CalendarScreen(
                                        userId = user.uid,
                                        viewModel = calendarViewModel,
                                        onNavigateToNotifications = {
                                            navController.navigate("calendar") {
                                                popUpTo("dashboard") { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    )
                                }
                                composable("add_task") {
                                    AddTaskScreen(
                                        viewModel = taskViewModel,
                                        onNavigateBack = { navController.popBackStack() },
                                        onNavigateToNotifications = {}
                                    )
                                }
                                composable("notes") {
                                    NotesScreen(
                                        user = user,
                                        viewModel = notesViewModel,
                                        onNavigateToNotifications = {}
                                    )
                                }
                                composable("profile") {
                                    ProfileScreen(
                                        user = user,
                                        viewModel = authViewModel,
                                        chatViewModel = chatViewModel
                                    )
                                }
                                composable("group_list") {
                                    GroupListScreen(
                                        viewModel = chatViewModel,
                                        onNavigateToGroupChat = { gid -> navController.navigate("group_chat/$gid") },
                                        onNavigateBack = { navController.popBackStack() }
                                    )
                                }
                                composable("group_chat/{groupId}") { backStackEntry ->
                                    val groupId = backStackEntry.arguments?.getString("groupId") ?: ""
                                    LaunchedEffect(groupId) {
                                        chatViewModel.selectGroup(groupId)
                                    }
                                    GroupChatScreen(
                                        currentUserId = user.uid,
                                        currentUserRole = user.role,
                                        viewModel = chatViewModel,
                                        onNavigateBack = { navController.popBackStack() }
                                    )
                                }
                                composable("private_chat") {
                                    PrivateAiChatScreen(
                                        user = user,
                                        viewModel = chatViewModel,
                                        onNavigateBack = { navController.popBackStack() }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CustomBottomBar(navController: NavHostController, currentRoute: String?) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 10.dp, horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BottomNavItem(
            icon = Icons.Default.Home,
            label = "Home",
            isSelected = currentRoute == "dashboard",
            onClick = {
                navController.navigate("dashboard") {
                    popUpTo("dashboard") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )

        BottomNavItem(
            icon = Icons.Default.CalendarMonth,
            label = "Calendar",
            isSelected = currentRoute == "calendar",
            onClick = {
                navController.navigate("calendar") {
                    popUpTo("dashboard") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )

        // Floating Action Button in the center for Add task "+"
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(colors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)))
                .clickable { navController.navigate("add_task") },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Add Task",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
        }

        BottomNavItem(
            icon = Icons.AutoMirrored.Filled.SpeakerNotes,
            label = "Notes",
            isSelected = currentRoute == "notes",
            onClick = {
                navController.navigate("notes") {
                    popUpTo("dashboard") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )

        BottomNavItem(
            icon = Icons.Default.Person,
            label = "Profile",
            isSelected = currentRoute == "profile",
            onClick = {
                navController.navigate("profile") {
                    popUpTo("dashboard") { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        )
    }
}

@Composable
fun BottomNavItem(
    icon: ImageVector,
    label: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f),
            modifier = Modifier.size(24.dp)
        )
        Text(
            text = label,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
        )
    }
}

// Helpers to remember dynamically configured view models during lifecycle
@Composable
fun rememberDashboardViewModel(userId: String, classCode: String): DashboardViewModel {
    return viewModel(key = "dashboard_$userId", initializer = {
        DashboardViewModel(userId = userId, classCode = classCode)
    })
}

@Composable
fun rememberCalendarViewModel(userId: String, classCode: String): CalendarViewModel {
    return viewModel(key = "calendar_$userId", initializer = {
        CalendarViewModel(userId = userId, classCode = classCode)
    })
}

@Composable
fun rememberTaskViewModel(userId: String, userName: String, classCode: String): TaskViewModel {
    return viewModel(key = "task_${userId}_${userName}", initializer = {
        TaskViewModel(userId = userId, userName = userName, classCode = classCode)
    })
}

@Composable
fun rememberNotesViewModel(userId: String, userName: String): NotesViewModel {
    return viewModel(key = "notes_${userId}_${userName}", initializer = {
        NotesViewModel(userId = userId, userName = userName)
    })
}

@Composable
fun rememberChatViewModel(userId: String, userName: String): ChatViewModel {
    return viewModel(key = "chat_${userId}_${userName}", initializer = {
        ChatViewModel(userId = userId, userName = userName)
    })
}
