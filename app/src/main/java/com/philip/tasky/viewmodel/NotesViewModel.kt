package com.philip.tasky.viewmodel

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.philip.tasky.data.FirestoreRepository
import com.philip.tasky.model.Note
import com.philip.tasky.model.Message
import com.philip.tasky.network.AiClient
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

class NotesViewModel(
    private val userId: String,
    private val userName: String,
    private val repository: FirestoreRepository = FirestoreRepository()
) : ViewModel() {

    val notes: StateFlow<List<Note>> = repository.getNotes()
        .map { list -> list.sortedByDescending { it.createdAt } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    var newNoteContent by mutableStateOf("")

    private val _isSending = MutableStateFlow(false)
    val isSending: StateFlow<Boolean> = _isSending.asStateFlow()

    // Document Attachment states
    var selectedFileUri by mutableStateOf<android.net.Uri?>(null)
    var selectedFileName by mutableStateOf("")
    var selectedFileMimeType by mutableStateOf<String?>(null)

    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    // Document AI Chat states
    var activeChatNoteId by mutableStateOf<String?>(null)
    var activeChatFileName by mutableStateOf("")
    var activeChatFileText by mutableStateOf("")

    private val _aiChatMessages = MutableStateFlow<List<Message>>(emptyList())
    val aiChatMessages: StateFlow<List<Message>> = _aiChatMessages.asStateFlow()

    private val _isAiResponding = MutableStateFlow(false)
    val isAiResponding: StateFlow<Boolean> = _isAiResponding.asStateFlow()

    fun selectFile(uri: android.net.Uri, name: String, mimeType: String?) {
        selectedFileUri = uri
        selectedFileName = name
        selectedFileMimeType = mimeType
    }

    fun clearSelectedFile() {
        selectedFileUri = null
        selectedFileName = ""
        selectedFileMimeType = null
    }

    fun sendNote(context: android.content.Context) {
        if (newNoteContent.isBlank() && selectedFileUri == null) return

        _isSending.value = true
        val contentForAi = newNoteContent
        
        viewModelScope.launch {
            try {
                var fileUrl = ""
                var fileText = ""

                selectedFileUri?.let { uri ->
                    _isUploading.value = true
                    // 1. Extract text locally in a background worker
                    fileText = com.philip.tasky.util.DocumentTextExtractor.extractText(
                        context = context,
                        uri = uri,
                        mimeType = selectedFileMimeType,
                        fileName = selectedFileName
                    )

                    // 2. Upload file with robust fallback upload
                    fileUrl = repository.uploadFile("notes_materials/${System.currentTimeMillis()}_$selectedFileName", uri)
                    _isUploading.value = false
                }

                val note = Note(
                    content = newNoteContent,
                    creatorId = userId,
                    creatorName = userName,
                    createdAt = System.currentTimeMillis(),
                    fileUrl = fileUrl,
                    fileName = selectedFileName,
                    fileText = fileText
                )
                repository.addNote(note)

                // Detect AI Trigger in Notes
                if (contentForAi.contains("@ai", ignoreCase = true)) {
                    val promptText = contentForAi.replace("@ai", "", ignoreCase = true).trim()
                    
                    viewModelScope.launch {
                        try {
                            val settings = repository.getAiSettings()
                            val provider = settings["provider"] ?: "openai"
                            val key = settings["apiKey"] ?: ""
                            val baseUrl = settings["baseUrl"] ?: ""
                            val modelName = settings["modelName"] ?: ""

                            val systemPrompt = "You are a helpful study assistant on a class notes wall. Answer the student's question concisely, clearly, and nicely in Markdown."

                            val historyMessages = notes.value.takeLast(4).map {
                                Message(
                                    senderId = it.creatorId,
                                    senderName = it.creatorName,
                                    content = it.content,
                                    createdAt = it.createdAt
                                )
                            }

                            val aiResponse = AiClient.getAiResponse(
                                provider = provider,
                                apiKey = key,
                                baseUrl = baseUrl,
                                modelName = modelName,
                                systemPrompt = systemPrompt,
                                promptText = promptText,
                                history = historyMessages
                            )

                            val aiNote = Note(
                                content = aiResponse,
                                creatorId = "ai",
                                creatorName = "Tasky AI",
                                createdAt = System.currentTimeMillis()
                            )
                            repository.addNote(aiNote)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }

                newNoteContent = ""
                clearSelectedFile()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isSending.value = false
                _isUploading.value = false
            }
        }
    }

    fun deleteNote(noteId: String) {
        viewModelScope.launch {
            try {
                repository.deleteNote(noteId)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    fun deleteNoteAttachment(noteId: String, fileUrl: String) {
        viewModelScope.launch {
            try {
                repository.deleteNoteAttachment(noteId, fileUrl)
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // AI Chat operations
    fun startDocumentAiChat(noteId: String, fileName: String, fileText: String) {
        activeChatNoteId = noteId
        activeChatFileName = fileName
        activeChatFileText = fileText
        _aiChatMessages.value = listOf(
            Message(
                id = "welcome",
                senderId = "ai",
                senderName = "AI Assistant",
                content = "Hi! I have read the document **$fileName**. Ask me anything about its contents, like summarizing or explaining specific sections!",
                createdAt = System.currentTimeMillis()
            )
        )
    }

    fun closeDocumentAiChat() {
        activeChatNoteId = null
        activeChatFileName = ""
        activeChatFileText = ""
        _aiChatMessages.value = emptyList()
    }

    fun askAiAboutDocument(question: String) {
        if (question.isBlank() || activeChatNoteId == null) return

        val userMsg = Message(
            id = UUID.randomUUID().toString(),
            senderId = userId,
            senderName = userName,
            content = question,
            createdAt = System.currentTimeMillis()
        )

        _aiChatMessages.value = _aiChatMessages.value + userMsg
        _isAiResponding.value = true

        viewModelScope.launch {
            try {
                val settings = repository.getAiSettings()
                val provider = settings["provider"] ?: "openai"
                val key = settings["apiKey"] ?: ""
                val baseUrl = settings["baseUrl"] ?: ""
                val modelName = settings["modelName"] ?: ""

                val systemPrompt = """
                    You are a helpful, expert teaching assistant. A student is asking you questions about the following uploaded learning material/class document.

                    Document Name: $activeChatFileName
                    Document Text Content:
                    ---
                    $activeChatFileText
                    ---

                    Please answer the student's questions accurately, detail-oriented, and concisely using the document content provided above. If the answer cannot be found in the document, use your general knowledge but state that it might not be in the text. Format mathematical expressions, code blocks, or structured info beautifully in Markdown where appropriate.
                """.trimIndent()

                val aiResponse = AiClient.getAiResponse(
                    provider = provider,
                    apiKey = key,
                    baseUrl = baseUrl,
                    modelName = modelName,
                    systemPrompt = systemPrompt,
                    promptText = question,
                    history = _aiChatMessages.value.filter { it.id != "welcome" }
                )

                val aiMsg = Message(
                    id = UUID.randomUUID().toString(),
                    senderId = "ai",
                    senderName = "AI Assistant",
                    content = aiResponse,
                    createdAt = System.currentTimeMillis()
                )
                _aiChatMessages.value = _aiChatMessages.value + aiMsg
            } catch (e: Exception) {
                val errorMsg = Message(
                    id = UUID.randomUUID().toString(),
                    senderId = "ai",
                    senderName = "AI Assistant",
                    content = "Error: Failed to fetch AI answer. ${e.localizedMessage}",
                    createdAt = System.currentTimeMillis()
                )
                _aiChatMessages.value = _aiChatMessages.value + errorMsg
            } finally {
                _isAiResponding.value = false
            }
        }
    }
}
