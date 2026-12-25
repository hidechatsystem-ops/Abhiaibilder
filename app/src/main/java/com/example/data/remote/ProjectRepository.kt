package com.example.data.remote

import android.content.Context
import com.example.R
import com.example.data.model.AgentTraceStep
import com.example.data.model.ChatMessage
import com.example.data.model.EnvKeyMetadata
import com.example.data.model.MessageRole
import com.example.data.model.Project
import com.example.data.model.ProjectFile
import com.example.data.model.ProjectFramework
import com.example.data.model.ProjectStatus
import com.example.data.model.ProjectType
import com.example.data.model.ProjectVersion
import com.example.data.model.TraceStatus
import com.example.data.model.UserProfile
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest

class ProjectRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before accessing cloud projects.")

    private fun userDoc(uid: String) =
        db.collection("users").document(uid)

    private fun projectsCol(uid: String) =
        userDoc(uid).collection("projects")

    private fun projectDoc(uid: String, projectId: String) =
        projectsCol(uid).document(projectId)

    private fun stableId(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return "f_" + digest.take(12).joinToString("") { "%02x".format(it) }
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        if (userId.isBlank()) {
            emit(null)
            return@flow
        }
        val path = "users/$userId"
        emitAll(
            userDoc(userId)
                .snapshots()
                .map { snap ->
                    if (snap.exists()) {
                        snap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    } else null
                }
                .catch { error ->
                    handleFlowError(error, OperationType.GET, path, userId)
                    throw error
                }
        )
    }

    suspend fun syncUserProfile(user: FirebaseUser): Result<Unit> {
        val uid = user.uid
        val path = "users/$uid"
        return try {
            val activeUid = requireUserId()
            check(activeUid == uid) { "Authenticated user mismatch." }
            val ref = userDoc(uid)
            val snap = ref.get().await()
            val displayName = user.displayName.orEmpty().ifBlank { user.email?.substringBefore("@") ?: "Builder" }.take(120)
            val email = user.email.orEmpty().take(200)
            val photoUrl = user.photoUrl?.toString().orEmpty().take(1000)

            if (snap.exists()) {
                val updates = mutableMapOf<String, Any>(
                    "displayName" to displayName,
                    "email" to email,
                    "accountStatus" to "ACTIVE",
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl.isNotBlank()) updates["photoURL"] = photoUrl
                ref.update(updates).await()
            } else {
                val payload = mutableMapOf<String, Any>(
                    "uid" to uid,
                    "displayName" to displayName,
                    "email" to email,
                    "accountStatus" to "ACTIVE",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "lastLoginAt" to FieldValue.serverTimestamp()
                )
                if (photoUrl.isNotBlank()) payload["photoURL"] = photoUrl
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteAllUserData(userId: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val activeUid = requireUserId()
            check(activeUid == userId) { "Authenticated user mismatch." }
            val userRef = userDoc(userId)
            val projectDocs = projectsCol(userId).get().await().documents
            projectDocs.forEach { proj ->
                deleteProject(proj.id)
            }
            userRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeProjects(userId: String): Flow<List<Project>> = flow {
        if (userId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects"
        emitAll(
            projectsCol(userId)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(Project::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeFiles(userId: String, projectId: String): Flow<List<ProjectFile>> = flow {
        if (userId.isBlank() || projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects/$projectId/files"
        emitAll(
            projectDoc(userId, projectId).collection("files")
                .snapshots()
                .map { snap ->
                    snap.toObjects(ProjectFile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.path.lowercase() }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeMessages(userId: String, projectId: String): Flow<List<ChatMessage>> = flow {
        if (userId.isBlank() || projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects/$projectId/messages"
        emitAll(
            projectDoc(userId, projectId).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ChatMessage::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeVersions(userId: String, projectId: String): Flow<List<ProjectVersion>> = flow {
        if (userId.isBlank() || projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects/$projectId/versions"
        emitAll(
            projectDoc(userId, projectId).collection("versions")
                .orderBy("versionNumber", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.toObjects(ProjectVersion::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeEnvKeys(userId: String, projectId: String): Flow<List<EnvKeyMetadata>> = flow {
        if (userId.isBlank() || projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects/$projectId/envKeys"
        emitAll(
            projectDoc(userId, projectId).collection("envKeys")
                .snapshots()
                .map { snap ->
                    snap.toObjects(EnvKeyMetadata::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedBy { it.keyName }
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    fun observeTraces(userId: String, projectId: String): Flow<List<AgentTraceStep>> = flow {
        if (userId.isBlank() || projectId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$userId/projects/$projectId/traces"
        emitAll(
            projectDoc(userId, projectId).collection("traces")
                .snapshots()
                .map { snap ->
                    snap.toObjects(AgentTraceStep::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedWith(compareByDescending<AgentTraceStep> { it.startedAtMs }.thenBy { it.stepIndex })
                }
                .catch { error ->
                    handleFlowError(error, OperationType.LIST, path, userId)
                    throw error
                }
        )
    }

    private fun handleFlowError(error: Throwable, op: OperationType, path: String, uid: String) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) return
        val toLog = fsError ?: (error as? Exception)
        if (toLog != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, op, path)
        }
    }

    suspend fun createProject(
        name: String,
        description: String = "",
        framework: ProjectFramework = ProjectFramework.HTML_JS,
        projectType: ProjectType = framework.projectType
    ): Result<String> {
        var docPath = "users/unknown/projects"
        return try {
            val uid = requireUserId()
            val ref = projectsCol(uid).document()
            docPath = ref.path
            val payload = mapOf(
                "userId" to uid,
                "name" to name.trim().ifBlank { "Untitled App" }.take(80),
                "description" to description.trim().take(500),
                "projectType" to projectType.wireValue,
                "framework" to framework.name,
                "status" to ProjectStatus.DRAFT.name,
                "versionNumber" to 1L,
                "fileCount" to 0L,
                "requiredEnvKeys" to emptyList<String>(),
                "setupGuide" to "",
                "lastSummary" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateProjectMeta(
        projectId: String,
        name: String? = null,
        description: String? = null,
        framework: ProjectFramework? = null,
        projectType: ProjectType? = null,
        status: ProjectStatus? = null,
        versionNumber: Long? = null,
        fileCount: Long? = null,
        requiredEnvKeys: List<String>? = null,
        setupGuide: String? = null,
        lastSummary: String? = null
    ): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId"
        return try {
            val uid = requireUserId()
            val ref = projectDoc(uid, projectId)
            docPath = ref.path
            val updates = mutableMapOf<String, Any>("updatedAt" to FieldValue.serverTimestamp())
            if (name != null) updates["name"] = name.trim().ifBlank { "Untitled App" }.take(80)
            if (description != null) updates["description"] = description.take(500)
            if (framework != null) updates["framework"] = framework.name
            if (projectType != null) updates["projectType"] = projectType.wireValue
            if (status != null) updates["status"] = status.name
            if (versionNumber != null) updates["versionNumber"] = versionNumber.coerceIn(1L, 10000L)
            if (fileCount != null) updates["fileCount"] = fileCount.coerceIn(0L, 500L)
            if (requiredEnvKeys != null) updates["requiredEnvKeys"] = requiredEnvKeys.take(25)
            if (setupGuide != null) updates["setupGuide"] = setupGuide.take(8000)
            if (lastSummary != null) updates["lastSummary"] = lastSummary.take(2000)
            ref.update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun duplicateProject(source: Project): Result<String> {
        var docPath = "users/unknown/projects"
        return try {
            val uid = requireUserId()
            val newName = "${source.name} Copy".take(80)
            val newProjectId = createProject(
                name = newName,
                description = source.description,
                framework = source.frameworkEnum,
                projectType = source.projectTypeEnum
            ).getOrThrow()
            docPath = projectDoc(uid, newProjectId).path
            val sourceFiles = projectDoc(uid, source.id).collection("files").get().await()
                .toObjects(ProjectFile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            sourceFiles.forEach { file ->
                upsertProjectFile(newProjectId, file.path, file.language, file.content, 1L)
            }
            updateProjectMeta(
                projectId = newProjectId,
                status = if (sourceFiles.isNotEmpty()) ProjectStatus.READY else ProjectStatus.DRAFT,
                fileCount = sourceFiles.size.toLong(),
                requiredEnvKeys = source.requiredEnvKeys,
                setupGuide = source.setupGuide,
                lastSummary = "Duplicated from ${source.name}"
            )
            Result.success(newProjectId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProject(projectId: String): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId"
        return try {
            val uid = requireUserId()
            val pRef = projectDoc(uid, projectId)
            docPath = pRef.path
            // Clean subcollections safely in small chunks before removing project doc
            listOf("files", "messages", "versions", "envKeys", "traces").forEach { sub ->
                val docs = pRef.collection(sub).get().await().documents
                docs.forEach { doc ->
                    if (sub == "versions") {
                        val vFiles = doc.reference.collection("files").get().await().documents
                        vFiles.forEach { it.reference.delete().await() }
                    }
                    doc.reference.delete().await()
                }
            }
            pRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertProjectFile(
        projectId: String,
        path: String,
        language: String,
        content: String,
        version: Long
    ): Result<String> {
        val fileId = stableId(path.lowercase())
        var docPath = "users/unknown/projects/$projectId/files/$fileId"
        return try {
            val uid = requireUserId()
            val docRef = projectDoc(uid, projectId).collection("files").document(fileId)
            docPath = docRef.path
            val safePath = path.trim().take(200).ifBlank { "index.html" }
            val safeContent = content.take(250_000)
            val safeLang = language.trim().take(40).ifBlank { "text" }
            val existingSnap = docRef.get().await()
            if (existingSnap.exists()) {
                docRef.update(
                    mapOf(
                        "path" to safePath,
                        "language" to safeLang,
                        "content" to safeContent,
                        "version" to version.coerceIn(1L, 10000L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "userId" to uid,
                        "projectId" to projectId,
                        "path" to safePath,
                        "language" to safeLang,
                        "content" to safeContent,
                        "version" to version.coerceIn(1L, 10000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(fileId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteProjectFile(projectId: String, fileId: String): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId/files/$fileId"
        return try {
            val uid = requireUserId()
            val docRef = projectDoc(uid, projectId).collection("files").document(fileId)
            docPath = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addMessage(
        projectId: String,
        role: MessageRole,
        content: String,
        attachmentNames: List<String> = emptyList(),
        agentSummary: String? = null
    ): Result<String> {
        var docPath = "users/unknown/projects/$projectId/messages"
        return try {
            val uid = requireUserId()
            val ref = projectDoc(uid, projectId).collection("messages").document()
            docPath = ref.path
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "projectId" to projectId,
                "role" to role.name,
                "content" to content.trim().ifBlank { "(empty)" }.take(30_000),
                "attachmentNames" to attachmentNames.take(10),
                "createdAt" to FieldValue.serverTimestamp()
            )
            if (!agentSummary.isNullOrBlank()) {
                payload["agentSummary"] = agentSummary.take(2000)
            }
            ref.set(payload).await()
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun saveVersionSnapshot(
        projectId: String,
        versionNumber: Long,
        summary: String,
        files: List<ProjectFile>
    ): Result<String> {
        val versionId = "v_${versionNumber}_${System.currentTimeMillis()}"
        var docPath = "users/unknown/projects/$projectId/versions/$versionId"
        return try {
            val uid = requireUserId()
            val vRef = projectDoc(uid, projectId).collection("versions").document(versionId)
            docPath = vRef.path
            vRef.set(
                mapOf(
                    "userId" to uid,
                    "projectId" to projectId,
                    "versionNumber" to versionNumber.coerceIn(1L, 10000L),
                    "summary" to summary.trim().ifBlank { "Snapshot v$versionNumber" }.take(500),
                    "filePaths" to files.map { it.path }.take(60),
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            files.take(60).forEach { file ->
                val fId = stableId(file.path.lowercase())
                vRef.collection("files").document(fId).set(
                    mapOf(
                        "userId" to uid,
                        "projectId" to projectId,
                        "path" to file.path.take(200),
                        "language" to file.language.take(40),
                        "content" to file.content.take(250_000),
                        "version" to versionNumber.coerceIn(1L, 10000L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(versionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun restoreVersion(projectId: String, version: ProjectVersion): Result<Int> {
        var docPath = "users/unknown/projects/$projectId/versions/${version.id}/files"
        return try {
            val uid = requireUserId()
            val pRef = projectDoc(uid, projectId)
            val archived = pRef.collection("versions").document(version.id)
                .collection("files").get().await()
                .toObjects(ProjectFile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (archived.isEmpty()) {
                return Result.failure(IllegalStateException("This version snapshot has no stored files."))
            }
            val currentDocs = pRef.collection("files").get().await().documents
            currentDocs.forEach { it.reference.delete().await() }
            archived.forEach { file ->
                upsertProjectFile(projectId, file.path, file.language, file.content, version.versionNumber)
            }
            updateProjectMeta(
                projectId = projectId,
                status = ProjectStatus.READY,
                versionNumber = version.versionNumber,
                fileCount = archived.size.toLong(),
                lastSummary = "Restored snapshot v${version.versionNumber}: ${version.summary}"
            )
            Result.success(archived.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertEnvKeyMetadata(
        projectId: String,
        keyName: String,
        description: String,
        placeholder: String,
        required: Boolean,
        configured: Boolean
    ): Result<String> {
        val cleanKey = keyName.trim().uppercase().replace(Regex("[^A-Z0-9_]"), "_").take(80)
            .ifBlank { "CUSTOM_API_KEY" }
        val envId = stableId(cleanKey)
        var docPath = "users/unknown/projects/$projectId/envKeys/$envId"
        return try {
            val uid = requireUserId()
            val ref = projectDoc(uid, projectId).collection("envKeys").document(envId)
            docPath = ref.path
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "description" to description.take(300),
                        "placeholder" to placeholder.take(200),
                        "required" to required,
                        "configured" to configured,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "projectId" to projectId,
                        "keyName" to cleanKey,
                        "description" to description.take(300),
                        "placeholder" to placeholder.take(200),
                        "required" to required,
                        "configured" to configured,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(envId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteEnvKeyMetadata(projectId: String, envKeyId: String): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId/envKeys/$envKeyId"
        return try {
            val uid = requireUserId()
            val ref = projectDoc(uid, projectId).collection("envKeys").document(envKeyId)
            docPath = ref.path
            ref.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun upsertTraceStep(
        projectId: String,
        runId: String,
        stepIndex: Int,
        phase: String,
        title: String,
        status: TraceStatus,
        detail: String,
        startedAtMs: Long,
        finishedAtMs: Long = 0L
    ): Result<String> {
        val traceId = "${runId}_step_${stepIndex}".take(128)
        var docPath = "users/unknown/projects/$projectId/traces/$traceId"
        return try {
            val uid = requireUserId()
            val ref = projectDoc(uid, projectId).collection("traces").document(traceId)
            docPath = ref.path
            val snap = ref.get().await()
            if (snap.exists()) {
                ref.update(
                    mapOf(
                        "stepIndex" to stepIndex.toLong(),
                        "phase" to phase.take(60),
                        "title" to title.take(160),
                        "status" to status.name,
                        "detail" to detail.take(4000),
                        "startedAtMs" to startedAtMs.coerceAtLeast(0L),
                        "finishedAtMs" to finishedAtMs.coerceAtLeast(0L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "projectId" to projectId,
                        "runId" to runId.take(128),
                        "stepIndex" to stepIndex.toLong(),
                        "phase" to phase.take(60),
                        "title" to title.take(160),
                        "status" to status.name,
                        "detail" to detail.take(4000),
                        "startedAtMs" to startedAtMs.coerceAtLeast(0L),
                        "finishedAtMs" to finishedAtMs.coerceAtLeast(0L),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(traceId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, docPath)
            Result.failure(e)
        }
    }

    suspend fun clearOldTraces(projectId: String): Result<Unit> {
        var docPath = "users/unknown/projects/$projectId/traces"
        return try {
            val uid = requireUserId()
            val docs = projectDoc(uid, projectId).collection("traces").get().await().documents
            docs.forEach { it.reference.delete().await() }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }
}
