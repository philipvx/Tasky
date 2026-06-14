package com.philip.tasky.data

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.philip.tasky.model.ClassModel
import com.philip.tasky.model.Group
import com.philip.tasky.model.Message
import com.philip.tasky.model.Note
import com.philip.tasky.model.Task
import com.philip.tasky.model.User
import com.philip.tasky.model.Habit
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import com.google.firebase.storage.FirebaseStorage

class FirestoreRepository {

    private val firestore = FirebaseFirestore.getInstance()
    private val usersCollection = firestore.collection("users")
    private val tasksCollection = firestore.collection("tasks")
    private val notesCollection = firestore.collection("notes")

    // User Operations
    suspend fun saveUser(user: User) {
        usersCollection.document(user.uid).set(user).await()
    }

    suspend fun getUser(uid: String): User? {
        val snapshot = usersCollection.document(uid).get().await()
        return snapshot.toObject(User::class.java)
    }

    // Task Operations
    suspend fun addTask(task: Task): String {
        val docRef = tasksCollection.document()
        val newTask = task.copy(id = docRef.id)
        docRef.set(newTask).await()
        return docRef.id
    }

    suspend fun updateTask(task: Task) {
        tasksCollection.document(task.id).set(task).await()
    }

    suspend fun deleteTask(taskId: String) {
        tasksCollection.document(taskId).delete().await()
    }

    // Toggle Task Completion State for a User
    suspend fun toggleTaskCompletion(taskId: String, userId: String, isCompleted: Boolean) {
        val docRef = tasksCollection.document(taskId)
        if (isCompleted) {
            docRef.update("completedBy", FieldValue.arrayUnion(userId)).await()
        } else {
            docRef.update("completedBy", FieldValue.arrayRemove(userId)).await()
        }
    }

