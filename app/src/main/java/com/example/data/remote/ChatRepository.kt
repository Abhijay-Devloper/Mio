package com.example.data.remote

import android.util.Base64
import android.util.Log
import com.example.core.config.CatMood
import com.example.core.config.MioConstants
import com.example.core.config.MioCopy
import com.example.core.crypto.CryptoService
import com.example.core.notifications.OkHttpPushNotificationRelay
import com.example.core.notifications.PushNotificationRelay
import com.example.data.local.LocalMessageDao
import com.example.data.local.LocalMessageEntity
import com.example.data.local.UserSettingsStore
import com.example.data.model.BlockRecord
import com.example.data.model.ChatMessage
import com.example.data.model.ChatMessageDoc
import com.example.data.model.ChatRequestStatus
import com.example.data.model.ChatThreadDoc
import com.example.data.model.ChatThreadPreview
import com.example.data.model.MessageContent
import com.example.data.model.MessageStatus
import com.example.data.model.MipStatus
import com.example.data.model.ReplyQuote
import com.example.data.model.ReportReason
import com.example.data.model.UserProfile
import com.example.data.model.UsernameClaim
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.io.File
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

interface ChatService {
  fun observeChats(myUid: String): Flow<List<ChatThreadPreview>>
  fun observeChat(chatId: String, myUid: String): Flow<ChatThreadPreview?>
  fun observeMessages(
    chatId: String,
    myUid: String,
    partnerDisplayName: String,
    partnerPublicKey: String,
  ): Flow<List<ChatMessage>>
  suspend fun findUserByExactUsername(rawUsername: String, myUid: String): Result<UsernameClaim?>
  suspend fun sendChatRequest(myProfile: UserProfile, target: UsernameClaim): Result<String>
  suspend fun respondToChatRequest(chatId: String, accept: Boolean): Result<Unit>
  suspend fun cancelOutgoingRequest(chatId: String): Result<Unit> = Result.success(Unit)
  suspend fun removeFriendConnection(chatId: String): Result<Unit> = Result.success(Unit)
  suspend fun sendMessage(
    chat: ChatThreadPreview,
    myProfile: UserProfile,
    content: MessageContent,
    replyQuote: ReplyQuote?,
  ): Result<Unit>
  suspend fun retryFailedMessage(
    chat: ChatThreadPreview,
    myProfile: UserProfile,
    messageId: String,
  ): Result<Unit>
  suspend fun markChatAsRead(
    chatId: String,
    myUid: String,
    unreadMessageIds: List<String>,
    updateLastMessagePreviewStatus: Boolean,
    sendReadReceipt: Boolean = true,
  )
  suspend fun syncOutgoingReceiptStatus(
    chatId: String,
    myUid: String,
    lastMessageStatus: MessageStatus?,
    lastMessageTimeMs: Long,
    partnerLastReadAtMs: Long = 0L,
    partnerRepliedAtMs: Long = 0L,
    partnerLastDeliveredMessageId: String = "",
    partnerLastReadMessageId: String = "",
  )
  suspend fun setTyping(chatId: String, myUid: String, typing: Boolean)
  suspend fun acknowledgeIncomingDelivery(chatId: String, myUid: String, partnerPublicKey: String)
  suspend fun toggleReaction(chatId: String, messageId: String, myUid: String, emoji: String): Result<Unit>
  suspend fun editMessage(
    chatId: String,
    messageId: String,
    myUid: String,
    newText: String,
  ): Result<Unit> = Result.success(Unit)
  suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String): Result<Unit>
  suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String): Result<Unit>
  suspend fun clearChatMessages(chatId: String, myUid: String): Result<Unit>
  suspend fun blockUser(chatId: String, myUid: String, partnerUid: String, partnerUsername: String): Result<Unit>
  suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String): Result<Unit>
  fun observeBlockedUsers(myUid: String): Flow<List<BlockRecord>>
  suspend fun unblockUserRecord(myUid: String, blockedUid: String): Result<Unit>
  suspend fun submitReport(
    myUid: String,
    reportedUid: String,
    chatId: String,
    reason: ReportReason,
    excerpt: String?,
  ): Result<Unit>
  suspend fun cleanupExpiredRelayDocs(myUid: String)
}

