package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

class CloudSourceRepository(context: Context) {
    private val appContext = context.applicationContext
    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
    }

    private fun requireUserId(): String =
        Firebase.auth.currentUser?.uid
            ?: throw IllegalStateException("Sessão expirada. Faça login novamente.")

    private fun sourcesCollection(uid: String) =
        db.collection("users").document(uid).collection("cloud_sources")

    private fun channelsCollection(uid: String, sourceId: String) =
        sourcesCollection(uid).document(sourceId).collection("channels")

    fun observeSources(): Flow<List<CloudSource>> = flow {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/cloud_sources"
        emitAll(
            sourcesCollection(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc -> doc.toCloudSource() }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    if (error is FirebaseFirestoreException) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeSourceChannels(sourceId: String): Flow<List<CloudSourceChannel>> = flow {
        val uid = runCatching { Firebase.auth.currentUser?.uid }.getOrNull()
        if (uid.isNullOrBlank() || sourceId.isBlank()) {
            emit(emptyList())
            return@flow
        }
        val path = "users/$uid/cloud_sources/$sourceId/channels"
        emitAll(
            channelsCollection(uid, sourceId)
                .orderBy("name", Query.Direction.ASCENDING)
                .limit(1000)
                .snapshots(MetadataChanges.EXCLUDE)
                .map { snapshot ->
                    snapshot.documents.mapNotNull { doc -> doc.toCloudSourceChannel() }
                }
                .catch { error ->
                    if (error is CancellationException) throw error
                    if (error is FirebaseFirestoreException) {
                        handleFirestoreError(error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createSourceWithChannels(
        name: String,
        country: String,
        category: String,
        description: String,
        includeClosedMeta: Boolean,
        items: List<ScannedStreamItem>,
        maxChannels: Int = 450,
        onProgress: (String) -> Unit = {},
    ): Result<CloudSource> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }

        val cleanName = name.trim().take(80).ifEmpty { "Fonte Nuvem" }
        val cleanCountry = country.trim().uppercase().take(16).ifEmpty { "ALL" }
        val cleanCategory = category.trim().take(40).ifEmpty { "all" }
        val cleanDesc = description.trim().take(300)
        val sourceId = CloudSourceUtils.generateDocId("src")
        val sourceCode = CloudSourceUtils.generateSourceCode()
        val sourcePath = "users/$uid/cloud_sources/$sourceId"

        val filteredItems = items
            .filter { includeClosedMeta || (it.hasPublicStream && isValidHttpUrl(it.url)) }
            .distinctBy { if (it.hasPublicStream && it.url.isNotBlank()) it.url else "${it.channelId}_${it.name}" }
            .sortedWith(
                compareBy(
                    { ChannelCategoryCatalog.sortKey(ChannelCategoryCatalog.normalize(it.category)) },
                    { ChannelCategoryCatalog.normalize(it.category).lowercase() },
                    { !it.hasPublicStream },
                    { it.name.lowercase() },
                )
            )
            .take(maxChannels.coerceIn(1, 1500))

        val openCount = filteredItems.count { it.hasPublicStream && isValidHttpUrl(it.url) }
        val metaCount = filteredItems.size - openCount

        try {
            onProgress("Criando fonte $sourceCode na nuvem...")
            val sourceMap = mapOf(
                "userId" to uid,
                "name" to cleanName,
                "code" to sourceCode,
                "country" to cleanCountry,
                "category" to cleanCategory,
                "status" to CloudSourceStatus.ACTIVE.name,
                "channelCount" to filteredItems.size,
                "openStreamCount" to openCount,
                "catalogMetaCount" to metaCount,
                "description" to cleanDesc,
                "includeClosedMeta" to includeClosedMeta,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }

            sourcesCollection(uid).document(sourceId).set(sourceMap).await()

            val chunks = filteredItems.chunked(350)
            chunks.forEachIndexed { batchIdx, chunk ->
                onProgress("Enviando canais para a nuvem (${batchIdx + 1}/${chunks.size})...")
                val batch = db.batch()
                chunk.forEachIndexed { idx, item ->
                    val chDocId = CloudSourceUtils.generateDocId("ch") + "_${batchIdx}_$idx"
                    val chRef = channelsCollection(uid, sourceId).document(chDocId)
                    batch.set(chRef, buildChannelMap(uid, sourceId, item))
                }
                batch.commit().await()
            }

            Result.success(
                CloudSource(
                    id = sourceId,
                    userId = uid,
                    name = cleanName,
                    code = sourceCode,
                    country = cleanCountry,
                    category = cleanCategory,
                    status = CloudSourceStatus.ACTIVE.name,
                    channelCount = filteredItems.size,
                    openStreamCount = openCount,
                    catalogMetaCount = metaCount,
                    description = cleanDesc,
                    includeClosedMeta = includeClosedMeta,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, sourcePath)
            Result.failure(e)
        }
    }

    suspend fun addChannelsToSource(
        source: CloudSource,
        items: List<ScannedStreamItem>,
        includeClosedMeta: Boolean,
        existingChannelKeys: Set<String>,
        onProgress: (String) -> Unit = {},
    ): Result<Int> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val sourcePath = "users/$uid/cloud_sources/${source.id}"
        val toAdd = items
            .filter { includeClosedMeta || (it.hasPublicStream && isValidHttpUrl(it.url)) }
            .distinctBy { if (it.hasPublicStream && it.url.isNotBlank()) it.url else "${it.channelId}_${it.name}" }
            .filter { item ->
                val key = if (item.hasPublicStream && item.url.isNotBlank()) item.url else "${item.channelId}_${item.name}"
                key !in existingChannelKeys
            }
            .take(500)

        if (toAdd.isEmpty()) return@withContext Result.success(0)

        try {
            val chunks = toAdd.chunked(350)
            chunks.forEachIndexed { batchIdx, chunk ->
                onProgress("Adicionando canais (${batchIdx + 1}/${chunks.size})...")
                val batch = db.batch()
                chunk.forEachIndexed { idx, item ->
                    val chDocId = CloudSourceUtils.generateDocId("ch") + "_${batchIdx}_$idx"
                    batch.set(channelsCollection(uid, source.id).document(chDocId), buildChannelMap(uid, source.id, item))
                }
                batch.commit().await()
            }

            val addedOpen = toAdd.count { it.hasPublicStream && isValidHttpUrl(it.url) }
            val addedMeta = toAdd.size - addedOpen
            sourcesCollection(uid).document(source.id).update(
                mapOf(
                    "channelCount" to (source.channelCount + toAdd.size).coerceAtMost(50000),
                    "openStreamCount" to (source.openStreamCount + addedOpen).coerceAtMost(50000),
                    "catalogMetaCount" to (source.catalogMetaCount + addedMeta).coerceAtMost(50000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()

            Result.success(toAdd.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, sourcePath)
            Result.failure(e)
        }
    }

    suspend fun getSourceSnapshot(sourceId: String): CloudSource? = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return@withContext null
        runCatching {
            sourcesCollection(uid).document(sourceId).get().await().toCloudSource()
        }.getOrNull()
    }

    suspend fun getSourceChannelsSnapshot(sourceId: String): List<CloudSourceChannel> = withContext(Dispatchers.IO) {
        val uid = runCatching { requireUserId() }.getOrNull() ?: return@withContext emptyList()
        runCatching {
            channelsCollection(uid, sourceId)
                .limit(1500)
                .get()
                .await()
                .documents
                .mapNotNull { it.toCloudSourceChannel() }
        }.getOrDefault(emptyList())
    }

    suspend fun addVerifiedChannelsToSourceById(
        sourceId: String,
        items: List<ScannedStreamItem>,
    ): Result<Pair<Int, List<CloudSourceChannel>>> = withContext(Dispatchers.IO) {
        val source = getSourceSnapshot(sourceId)
            ?: return@withContext Result.failure(IllegalStateException("Fonte selecionada não encontrada na nuvem."))
        val existingChannels = getSourceChannelsSnapshot(sourceId)
        val existingKeys = existingChannels.map { ch ->
            if (ch.hasStream && ch.streamUrl.isNotBlank()) ch.streamUrl else "${ch.tvgId}_${ch.name}"
        }.toSet()
        val addResult = addChannelsToSource(
            source = source,
            items = items,
            includeClosedMeta = false,
            existingChannelKeys = existingKeys,
        )
        if (addResult.isFailure) {
            return@withContext Result.failure(addResult.exceptionOrNull() ?: IllegalStateException("Falha ao salvar canais."))
        }
        val addedCount = addResult.getOrDefault(0)
        val updatedChannels = if (addedCount > 0) getSourceChannelsSnapshot(sourceId) else existingChannels
        Result.success(addedCount to updatedChannels)
    }

    suspend fun removeOfflineChannelsById(
        sourceId: String,
        channelIds: Set<String>,
    ): Result<Pair<Int, List<CloudSourceChannel>>> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        if (channelIds.isEmpty()) {
            return@withContext Result.success(0 to getSourceChannelsSnapshot(sourceId))
        }
        val path = "users/$uid/cloud_sources/$sourceId"
        try {
            channelIds.toList().chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { chId ->
                    batch.delete(channelsCollection(uid, sourceId).document(chId))
                }
                batch.commit().await()
            }
            val remaining = getSourceChannelsSnapshot(sourceId)
            val openCount = remaining.count { it.hasStream && it.streamUrl.isNotBlank() }
            val metaCount = remaining.size - openCount
            sourcesCollection(uid).document(sourceId).update(
                mapOf(
                    "channelCount" to remaining.size,
                    "openStreamCount" to openCount,
                    "catalogMetaCount" to metaCount,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(channelIds.size to remaining)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleSourceStatus(source: CloudSource): Result<CloudSourceStatus> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val next = if (source.activeState()) CloudSourceStatus.PAUSED else CloudSourceStatus.ACTIVE
        val path = "users/$uid/cloud_sources/${source.id}"
        try {
            sourcesCollection(uid).document(source.id).update(
                mapOf(
                    "status" to next.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(next)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun renameSource(
        source: CloudSource,
        newName: String,
        newDescription: String,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val cleanName = newName.trim().take(80)
        if (cleanName.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Informe um nome válido para a fonte."))
        }
        val path = "users/$uid/cloud_sources/${source.id}"
        try {
            sourcesCollection(uid).document(source.id).update(
                mapOf(
                    "name" to cleanName,
                    "description" to newDescription.trim().take(300),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteSource(sourceId: String): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "users/$uid/cloud_sources/$sourceId"
        try {
            val snapshot = channelsCollection(uid, sourceId).get().await()
            snapshot.documents.chunked(350).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { doc -> batch.delete(doc.reference) }
                batch.commit().await()
            }
            sourcesCollection(uid).document(sourceId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteChannel(source: CloudSource, channel: CloudSourceChannel): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "users/$uid/cloud_sources/${source.id}/channels/${channel.id}"
        try {
            channelsCollection(uid, source.id).document(channel.id).delete().await()
            sourcesCollection(uid).document(source.id).update(
                mapOf(
                    "channelCount" to (source.channelCount - 1).coerceAtLeast(0),
                    "openStreamCount" to (if (channel.hasStream) source.openStreamCount - 1 else source.openStreamCount).coerceAtLeast(0),
                    "catalogMetaCount" to (if (!channel.hasStream) source.catalogMetaCount - 1 else source.catalogMetaCount).coerceAtLeast(0),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun updateChannelStatus(
        sourceId: String,
        channelId: String,
        status: CloudChannelStatus,
        latencyMs: Long,
        httpCode: Int,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return@withContext Result.failure(e)
        }
        val path = "users/$uid/cloud_sources/$sourceId/channels/$channelId"
        try {
            channelsCollection(uid, sourceId).document(channelId).update(
                mapOf(
                    "status" to status.name,
                    "latencyMs" to latencyMs.coerceIn(0L, 600000L),
                    "httpCode" to httpCode.coerceIn(0, 999),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    private fun buildChannelMap(uid: String, sourceId: String, item: ScannedStreamItem): Map<String, Any> {
        val validUrl = if (item.hasPublicStream && isValidHttpUrl(item.url)) item.url.trim().take(1200) else ""
        val hasStream = validUrl.isNotEmpty()
        val status = when {
            !hasStream -> CloudChannelStatus.CATALOG.name
            item.isOnline == true && item.isEncrypted -> CloudChannelStatus.ENCRYPTED.name
            item.isOnline == true -> CloudChannelStatus.ONLINE.name
            item.isOnline == false -> CloudChannelStatus.OFFLINE.name
            else -> CloudChannelStatus.UNKNOWN.name
        }
        return mapOf(
            "userId" to uid,
            "sourceId" to sourceId,
            "name" to item.name.trim().take(120).ifEmpty { "Canal TV" },
            "code" to StreamUtils.generateRestreamCode().take(24),
            "streamUrl" to validUrl,
            "category" to ChannelCategoryCatalog.normalize(item.category).take(60),
            "country" to item.country.trim().uppercase().take(16),
            "tvgId" to item.channelId.trim().take(120),
            "logoUrl" to item.logoUrl.trim().take(600),
            "network" to item.network.ifEmpty { item.owners }.trim().take(120),
            "website" to item.website.trim().take(500),
            "quality" to item.quality.trim().take(40),
            "status" to status,
            "hasStream" to hasStream,
            "latencyMs" to item.latencyMs.coerceIn(0L, 600000L),
            "httpCode" to item.httpCode.coerceIn(0, 999),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
    }

    private fun isValidHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("http://", ignoreCase = true) ||
            trimmed.startsWith("https://", ignoreCase = true)
    }

    private fun DocumentSnapshot.toCloudSource(): CloudSource? {
        val data = data ?: return null
        return CloudSource(
            id = id,
            userId = data["userId"] as? String ?: "",
            name = data["name"] as? String ?: "",
            code = data["code"] as? String ?: "",
            country = data["country"] as? String ?: "",
            category = data["category"] as? String ?: "",
            status = data["status"] as? String ?: CloudSourceStatus.ACTIVE.name,
            channelCount = (data["channelCount"] as? Number)?.toInt() ?: 0,
            openStreamCount = (data["openStreamCount"] as? Number)?.toInt() ?: 0,
            catalogMetaCount = (data["catalogMetaCount"] as? Number)?.toInt() ?: 0,
            description = data["description"] as? String ?: "",
            includeClosedMeta = data["includeClosedMeta"] as? Boolean ?: false,
            createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        )
    }

    private fun DocumentSnapshot.toCloudSourceChannel(): CloudSourceChannel? {
        val data = data ?: return null
        return CloudSourceChannel(
            id = id,
            userId = data["userId"] as? String ?: "",
            sourceId = data["sourceId"] as? String ?: "",
            name = data["name"] as? String ?: "",
            code = data["code"] as? String ?: "",
            streamUrl = data["streamUrl"] as? String ?: "",
            category = data["category"] as? String ?: "",
            country = data["country"] as? String ?: "",
            tvgId = data["tvgId"] as? String ?: "",
            logoUrl = data["logoUrl"] as? String ?: "",
            network = data["network"] as? String ?: "",
            website = data["website"] as? String ?: "",
            quality = data["quality"] as? String ?: "",
            status = data["status"] as? String ?: CloudChannelStatus.UNKNOWN.name,
            hasStream = data["hasStream"] as? Boolean ?: false,
            latencyMs = (data["latencyMs"] as? Number)?.toLong() ?: 0L,
            httpCode = (data["httpCode"] as? Number)?.toInt() ?: 0,
            createdAt = getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            updatedAt = getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        )
    }
}
