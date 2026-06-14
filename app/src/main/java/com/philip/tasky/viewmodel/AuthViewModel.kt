package com.philip.tasky.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.auth.FirebaseAuth
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.User
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class AuthViewModel(
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    private val auth = FirebaseAuth.getInstance()

    private val _currentUserState = MutableStateFlow<User?>(null)
    val currentUserState: StateFlow<User?> = _currentUserState.asStateFlow()

    private val _authState = MutableStateFlow<AuthState>(AuthState.Idle)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    var isUserLoggedIn by mutableStateOf(auth.currentUser != null)
        private set

    init {
        checkCurrentUser()
    }

    private fun checkCurrentUser() {
        val firebaseUser = auth.currentUser
        if (firebaseUser != null) {
            isUserLoggedIn = true
            fetchUserData(firebaseUser.uid)
        } else {
            isUserLoggedIn = false
            _currentUserState.value = null
        }
    }

    private fun fetchUserData(uid: String) {
        viewModelScope.launch {
            try {
                val user = repository.getUser(uid)
                val isEmailAdmin = auth.currentUser?.email?.equals("philipthamsir321@gmail.com", ignoreCase = true) == true
                if (user != null) {
                    val finalUser = if (isEmailAdmin && user.role != "admin") {
                        val updated = user.copy(role = "admin")
                        repository.saveUser(updated)
                        updated
                    } else {
                        user
                    }
                    _currentUserState.value = finalUser
                } else {
                    // Fallback: If user is authenticated but details aren't in Firestore yet, create details placeholder.
                    val fallbackUser = User(
                        uid = uid,
                        name = auth.currentUser?.displayName ?: "User",
                        nim = "",
                        role = if (isEmailAdmin) "admin" else "user"
                    )
                    repository.saveUser(fallbackUser)
                    _currentUserState.value = fallbackUser
                }
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Failed to fetch user data")
            }
        }
    }

    fun register(email: String, password: String, name: String, nim: String, classCode: String) {
        _authState.value = AuthState.Loading
        viewModelScope.launch {
            try {
                val isEmailAdmin = email.equals("philipthamsir321@gmail.com", ignoreCase = true)
                val trimmedClassCode = classCode.trim().uppercase()
                
                if (!isEmailAdmin) {
                    if (trimmedClassCode.isBlank()) {
                        _authState.value = AuthState.Error("Class Code is required")
                        return@launch
                    }
                    val classExists = repository.checkClassExists(trimmedClassCode)
                    if (!classExists) {
                        _authState.value = AuthState.Error("Class Code '$trimmedClassCode' is not registered")
                        return@launch
                    }
                }

                val result = auth.createUserWithEmailAndPassword(email, password).await()
                val firebaseUser = result.user
                if (firebaseUser != null) {
                    val newUser = User(
                        uid = firebaseUser.uid,
                        name = name,
                        nim = nim,
                        role = if (isEmailAdmin) "admin" else "user",
                        classCode = trimmedClassCode
                    )
                    repository.saveUser(newUser)
                    _currentUserState.value = newUser
                    isUserLoggedIn = true
                    _authState.value = AuthState.Success
                } else {
                    _authState.value = AuthState.Error("Registration failed: User is null")
                }
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "An error occurred during registration")
            }
        }
    }

    fun login(email: String, password: String) {
        _authState.value = AuthState.Loading
        viewModelScope.launch {
            try {
                val result = auth.signInWithEmailAndPassword(email, password).await()
                val firebaseUser = result.user
                if (firebaseUser != null) {
                    fetchUserData(firebaseUser.uid)
                    isUserLoggedIn = true
                    _authState.value = AuthState.Success
                } else {
                    _authState.value = AuthState.Error("Login failed: User is null")
                }
            } catch (e: Exception) {
                _authState.value = AuthState.Error(e.localizedMessage ?: "Invalid email or password")
            }
        }
    }

    fun updateProfile(name: String, nim: String) {
        val user = _currentUserState.value ?: return
        viewModelScope.launch {
            try {
                val updatedUser = user.copy(name = name, nim = nim)
                repository.saveUser(updatedUser)
                _currentUserState.value = updatedUser
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    fun logout() {
        auth.signOut()
        _currentUserState.value = null
        isUserLoggedIn = false
        _authState.value = AuthState.Idle
    }

    fun resetState() {
        _authState.value = AuthState.Idle
    }
}


sealed interface AuthState {
    object Idle : AuthState
    object Loading : AuthState
    object Success : AuthState
    data class Error(val message: String) : AuthState
}
