package com.philip.tasky.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.ClassModel
import com.philip.tasky.model.Group
import com.philip.tasky.model.Message
import com.philip.tasky.network.AiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ChatViewModel(
    private val userId: String,
    private val userName: String,
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    // Joined Groups List Flow
    val joinedGroups: StateFlow<List<Group>> = repository.getJoinedGroups(userId)
        .map { list -> list.sortedByDescending { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Group Creation States
    var newGroupName by mutableStateOf("")
    var newGroupPassword by mutableStateOf("")
    var isCreatingGroup by mutableStateOf(false)

    // Group Joining States
    var joinGroupId by mutableStateOf("")
    var joinGroupPassword by mutableStateOf("")
    var isJoiningGroup by mutableStateOf(false)
    var joinError by mutableStateOf("")

    // Current Active Group & Messages
    private val _currentGroup = MutableStateFlow<Group?>(null)
    val currentGroup: StateFlow<Group?> = _currentGroup.asStateFlow()

    private val _groupMessages = MutableStateFlow<List<Message>>(emptyList())
    val groupMessages: StateFlow<List<Message>> = _groupMessages.asStateFlow()

    // Private AI Chat Flow
    val privateAiMessages: StateFlow<List<Message>> = repository.getPrivateAiMessages(userId)
        .map { list -> list.sortedBy { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // AI Configuration states (Admin Settings)
    private val _aiProvider = MutableStateFlow("openai")
    val aiProvider: StateFlow<String> = _aiProvider.asStateFlow()

    private val _apiKey = MutableStateFlow("")
    val apiKey: StateFlow<String> = _apiKey.asStateFlow()

    private val _baseUrl = MutableStateFlow("")
    val baseUrl: StateFlow<String> = _baseUrl.asStateFlow()

    private val _modelName = MutableStateFlow("")
    val modelName: StateFlow<String> = _modelName.asStateFlow()

    // Class Creation States (Admin)
    var newClassCode by mutableStateOf("")
    var newClassName by mutableStateOf("")
    var isCreatingClass by mutableStateOf(false)
    var classError by mutableStateOf("")

    val adminClasses: StateFlow<List<ClassModel>> = repository.getAdminClasses(userId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Backward compatibility property
    val openAiApiKey: StateFlow<String> = _apiKey

    // Upload Progress State
    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    init {
        loadAiSettings()
    }

    private fun loadAiSettings() {
        viewModelScope.launch {
            val settings = repository.getAiSettings()
            _aiProvider.value = settings["provider"] ?: "openai"
            _apiKey.value = settings["apiKey"] ?: ""
            _baseUrl.value = settings["baseUrl"] ?: ""
            _modelName.value = settings["modelName"] ?: ""
        }
    }

    fun saveAiSettings(provider: String, key: String, url: String, model: String) {
        viewModelScope.launch {
            try {
                repository.saveAiSettings(provider, key, url, model)
                _aiProvider.value = provider
                _apiKey.value = key
                _baseUrl.value = url
                _modelName.value = model
            } catch (e: Exception) {
                // handle error
            }
        }
    }

    fun saveApiKey(key: String) {
        saveAiSettings(_aiProvider.value, key, _baseUrl.value, _modelName.value)
    }

    fun createClass(onSuccess: () -> Unit) {
        val code = newClassCode.trim().uppercase()
        val name = newClassName.trim()
        if (code.isBlank() || name.isBlank()) {
            classError = "Please fill in all fields"
            return
        }
        isCreatingClass = true
        classError = ""
        viewModelScope.launch {
            try {
                val exists = repository.checkClassExists(code)
                if (exists) {
                    classError = "Class Code '$code' already exists!"
                    return@launch
                }
                val classModel = ClassModel(code = code, name = name, creatorId = userId)
                repository.createClass(classModel)
                newClassCode = ""
                newClassName = ""
                onSuccess()
            } catch (e: Exception) {
                classError = e.localizedMessage ?: "Failed to create class"
            } finally {
                isCreatingClass = false
            }
        }
    }

    // Create Group Action
    fun createGroup(onSuccess: (String) -> Unit) {
        if (newGroupName.isBlank() || newGroupPassword.isBlank()) return
        isCreatingGroup = true
        viewModelScope.launch {
            try {
                val group = Group(
                    name = newGroupName,
                    password = newGroupPassword,
                    creatorId = userId,
                    members = listOf(userId)
                )
                val newGroupId = repository.createGroup(group)
                newGroupName = ""
                newGroupPassword = ""
                onSuccess(newGroupId)
            } catch (e: Exception) {
                // handle error
            } finally {
                isCreatingGroup = false
            }
        }
    }

    // Join Group Action
    fun joinGroup(onSuccess: (String) -> Unit) {
        if (joinGroupId.isBlank() || joinGroupPassword.isBlank()) {
            joinError = "Please enter group ID and password"
            return
        }
        isJoiningGroup = true
        joinError = ""
        viewModelScope.launch {
            try {
                val success = repository.joinGroup(joinGroupId, joinGroupPassword, userId)
                if (success) {
                    val gid = joinGroupId
                    joinGroupId = ""
                    joinGroupPassword = ""
                    onSuccess(gid)
                } else {
                    joinError = "Incorrect Group ID or Password"
                }
            } catch (e: Exception) {
                joinError = e.localizedMessage ?: "Failed to join group"
            } finally {
                isJoiningGroup = false
            }
        }
    }

    // Select and Subscribe to Group Messages
    fun selectGroup(groupId: String) {
        viewModelScope.launch {
            val group = repository.getGroup(groupId)
            _currentGroup.value = group

            if (group != null) {
                // Register real-time messages listener
                repository.getGroupMessages(groupId)
                    .map { list -> list.sortedBy { it.createdAt } }
                    .collect { messages ->
                        _groupMessages.value = messages
                    }
            }
        }
    }

    fun deselectGroup() {
        _currentGroup.value = null
        _groupMessages.value = emptyList()
    }

    // Send Message in Group (and trigger ChatGPT response if "@ai" is present)
    fun sendGroupMessage(content: String) {
        val group = _currentGroup.value ?: return
        if (content.isBlank()) return

        viewModelScope.launch {
            try {
                val userMsg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = content
                )
                repository.sendGroupMessage(group.id, userMsg)

                // Detect AI Trigger
                if (content.contains("@ai", ignoreCase = true)) {
                    if (!group.aiEnabled) {
                        val systemMsg = Message(
                            senderId = "ai",
                            senderName = "Tasky AI",
                            content = "AI is currently disabled in this group by the admin."
                        )
                        repository.sendGroupMessage(group.id, systemMsg)
                        return@launch
                    }
                    val aiSettings = repository.getAiSettings()
                    val provider = aiSettings["provider"] ?: "openai"
                    val key = aiSettings["apiKey"] ?: ""
                    val url = aiSettings["baseUrl"] ?: ""
                    val model = aiSettings["modelName"] ?: ""
                    
                    val drawKeywords = listOf("/draw", "/gambar", "gambarkan", "buatkan gambar", "buat gambar", "generate image", "generate gambar", "lukiskan", "lukis")
                    var isDrawRequest = false
                    var promptText = content.replace("@ai", "", ignoreCase = true).trim()
                    
                    for (keyword in drawKeywords) {
                        if (promptText.startsWith(keyword, ignoreCase = true)) {
                            isDrawRequest = true
                            promptText = promptText.substring(keyword.length).trim()
                            break
                        }
                    }
                    
                    if (!isDrawRequest) {
                        if (promptText.contains("/draw", ignoreCase = true) || promptText.contains("/gambar", ignoreCase = true)) {
                            isDrawRequest = true
                            promptText = promptText.replace("/draw", "", ignoreCase = true)
                                .replace("/gambar", "", ignoreCase = true)
                                .trim()
                        }
                    }

                    if (isDrawRequest) {
                        val imageUrl = AiClient.generateImage(provider, key, promptText)
                        val aiMsg = Message(
                            senderId = "ai",
                            senderName = "Tasky AI",
                            content = "Here is your generated image for: \"$promptText\"",
                            messageType = "image",
                            fileUrl = imageUrl
                        )
                        repository.sendGroupMessage(group.id, aiMsg)
                    } else {
                        // Fetch latest prompt context, filtering out messages prior to AI memory reset
                        val limitTime = group.aiContextResetAt
                        val history = _groupMessages.value.filter { it.createdAt > limitTime }
                        
                        // Find the most recent document attachment in history to use as context
                        val lastDocMsg = history.findLast { it.messageType == "file" && it.fileText.isNotEmpty() }
                        val customSystemPrompt = if (lastDocMsg != null) {
                            """
                                ${group.aiSystemPrompt}
                                
                                Note: A user has shared a learning material / document in this chat. Here are the details and extracted content of the most recently uploaded document that you should refer to if the student's question relates to it:
                                Document Name: ${lastDocMsg.fileName}
                                Document Content:
                                ---
                                ${lastDocMsg.fileText}
                                ---
                            """.trimIndent()
                        } else {
                            group.aiSystemPrompt
                        }

                        val aiResponse = AiClient.getAiResponse(
                            provider = provider,
                            apiKey = key,
                            baseUrl = url,
                            modelName = model,
                            systemPrompt = customSystemPrompt,
                            promptText = promptText,
                            history = history
                        )

                        val aiMsg = Message(
                            senderId = "ai",
                            senderName = "Tasky AI",
                            content = aiResponse
                        )
                        repository.sendGroupMessage(group.id, aiMsg)
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Update Group Custom Prompt (Only Group Creator or Admin)
    fun updateGroupPrompt(groupId: String, prompt: String) {
        viewModelScope.launch {
            try {
                repository.updateGroupPrompt(groupId, prompt)
                val current = _currentGroup.value
                if (current != null && current.id == groupId) {
                    _currentGroup.value = current.copy(aiSystemPrompt = prompt)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Update Group AI active status (Only Creator or Admin)
    fun updateGroupAiEnabled(groupId: String, enabled: Boolean) {
        viewModelScope.launch {
            try {
                repository.updateGroupAiEnabled(groupId, enabled)
                val current = _currentGroup.value
                if (current != null && current.id == groupId) {
                    _currentGroup.value = current.copy(aiEnabled = enabled)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Private AI Chat - Send Message & automatically get response
    fun sendPrivateAiMessage(content: String, systemPrompt: String) {
        if (content.isBlank()) return

        viewModelScope.launch {
            try {
                val userMsg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = content
                )
                repository.sendPrivateAiMessage(userId, userMsg)

                val aiSettings = repository.getAiSettings()
                val provider = aiSettings["provider"] ?: "openai"
                val key = aiSettings["apiKey"] ?: ""
                val url = aiSettings["baseUrl"] ?: ""
                val model = aiSettings["modelName"] ?: ""

                val drawKeywords = listOf("/draw", "/gambar", "gambarkan", "buatkan gambar", "buat gambar", "generate image", "generate gambar", "lukiskan", "lukis")
                var isDrawRequest = false
                var promptText = content.trim()
                
                for (keyword in drawKeywords) {
                    if (promptText.startsWith(keyword, ignoreCase = true)) {
                        isDrawRequest = true
                        promptText = promptText.substring(keyword.length).trim()
                        break
                    }
                }
                
                if (!isDrawRequest) {
                    if (promptText.contains("/draw", ignoreCase = true) || promptText.contains("/gambar", ignoreCase = true)) {
                        isDrawRequest = true
                        promptText = promptText.replace("/draw", "", ignoreCase = true)
                            .replace("/gambar", "", ignoreCase = true)
                            .trim()
                    }
                }

                if (isDrawRequest) {
                    val imageUrl = AiClient.generateImage(provider, key, promptText)
                    val aiMsg = Message(
                        senderId = "ai",
                        senderName = "Tasky AI",
                        content = "Here is your generated image for: \"$promptText\"",
                        messageType = "image",
                        fileUrl = imageUrl
                    )
                    repository.sendPrivateAiMessage(userId, aiMsg)
                } else {
                    // Get AI Response, filtering out messages prior to AI memory reset
                    val userProfile = repository.getUser(userId)
                    val limitTime = userProfile?.privateAiContextResetAt ?: 0L
                    val history = privateAiMessages.value.filter { it.createdAt > limitTime }
                    
                    // Find the most recent document attachment in history to use as context
                    val lastDocMsg = history.findLast { it.messageType == "file" && it.fileText.isNotEmpty() }
                    val customSystemPrompt = if (lastDocMsg != null) {
                        """
                            $systemPrompt
                            
                            Note: The user has uploaded/shared a document in this chat. Here are the details and extracted content of the most recently uploaded document that you should refer to if the user's question relates to it:
                            Document Name: ${lastDocMsg.fileName}
                            Document Content:
                            ---
                            ${lastDocMsg.fileText}
                            ---
                        """.trimIndent()
                    } else {
                        systemPrompt
                    }

                    val aiResponse = AiClient.getAiResponse(
                        provider = provider,
                        apiKey = key,
                        baseUrl = url,
                        modelName = model,
                        systemPrompt = customSystemPrompt,
                        promptText = content,
                        history = history
                    )

                    val aiMsg = Message(
                        senderId = "ai",
                        senderName = "Tasky AI",
                        content = aiResponse
                    )
                    repository.sendPrivateAiMessage(userId, aiMsg)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Update User Private AI Custom Prompt
    fun updatePrivateAiPrompt(prompt: String) {
        viewModelScope.launch {
            try {
                repository.updatePrivateAiPrompt(userId, prompt)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Media file upload and send (Group Chat)
    fun uploadAndSendGroupFile(context: android.content.Context, groupId: String, uri: android.net.Uri, fileName: String, fileSize: Long, messageType: String) {
        _isUploading.value = true
        viewModelScope.launch {
            try {
                var fileText = ""
                if (messageType == "file") {
                    val mimeType = context.contentResolver.getType(uri)
                    fileText = com.philip.tasky.util.DocumentTextExtractor.extractText(context, uri, mimeType, fileName)
                }

                val path = "groups/$groupId/files/${System.currentTimeMillis()}_$fileName"
                val downloadUrl = repository.uploadFile(path, uri)
                val msg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = if (messageType == "image") "Sent an image" else "Shared a document: $fileName",
                    messageType = messageType,
                    fileUrl = downloadUrl,
                    fileName = fileName,
                    fileSize = fileSize,
                    fileText = fileText
                )
                repository.sendGroupMessage(groupId, msg)
            } catch (e: Exception) {
                e.printStackTrace()
                // Show a Toast
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        com.philip.tasky.TaskyApplication.instance,
                        "Upload failed: ${e.localizedMessage}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                _isUploading.value = false
                if (uri.scheme == "file") {
                    try {
                        uri.path?.let { java.io.File(it).delete() }
                    } catch (ex: Exception) {
                        ex.printStackTrace()
                    }
                }
            }
        }
    }

    // Media file upload and send (Private AI Chat)
    fun uploadAndSendPrivateFile(context: android.content.Context, uri: android.net.Uri, fileName: String, fileSize: Long, messageType: String) {
        _isUploading.value = true
        viewModelScope.launch {
            try {
                var fileText = ""
                if (messageType == "file") {
                    val mimeType = context.contentResolver.getType(uri)
                    fileText = com.philip.tasky.util.DocumentTextExtractor.extractText(context, uri, mimeType, fileName)
                }

                val path = "users/$userId/private_files/${System.currentTimeMillis()}_$fileName"
                val downloadUrl = repository.uploadFile(path, uri)
                val msg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = if (messageType == "image") "Sent an image" else "Shared a document: $fileName",
                    messageType = messageType,
                    fileUrl = downloadUrl,
                    fileName = fileName,
                    fileSize = fileSize,
                    fileText = fileText
                )
                repository.sendPrivateAiMessage(userId, msg)

                // Proactive receipt acknowledgement response from Private AI
                if (messageType == "file" && fileText.isNotEmpty()) {
                    val aiSettings = repository.getAiSettings()
                    val provider = aiSettings["provider"] ?: "openai"
                    val key = aiSettings["apiKey"] ?: ""
                    val url = aiSettings["baseUrl"] ?: ""
                    val model = aiSettings["modelName"] ?: ""

                    val systemPrompt = """
                        You are a helpful study assistant. The user has just uploaded/shared a document in this chat.
                        Document Name: $fileName
                        Document Text:
                        ---
                        $fileText
                        ---
                        
                        Acknowledge receipt of the document and provide a short 2-3 sentence summary of what it is about. Ask the user how they would like to proceed.
                    """.trimIndent()

                    viewModelScope.launch {
                        try {
                            val aiResponse = AiClient.getAiResponse(
                                provider = provider,
                                apiKey = key,
                                baseUrl = url,
                                modelName = model,
                                systemPrompt = systemPrompt,
                                promptText = "Please acknowledge receipt of the document $fileName and give a brief overview.",
                                history = emptyList()
                            )
                            val aiMsg = Message(
                                senderId = "ai",
                                senderName = "Tasky AI",
                                content = aiResponse
                            )
                            repository.sendPrivateAiMessage(userId, aiMsg)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }
            } catch (e: Exception) {
                e.printStackTrace()
                // Show a Toast
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        com.philip.tasky.TaskyApplication.instance,
                        "Upload failed: ${e.localizedMessage}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                _isUploading.value = false
                if (uri.scheme == "file") {
                    try {
                        uri.path?.let { java.io.File(it).delete() }
                    } catch (ex: Exception) {
                        ex.printStackTrace()
                    }
                }
            }
        }
    }

    // Upload audio and send as Voice Note in group
    fun uploadAndSendGroupVoiceNote(groupId: String, fileUri: android.net.Uri, durationSec: Int) {
        _isUploading.value = true
        viewModelScope.launch {
            try {
                val path = "groups/$groupId/voice/${System.currentTimeMillis()}_voice.m4a"
                val downloadUrl = repository.uploadFile(path, fileUri)
                val msg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = "Sent a voice note",
                    messageType = "voice",
                    fileUrl = downloadUrl,
                    audioDurationSec = durationSec
                )
                repository.sendGroupMessage(groupId, msg)
            } catch (e: Exception) {
                e.printStackTrace()
                // Show a Toast
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        com.philip.tasky.TaskyApplication.instance,
                        "Voice Note upload failed: ${e.localizedMessage}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                _isUploading.value = false
                if (fileUri.scheme == "file") {
                    try {
                        fileUri.path?.let { java.io.File(it).delete() }
                    } catch (ex: Exception) {
                        ex.printStackTrace()
                    }
                }
            }
        }
    }

    // Upload audio and send as Voice Note in private chat
    fun uploadAndSendPrivateVoiceNote(fileUri: android.net.Uri, durationSec: Int) {
        _isUploading.value = true
        viewModelScope.launch {
            try {
                val path = "users/$userId/private_voice/${System.currentTimeMillis()}_voice.m4a"
                val downloadUrl = repository.uploadFile(path, fileUri)
                val msg = Message(
                    senderId = userId,
                    senderName = userName,
                    content = "Sent a voice note",
                    messageType = "voice",
                    fileUrl = downloadUrl,
                    audioDurationSec = durationSec
                )
                repository.sendPrivateAiMessage(userId, msg)
            } catch (e: Exception) {
                e.printStackTrace()
                // Show a Toast
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                    android.widget.Toast.makeText(
                        com.philip.tasky.TaskyApplication.instance,
                        "Voice Note upload failed: ${e.localizedMessage}",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            } finally {
                _isUploading.value = false
                if (fileUri.scheme == "file") {
                    try {
                        fileUri.path?.let { java.io.File(it).delete() }
                    } catch (ex: Exception) {
                        ex.printStackTrace()
                    }
                }
            }
        }
    }

    // Reset Memory functions
    fun resetGroupAiMemory() {
        val group = _currentGroup.value ?: return
        viewModelScope.launch {
            try {
                repository.resetGroupAiMemory(group.id)
                _currentGroup.value = group.copy(aiContextResetAt = System.currentTimeMillis())
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun resetPrivateAiMemory() {
        viewModelScope.launch {
            try {
                repository.resetPrivateAiMemory(userId)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun deleteGroupMessage(messageId: String) {
        val group = _currentGroup.value ?: return
        viewModelScope.launch {
            try {
                repository.deleteGroupMessage(group.id, messageId)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun deletePrivateAiMessage(messageId: String) {
        viewModelScope.launch {
            try {
                repository.deletePrivateAiMessage(userId, messageId)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun clearAllGroupMessages() {
        val group = _currentGroup.value ?: return
        viewModelScope.launch {
            try {
                repository.clearAllGroupMessages(group.id)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun clearAllPrivateAiMessages() {
        viewModelScope.launch {
            try {
                repository.clearAllPrivateAiMessages(userId)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
}