class FirebaseChatRepository(
  private val db: FirebaseFirestore,
  private val cryptoService: CryptoService,
  private val localMessageDao: LocalMessageDao,
  private val auth: FirebaseAuth = Firebase.auth,
  private val pushRelay: PushNotificationRelay = OkHttpPushNotificationRelay(),
  private val settingsStore: UserSettingsStore? = null,
  private val filesDir: File? = null,
) : ChatService {

  private val pushExceptionHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, err ->
    Log.w(TAG, "Push relay coroutine error: ${err.javaClass.simpleName}")
  }
  private val pushScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + pushExceptionHandler)
  private var lastLookupAtMs: Long = 0L
  private var lastReportAtMs: Long = 0L

  private fun requireUserId(): String {
    return auth.currentUser?.uid
      ?: throw IllegalStateException("User must be signed in with Google before accessing chats.")
  }

  override fun observeChats(myUid: String): Flow<List<ChatThreadPreview>> = flow {
    if (myUid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "chats"
    emitAll(
      db.collection("chats")
        .whereArrayContains("participantUids", myUid)
        .limit(MioConstants.CHATS_QUERY_LIMIT)
        .snapshots()
        .map { snapshot ->
          val docs = snapshot.toObjects(
            ChatThreadDoc::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
          docs.mapNotNull { doc -> toChatPreview(doc, myUid) }
            .sortedByDescending { maxOf(it.lastMessageTimeMs, it.mipUpdatedTimeMs) }
        }
        .catch { error ->
          val root = unwrapFirestoreError(error)
          if (root == null) throw error
          if (auth.currentUser?.uid == myUid) {
            handleFirestoreError(root, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  override fun observeChat(chatId: String, myUid: String): Flow<ChatThreadPreview?> = flow {
    if (chatId.isBlank() || myUid.isBlank()) {
      emit(null)
      return@flow
    }
    val path = "chats/$chatId"
    emitAll(
      db.collection("chats").document(chatId)
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) null
          else {
            val doc = snapshot.toObject(
              ChatThreadDoc::class.java,
              DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
            )
            doc?.let { toChatPreview(it, myUid) }
          }
        }
        .catch { error ->
          val root = unwrapFirestoreError(error)
          if (root == null) throw error
          if (auth.currentUser?.uid == myUid) {
            handleFirestoreError(root, OperationType.GET, path)
          }
          throw error
        }
    )
  }

  override fun observeMessages(
    chatId: String,
    myUid: String,
    partnerDisplayName: String,
    partnerPublicKey: String,
  ): Flow<List<ChatMessage>> = flow {
    if (chatId.isBlank() || myUid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "chats/$chatId/messages"
    val remoteFlow = db.collection("chats").document(chatId)
      .collection("messages")
      .whereArrayContains("participantUids", myUid)
      .limit(MioConstants.MESSAGES_QUERY_LIMIT)
      .snapshots()
      .map { snapshot ->
        val remoteDocs = snapshot.toObjects(
          ChatMessageDoc::class.java,
          DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
        )
        syncRemoteMessagesToLocal(
          chatId = chatId,
          myUid = myUid,
          partnerPublicKey = partnerPublicKey,
          remoteDocs = remoteDocs,
        )
      }
      .catch { error ->
        val root = unwrapFirestoreError(error)
        if (root == null) throw error
        if (auth.currentUser?.uid == myUid) {
          handleFirestoreError(root, OperationType.LIST, path)
        }
        if (isOfflineOrNetworkError(root)) {
          emit(Unit)
        } else {
          throw error
        }
      }
      .onStart { emit(Unit) }

    val localFlow = localMessageDao.observeChatMessages(chatId, myUid)
      .map { entities ->
        entities.filter { entity ->
          val isReaction = entity.type == "reaction" || entity.id.startsWith("rx_")
          val isDeleteEvent = entity.id.startsWith("del_")
          val isEditEvent = entity.id.startsWith("edit_")
          if (isReaction || isDeleteEvent || isEditEvent) return@filter false
          if (entity.deletedForEveryone) return@filter true
          val isBlankText = entity.type == "text" && entity.textBody.isBlank() && entity.reactionsJson == "{}"
          val isBlankVoice = entity.type == "voice" && entity.audioFilePath.isNullOrBlank() && entity.audioDurationMs <= 0L && entity.reactionsJson == "{}"
          val isBlankGeneral = entity.type.isBlank() || (entity.textBody.isBlank() && entity.type == "text" && entity.audioFilePath.isNullOrBlank() && entity.moodId == null && entity.reactionsJson == "{}")
          !isBlankText && !isBlankVoice && !isBlankGeneral
        }.map { entityToDomain(it) }
      }

    emitAll(
      combine(remoteFlow, localFlow) { _, localMessages ->
        localMessages
      }
    )
  }

  private suspend fun syncRemoteMessagesToLocal(
    chatId: String,
    myUid: String,
    partnerPublicKey: String,
    remoteDocs: List<ChatMessageDoc>,
  ) {
    val entitiesToUpsert = mutableListOf<LocalMessageEntity>()
    val incomingSavedRelayDocs = mutableListOf<ChatMessageDoc>()
    val staleClearedIncomingIds = mutableListOf<String>()

    mutexForChat(chatId).withLock {
      val storedClearedAt = settingsStore?.getChatClearedAt(myUid, chatId) ?: 0L
      val memClearedAt = localClearedWatermarks[clearedKey(myUid, chatId)] ?: 0L
      val clearedAtMs = maxOf(storedClearedAt, memClearedAt)

      val regularDocs = mutableListOf<ChatMessageDoc>()
      val reactionEventDocs = mutableListOf<ChatMessageDoc>()
      val editEventDocs = mutableListOf<ChatMessageDoc>()
      val deleteEventDocs = mutableListOf<ChatMessageDoc>()
      for (doc in remoteDocs) {
        when {
          doc.type == "reaction" || doc.id.startsWith("rx_") -> reactionEventDocs.add(doc)
          doc.id.startsWith("edit_") -> editEventDocs.add(doc)
          doc.id.startsWith("del_") -> deleteEventDocs.add(doc)
          else -> regularDocs.add(doc)
        }
      }

      // Pass 1: Sync regular chat messages first so any same-batch rx_/del_ events find their target in Room
      for (doc in regularDocs.sortedBy { it.createdAt?.toDate()?.time ?: 0L }) {
        val existingLocal = localMessageDao.getById(doc.id, myUid)
        val docTimeMs = doc.createdAt?.toDate()?.time ?: 0L
        val deletedByClear = clearedAtMs > 0L && docTimeMs in 1L..clearedAtMs
        val isDeletedForEveryone = doc.deletedForEveryone || (existingLocal?.deletedForEveryone == true)
        val deletedForMe = (myUid in doc.deletedFor) ||
          (existingLocal?.deletedForMe == true) ||
          deletedByClear
        if (deletedForMe) {
          if (existingLocal != null) {
            localMessageDao.deleteById(doc.id, myUid)
          }
          if (deletedByClear && doc.recipientUid == myUid && !isDeletedForEveryone) {
            staleClearedIncomingIds.add(doc.id)
          }
          continue
        }
        val timestampMs = doc.createdAt?.toDate()?.time ?: existingLocal?.timestampMs ?: System.currentTimeMillis()

        var textBody = existingLocal?.textBody ?: ""
        var replyId = existingLocal?.replyToMessageId
        var replySender = existingLocal?.replyToSenderName
        var replySnippet = existingLocal?.replyToSnippet
        var replyStoryId = existingLocal?.replyStoryId
        var replyStoryImageUrl = existingLocal?.replyStoryImageUrl
        var audioFilePath = existingLocal?.audioFilePath
        var audioDurationMs = existingLocal?.audioDurationMs ?: 0L
        var editedAtMs = existingLocal?.editedAtMs ?: 0L
        var decryptedOk = true
        var handledAsControlEvent = false

        if (isDeletedForEveryone) {
          textBody = ""
          editedAtMs = 0L
          replyId = null
          replySender = null
          replySnippet = null
          replyStoryId = null
          replyStoryImageUrl = null
          deleteAudioFileQuietly(audioFilePath)
          audioFilePath = null
          audioDurationMs = 0L
        } else if (doc.ciphertext.isNotBlank() && doc.nonce.isNotBlank() && partnerPublicKey.isNotBlank()) {
          val missingVoiceFile = doc.type == "voice" &&
            (audioFilePath.isNullOrBlank() || !File(audioFilePath).exists())
          val needsDecrypt = textBody.isBlank() ||
            textBody == UNDECRYPTED_PLACEHOLDER ||
            existingLocal == null ||
            missingVoiceFile
          if (needsDecrypt) {
            try {
              val jsonStr = cryptoService.decrypt(doc.ciphertext, doc.nonce, partnerPublicKey, myUid)
              val parsed = parseDecryptedPayload(jsonStr)
              if (parsed.eventType == DELETE_FOR_EVERYONE_EVENT && !parsed.targetMessageId.isNullOrBlank()) {
                handledAsControlEvent = true
                if (doc.recipientUid == myUid) {
                  val targetLocal = localMessageDao.getById(parsed.targetMessageId, myUid)
                  if (targetLocal != null && targetLocal.senderUid == doc.senderUid) {
                    deleteAudioFileQuietly(targetLocal.audioFilePath)
                    localMessageDao.markDeletedForEveryone(parsed.targetMessageId, myUid)
                  }
                  incomingSavedRelayDocs.add(doc)
                }
              } else if (parsed.eventType == REACTION_TOGGLE_EVENT && !parsed.targetMessageId.isNullOrBlank()) {
                handledAsControlEvent = true
                if (doc.recipientUid == myUid) {
                  applyIncomingReaction(
                    targetMessageId = parsed.targetMessageId,
                    myUid = myUid,
                    reactorUid = doc.senderUid,
                    emoji = parsed.emoji,
                  )
                  incomingSavedRelayDocs.add(doc)
                }
              } else if (parsed.eventType == EDIT_MESSAGE_EVENT && !parsed.targetMessageId.isNullOrBlank()) {
                handledAsControlEvent = true
                if (doc.recipientUid == myUid && parsed.text.isNotBlank()) {
                  val editTs = parsed.eventTimestampMs.takeIf { it > 0L } ?: timestampMs
                  applyIncomingEdit(
                    targetMessageId = parsed.targetMessageId,
                    myUid = myUid,
                    editorUid = doc.senderUid,
                    newText = parsed.text.take(MioConstants.MAX_MESSAGE_LENGTH),
                    editedAtMs = editTs,
                  )
                  incomingSavedRelayDocs.add(doc)
                }
              } else {
                textBody = parsed.text
                replyId = parsed.replyToId
                replySender = parsed.replyToSender
                replySnippet = parsed.replyToSnippet
                replyStoryId = parsed.replyStoryId
                replyStoryImageUrl = parsed.replyStoryImageUrl
                if (doc.type == "voice") {
                  audioDurationMs = parsed.durationMs
                  if (parsed.audioBase64.isNotBlank()) {
                    val targetFile = resolveVoiceNoteFile(chatId, doc.id)
                    if (targetFile != null) {
                      val decoded = Base64.decode(parsed.audioBase64, Base64.DEFAULT)
                      targetFile.parentFile?.mkdirs()
                      targetFile.writeBytes(decoded)
                      audioFilePath = targetFile.absolutePath
                    }
                  }
                }
              }
            } catch (e: Exception) {
              Log.w(TAG, "Unable to decrypt message ${doc.id}: ${e.javaClass.simpleName}")
              decryptedOk = false
              if (textBody.isBlank()) {
                textBody = UNDECRYPTED_PLACEHOLDER
              }
            }
          }
        }

        if (handledAsControlEvent) {
          continue
        }

        val resolvedStatus = if (
          doc.recipientUid == myUid &&
          decryptedOk &&
          !isDeletedForEveryone &&
          doc.status == MessageStatus.SENT.wire
        ) {
          MessageStatus.DELIVERED.wire
        } else {
          doc.status
        }

        if (doc.recipientUid == myUid && decryptedOk && !isDeletedForEveryone) {
          incomingSavedRelayDocs.add(doc)
        }

        val reactionsJson = if (isDeletedForEveryone) {
          "{}"
        } else {
          mergeReactionsJson(existingLocal?.reactionsJson, doc.reactions, myUid)
        }

        entitiesToUpsert.add(
          LocalMessageEntity(
            id = doc.id,
            chatId = chatId,
            ownerUid = myUid,
            senderUid = doc.senderUid,
            recipientUid = doc.recipientUid,
            type = doc.type,
            textBody = textBody,
            moodId = doc.moodId,
            replyToMessageId = replyId,
            replyToSenderName = replySender,
            replyToSnippet = replySnippet,
            replyStoryId = replyStoryId,
            replyStoryImageUrl = replyStoryImageUrl,
            status = resolvedStatus,
            deletedForMe = deletedForMe,
            deletedForEveryone = isDeletedForEveryone,
            reactionsJson = reactionsJson,
            timestampMs = timestampMs,
            audioFilePath = audioFilePath,
            audioDurationMs = audioDurationMs,
            editedAtMs = editedAtMs,
          )
        )
      }

      if (entitiesToUpsert.isNotEmpty()) {
        localMessageDao.upsertAll(entitiesToUpsert)
      }

      // Pass 2: Decrypt and apply incoming encrypted reaction events (rx_*) in chronological order
      if (reactionEventDocs.isNotEmpty()) {
        data class PendingReaction(
          val doc: ChatMessageDoc,
          val createdAtMs: Long,
          val parsed: ParsedPayload,
        )
        val pendingReactions = mutableListOf<PendingReaction>()
        for (doc in reactionEventDocs) {
          if (doc.recipientUid != myUid) continue
          if (myUid in doc.deletedFor) {
            incomingSavedRelayDocs.add(doc)
            continue
          }
          if (doc.ciphertext.isBlank() || doc.nonce.isBlank() || partnerPublicKey.isBlank()) {
            continue
          }
          runCatching {
            val jsonStr = cryptoService.decrypt(doc.ciphertext, doc.nonce, partnerPublicKey, myUid)
            parseDecryptedPayload(jsonStr)
          }.onSuccess { parsed ->
            pendingReactions.add(
              PendingReaction(
                doc = doc,
                createdAtMs = doc.createdAt?.toDate()?.time ?: 0L,
                parsed = parsed,
              )
            )
            incomingSavedRelayDocs.add(doc)
          }.onFailure { err ->
            Log.w(TAG, "Unable to process reaction event ${doc.id}: ${err.javaClass.simpleName}")
            incomingSavedRelayDocs.add(doc)
          }
        }
        pendingReactions
          .sortedWith(compareBy<PendingReaction>({ it.createdAtMs }, { it.parsed.eventTimestampMs }))
          .forEach { entry ->
            val targetId = entry.parsed.targetMessageId
            if (entry.parsed.eventType == REACTION_TOGGLE_EVENT && !targetId.isNullOrBlank()) {
              applyIncomingReaction(
                targetMessageId = targetId,
                myUid = myUid,
                reactorUid = entry.doc.senderUid,
                emoji = entry.parsed.emoji,
              )
            }
          }
      }

      // Pass 3: Decrypt and apply incoming encrypted edit events (edit_*) in chronological order
      if (editEventDocs.isNotEmpty()) {
        data class PendingEdit(
          val doc: ChatMessageDoc,
          val createdAtMs: Long,
          val parsed: ParsedPayload,
        )
        val pendingEdits = mutableListOf<PendingEdit>()
        for (doc in editEventDocs) {
          if (doc.recipientUid != myUid) continue
          if (myUid in doc.deletedFor) {
            incomingSavedRelayDocs.add(doc)
            continue
          }
          if (doc.ciphertext.isBlank() || doc.nonce.isBlank() || partnerPublicKey.isBlank()) {
            continue
          }
          runCatching {
            val jsonStr = cryptoService.decrypt(doc.ciphertext, doc.nonce, partnerPublicKey, myUid)
            parseDecryptedPayload(jsonStr)
          }.onSuccess { parsed ->
            pendingEdits.add(
              PendingEdit(
                doc = doc,
                createdAtMs = doc.createdAt?.toDate()?.time ?: 0L,
                parsed = parsed,
              )
            )
            incomingSavedRelayDocs.add(doc)
          }.onFailure { err ->
            Log.w(TAG, "Unable to process edit event ${doc.id}: ${err.javaClass.simpleName}")
            incomingSavedRelayDocs.add(doc)
          }
        }
        pendingEdits
          .sortedWith(compareBy<PendingEdit>({ it.createdAtMs }, { it.parsed.eventTimestampMs }))
          .forEach { entry ->
            val targetId = entry.parsed.targetMessageId
            if (
              entry.parsed.eventType == EDIT_MESSAGE_EVENT &&
              !targetId.isNullOrBlank() &&
              entry.parsed.text.isNotBlank()
            ) {
              val editTs = entry.parsed.eventTimestampMs.takeIf { it > 0L }
                ?: entry.createdAtMs.takeIf { it > 0L }
                ?: System.currentTimeMillis()
              applyIncomingEdit(
                targetMessageId = targetId,
                myUid = myUid,
                editorUid = entry.doc.senderUid,
                newText = entry.parsed.text.take(MioConstants.MAX_MESSAGE_LENGTH),
                editedAtMs = editTs,
              )
            }
          }
      }

      // Pass 4: Decrypt and apply incoming encrypted delete-for-everyone events (del_*)
      for (doc in deleteEventDocs.sortedBy { it.createdAt?.toDate()?.time ?: 0L }) {
        if (doc.recipientUid == myUid && doc.ciphertext.isNotBlank() && doc.nonce.isNotBlank() && partnerPublicKey.isNotBlank()) {
          runCatching {
            val jsonStr = cryptoService.decrypt(doc.ciphertext, doc.nonce, partnerPublicKey, myUid)
            val parsed = parseDecryptedPayload(jsonStr)
            if (parsed.eventType == DELETE_FOR_EVERYONE_EVENT && !parsed.targetMessageId.isNullOrBlank()) {
              val targetLocal = localMessageDao.getById(parsed.targetMessageId, myUid)
              if (targetLocal != null && targetLocal.senderUid == doc.senderUid) {
                deleteAudioFileQuietly(targetLocal.audioFilePath)
                localMessageDao.markDeletedForEveryone(parsed.targetMessageId, myUid)
              }
            }
          }.onFailure { err ->
            Log.w(TAG, "Unable to process delete event ${doc.id}: ${err.javaClass.simpleName}")
          }
          incomingSavedRelayDocs.add(doc)
        }
      }

      val latestIncomingMs = regularDocs
        .filter { it.senderUid != myUid && !it.deletedForEveryone }
        .maxOfOrNull { it.createdAt?.toDate()?.time ?: 0L } ?: 0L
      if (latestIncomingMs > 0L) {
        localMessageDao.promoteOutgoingStatusUpTo(
          chatId = chatId,
          ownerUid = myUid,
          newStatus = MessageStatus.DELIVERED.wire,
          eligibleStatuses = listOf(MessageStatus.SENT.wire),
          upToMs = latestIncomingMs,
        )
      }
    }

    if (staleClearedIncomingIds.isNotEmpty()) {
      val messagesRef = db.collection("chats").document(chatId).collection("messages")
      for (staleId in staleClearedIncomingIds) {
        runCatching { messagesRef.document(staleId).delete().await() }
      }
    }

    // Batch-delete short-term relay docs immediately once persisted locally, then write a single delivered ack for the latest message id
    if (incomingSavedRelayDocs.isNotEmpty()) {
      val chatRef = db.collection("chats").document(chatId)
      val latestIncomingDoc = incomingSavedRelayDocs
        .filter { !it.id.startsWith("rx_") && !it.id.startsWith("del_") && !it.id.startsWith("edit_") && it.type != "reaction" }
        .maxByOrNull { it.createdAt?.toDate()?.time ?: 0L }
      for (chunk in incomingSavedRelayDocs.chunked(450)) {
        runCatching {
          val batch = db.batch()
          for (doc in chunk) {
            batch.delete(chatRef.collection("messages").document(doc.id))
          }
          batch.commit().await()
        }
      }
      if (latestIncomingDoc != null) {
        runCatching {
          val chatSnap = chatRef.get().await()
          val chatStatus = chatSnap.getString("status")
          val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
          if (chatSnap.exists() && chatStatus == ChatRequestStatus.ACCEPTED.wire && blockedBy.isEmpty()) {
            val lastSender = chatSnap.getString("lastMessageSenderUid")
            val lastStatus = chatSnap.getString("lastMessageStatus")
            val deliveredMap = chatSnap.get("lastDeliveredMessageIdBy") as? Map<*, *>
            val currentDeliveredId = deliveredMap?.get(myUid) as? String
            val needsDeliveredIdUpdate = currentDeliveredId != latestIncomingDoc.id
            val needsPreviewStatusUpdate =
              lastSender != null && lastSender != myUid && lastStatus == MessageStatus.SENT.wire

            if (needsDeliveredIdUpdate || needsPreviewStatusUpdate) {
              val updates = mutableMapOf<String, Any>(
                "updatedAt" to FieldValue.serverTimestamp(),
              )
              if (needsDeliveredIdUpdate) {
                updates["lastDeliveredMessageIdBy.$myUid"] = latestIncomingDoc.id
              }
              if (needsPreviewStatusUpdate) {
                updates["lastMessageStatus"] = MessageStatus.DELIVERED.wire
              }
              chatRef.update(updates).await()
            }
          }
        }
      }
    }
  }

  override suspend fun findUserByExactUsername(rawUsername: String, myUid: String): Result<UsernameClaim?> {
    val normalized = rawUsername.trim().lowercase().removePrefix("@")
    val path = "usernames/$normalized"
    return try {
      requireUserId()
      val now = System.currentTimeMillis()
      if (now - lastLookupAtMs < MioConstants.CONNECT_COOLDOWN_MS) {
        return Result.failure(IllegalStateException("Please pause a moment before searching again."))
      }
      lastLookupAtMs = now

      if (!MioConstants.USERNAME_REGEX.matches(normalized) || normalized in MioConstants.RESERVED_USERNAMES) {
        return Result.success(null)
      }
      val snap = db.collection("usernames").document(normalized).get().await()
      if (!snap.exists()) {
        return Result.success(null)
      }
      val claim = snap.toObject(UsernameClaim::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?: return Result.success(null)
      if (claim.uid == myUid) {
        return Result.success(null)
      }
      // Check own blocklist; return same neutral null so blocked vs missing is indistinguishable
      val blockSnap = db.collection("users").document(myUid)
        .collection("blocks").document(claim.uid)
        .get().await()
      if (blockSnap.exists()) {
        return Result.success(null)
      }
      Result.success(claim)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, path)
      Result.failure(e)
    }
  }

  override suspend fun sendChatRequest(myProfile: UserProfile, target: UsernameClaim): Result<String> {
    val uid = requireUserId()
    val pair = listOf(uid, target.uid).sorted()
    val chatId = "${pair[0]}_${pair[1]}"
    val path = "chats/$chatId"
    var currentOp = OperationType.GET
    return try {
      check(uid == myProfile.uid) { "User mismatch" }
      require(target.uid != uid) { "You cannot start a chat with yourself." }

      val myPublicKey = myProfile.publicKey.ifBlank { cryptoService.ensureKeyPair(uid) }
      require(myPublicKey.isNotBlank() && target.publicKey.isNotBlank()) {
        "Partner encryption key is missing. Ask them to open Mio once and retry."
      }
      val myDisplay = myProfile.displayName.trim().ifBlank { myProfile.username }
      val targetDisplay = target.displayName.trim().ifBlank { target.username }

      val existing = db.collection("chats").document(chatId).get().await()
      if (existing.exists()) {
        val status = existing.getString("status")
        val blockedBy = (existing.get("blockedBy") as? List<*>) ?: emptyList<Any>()
        if (blockedBy.isNotEmpty()) {
          return Result.failure(IllegalStateException("Unable to send invitation right now."))
        }
        if (status == ChatRequestStatus.DECLINED.wire) {
          db.collection("chats").document(chatId).delete().await()
        } else {
          return Result.success(chatId)
        }
      }

      currentOp = OperationType.CREATE
      val payload = mapOf(
        "participantUids" to pair,
        "initiatorUid" to uid,
        "status" to ChatRequestStatus.PENDING.wire,
        "participantUsernames" to mapOf(uid to myProfile.username, target.uid to target.username),
        "participantDisplayNames" to mapOf(uid to myDisplay, target.uid to targetDisplay),
        "participantPublicKeys" to mapOf(uid to myPublicKey, target.uid to target.publicKey),
        "blockedBy" to emptyList<String>(),
        "unreadCounts" to mapOf(uid to 0L, target.uid to 0L),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      db.collection("chats").document(chatId).set(payload).await()
      Result.success(chatId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, currentOp, path)
      Result.failure(e)
    }
  }

  override suspend fun respondToChatRequest(chatId: String, accept: Boolean): Result<Unit> {
    val path = "chats/$chatId"
    return try {
      requireUserId()
      val newStatus = if (accept) ChatRequestStatus.ACCEPTED.wire else ChatRequestStatus.DECLINED.wire
      db.collection("chats").document(chatId)
        .update(
          mapOf(
            "status" to newStatus,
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

  override suspend fun cancelOutgoingRequest(chatId: String): Result<Unit> {
    val path = "chats/$chatId"
    return try {
      val uid = requireUserId()
      val docRef = db.collection("chats").document(chatId)
      val snap = docRef.get().await()
      if (!snap.exists()) return Result.success(Unit)
      val status = snap.getString("status")
      val initiator = snap.getString("initiatorUid")
      if (status == ChatRequestStatus.PENDING.wire && initiator == uid) {
        docRef.delete().await()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  override suspend fun removeFriendConnection(chatId: String): Result<Unit> {
    val path = "chats/$chatId"
    return try {
      val uid = requireUserId()
      val chatRef = db.collection("chats").document(chatId)
      val snap = chatRef.get().await()
      if (!snap.exists()) return Result.success(Unit)
      val participants = (snap.get("participantUids") as? List<*>).orEmpty()
      if (uid !in participants) {
        return Result.failure(IllegalStateException("Not authorized to update this connection."))
      }
      val messagesRef = chatRef.collection("messages")
      while (true) {
        val msgBatch = messagesRef
          .whereArrayContains("participantUids", uid)
          .limit(50L)
          .get()
          .await()
        if (msgBatch.isEmpty) break
        val batch = db.batch()
        for (doc in msgBatch.documents) {
          val sender = doc.getString("senderUid")
          val recipient = doc.getString("recipientUid")
          if (sender == uid || recipient == uid) {
            batch.delete(doc.reference)
          }
        }
        batch.commit().await()
      }
      chatRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  override suspend fun sendMessage(
    chat: ChatThreadPreview,
    myProfile: UserProfile,
    content: MessageContent,
    replyQuote: ReplyQuote?,
  ): Result<Unit> {
    val messageId = UUID.randomUUID().toString().replace("-", "")
    val myUid = myProfile.uid
    val nowMs = System.currentTimeMillis()
    var audioFilePath: String? = null
    var audioDurationMs = 0L

    val typeStr: String
    val plainText: String
    val moodId: String?

    when (content) {
      is MessageContent.Text -> {
        typeStr = "text"
        plainText = content.body.trim()
        moodId = null
      }
      is MessageContent.Mood -> {
        typeStr = "mood"
        plainText = content.caption.trim()
        moodId = content.mood.id
      }
      is MessageContent.Voice -> {
        typeStr = "voice"
        audioDurationMs = content.durationMs.coerceAtLeast(0L)
        plainText = formatVoicePreviewLabel(audioDurationMs)
        moodId = null
        val sourceFile = File(content.filePath)
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
          return Result.failure(IllegalArgumentException(MioCopy.VOICE_RECORD_ERROR))
        }
        val permanentFile = resolveVoiceNoteFile(chat.chatId, messageId)
        audioFilePath = if (permanentFile != null) {
          permanentFile.parentFile?.mkdirs()
          sourceFile.copyTo(permanentFile, overwrite = true)
          if (sourceFile.absolutePath != permanentFile.absolutePath) {
            runCatching { sourceFile.delete() }
          }
          permanentFile.absolutePath
        } else {
          sourceFile.absolutePath
        }
      }
    }

    val optimisticEntity = LocalMessageEntity(
      id = messageId,
      chatId = chat.chatId,
      ownerUid = myUid,
      senderUid = myUid,
      recipientUid = chat.partnerUid,
      type = typeStr,
      textBody = plainText,
      moodId = moodId,
      replyToMessageId = replyQuote?.messageId,
      replyToSenderName = replyQuote?.senderName,
      replyToSnippet = replyQuote?.snippet,
      replyStoryId = replyQuote?.storyId,
      replyStoryImageUrl = replyQuote?.storyImageUrl,
      status = MessageStatus.SENDING.wire,
      deletedForMe = false,
      deletedForEveryone = false,
      reactionsJson = "{}",
      timestampMs = nowMs,
      audioFilePath = audioFilePath,
      audioDurationMs = audioDurationMs,
    )
    localMessageDao.upsert(optimisticEntity)

    return dispatchEncryptedMessage(
      chat = chat,
      myProfile = myProfile,
      messageId = messageId,
      typeStr = typeStr,
      plainText = plainText,
      moodId = moodId,
      audioFilePath = audioFilePath,
      audioDurationMs = audioDurationMs,
      replyQuote = replyQuote,
      nowMs = nowMs,
    )
  }

  override suspend fun retryFailedMessage(
    chat: ChatThreadPreview,
    myProfile: UserProfile,
    messageId: String,
  ): Result<Unit> {
    val myUid = myProfile.uid
    val existing = localMessageDao.getById(messageId, myUid)
      ?: return Result.failure(IllegalStateException("Message is no longer available to retry."))
    if (existing.senderUid != myUid) {
      return Result.failure(IllegalStateException("Only outgoing messages can be retried."))
    }

    localMessageDao.updateStatus(messageId, myUid, MessageStatus.SENDING.wire)
    val quote = if (!existing.replyToMessageId.isNullOrBlank()) {
      ReplyQuote(
        messageId = existing.replyToMessageId,
        senderName = existing.replyToSenderName ?: "",
        snippet = existing.replyToSnippet ?: "",
        storyId = existing.replyStoryId,
        storyImageUrl = existing.replyStoryImageUrl,
      )
    } else null

    return dispatchEncryptedMessage(
      chat = chat,
      myProfile = myProfile,
      messageId = messageId,
      typeStr = existing.type,
      plainText = existing.textBody,
      moodId = existing.moodId,
      audioFilePath = existing.audioFilePath,
      audioDurationMs = existing.audioDurationMs,
      replyQuote = quote,
      nowMs = System.currentTimeMillis(),
    )
  }

  private suspend fun dispatchEncryptedMessage(
    chat: ChatThreadPreview,
    myProfile: UserProfile,
    messageId: String,
    typeStr: String,
    plainText: String,
    moodId: String?,
    audioFilePath: String? = null,
    audioDurationMs: Long = 0L,
    replyQuote: ReplyQuote?,
    nowMs: Long,
  ): Result<Unit> {
    val path = "chats/${chat.chatId}/messages/$messageId"
    val myUid = myProfile.uid
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }
      require(chat.status == ChatRequestStatus.ACCEPTED && !chat.isBlockedAny) {
        "Messaging is currently paused for this chat."
      }
      require(plainText.length <= MioConstants.MAX_MESSAGE_LENGTH) {
        "Message exceeds ${MioConstants.MAX_MESSAGE_LENGTH} characters."
      }
      if (typeStr == "text") {
        require(plainText.isNotEmpty()) { "Cannot send an empty message." }
      }

      var audioBase64: String? = null
      if (typeStr == "voice") {
        val file = audioFilePath?.let { File(it) }
        require(file != null && file.exists() && file.length() > 0L) {
          MioCopy.VOICE_UNAVAILABLE_LABEL
        }
        require(file.length() <= MioConstants.VOICE_NOTE_MAX_BYTES) {
          MioCopy.VOICE_TOO_LARGE_ERROR
        }
        val audioBytes = file.readBytes()
        audioBase64 = Base64.encodeToString(audioBytes, Base64.NO_WRAP)
      }

      val payloadJson = JSONObject().apply {
        put("text", plainText)
        if (typeStr == "voice" && audioBase64 != null) {
          put("audioBase64", audioBase64)
          put("durationMs", audioDurationMs)
        }
        if (replyQuote != null) {
          put("replyToId", replyQuote.messageId)
          put("replyToSender", replyQuote.senderName)
          put("replyToSnippet", replyQuote.snippet)
          if (!replyQuote.storyId.isNullOrBlank()) put("replyStoryId", replyQuote.storyId)
          if (!replyQuote.storyImageUrl.isNullOrBlank()) put("replyStoryImageUrl", replyQuote.storyImageUrl)
        }
      }.toString()

      val encrypted = cryptoService.encrypt(
        plaintext = payloadJson,
        recipientPublicKeyBase64 = chat.partnerPublicKey,
        myUid = myUid,
      )
      val previewEncrypted = if (typeStr == "voice") {
        val previewJson = JSONObject().apply { put("text", plainText) }.toString()
        cryptoService.encrypt(
          plaintext = previewJson,
          recipientPublicKeyBase64 = chat.partnerPublicKey,
          myUid = myUid,
        )
      } else {
        encrypted
      }
      val expiresDate = Date(nowMs + TimeUnit.DAYS.toMillis(MioConstants.MESSAGE_TTL_DAYS))
      val pair = listOf(myUid, chat.partnerUid).sorted()

      val msgPayload = buildMap<String, Any> {
        put("chatId", chat.chatId)
        put("senderUid", myUid)
        put("recipientUid", chat.partnerUid)
        put("participantUids", pair)
        put("type", typeStr)
        put("ciphertext", encrypted.ciphertext)
        put("nonce", encrypted.nonce)
        if (moodId != null) put("moodId", moodId)
        put("status", MessageStatus.SENT.wire)
        put("deletedFor", emptyList<String>())
        put("deletedForEveryone", false)
        put("reactions", emptyMap<String, String>())
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
        put("expiresAt", Timestamp(expiresDate))
      }

      val chatDocRef = db.collection("chats").document(chat.chatId)
      val msgDocRef = chatDocRef.collection("messages").document(messageId)

      val batch = db.batch()
      batch.set(msgDocRef, msgPayload)
      batch.update(
        chatDocRef,
        mapOf(
          "lastMessageCiphertext" to previewEncrypted.ciphertext,
          "lastMessageNonce" to previewEncrypted.nonce,
          "lastMessageSenderUid" to myUid,
          "lastMessageType" to typeStr,
          "lastMessageStatus" to MessageStatus.SENT.wire,
          "lastMessageAt" to FieldValue.serverTimestamp(),
          "unreadCounts.${chat.partnerUid}" to FieldValue.increment(1L),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.commit().await()
      localClearedWatermarks.remove(clearedKey(myUid, chat.chatId))
      localMessageDao.promoteStatusIfStill(
        messageId = messageId,
        ownerUid = myUid,
        expectedStatus = MessageStatus.SENDING.wire,
        newStatus = MessageStatus.SENT.wire,
      )
      pushScope.launch {
        runCatching {
          pushRelay.notifyNewMessage(
            chatId = chat.chatId,
            recipientUid = chat.partnerUid,
            messageId = messageId,
            isMood = typeStr == "mood",
            moodId = moodId,
            messageKind = typeStr,
          )
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      localMessageDao.updateStatus(messageId, myUid, MessageStatus.FAILED.wire)
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun markChatAsRead(
    chatId: String,
    myUid: String,
    unreadMessageIds: List<String>,
    updateLastMessagePreviewStatus: Boolean,
    sendReadReceipt: Boolean,
  ) {
    try {
      if (auth.currentUser?.uid != myUid) return
      localMessageDao.markIncomingAsRead(
        chatId = chatId,
        ownerUid = myUid,
        readStatus = MessageStatus.READ.wire,
      )

      val latestMessageId = unreadMessageIds.lastOrNull()
      val chatRef = db.collection("chats").document(chatId)
      val chatUpdates = mutableMapOf<String, Any>(
        "unreadCounts.$myUid" to 0L,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (sendReadReceipt) {
        if (latestMessageId != null || updateLastMessagePreviewStatus) {
          chatUpdates["lastReadAtBy.$myUid"] = FieldValue.serverTimestamp()
        }
        if (latestMessageId != null) {
          chatUpdates["lastReadMessageIdBy.$myUid"] = latestMessageId
        }
        if (latestMessageId != null && updateLastMessagePreviewStatus) {
          chatUpdates["lastMessageStatus"] = MessageStatus.READ.wire
        }
      } else if (latestMessageId != null) {
        chatUpdates["lastDeliveredMessageIdBy.$myUid"] = latestMessageId
        if (updateLastMessagePreviewStatus) {
          val snap = runCatching { chatRef.get().await() }.getOrNull()
          val lastSender = snap?.getString("lastMessageSenderUid")
          val lastStatus = snap?.getString("lastMessageStatus")
          if (lastSender != null && lastSender != myUid && lastStatus == MessageStatus.SENT.wire) {
            chatUpdates["lastMessageStatus"] = MessageStatus.DELIVERED.wire
          }
        }
      }
      // Single batch acknowledgement per open/batch on the chat metadata doc; never per message.
      chatRef.update(chatUpdates).await()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, "chats/$chatId")
    }
  }

  override suspend fun syncOutgoingReceiptStatus(
    chatId: String,
    myUid: String,
    lastMessageStatus: MessageStatus?,
    lastMessageTimeMs: Long,
    partnerLastReadAtMs: Long,
    partnerRepliedAtMs: Long,
    partnerLastDeliveredMessageId: String,
    partnerLastReadMessageId: String,
  ) {
    if (chatId.isBlank() || myUid.isBlank()) return
    val deliveredEligible = listOf(MessageStatus.SENDING.wire, MessageStatus.SENT.wire)
    val readEligible = listOf(
      MessageStatus.SENDING.wire,
      MessageStatus.SENT.wire,
      MessageStatus.DELIVERED.wire,
    )

    if (partnerLastDeliveredMessageId.isNotBlank()) {
      val deliveredTarget = localMessageDao.getById(partnerLastDeliveredMessageId, myUid)
      if (deliveredTarget != null && deliveredTarget.senderUid == myUid) {
        localMessageDao.promoteOutgoingStatusUpTo(
          chatId = chatId,
          ownerUid = myUid,
          newStatus = MessageStatus.DELIVERED.wire,
          eligibleStatuses = deliveredEligible,
          upToMs = deliveredTarget.timestampMs,
        )
      }
    }

    if (partnerLastReadMessageId.isNotBlank()) {
      val readTarget = localMessageDao.getById(partnerLastReadMessageId, myUid)
      if (readTarget != null && readTarget.senderUid == myUid) {
        localMessageDao.promoteOutgoingStatusUpTo(
          chatId = chatId,
          ownerUid = myUid,
          newStatus = MessageStatus.READ.wire,
          eligibleStatuses = readEligible,
          upToMs = readTarget.timestampMs,
        )
      }
    } else if (partnerLastReadAtMs > 0L) {
      localMessageDao.promoteOutgoingStatusUpTo(
        chatId = chatId,
        ownerUid = myUid,
        newStatus = MessageStatus.READ.wire,
        eligibleStatuses = readEligible,
        upToMs = partnerLastReadAtMs,
      )
    }

    val effectiveUpTo = if (lastMessageTimeMs > 0L) lastMessageTimeMs + 10_000L else System.currentTimeMillis()
    when (lastMessageStatus) {
      MessageStatus.DELIVERED -> {
        localMessageDao.promoteOutgoingStatusUpTo(
          chatId = chatId,
          ownerUid = myUid,
          newStatus = MessageStatus.DELIVERED.wire,
          eligibleStatuses = deliveredEligible,
          upToMs = effectiveUpTo,
        )
      }
      MessageStatus.READ -> {
        localMessageDao.promoteOutgoingStatusUpTo(
          chatId = chatId,
          ownerUid = myUid,
          newStatus = MessageStatus.READ.wire,
          eligibleStatuses = readEligible,
          upToMs = effectiveUpTo,
        )
      }
      else -> Unit
    }

    if (partnerRepliedAtMs > 0L) {
      localMessageDao.promoteOutgoingStatusUpTo(
        chatId = chatId,
        ownerUid = myUid,
        newStatus = MessageStatus.DELIVERED.wire,
        eligibleStatuses = deliveredEligible,
        upToMs = partnerRepliedAtMs,
      )
    }
  }

  override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(myUid)) {
      return
    }
    if (auth.currentUser?.uid != myUid) return
    runCatching {
      db.collection("chats").document(chatId)
        .update("typingBy.$myUid", typing)
        .await()
    }.onFailure { err ->
      Log.w(TAG, "Firestore typing update skipped: ${err.javaClass.simpleName}")
    }
  }

  override suspend fun acknowledgeIncomingDelivery(
    chatId: String,
    myUid: String,
    partnerPublicKey: String,
  ) {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(myUid)) {
      return
    }
    if (auth.currentUser?.uid != myUid) return
    runCatching {
      val snap = db.collection("chats").document(chatId)
        .collection("messages")
        .whereArrayContains("participantUids", myUid)
        .limit(MioConstants.MESSAGES_QUERY_LIMIT)
        .get()
        .await()
      val remoteDocs = snap.toObjects(
        ChatMessageDoc::class.java,
        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
      ).filter { it.recipientUid == myUid && !it.deletedForEveryone }
      if (remoteDocs.isNotEmpty()) {
        syncRemoteMessagesToLocal(
          chatId = chatId,
          myUid = myUid,
          partnerPublicKey = partnerPublicKey,
          remoteDocs = remoteDocs,
        )
      }
    }.onFailure { err ->
      Log.w(TAG, "Delivery ack skipped: ${err.javaClass.simpleName}")
    }
  }

  override suspend fun toggleReaction(
    chatId: String,
    messageId: String,
    myUid: String,
    emoji: String,
  ): Result<Unit> {
    var path = "chats/$chatId/messages/$messageId"
    var previousMyReaction: String? = null
    var didMutateLocal = false

    suspend fun rollbackMyReaction() {
      if (!didMutateLocal) return
      runCatching {
        mutexForChat(chatId).withLock {
          val latest = localMessageDao.getById(messageId, myUid) ?: return@withLock
          val map = parseReactionsJson(latest.reactionsJson)
          val prev = previousMyReaction
          if (prev.isNullOrBlank()) {
            map.remove(myUid)
          } else {
            map[myUid] = prev
          }
          localMessageDao.upsert(latest.copy(reactionsJson = JSONObject(map as Map<*, *>).toString()))
        }
      }
    }

    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }
      val cleanEmoji = emoji.trim().take(16)
      require(cleanEmoji.isNotEmpty()) { "Reaction cannot be empty." }

      var nextEmoji = ""
      var recipientFromLocal = ""
      mutexForChat(chatId).withLock {
        val localMsg = localMessageDao.getById(messageId, myUid)
          ?: throw IllegalStateException("Message is no longer available.")
        if (localMsg.deletedForEveryone || localMsg.status == MessageStatus.FAILED.wire) {
          throw IllegalStateException("Cannot react to this message.")
        }
        recipientFromLocal = localMsg.recipientUid.takeIf { it.isNotBlank() && it != myUid }
          ?: localMsg.senderUid.takeIf { it.isNotBlank() && it != myUid }
          ?: ""
        val currentMap = parseReactionsJson(localMsg.reactionsJson)
        previousMyReaction = currentMap[myUid]
        nextEmoji = if (previousMyReaction == cleanEmoji) "" else cleanEmoji
        if (nextEmoji.isEmpty()) {
          currentMap.remove(myUid)
        } else {
          currentMap[myUid] = nextEmoji
        }
        localMessageDao.upsert(localMsg.copy(reactionsJson = JSONObject(currentMap as Map<*, *>).toString()))
        didMutateLocal = true
      }

      val chatDocRef = db.collection("chats").document(chatId)
      val chatSnap = chatDocRef.get().await()
      if (!chatSnap.exists()) {
        rollbackMyReaction()
        return Result.failure(IllegalStateException("Chat is no longer available."))
      }
      val chatStatus = chatSnap.getString("status")
      val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
      val participants = (chatSnap.get("participantUids") as? List<*>)
        ?.filterIsInstance<String>()
        .orEmpty()
      val recipientUid = recipientFromLocal.ifBlank {
        participants.firstOrNull { it != myUid }.orEmpty()
      }
      val pubKeys = chatSnap.get("participantPublicKeys") as? Map<*, *>
      val partnerPublicKey = (pubKeys?.get(recipientUid) as? String).orEmpty()

      if (chatStatus != ChatRequestStatus.ACCEPTED.wire || blockedBy.isNotEmpty()) {
        rollbackMyReaction()
        return Result.failure(IllegalStateException("Messaging is currently paused for this chat."))
      }
      if (recipientUid.isBlank() || partnerPublicKey.isBlank()) {
        rollbackMyReaction()
        return Result.failure(IllegalStateException("Unable to encrypt reaction for partner."))
      }

      val eventId = "rx_${UUID.randomUUID().toString().replace("-", "")}"
      path = "chats/$chatId/messages/$eventId"
      val eventJson = JSONObject().apply {
        put("eventType", REACTION_TOGGLE_EVENT)
        put("targetMessageId", messageId)
        put("emoji", nextEmoji)
        put("ts", System.currentTimeMillis())
      }.toString()
      val encryptedEvent = cryptoService.encrypt(
        plaintext = eventJson,
        recipientPublicKeyBase64 = partnerPublicKey,
        myUid = myUid,
      )
      val expiresDate = Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(MioConstants.MESSAGE_TTL_DAYS))
      val pair = listOf(myUid, recipientUid).sorted()
      val eventPayload = mapOf(
        "chatId" to chatId,
        "senderUid" to myUid,
        "recipientUid" to recipientUid,
        "participantUids" to pair,
        "type" to "text",
        "ciphertext" to encryptedEvent.ciphertext,
        "nonce" to encryptedEvent.nonce,
        "status" to MessageStatus.SENT.wire,
        "deletedFor" to emptyList<String>(),
        "deletedForEveryone" to false,
        "reactions" to emptyMap<String, String>(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
        "expiresAt" to Timestamp(expiresDate),
      )
      chatDocRef.collection("messages").document(eventId).set(eventPayload).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      rollbackMyReaction()
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun editMessage(
    chatId: String,
    messageId: String,
    myUid: String,
    newText: String,
  ): Result<Unit> {
    var path = "chats/$chatId/messages/$messageId"
    var previousText: String? = null
    var previousEditedAtMs = 0L
    var didMutateLocal = false

    suspend fun rollbackLocalEdit() {
      if (!didMutateLocal) return
      val prev = previousText ?: return
      runCatching {
        mutexForChat(chatId).withLock {
          val latest = localMessageDao.getById(messageId, myUid) ?: return@withLock
          localMessageDao.upsert(latest.copy(textBody = prev, editedAtMs = previousEditedAtMs))
        }
      }
    }

    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }
      val trimmed = newText.trim()
      require(trimmed.isNotEmpty()) { "Message cannot be empty." }
      require(trimmed.length <= MioConstants.MAX_MESSAGE_LENGTH) {
        "Message exceeds ${MioConstants.MAX_MESSAGE_LENGTH} characters."
      }

      val editTsMs = System.currentTimeMillis()
      var recipientFromLocal = ""
      var wasLatestLocal = false
      var unchanged = false

      mutexForChat(chatId).withLock {
        val localMsg = localMessageDao.getById(messageId, myUid)
          ?: throw IllegalStateException("Message is no longer available.")
        if (localMsg.senderUid != myUid) {
          throw IllegalStateException("Only your own sent messages can be edited.")
        }
        if (localMsg.type != "text" || localMsg.deletedForEveryone ||
          localMsg.status == MessageStatus.FAILED.wire || localMsg.status == MessageStatus.SENDING.wire
        ) {
          throw IllegalStateException("This message cannot be edited.")
        }
        if ((editTsMs - localMsg.timestampMs) > MioConstants.MESSAGE_EDIT_WINDOW_MS) {
          throw IllegalStateException("Messages can only be edited within 15 minutes of sending.")
        }
        if (localMsg.textBody == trimmed) {
          unchanged = true
          return@withLock
        }
        previousText = localMsg.textBody
        previousEditedAtMs = localMsg.editedAtMs
        recipientFromLocal = localMsg.recipientUid
        wasLatestLocal = localMessageDao.getLatestMessageId(chatId, myUid) == messageId
        localMessageDao.upsert(localMsg.copy(textBody = trimmed, editedAtMs = editTsMs))
        didMutateLocal = true
      }

      if (unchanged) {
        return Result.success(Unit)
      }

      val chatDocRef = db.collection("chats").document(chatId)
      val chatSnap = chatDocRef.get().await()
      if (!chatSnap.exists()) {
        rollbackLocalEdit()
        return Result.failure(IllegalStateException("Chat is no longer available."))
      }
      val chatStatus = chatSnap.getString("status")
      val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
      val participants = (chatSnap.get("participantUids") as? List<*>)
        ?.filterIsInstance<String>()
        .orEmpty()
      val recipientUid = recipientFromLocal.ifBlank {
        participants.firstOrNull { it != myUid }.orEmpty()
      }
      val pubKeys = chatSnap.get("participantPublicKeys") as? Map<*, *>
      val partnerPublicKey = (pubKeys?.get(recipientUid) as? String).orEmpty()

      if (chatStatus != ChatRequestStatus.ACCEPTED.wire || blockedBy.isNotEmpty()) {
        rollbackLocalEdit()
        return Result.failure(IllegalStateException("Messaging is currently paused for this chat."))
      }
      if (recipientUid.isBlank() || partnerPublicKey.isBlank()) {
        rollbackLocalEdit()
        return Result.failure(IllegalStateException("Unable to encrypt edit for partner."))
      }

      val eventId = "edit_${UUID.randomUUID().toString().replace("-", "")}"
      path = "chats/$chatId/messages/$eventId"
      val eventJson = JSONObject().apply {
        put("eventType", EDIT_MESSAGE_EVENT)
        put("targetMessageId", messageId)
        put("text", trimmed)
        put("ts", editTsMs)
      }.toString()
      val encryptedEvent = cryptoService.encrypt(
        plaintext = eventJson,
        recipientPublicKeyBase64 = partnerPublicKey,
        myUid = myUid,
      )
      val expiresDate = Date(editTsMs + TimeUnit.DAYS.toMillis(MioConstants.MESSAGE_TTL_DAYS))
      val pair = listOf(myUid, recipientUid).sorted()
      val eventPayload = mapOf(
        "chatId" to chatId,
        "senderUid" to myUid,
        "recipientUid" to recipientUid,
        "participantUids" to pair,
        "type" to "text",
        "ciphertext" to encryptedEvent.ciphertext,
        "nonce" to encryptedEvent.nonce,
        "status" to MessageStatus.SENT.wire,
        "deletedFor" to emptyList<String>(),
        "deletedForEveryone" to false,
        "reactions" to emptyMap<String, String>(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
        "expiresAt" to Timestamp(expiresDate),
      )
      chatDocRef.collection("messages").document(eventId).set(eventPayload).await()

      if (wasLatestLocal && chatSnap.getString("lastMessageSenderUid") == myUid) {
        runCatching {
          val previewJson = JSONObject().apply {
            put("text", trimmed)
          }.toString()
          val previewEncrypted = cryptoService.encrypt(
            plaintext = previewJson,
            recipientPublicKeyBase64 = partnerPublicKey,
            myUid = myUid,
          )
          chatDocRef.update(
            mapOf(
              "lastMessageCiphertext" to previewEncrypted.ciphertext,
              "lastMessageNonce" to previewEncrypted.nonce,
              "lastMessageType" to "text",
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          ).await()
        }
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      rollbackLocalEdit()
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun deleteMessageForMe(chatId: String, messageId: String, myUid: String): Result<Unit> {
    val path = "chats/$chatId/messages/$messageId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }
      val existing = localMessageDao.getById(messageId, myUid)
      deleteAudioFileQuietly(existing?.audioFilePath)
      localMessageDao.deleteById(messageId, myUid)
      val msgRef = db.collection("chats").document(chatId)
        .collection("messages").document(messageId)
      val remoteSnap = msgRef.get().await()
      if (!remoteSnap.exists()) {
        return Result.success(Unit)
      }
      val participants = (remoteSnap.get("participantUids") as? List<*>)
        ?.filterIsInstance<String>()
        .orEmpty()
      val otherUid = participants.firstOrNull { it != myUid }
      val deletedFor = (remoteSnap.get("deletedFor") as? List<*>)
        ?.filterIsInstance<String>()
        .orEmpty()
      try {
        if (otherUid != null && otherUid in deletedFor) {
          msgRef.delete().await()
        } else if (myUid !in deletedFor) {
          msgRef.update(
            mapOf(
              "deletedFor" to FieldValue.arrayUnion(myUid),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).await()
        }
      } catch (e: FirebaseFirestoreException) {
        if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
          return Result.success(Unit)
        }
        if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
          val recheck = runCatching { msgRef.get().await() }.getOrNull()
          if (recheck != null && !recheck.exists()) {
            return Result.success(Unit)
          }
        }
        throw e
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  override suspend fun deleteMessageForEveryone(chatId: String, messageId: String, myUid: String): Result<Unit> {
    val path = "chats/$chatId/messages/$messageId"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }

      val existingLocal = localMessageDao.getById(messageId, myUid)
      if (existingLocal != null && existingLocal.senderUid != myUid) {
        return Result.failure(IllegalStateException("Only the sender can delete a message for everyone."))
      }

      val wasLatestLocal = localMessageDao.getLatestMessageId(chatId, myUid) == messageId
      deleteAudioFileQuietly(existingLocal?.audioFilePath)
      localMessageDao.markDeletedForEveryone(messageId, myUid)

      if (existingLocal?.status == MessageStatus.FAILED.wire) {
        return Result.success(Unit)
      }

      val chatDocRef = db.collection("chats").document(chatId)
      val msgRef = chatDocRef.collection("messages").document(messageId)
      val remoteSnap = msgRef.get().await()

      var updatedInPlace = false
      if (remoteSnap.exists()) {
        val remoteSender = remoteSnap.getString("senderUid").orEmpty()
        if (remoteSender.isNotBlank() && remoteSender != myUid) {
          return Result.failure(IllegalStateException("Only the sender can delete a message for everyone."))
        }
        if (remoteSnap.getBoolean("deletedForEveryone") == true) {
          updatedInPlace = true
        } else {
          try {
            msgRef.update(
              mapOf(
                "deletedForEveryone" to true,
                "ciphertext" to "",
                "nonce" to "",
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).await()
            updatedInPlace = true
          } catch (e: FirebaseFirestoreException) {
            if (e.code == FirebaseFirestoreException.Code.NOT_FOUND) {
              updatedInPlace = false
            } else if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
              val recheck = runCatching { msgRef.get().await() }.getOrNull()
              if (recheck != null && !recheck.exists()) {
                updatedInPlace = false
              } else {
                throw e
              }
            } else {
              throw e
            }
          }
        }
      }

      // Partner already saved & deleted the original relay doc: send an encrypted delete-event through the relay.
      val chatSnap = runCatching { chatDocRef.get().await() }.getOrNull()
      if (chatSnap != null && chatSnap.exists()) {
        val chatStatus = chatSnap.getString("status")
        val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
        val participants = (chatSnap.get("participantUids") as? List<*>)
          ?.filterIsInstance<String>()
          .orEmpty()
        val recipientUid = existingLocal?.recipientUid?.takeIf { it.isNotBlank() }
          ?: participants.firstOrNull { it != myUid }.orEmpty()
        val pubKeys = chatSnap.get("participantPublicKeys") as? Map<*, *>
        val partnerPublicKey = (pubKeys?.get(recipientUid) as? String).orEmpty()

        if (
          chatStatus == ChatRequestStatus.ACCEPTED.wire &&
          blockedBy.isEmpty() &&
          recipientUid.isNotBlank() &&
          partnerPublicKey.isNotBlank()
        ) {
          if (!updatedInPlace) {
            val eventId = "del_${UUID.randomUUID().toString().replace("-", "")}"
            val eventJson = JSONObject().apply {
              put("eventType", DELETE_FOR_EVERYONE_EVENT)
              put("targetMessageId", messageId)
            }.toString()
            val encryptedEvent = cryptoService.encrypt(
              plaintext = eventJson,
              recipientPublicKeyBase64 = partnerPublicKey,
              myUid = myUid,
            )
            val expiresDate = Date(System.currentTimeMillis() + TimeUnit.DAYS.toMillis(MioConstants.MESSAGE_TTL_DAYS))
            val pair = listOf(myUid, recipientUid).sorted()
            val eventPayload = mapOf(
              "chatId" to chatId,
              "senderUid" to myUid,
              "recipientUid" to recipientUid,
              "participantUids" to pair,
              "type" to "text",
              "ciphertext" to encryptedEvent.ciphertext,
              "nonce" to encryptedEvent.nonce,
              "status" to MessageStatus.SENT.wire,
              "deletedFor" to emptyList<String>(),
              "deletedForEveryone" to false,
              "reactions" to emptyMap<String, String>(),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
              "expiresAt" to Timestamp(expiresDate),
            )
            try {
              chatDocRef.collection("messages").document(eventId).set(eventPayload).await()
            } catch (e: FirebaseFirestoreException) {
              if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
              Log.w(TAG, "Delete-for-everyone relay skipped due to block/permission state")
            }
          }

          if (wasLatestLocal && chatSnap.getString("lastMessageSenderUid") == myUid) {
            runCatching {
              val previewJson = JSONObject().apply {
                put("text", MioCopy.DELETED_FOR_EVERYONE_LABEL)
              }.toString()
              val previewEncrypted = cryptoService.encrypt(
                plaintext = previewJson,
                recipientPublicKeyBase64 = partnerPublicKey,
                myUid = myUid,
              )
              chatDocRef.update(
                mapOf(
                  "lastMessageCiphertext" to previewEncrypted.ciphertext,
                  "lastMessageNonce" to previewEncrypted.nonce,
                  "lastMessageType" to "text",
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              ).await()
            }
          }
        }
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  override suspend fun clearChatMessages(chatId: String, myUid: String): Result<Unit> {
    val path = "chats/$chatId/messages"
    return try {
      val signedInUid = requireUserId()
      check(signedInUid == myUid) { "User mismatch" }

      // Strictly remove every message row for this conversation from Room internal storage
      // while synchronized with syncRemoteMessagesToLocal so in-flight syncs cannot resurrect rows.
      mutexForChat(chatId).withLock {
        val storedClearedAt = settingsStore?.getChatClearedAt(myUid, chatId) ?: 0L
        val currentMem = localClearedWatermarks[clearedKey(myUid, chatId)] ?: 0L
        localClearedWatermarks[clearedKey(myUid, chatId)] = maxOf(storedClearedAt, currentMem, 1L)
        localMessageDao.deleteChatMessages(chatId, myUid)
        filesDir?.let { base ->
          runCatching { File(base, "${MioConstants.VOICE_NOTES_DIR}/$chatId").deleteRecursively() }
        }
      }

      withTimeoutOrNull(REMOTE_CLEAR_TIMEOUT_MS) {
        // Best-effort sync server lastMessageAt watermark and clear unread counter without deleting the thread
        try {
          val chatSnap = db.collection("chats").document(chatId).get().await()
          val serverLastMsgMs = (
            chatSnap.getTimestamp("lastMessageAt")
              ?: chatSnap.getTimestamp("updatedAt")
              ?: chatSnap.getTimestamp("createdAt")
            )?.toDate()?.time ?: 0L
          if (serverLastMsgMs > 0L) {
            val key = clearedKey(myUid, chatId)
            localClearedWatermarks[key] = maxOf(localClearedWatermarks[key] ?: 0L, serverLastMsgMs)
            settingsStore?.advanceChatClearedAt(myUid, chatId, serverLastMsgMs)
          }
          val status = chatSnap.getString("status")
          val blockedBy = (chatSnap.get("blockedBy") as? List<*>).orEmpty()
          val unreadMap = chatSnap.get("unreadCounts") as? Map<*, *>
          val myUnread = (unreadMap?.get(myUid) as? Number)?.toLong() ?: 0L
          if (status == ChatRequestStatus.ACCEPTED.wire && blockedBy.isEmpty() && myUnread > 0L) {
            db.collection("chats").document(chatId)
              .update(
                mapOf(
                  "unreadCounts.$myUid" to 0L,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              ).await()
          }
        } catch (e: CancellationException) {
          throw e
        } catch (_: Exception) {
          // Non-fatal if blocked, pending, or offline; UI still masks cleared unread state
        }

        // Mark remote relay documents as deleted for this user (or remove them if the partner also deleted)
        var lastDoc: DocumentSnapshot? = null
        while (true) {
          var query = db.collection("chats").document(chatId)
            .collection("messages")
            .whereArrayContains("participantUids", myUid)
            .limit(MioConstants.MESSAGES_QUERY_LIMIT)
          if (lastDoc != null) {
            query = query.startAfter(lastDoc)
          }
          val snap = query.get().await()
          if (snap.isEmpty) break

          val batch = db.batch()
          val pendingOps = mutableListOf<Pair<DocumentSnapshot, Boolean>>() // doc to shouldDelete
          for (doc in snap.documents) {
            val deletedFor = (doc.get("deletedFor") as? List<*>)
              ?.filterIsInstance<String>()
              .orEmpty()
            val participants = (doc.get("participantUids") as? List<*>)
              ?.filterIsInstance<String>()
              .orEmpty()
            val otherUid = participants.firstOrNull { it != myUid }
            if (otherUid != null && otherUid in deletedFor) {
              batch.delete(doc.reference)
              pendingOps.add(doc to true)
            } else if (myUid !in deletedFor) {
              batch.update(
                doc.reference,
                mapOf(
                  "deletedFor" to FieldValue.arrayUnion(myUid),
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
              pendingOps.add(doc to false)
            }
          }
          if (pendingOps.isNotEmpty()) {
            try {
              batch.commit().await()
            } catch (e: FirebaseFirestoreException) {
              if (e.code != FirebaseFirestoreException.Code.NOT_FOUND &&
                e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED
              ) throw e
              // Partner concurrently deleted one of the relay docs; apply remaining updates individually
              for ((doc, shouldDelete) in pendingOps) {
                try {
                  if (shouldDelete) {
                    doc.reference.delete().await()
                  } else {
                    doc.reference.update(
                      mapOf(
                        "deletedFor" to FieldValue.arrayUnion(myUid),
                        "updatedAt" to FieldValue.serverTimestamp(),
                      ),
                    ).await()
                  }
                } catch (inner: FirebaseFirestoreException) {
                  if (inner.code == FirebaseFirestoreException.Code.NOT_FOUND) continue
                  if (inner.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    val stillExists = runCatching { doc.reference.get().await().exists() }.getOrDefault(false)
                    if (!stillExists) continue
                  }
                  throw inner
                }
              }
            }
          }
          if (snap.size() < MioConstants.MESSAGES_QUERY_LIMIT.toInt()) break
          lastDoc = snap.documents.last()
        }
      }

      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  override suspend fun blockUser(
    chatId: String,
    myUid: String,
    partnerUid: String,
    partnerUsername: String,
  ): Result<Unit> {
    val path = "chats/$chatId"
    return try {
      requireUserId()
      val batch = db.batch()
      val blockRef = db.collection("users").document(myUid).collection("blocks").document(partnerUid)
      batch.set(
        blockRef,
        mapOf(
          "blockedUid" to partnerUid,
          "blockedUsername" to partnerUsername,
          "createdAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.update(
        db.collection("chats").document(chatId),
        mapOf(
          "blockedBy" to FieldValue.arrayUnion(myUid),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  override suspend fun unblockUser(chatId: String, myUid: String, partnerUid: String): Result<Unit> {
    val path = "chats/$chatId"
    return try {
      requireUserId()
      val batch = db.batch()
      batch.delete(db.collection("users").document(myUid).collection("blocks").document(partnerUid))
      batch.update(
        db.collection("chats").document(chatId),
        mapOf(
          "blockedBy" to FieldValue.arrayRemove(myUid),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      )
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  override fun observeBlockedUsers(myUid: String): Flow<List<BlockRecord>> = flow {
    if (myUid.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$myUid/blocks"
    emitAll(
      db.collection("users").document(myUid).collection("blocks")
        .limit(MioConstants.CHATS_QUERY_LIMIT)
        .snapshots()
        .map { snapshot ->
          snapshot.toObjects(
            BlockRecord::class.java,
            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
          )
        }
        .catch { error ->
          val root = unwrapFirestoreError(error)
          if (root == null) throw error
          if (auth.currentUser?.uid == myUid) {
            handleFirestoreError(root, OperationType.LIST, path)
          }
          throw error
        }
    )
  }

  override suspend fun unblockUserRecord(myUid: String, blockedUid: String): Result<Unit> {
    val path = "users/$myUid/blocks/$blockedUid"
    return try {
      requireUserId()
      val batch = db.batch()
      val blockRef = db.collection("users").document(myUid).collection("blocks").document(blockedUid)
      batch.delete(blockRef)

      val chatsSnap = db.collection("chats")
        .whereArrayContains("participantUids", myUid)
        .limit(MioConstants.CHATS_QUERY_LIMIT)
        .get()
        .await()
      for (chatDoc in chatsSnap.documents) {
        val participants = (chatDoc.get("participantUids") as? List<*>)?.filterIsInstance<String>().orEmpty()
        if (blockedUid in participants) {
          batch.update(
            chatDoc.reference,
            mapOf(
              "blockedBy" to FieldValue.arrayRemove(myUid),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }
      }
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  override suspend fun submitReport(
    myUid: String,
    reportedUid: String,
    chatId: String,
    reason: ReportReason,
    excerpt: String?,
  ): Result<Unit> {
    val reportId = UUID.randomUUID().toString().replace("-", "")
    val path = "reports/$reportId"
    return try {
      requireUserId()
      val now = System.currentTimeMillis()
      if (now - lastReportAtMs < MioConstants.REPORT_COOLDOWN_MS) {
        return Result.failure(IllegalStateException("Your previous report was just sent. Please wait a moment before submitting another."))
      }
      val cleanExcerpt = excerpt?.trim()?.take(MioConstants.MAX_REPORT_EXCERPT_LENGTH)
      val payload = buildMap<String, Any> {
        put("reporterUid", myUid)
        put("reportedUid", reportedUid)
        put("chatId", chatId)
        put("reason", reason.wire)
        if (!cleanExcerpt.isNullOrBlank()) {
          put("excerpt", cleanExcerpt)
        }
        put("createdAt", FieldValue.serverTimestamp())
      }
      db.collection("reports").document(reportId).set(payload).await()
      lastReportAtMs = now
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  override suspend fun cleanupExpiredRelayDocs(myUid: String) {
    try {
      if (auth.currentUser?.uid != myUid) return
      val nowMs = System.currentTimeMillis()
      // Recover any stale SENDING rows interrupted by process death or offline kill
      localMessageDao.markStaleSendingFailed(
        ownerUid = myUid,
        sendingStatus = MessageStatus.SENDING.wire,
        failedStatus = MessageStatus.FAILED.wire,
        cutoffMs = nowMs - MioConstants.STALE_SENDING_MS,
      )

      // Client-side 7-day TTL cleanup (no billing TTL required) for expired relay docs
      val ttlMs = TimeUnit.DAYS.toMillis(MioConstants.MESSAGE_TTL_DAYS)
      val chatsSnap = db.collection("chats")
        .whereArrayContains("participantUids", myUid)
        .limit(MioConstants.CHATS_QUERY_LIMIT)
        .get()
        .await()
      for (chatDoc in chatsSnap.documents) {
        var lastDoc: DocumentSnapshot? = null
        while (true) {
          var query = chatDoc.reference.collection("messages")
            .whereArrayContains("participantUids", myUid)
            .limit(MioConstants.MESSAGES_QUERY_LIMIT)
          if (lastDoc != null) {
            query = query.startAfter(lastDoc)
          }
          val msgSnap = query.get().await()
          if (msgSnap.isEmpty) break

          val expiredRefs = mutableListOf<com.google.firebase.firestore.DocumentReference>()
          for (doc in msgSnap.documents) {
            val sender = doc.getString("senderUid")
            val recipient = doc.getString("recipientUid")
            val expiresAt = doc.getTimestamp("expiresAt")?.toDate()?.time ?: Long.MAX_VALUE
            if (expiresAt >= nowMs) continue

            val isSender = sender == myUid
            val createdAtMs = doc.getTimestamp("createdAt")?.toDate()?.time
            val deletedForList = (doc.get("deletedFor") as? List<*>).orEmpty()
            val isRecipientExpired = recipient == myUid && (
              doc.getBoolean("deletedForEveryone") == true ||
                myUid in deletedForList ||
                localMessageDao.getById(doc.id, myUid) != null ||
                (createdAtMs != null && (nowMs - createdAtMs) >= ttlMs)
              )
            if (isSender || isRecipientExpired) {
              expiredRefs.add(doc.reference)
            }
          }
          if (expiredRefs.isNotEmpty()) {
            for (chunk in expiredRefs.chunked(450)) {
              val batch = db.batch()
              chunk.forEach { batch.delete(it) }
              batch.commit().await()
            }
          }
          if (msgSnap.size() < MioConstants.MESSAGES_QUERY_LIMIT.toInt()) break
          lastDoc = msgSnap.documents.last()
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Relay cleanup skipped: ${e.javaClass.simpleName}")
    }
  }

  private suspend fun toChatPreview(doc: ChatThreadDoc, myUid: String): ChatThreadPreview? {
    val partnerUid = doc.participantUids.firstOrNull { it != myUid } ?: return null
    val partnerUsername = doc.participantUsernames[partnerUid] ?: "partner"
    val partnerDisplay = doc.participantDisplayNames[partnerUid] ?: partnerUsername
    val partnerPubKey = doc.participantPublicKeys[partnerUid] ?: ""
    val status = ChatRequestStatus.fromWire(doc.status)
    val unread = (doc.unreadCounts[myUid] ?: 0L).toInt()
    val partnerTyping = doc.typingBy[partnerUid] == true

    val lastMessagePreview = when {
      status == ChatRequestStatus.PENDING && doc.initiatorUid == myUid -> MioCopy.PENDING_OUTGOING_BANNER
      status == ChatRequestStatus.PENDING -> "@$partnerUsername ${MioCopy.PENDING_INCOMING_BANNER}"
      status == ChatRequestStatus.DECLINED -> "Invitation declined"
      doc.lastMessageCiphertext.isBlank() || doc.lastMessageNonce.isBlank() -> MioCopy.EMPTY_THREAD_PREVIEW
      else -> {
        try {
          val jsonStr = cryptoService.decrypt(
            doc.lastMessageCiphertext,
            doc.lastMessageNonce,
            partnerPubKey,
            myUid,
          )
          val text = parseDecryptedPayload(jsonStr).text
          when (doc.lastMessageType) {
            "mood" -> if (text.isNotBlank()) "Mood cat · $text" else "Sent a mood cat"
            "voice" -> text.ifBlank { MioCopy.VOICE_NOTE_LABEL }
            else -> text.ifBlank { "Encrypted message" }
          }
        } catch (_: Exception) {
          "Encrypted message"
        }
      }
    }

    val mipStatus = MipStatus.fromWire(doc.mipStatus)
    val mipNoteDecrypted = if (doc.mipCiphertext.isNotBlank() && doc.mipNonce.isNotBlank() && partnerPubKey.isNotBlank()) {
      try {
        cryptoService.decrypt(doc.mipCiphertext, doc.mipNonce, partnerPubKey, myUid)
      } catch (_: Exception) {
        ""
      }
    } else ""

    val partnerLastReadAtMs = doc.lastReadAtBy[partnerUid]?.toDate()?.time ?: 0L
    val partnerLastDeliveredMessageId = doc.lastDeliveredMessageIdBy[partnerUid].orEmpty()
    val partnerLastReadMessageId = doc.lastReadMessageIdBy[partnerUid].orEmpty()

    return ChatThreadPreview(
      chatId = doc.id,
      partnerUid = partnerUid,
      partnerUsername = partnerUsername,
      partnerDisplayName = partnerDisplay,
      partnerPublicKey = partnerPubKey,
      status = status,
      initiatorUid = doc.initiatorUid,
      blockedByMe = myUid in doc.blockedBy,
      blockedByPartner = partnerUid in doc.blockedBy,
      partnerTyping = partnerTyping,
      unreadCount = unread,
      lastMessagePreview = lastMessagePreview,
      lastMessageSenderUid = doc.lastMessageSenderUid,
      lastMessageStatus = doc.lastMessageStatus.takeIf { it.isNotBlank() }?.let { MessageStatus.fromWire(it) },
      lastMessageTimeMs = (doc.lastMessageAt ?: doc.updatedAt ?: doc.createdAt)?.toDate()?.time ?: 0L,
      partnerLastReadAtMs = partnerLastReadAtMs,
      partnerLastDeliveredMessageId = partnerLastDeliveredMessageId,
      partnerLastReadMessageId = partnerLastReadMessageId,
      mipStatus = mipStatus,
      mipSenderUid = doc.mipSenderUid,
      mipNoteDecrypted = mipNoteDecrypted,
      mipUpdatedTimeMs = doc.mipUpdatedAt?.toDate()?.time ?: 0L,
    )
  }

  private fun entityToDomain(entity: LocalMessageEntity): ChatMessage {
    val content = when (entity.type) {
      "mood" -> {
        val mood = CatMood.fromId(entity.moodId) ?: CatMood.HAPPY
        MessageContent.Mood(mood, entity.textBody)
      }
      "voice" -> {
        MessageContent.Voice(
          filePath = entity.audioFilePath.orEmpty(),
          durationMs = entity.audioDurationMs,
        )
      }
      else -> MessageContent.Text(entity.textBody)
    }
    val quote = if (!entity.replyToMessageId.isNullOrBlank()) {
      ReplyQuote(
        messageId = entity.replyToMessageId,
        senderName = entity.replyToSenderName ?: "",
        snippet = entity.replyToSnippet ?: "",
        storyId = entity.replyStoryId,
        storyImageUrl = entity.replyStoryImageUrl,
      )
    } else null

    val reactionsMap = parseReactionsJson(entity.reactionsJson)

    return ChatMessage(
      id = entity.id,
      chatId = entity.chatId,
      senderUid = entity.senderUid,
      recipientUid = entity.recipientUid,
      content = content,
      replyQuote = quote,
      status = MessageStatus.fromWire(entity.status),
      deletedForEveryone = entity.deletedForEveryone,
      reactions = reactionsMap,
      timestampMs = entity.timestampMs,
      editedAtMs = entity.editedAtMs,
    )
  }

  private suspend fun applyIncomingReaction(
    targetMessageId: String,
    myUid: String,
    reactorUid: String,
    emoji: String,
  ) {
    if (reactorUid.isBlank()) return
    val targetLocal = localMessageDao.getById(targetMessageId, myUid) ?: return
    if (targetLocal.deletedForEveryone) return
    val map = parseReactionsJson(targetLocal.reactionsJson)
    val cleanEmoji = emoji.trim().take(16)
    if (cleanEmoji.isEmpty()) {
      map.remove(reactorUid)
    } else {
      map[reactorUid] = cleanEmoji
    }
    localMessageDao.upsert(
      targetLocal.copy(reactionsJson = JSONObject(map as Map<*, *>).toString())
    )
  }

  private suspend fun applyIncomingEdit(
    targetMessageId: String,
    myUid: String,
    editorUid: String,
    newText: String,
    editedAtMs: Long,
  ) {
    if (editorUid.isBlank()) return
    val cleanText = newText.trim().take(MioConstants.MAX_MESSAGE_LENGTH)
    if (cleanText.isEmpty()) return
    val targetLocal = localMessageDao.getById(targetMessageId, myUid) ?: return
    if (targetLocal.senderUid != editorUid || targetLocal.type != "text" || targetLocal.deletedForEveryone) return
    if (editedAtMs > 0L && targetLocal.editedAtMs > editedAtMs) return
    localMessageDao.upsert(
      targetLocal.copy(
        textBody = cleanText,
        editedAtMs = editedAtMs.coerceAtLeast(1L),
      )
    )
  }

  private fun resolveVoiceNoteFile(chatId: String, messageId: String): File? {
    val base = filesDir ?: return null
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(messageId)) {
      return null
    }
    return File(File(base, "${MioConstants.VOICE_NOTES_DIR}/$chatId"), "$messageId.m4a")
  }

  private fun deleteAudioFileQuietly(path: String?) {
    if (path.isNullOrBlank()) return
    runCatching { File(path).delete() }
  }

  private fun formatVoicePreviewLabel(durationMs: Long): String {
    val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.US, "%s (%d:%02d)", MioCopy.VOICE_NOTE_LABEL, minutes, seconds)
  }

  private data class ParsedPayload(
    val text: String,
    val replyToId: String?,
    val replyToSender: String?,
    val replyToSnippet: String?,
    val replyStoryId: String? = null,
    val replyStoryImageUrl: String? = null,
    val audioBase64: String = "",
    val durationMs: Long = 0L,
    val eventType: String? = null,
    val targetMessageId: String? = null,
    val emoji: String = "",
    val eventTimestampMs: Long = 0L,
  )

  private fun parseDecryptedPayload(raw: String): ParsedPayload {
    return try {
      val obj = JSONObject(raw)
      ParsedPayload(
        text = obj.optString("text", ""),
        replyToId = obj.optString("replyToId").takeIf { it.isNotBlank() },
        replyToSender = obj.optString("replyToSender").takeIf { it.isNotBlank() },
        replyToSnippet = obj.optString("replyToSnippet").takeIf { it.isNotBlank() },
        replyStoryId = obj.optString("replyStoryId").takeIf { it.isNotBlank() },
        replyStoryImageUrl = obj.optString("replyStoryImageUrl").takeIf { it.isNotBlank() },
        audioBase64 = obj.optString("audioBase64", ""),
        durationMs = obj.optLong("durationMs", 0L).coerceAtLeast(0L),
        eventType = obj.optString("eventType").takeIf { it.isNotBlank() },
        targetMessageId = obj.optString("targetMessageId").takeIf { it.isNotBlank() },
        emoji = obj.optString("emoji", ""),
        eventTimestampMs = obj.optLong("ts", 0L).coerceAtLeast(0L),
      )
    } catch (_: Exception) {
      ParsedPayload(raw, null, null, null)
    }
  }

  internal companion object {
    const val TAG = "ChatRepo"
    const val UNDECRYPTED_PLACEHOLDER = "[Encrypted on another device]"
    const val DELETE_FOR_EVERYONE_EVENT = "delete_for_everyone"
    const val REACTION_TOGGLE_EVENT = "reaction_toggle"
    const val EDIT_MESSAGE_EVENT = "edit_message"
    const val REMOTE_CLEAR_TIMEOUT_MS = 8_000L

    private val chatMutexes = ConcurrentHashMap<String, Mutex>()
    private val localClearedWatermarks = ConcurrentHashMap<String, Long>()

    private fun mutexForChat(chatId: String): Mutex =
      chatMutexes.computeIfAbsent(chatId) { Mutex() }

    private fun clearedKey(uid: String, chatId: String): String = "$uid|$chatId"

    internal fun parseReactionsJson(raw: String?): MutableMap<String, String> {
      val reactionsMap = mutableMapOf<String, String>()
      if (raw.isNullOrBlank()) return reactionsMap
      try {
        val json = JSONObject(raw)
        val keys = json.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val v = json.optString(k)
          if (k.isNotBlank() && v.isNotBlank()) {
            reactionsMap[k] = v
          }
        }
      } catch (_: Exception) {
      }
      return reactionsMap
    }

    internal fun mergeReactionsJson(
      existingJson: String?,
      remoteReactions: Map<String, String>,
      myUid: String,
    ): String {
      val merged = parseReactionsJson(existingJson)
      if (existingJson == null) {
        for ((uid, emoji) in remoteReactions) {
          if (uid.isNotBlank() && emoji.isNotBlank()) {
            merged[uid] = emoji
          }
        }
      } else {
        for ((uid, emoji) in remoteReactions) {
          if (uid.isNotBlank() && uid != myUid && emoji.isNotBlank()) {
            merged[uid] = emoji
          }
        }
      }
      return JSONObject(merged as Map<*, *>).toString()
    }
  }
}