    // Realtime listener for Class and Group Tasks
    fun getClassAndGroupTasks(classCode: String): Flow<List<Task>> = callbackFlow {
        val listener = tasksCollection
            .whereIn("type", listOf("class", "group"))
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val tasks = snapshot.toObjects(Task::class.java)
                    // In-memory filter:
                    // - Class Tasks: type == "class" AND (task.classCode matches user.classCode OR task.classCode is empty/legacy)
                    // - Study Group Tasks: type == "group" AND task.groupId is not empty
                    val filtered = tasks.filter { task ->
                        if (task.type == "class") {
                            task.classCode.isBlank() || task.classCode == classCode
                        } else if (task.type == "group") {
                            task.groupId.isNotBlank()
                        } else {
                            false
                        }
                    }
                    trySend(filtered)
                }
            }
        awaitClose { listener.remove() }
    }

    // Realtime listener for Individual Tasks of a specific user
    fun getIndividualTasks(userId: String): Flow<List<Task>> = callbackFlow {
        val listener = tasksCollection
            .whereEqualTo("type", "individual")
            .whereEqualTo("creatorId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val tasks = snapshot.toObjects(Task::class.java)
                    trySend(tasks)
                }
            }
        awaitClose { listener.remove() }
    }

    // Realtime listener for all Notes
    fun getNotes(): Flow<List<Note>> = callbackFlow {
        val listener = notesCollection
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    val notes = snapshot.toObjects(Note::class.java)
                    trySend(notes)
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun addNote(note: Note) {
        val docRef = notesCollection.document()
        val newNote = note.copy(id = docRef.id)
        docRef.set(newNote).await()
    }

    suspend fun deleteNote(noteId: String) {
        try {
            val doc = notesCollection.document(noteId).get().await()
            if (doc.exists()) {
                val fileUrl = doc.getString("fileUrl") ?: ""
                if (fileUrl.isNotEmpty()) {
                    deleteNoteMaterial(fileUrl)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
        notesCollection.document(noteId).delete().await()
    }

    suspend fun uploadNoteMaterial(fileUri: android.net.Uri, fileName: String): String {
        val storageRef = FirebaseStorage.getInstance().reference
        val fileRef = storageRef.child("notes_materials/${System.currentTimeMillis()}_$fileName")
        fileRef.putFile(fileUri).await()
        return fileRef.downloadUrl.await().toString()
    }

    suspend fun deleteNoteMaterial(fileUrl: String) {
        try {
            val storage = FirebaseStorage.getInstance()
            val fileRef = storage.getReferenceFromUrl(fileUrl)
            fileRef.delete().await()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    suspend fun deleteNoteAttachment(noteId: String, fileUrl: String) {
        deleteNoteMaterial(fileUrl)
        notesCollection.document(noteId).update(
            mapOf(
                "fileUrl" to "",
                "fileName" to "",
                "fileText" to ""
            )
        ).await()
    }

    // ==========================================
    // CHAT & AI OPERATIONS
    // ==========================================

    // AI Settings configuration in settings/config
    suspend fun saveAiSettings(provider: String, apiKey: String, baseUrl: String, modelName: String) {
        val data = mapOf(
            "aiProvider" to provider,
            "apiKey" to apiKey,
            "baseUrl" to baseUrl,
            "modelName" to modelName,
            "openaiApiKey" to apiKey // Backward compatibility
        )
        firestore.collection("settings").document("config").set(data).await()
    }

    suspend fun getAiSettings(): Map<String, String> {
        return try {
            val doc = firestore.collection("settings").document("config").get().await()
            if (doc.exists()) {
                val provider = doc.getString("aiProvider") ?: "openai"
                val apiKey = doc.getString("apiKey") ?: doc.getString("openaiApiKey") ?: ""
                val baseUrl = doc.getString("baseUrl") ?: ""
                val modelName = doc.getString("modelName") ?: ""
                mapOf(
                    "provider" to provider,
                    "apiKey" to apiKey,
                    "baseUrl" to baseUrl,
                    "modelName" to modelName
                )
            } else {
                emptyMap()
            }
        } catch (e: Exception) {
            emptyMap()
        }
    }

    suspend fun getOpenAiApiKey(): String? {
        return try {
            val doc = firestore.collection("settings").document("config").get().await()
            doc.getString("apiKey") ?: doc.getString("openaiApiKey")
        } catch (e: Exception) {
            null
        }
    }

    // Create Group
    suspend fun createGroup(group: Group): String {
        val docRef = firestore.collection("groups").document()
        val newGroup = group.copy(id = docRef.id)
        docRef.set(newGroup).await()
        return docRef.id
    }

    // Join Group
    suspend fun joinGroup(groupId: String, passwordEntered: String, userId: String): Boolean {
        val groupRef = firestore.collection("groups").document(groupId)
        val snapshot = groupRef.get().await()
        if (!snapshot.exists()) return false
        val group = snapshot.toObject(Group::class.java) ?: return false
        
        if (group.password == passwordEntered) {
            groupRef.update("members", FieldValue.arrayUnion(userId)).await()
            return true
        }
        return false
    }

    // Realtime listener for joined groups
    fun getJoinedGroups(userId: String): Flow<List<Group>> = callbackFlow {
        val listener = firestore.collection("groups")
            .whereArrayContains("members", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toObjects(Group::class.java))
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun getGroup(groupId: String): Group? {
        val snapshot = firestore.collection("groups").document(groupId).get().await()
        return snapshot.toObject(Group::class.java)
    }

    suspend fun updateGroupPrompt(groupId: String, prompt: String) {
        firestore.collection("groups").document(groupId).update("aiSystemPrompt", prompt).await()
    }

    suspend fun updateGroupAiEnabled(groupId: String, enabled: Boolean) {
        firestore.collection("groups").document(groupId).update("aiEnabled", enabled).await()
    }

    // Realtime listener for group messages
    fun getGroupMessages(groupId: String): Flow<List<Message>> = callbackFlow {
        val listener = firestore.collection("groups").document(groupId)
            .collection("messages")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toObjects(Message::class.java))
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendGroupMessage(groupId: String, message: Message) {
        val docRef = firestore.collection("groups").document(groupId)
            .collection("messages").document()
        val newMessage = message.copy(id = docRef.id)
        docRef.set(newMessage).await()
    }

    // Update user private AI prompt
    suspend fun updatePrivateAiPrompt(userId: String, prompt: String) {
        usersCollection.document(userId).update("privateAiPrompt", prompt).await()
    }

    // Realtime listener for private AI messages
    fun getPrivateAiMessages(userId: String): Flow<List<Message>> = callbackFlow {
        val listener = firestore.collection("users").document(userId)
            .collection("private_ai_chats")
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toObjects(Message::class.java))
                }
            }
        awaitClose { listener.remove() }
    }

    suspend fun sendPrivateAiMessage(userId: String, message: Message) {
        val docRef = firestore.collection("users").document(userId)
            .collection("private_ai_chats").document()
        val newMessage = message.copy(id = docRef.id)
        docRef.set(newMessage).await()
    }

    // Class Operations
    suspend fun createClass(classModel: ClassModel) {
        firestore.collection("classes").document(classModel.code).set(classModel).await()
    }

    suspend fun checkClassExists(code: String): Boolean {
        val c = code.trim()
        if (c.isBlank()) return false
        val snapshot = firestore.collection("classes").document(c).get().await()
        return snapshot.exists()
    }

    fun getAdminClasses(adminId: String): Flow<List<ClassModel>> = callbackFlow {
        val listener = firestore.collection("classes")
            .whereEqualTo("creatorId", adminId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toObjects(ClassModel::class.java))
                }
            }
        awaitClose { listener.remove() }
    }

    // Media and Storage Upload
    suspend fun uploadFile(path: String, uri: android.net.Uri): String {
        return try {
            val storageRef = com.google.firebase.storage.FirebaseStorage.getInstance().reference.child(path)
            storageRef.putFile(uri).await()
            storageRef.downloadUrl.await().toString()
        } catch (e: Exception) {
            e.printStackTrace()
            // Firebase Storage failed (likely unconfigured or permission rules), fall back to Uguu.se
            try {
                uploadToUguuFallback(uri, path.substringAfterLast("/"))
            } catch (uguuEx: Exception) {
                uguuEx.printStackTrace()
                // If Uguu also fails, fall back to Catbox.moe
                try {
                    uploadToCatboxFallback(uri, path.substringAfterLast("/"))
                } catch (catboxEx: Exception) {
                    catboxEx.printStackTrace()
                    throw catboxEx
                }
            }
        }
    }

    private suspend fun uploadToUguuFallback(uri: android.net.Uri, fileName: String): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val context = com.philip.tasky.TaskyApplication.instance
        val boundary = "===Boundary-${java.util.UUID.randomUUID()}==="
        val lineEnd = "\r\n"
        val twoHyphens = "--"
        
        val url = java.net.URL("https://uguu.se/upload")
        val conn = url.openConnection() as java.net.HttpURLConnection
        conn.doInput = true
        conn.doOutput = true
        conn.useCaches = false
        conn.requestMethod = "POST"
        conn.setRequestProperty("Connection", "Keep-Alive")
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        
        val outputStream = java.io.DataOutputStream(conn.outputStream)
        
        // Parameter: files[]
        outputStream.writeBytes(twoHyphens + boundary + lineEnd)
        outputStream.writeBytes("Content-Disposition: form-data; name=\"files[]\"; filename=\"$fileName\"" + lineEnd)
        outputStream.writeBytes(lineEnd)
        
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw Exception("Failed to open input stream for URI: $uri")
        
        val buffer = ByteArray(4096)
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            outputStream.write(buffer, 0, bytesRead)
        }
        inputStream.close()
        
        outputStream.writeBytes(lineEnd)
        outputStream.writeBytes(twoHyphens + boundary + twoHyphens + lineEnd)
        outputStream.flush()
        outputStream.close()
        
        val responseCode = conn.responseCode
        if (responseCode == java.net.HttpURLConnection.HTTP_OK) {
            val reader = conn.inputStream.bufferedReader()
            val response = reader.use { it.readText() }.trim()
            
            // Parse URL from JSON response
            // JSON example: {"success":true,"files":[{"name":"..","url":"https://tmp.uguu.se/..","size":123}]}
            val urlKey = "\"url\""
            val urlIndex = response.indexOf(urlKey)
            if (urlIndex != -1) {
                val searchStart = urlIndex + urlKey.length
                val colonIndex = response.indexOf(":", searchStart)
                if (colonIndex != -1) {
                    val quoteStart = response.indexOf("\"", colonIndex)
                    if (quoteStart != -1) {
                        val startIndex = quoteStart + 1
                        var endIndex = startIndex
                        while (endIndex < response.length && response[endIndex] != '\"') {
                            endIndex++
                        }
                        val fileUrlEscaped = response.substring(startIndex, endIndex)
                        return@withContext fileUrlEscaped.replace("\\/", "/")
                    }
                }
            }
            throw Exception("Failed to parse URL from Uguu response: $response")
        } else {
            throw Exception("Uguu upload failed with response code: $responseCode")
        }
    }

    private suspend fun uploadToCatboxFallback(uri: android.net.Uri, fileName: String): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val context = com.philip.tasky.TaskyApplication.instance
        val boundary = "===Boundary-${java.util.UUID.randomUUID()}==="
        val lineEnd = "\r\n"
        val twoHyphens = "--"
        
        val url = java.net.URL("https://catbox.moe/user/api.php")
        val conn = url.openConnection() as java.net.HttpURLConnection
        conn.doInput = true
        conn.doOutput = true
        conn.useCaches = false
        conn.requestMethod = "POST"
        conn.setRequestProperty("Connection", "Keep-Alive")
        conn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
        
        val outputStream = java.io.DataOutputStream(conn.outputStream)
        
        // Parameter 1: reqtype = fileupload
        outputStream.writeBytes(twoHyphens + boundary + lineEnd)
        outputStream.writeBytes("Content-Disposition: form-data; name=\"reqtype\"" + lineEnd)
        outputStream.writeBytes(lineEnd)
        outputStream.writeBytes("fileupload" + lineEnd)
        
        // Parameter 2: fileToUpload
        outputStream.writeBytes(twoHyphens + boundary + lineEnd)
        outputStream.writeBytes("Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"$fileName\"" + lineEnd)
        outputStream.writeBytes(lineEnd)
        
        val inputStream = context.contentResolver.openInputStream(uri)
            ?: throw Exception("Failed to open input stream for URI: $uri")
        
        val buffer = ByteArray(4096)
        var bytesRead: Int
        while (inputStream.read(buffer).also { bytesRead = it } != -1) {
            outputStream.write(buffer, 0, bytesRead)
        }
        inputStream.close()
        
        outputStream.writeBytes(lineEnd)
        outputStream.writeBytes(twoHyphens + boundary + twoHyphens + lineEnd)
        outputStream.flush()
        outputStream.close()
        
        val responseCode = conn.responseCode
        if (responseCode == java.net.HttpURLConnection.HTTP_OK) {
            val reader = conn.inputStream.bufferedReader()
            val response = reader.use { it.readText() }.trim()
            if (response.startsWith("https://")) {
                response
            } else {
                throw Exception("Catbox error response: $response")
            }
        } else {
            throw Exception("Catbox upload failed with response code: $responseCode")
        }
    }

    // Reset AI Memory timestamps
    suspend fun resetGroupAiMemory(groupId: String) {
        val now = System.currentTimeMillis()
        firestore.collection("groups").document(groupId).update("aiContextResetAt", now).await()
    }

    suspend fun resetPrivateAiMemory(userId: String) {
        val now = System.currentTimeMillis()
        firestore.collection("users").document(userId).update("privateAiContextResetAt", now).await()
    }

    // Chat Message Deletion
    suspend fun deleteGroupMessage(groupId: String, messageId: String) {
        firestore.collection("groups").document(groupId)
            .collection("messages").document(messageId).delete().await()
    }

    suspend fun deletePrivateAiMessage(userId: String, messageId: String) {
        firestore.collection("users").document(userId)
            .collection("private_ai_chats").document(messageId).delete().await()
    }

    suspend fun clearAllGroupMessages(groupId: String) {
        val snapshot = firestore.collection("groups").document(groupId)
            .collection("messages").get().await()
        val batch = firestore.batch()
        for (doc in snapshot.documents) {
            batch.delete(doc.reference)
        }
        batch.commit().await()
    }

    suspend fun clearAllPrivateAiMessages(userId: String) {
        val snapshot = firestore.collection("users").document(userId)
            .collection("private_ai_chats").get().await()
        val batch = firestore.batch()
        for (doc in snapshot.documents) {
            batch.delete(doc.reference)
        }
        batch.commit().await()
    }

    // Habit Operations
    suspend fun addHabit(habit: Habit): String {
        val docRef = firestore.collection("habits").document()
        val newHabit = habit.copy(id = docRef.id)
        docRef.set(newHabit).await()
        return docRef.id
    }

    suspend fun deleteHabit(habitId: String) {
        firestore.collection("habits").document(habitId).delete().await()
    }

    suspend fun toggleHabitCompletion(habitId: String, dateStr: String, completed: Boolean) {
        val docRef = firestore.collection("habits").document(habitId)
        if (completed) {
            docRef.update("completedDates", FieldValue.arrayUnion(dateStr)).await()
        } else {
            docRef.update("completedDates", FieldValue.arrayRemove(dateStr)).await()
        }
    }

    fun getHabits(userId: String): Flow<List<Habit>> = callbackFlow {
        val listener = firestore.collection("habits")
            .whereEqualTo("creatorId", userId)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    error.printStackTrace()
                    trySend(emptyList())
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    trySend(snapshot.toObjects(Habit::class.java))
                }
            }
        awaitClose { listener.remove() }
    }
}
