package com.example.data.remote

import android.util.Log
import com.example.BuildConfig
import com.example.core.config.FirebaseAppGuard
import com.example.core.config.MioConstants
import com.example.data.model.PresenceStatus
import com.google.firebase.Firebase
import com.google.firebase.app
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ValueEventListener
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

interface PresenceService {
  fun bindPresence(myUid: String, enabled: Boolean)
  fun bindPresence(myUid: String, activeNowEnabled: Boolean, lastActiveEnabled: Boolean) {
    bindPresence(myUid, activeNowEnabled)
  }
  suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean = false)
  fun observeUserStatus(uid: String): Flow<PresenceStatus?>
  fun observeTyping(chatId: String, partnerUid: String): Flow<Boolean>
  suspend fun setTyping(chatId: String, myUid: String, typing: Boolean)
}

internal data class FirestorePresenceSnapshot(
  val state: String,
  val lastActiveMs: Long,
  val updatedAtMs: Long,
)

internal fun resolveMergedPresence(
  rtdbStatus: PresenceStatus?,
  fsSnapshot: FirestorePresenceSnapshot?,
  nowMs: Long,
  staleOnlineMs: Long = MioConstants.PRESENCE_ONLINE_STALE_MS,
): PresenceStatus? {
  val fsHasValidState = fsSnapshot != null &&
    (fsSnapshot.state == PRESENCE_STATE_ONLINE || fsSnapshot.state == PRESENCE_STATE_OFFLINE)
  val fsEffectiveOnline = fsSnapshot != null &&
    fsSnapshot.state == PRESENCE_STATE_ONLINE &&
    (fsSnapshot.updatedAtMs <= 0L || (nowMs - fsSnapshot.updatedAtMs) <= staleOnlineMs)
  val fsLastActiveMs = if (fsHasValidState && fsSnapshot != null) fsSnapshot.lastActiveMs else 0L

  if (rtdbStatus == null && !fsHasValidState) return null
  if (rtdbStatus == null) {
    return PresenceStatus(
      state = if (fsEffectiveOnline) PRESENCE_STATE_ONLINE else PRESENCE_STATE_OFFLINE,
      lastActiveMs = fsLastActiveMs,
    )
  }
  if (!fsHasValidState || fsSnapshot == null) return rtdbStatus

  val bestLastActiveMs = maxOf(rtdbStatus.lastActiveMs, fsLastActiveMs)
  val rtdbNewerOffline = !rtdbStatus.isOnline &&
    rtdbStatus.lastActiveMs > 0L &&
    fsSnapshot.updatedAtMs > 0L &&
    rtdbStatus.lastActiveMs > fsSnapshot.updatedAtMs + RTDB_OFFLINE_OVERRIDE_SKEW_MS
  val isOnline = !rtdbNewerOffline && (rtdbStatus.isOnline || fsEffectiveOnline)

  return PresenceStatus(
    state = if (isOnline) PRESENCE_STATE_ONLINE else PRESENCE_STATE_OFFLINE,
    lastActiveMs = bestLastActiveMs,
  )
}

internal fun computeEffectiveServerNowMs(
  clientNowMs: Long,
  serverClockOffsetMs: Long?,
  fsSnapshot: FirestorePresenceSnapshot?,
  lastLiveHeartbeatClientMs: Long,
  staleOnlineMs: Long = MioConstants.PRESENCE_ONLINE_STALE_MS,
): Long {
  if (serverClockOffsetMs != null) {
    return clientNowMs + serverClockOffsetMs
  }
  if (
    fsSnapshot != null &&
    fsSnapshot.state == PRESENCE_STATE_ONLINE &&
    fsSnapshot.updatedAtMs > 0L &&
    lastLiveHeartbeatClientMs > 0L
  ) {
    val elapsedSinceHeartbeat = (clientNowMs - lastLiveHeartbeatClientMs).coerceAtLeast(0L)
    if (elapsedSinceHeartbeat <= staleOnlineMs) {
      return fsSnapshot.updatedAtMs + elapsedSinceHeartbeat
    }
  }
  return clientNowMs
}

private const val PRESENCE_STATE_ONLINE = "online"
private const val PRESENCE_STATE_OFFLINE = "offline"
private const val RTDB_OFFLINE_OVERRIDE_SKEW_MS = 2_000L

class RtdbPresenceRepository(
  private val databaseProvider: (() -> FirebaseDatabase?)? = null,
  private val firestoreProvider: (() -> FirebaseFirestore?)? = null,
  private val clockMs: () -> Long = { System.currentTimeMillis() },
) : PresenceService {

  private val presenceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
  private val serverClockOffsetFlow = MutableStateFlow<Long?>(null)
  private var connectedRef: DatabaseReference? = null
  private var connectedListener: ValueEventListener? = null
  private var heartbeatJob: Job? = null
  @Volatile private var boundUid: String? = null
  @Volatile private var activeNowEnabled: Boolean = false
  @Volatile private var lastActiveEnabled: Boolean = false
  @Volatile private var presenceOpSeq: Long = 0L

  private val database: FirebaseDatabase? by lazy {
    databaseProvider?.invoke() ?: resolveDefaultDatabase()
  }

  private val firestore: FirebaseFirestore? by lazy {
    firestoreProvider?.invoke() ?: resolveDefaultFirestore()
  }

  private fun resolveDefaultDatabase(): FirebaseDatabase? {
    return runCatching {
      val app = Firebase.app
      val buildConfigDbUrl = runCatching {
        BuildConfig::class.java.getField("FIREBASE_DATABASE_URL").get(null) as? String
      }.getOrNull()?.takeIf { it.isNotBlank() }
      val explicitUrl = app.options.databaseUrl?.takeIf { it.isNotBlank() }
        ?: buildConfigDbUrl
        ?: MioConstants.DEFAULT_RTDB_URL
      FirebaseDatabase.getInstance(explicitUrl)
    }.onFailure { err ->
      Log.w(TAG, "RTDB unavailable: ${err.javaClass.simpleName}")
    }.getOrNull()
  }

  private fun resolveDefaultFirestore(): FirebaseFirestore? {
    return runCatching {
      FirebaseAppGuard.safeFirestoreOrNull(Firebase.app.applicationContext)
    }.onFailure { err ->
      Log.w(TAG, "Firestore unavailable: ${err.javaClass.simpleName}")
    }.getOrNull()
  }

  override fun bindPresence(myUid: String, enabled: Boolean) {
    bindPresence(myUid = myUid, activeNowEnabled = enabled, lastActiveEnabled = enabled)
  }

  override fun bindPresence(myUid: String, activeNowEnabled: Boolean, lastActiveEnabled: Boolean) {
    if (!MioConstants.SAFE_ID_REGEX.matches(myUid)) return
    if (
      (activeNowEnabled || lastActiveEnabled) &&
      boundUid == myUid &&
      this.activeNowEnabled == activeNowEnabled &&
      this.lastActiveEnabled == lastActiveEnabled &&
      heartbeatJob?.isActive == true
    ) {
      return
    }

    val opId = ++presenceOpSeq
    heartbeatJob?.cancel()
    heartbeatJob = null
    detachConnectedListener()
    boundUid = myUid
    this.activeNowEnabled = activeNowEnabled
    this.lastActiveEnabled = lastActiveEnabled

    val rtdb = database
    val fs = firestore

    if (!activeNowEnabled && !lastActiveEnabled) {
      rtdb?.let { db ->
        val statusRef = db.getReference(PATH_STATUS).child(myUid)
        runCatching {
          statusRef.onDisconnect().cancel()
          statusRef.removeValue()
        }
      }
      if (fs != null) {
        presenceScope.launch {
          if (presenceOpSeq != opId) return@launch
          runCatching {
            fs.collection(COLLECTION_PRESENCE).document(myUid).delete().await()
          }.onFailure { err ->
            Log.w(TAG, "Firestore presence delete skipped: ${err.javaClass.simpleName}")
          }
        }
      }
      return
    }

    // 1. Firestore /presence/{uid} immediate write + periodic foreground heartbeat (Spark-plan compatible)
    if (fs != null) {
      val docRef = fs.collection(COLLECTION_PRESENCE).document(myUid)
      heartbeatJob = presenceScope.launch {
        while (isActive && presenceOpSeq == opId && boundUid == myUid) {
          val publishActive = this@RtdbPresenceRepository.activeNowEnabled
          val publishLastActive = this@RtdbPresenceRepository.lastActiveEnabled
          if (!publishActive && !publishLastActive) break

          val fsPayload = buildMap<String, Any> {
            put(FIELD_UID, myUid)
            put(FIELD_STATE, if (publishActive) PRESENCE_STATE_ONLINE else PRESENCE_STATE_OFFLINE)
            if (publishLastActive) {
              put(FIELD_LAST_ACTIVE_AT, FieldValue.serverTimestamp())
            }
            put(FIELD_UPDATED_AT, FieldValue.serverTimestamp())
          }
          val writeResult = runCatching {
            docRef.set(fsPayload).await()
          }.onFailure { err ->
            Log.w(TAG, "Firestore presence heartbeat skipped: ${err.javaClass.simpleName}")
          }
          if (writeResult.isSuccess && serverClockOffsetFlow.value == null) {
            runCatching {
              val beforeMs = clockMs()
              val serverSnap = docRef.get(Source.SERVER).await()
              val afterMs = clockMs()
              val serverTsMs = serverSnap.getTimestamp(FIELD_UPDATED_AT)?.toDate()?.time
              if (serverTsMs != null && serverTsMs > 0L) {
                val midClientMs = (beforeMs + afterMs) / 2L
                serverClockOffsetFlow.value = serverTsMs - midClientMs
              }
            }
          }
          delay(MioConstants.PRESENCE_HEARTBEAT_INTERVAL_MS)
        }
      }
    }

    // 2. RTDB /status/{uid} connection listener for instant disconnect detection when permitted
    if (rtdb != null) {
      val statusRef = rtdb.getReference(PATH_STATUS).child(myUid)
      val infoRef = rtdb.getReference(PATH_INFO_CONNECTED)
      val listener = object : ValueEventListener {
        override fun onDataChange(snapshot: DataSnapshot) {
          val connected = snapshot.getValue(Boolean::class.java) == true
          val stillActive = this@RtdbPresenceRepository.activeNowEnabled ||
            this@RtdbPresenceRepository.lastActiveEnabled
          if (!connected || !stillActive || boundUid != myUid || presenceOpSeq != opId) return

          val offlinePayload = mapOf(
            FIELD_STATE to PRESENCE_STATE_OFFLINE,
            FIELD_LAST_ACTIVE to ServerValue.TIMESTAMP,
          )
          val onlinePayload = buildMap<String, Any> {
            put(
              FIELD_STATE,
              if (this@RtdbPresenceRepository.activeNowEnabled) PRESENCE_STATE_ONLINE else PRESENCE_STATE_OFFLINE,
            )
            if (this@RtdbPresenceRepository.lastActiveEnabled) {
              put(FIELD_LAST_ACTIVE, ServerValue.TIMESTAMP)
            }
          }

          val onDisconnectTask = if (this@RtdbPresenceRepository.lastActiveEnabled) {
            statusRef.onDisconnect().setValue(offlinePayload)
          } else {
            statusRef.onDisconnect().removeValue()
          }
          onDisconnectTask.addOnCompleteListener {
            val currentActive = this@RtdbPresenceRepository.activeNowEnabled ||
              this@RtdbPresenceRepository.lastActiveEnabled
            if (currentActive && boundUid == myUid && presenceOpSeq == opId) {
              statusRef.setValue(onlinePayload)
            }
          }
        }

        override fun onCancelled(error: DatabaseError) {
          Log.w(TAG, "Presence connection listener cancelled: ${error.code}")
        }
      }

      connectedRef = infoRef
      connectedListener = listener
      runCatching {
        infoRef.addValueEventListener(listener)
      }.onFailure { err ->
        Log.w(TAG, "Presence RTDB bind failed: ${err.javaClass.simpleName}")
      }
    }
  }

  override suspend fun goOfflineAndClear(myUid: String, removeNode: Boolean) {
    val opId = ++presenceOpSeq
    heartbeatJob?.cancel()
    heartbeatJob = null
    detachConnectedListener()
    activeNowEnabled = false
    lastActiveEnabled = false
    if (boundUid == myUid) {
      boundUid = null
    }
    if (!MioConstants.SAFE_ID_REGEX.matches(myUid)) return

    val fs = firestore
    val rtdb = database

    try {
      coroutineScope {
        val fsJob = async {
          if (fs == null || presenceOpSeq != opId) return@async
          val docRef = fs.collection(COLLECTION_PRESENCE).document(myUid)
          runCatching {
            if (removeNode) {
              docRef.delete().await()
            } else {
              docRef.set(
                mapOf(
                  FIELD_UID to myUid,
                  FIELD_STATE to PRESENCE_STATE_OFFLINE,
                  FIELD_LAST_ACTIVE_AT to FieldValue.serverTimestamp(),
                  FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
              ).await()
            }
          }.onFailure { err ->
            Log.w(TAG, "Firestore presence offline update skipped: ${err.javaClass.simpleName}")
          }
        }

        val rtdbJob = async {
          if (rtdb == null || presenceOpSeq != opId) return@async
          val statusRef = rtdb.getReference(PATH_STATUS).child(myUid)
          runCatching { statusRef.onDisconnect().cancel().await() }
          if (presenceOpSeq != opId) return@async
          runCatching {
            if (removeNode) {
              statusRef.removeValue().await()
            } else {
              statusRef.setValue(
                mapOf(
                  FIELD_STATE to PRESENCE_STATE_OFFLINE,
                  FIELD_LAST_ACTIVE to ServerValue.TIMESTAMP,
                ),
              ).await()
            }
          }.onFailure { err ->
            Log.w(TAG, "RTDB presence offline update skipped: ${err.javaClass.simpleName}")
          }
        }

        fsJob.await()
        rtdbJob.await()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w(TAG, "Presence offline clear skipped: ${e.javaClass.simpleName}")
    }
  }

  override fun observeUserStatus(uid: String): Flow<PresenceStatus?> {
    if (!MioConstants.SAFE_ID_REGEX.matches(uid)) return flowOf(null)
    val rtdb = database
    val fs = firestore
    if (rtdb == null && fs == null) return flowOf(null)

    return callbackFlow {
      val stateLock = Any()
      var latestRtdb: PresenceStatus? = null
      var latestFs: FirestorePresenceSnapshot? = null
      var lastLiveHeartbeatClientMs: Long = 0L
      var staleExpiryJob: Job? = null

      var currentRtdbListener: ValueEventListener? = null
      var rtdbRetryJob: Job? = null
      var rtdbRetryAttempt = 0

      var currentFsListener: ListenerRegistration? = null
      var fsRetryJob: Job? = null
      var fsRetryAttempt = 0

      fun emitMerged() {
        val (merged, nextStaleDelayMs) = synchronized(stateLock) {
          val clientNow = clockMs()
          val fsSnap = latestFs
          val effectiveNow = computeEffectiveServerNowMs(
            clientNowMs = clientNow,
            serverClockOffsetMs = serverClockOffsetFlow.value,
            fsSnapshot = fsSnap,
            lastLiveHeartbeatClientMs = lastLiveHeartbeatClientMs,
            staleOnlineMs = MioConstants.PRESENCE_ONLINE_STALE_MS,
          )
          val resolved = resolveMergedPresence(
            rtdbStatus = latestRtdb,
            fsSnapshot = fsSnap,
            nowMs = effectiveNow,
            staleOnlineMs = MioConstants.PRESENCE_ONLINE_STALE_MS,
          )
          val delayMs = if (
            resolved?.isOnline == true &&
            fsSnap != null &&
            fsSnap.state == PRESENCE_STATE_ONLINE &&
            fsSnap.updatedAtMs > 0L
          ) {
            (fsSnap.updatedAtMs + MioConstants.PRESENCE_ONLINE_STALE_MS) - effectiveNow
          } else {
            -1L
          }
          resolved to delayMs
        }
        trySend(merged)
        staleExpiryJob?.cancel()
        staleExpiryJob = if (nextStaleDelayMs >= 0L) {
          launch {
            delay(nextStaleDelayMs.coerceAtLeast(1_000L))
            emitMerged()
          }
        } else {
          null
        }
      }

      val clockSyncJob = launch {
        serverClockOffsetFlow.collect {
          emitMerged()
        }
      }

      val statusRef = rtdb?.getReference(PATH_STATUS)?.child(uid)
      fun attachRtdbListener() {
        if (statusRef == null) return
        val listener = object : ValueEventListener {
          override fun onDataChange(snapshot: DataSnapshot) {
            rtdbRetryAttempt = 0
            val next = if (!snapshot.exists()) {
              null
            } else {
              val state = snapshot.child(FIELD_STATE).getValue(String::class.java)
              val lastActive = (snapshot.child(FIELD_LAST_ACTIVE).value as? Number)?.toLong() ?: 0L
              if (state == PRESENCE_STATE_ONLINE || state == PRESENCE_STATE_OFFLINE) {
                PresenceStatus(state = state, lastActiveMs = lastActive)
              } else {
                null
              }
            }
            synchronized(stateLock) { latestRtdb = next }
            emitMerged()
          }

          override fun onCancelled(error: DatabaseError) {
            Log.w(TAG, "RTDB observeUserStatus cancelled for $uid: ${error.code}")
            synchronized(stateLock) { latestRtdb = null }
            emitMerged()
            if (currentRtdbListener == this) {
              currentRtdbListener = null
            }
            if (error.code == DatabaseError.PERMISSION_DENIED && rtdbRetryAttempt < MAX_RTDB_RETRIES) {
              val backoffMs = LISTENER_RETRY_BASE_MS * (rtdbRetryAttempt + 1)
              rtdbRetryAttempt++
              rtdbRetryJob?.cancel()
              rtdbRetryJob = launch {
                delay(backoffMs)
                attachRtdbListener()
              }
            }
          }
        }
        currentRtdbListener = listener
        runCatching { statusRef.addValueEventListener(listener) }
          .onFailure {
            synchronized(stateLock) { latestRtdb = null }
            emitMerged()
          }
      }

      val fsDocRef = fs?.collection(COLLECTION_PRESENCE)?.document(uid)
      fun attachFsListener() {
        if (fsDocRef == null) return
        currentFsListener?.remove()
        currentFsListener = fsDocRef.addSnapshotListener { snapshot, error ->
          if (error != null) {
            Log.w(TAG, "Firestore observeUserStatus error for $uid: ${error.code}")
            synchronized(stateLock) { latestFs = null }
            emitMerged()
            if (error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED && fsRetryAttempt < MAX_FS_RETRIES) {
              val backoffMs = LISTENER_RETRY_BASE_MS * (fsRetryAttempt + 1)
              fsRetryAttempt++
              fsRetryJob?.cancel()
              fsRetryJob = launch {
                delay(backoffMs)
                attachFsListener()
              }
            }
            return@addSnapshotListener
          }
          fsRetryAttempt = 0
          val next = if (snapshot != null && snapshot.exists()) {
            val state = snapshot.getString(FIELD_STATE).orEmpty()
            val lastActiveMs = snapshot
              .getTimestamp(FIELD_LAST_ACTIVE_AT, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.toDate()
              ?.time
              ?: 0L
            val updatedAtMs = snapshot
              .getTimestamp(FIELD_UPDATED_AT, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.toDate()
              ?.time
              ?: 0L
            if (state == PRESENCE_STATE_ONLINE || state == PRESENCE_STATE_OFFLINE) {
              FirestorePresenceSnapshot(
                state = state,
                lastActiveMs = lastActiveMs,
                updatedAtMs = updatedAtMs,
              )
            } else {
              null
            }
          } else {
            null
          }
          synchronized(stateLock) {
            val prevFs = latestFs
            latestFs = next
            if (
              next != null &&
              next.state == PRESENCE_STATE_ONLINE &&
              next.updatedAtMs > 0L &&
              snapshot != null &&
              !snapshot.metadata.isFromCache &&
              prevFs != null &&
              prevFs.updatedAtMs > 0L &&
              next.updatedAtMs != prevFs.updatedAtMs
            ) {
              lastLiveHeartbeatClientMs = clockMs()
            } else if (next == null || next.state != PRESENCE_STATE_ONLINE) {
              lastLiveHeartbeatClientMs = 0L
            }
          }
          emitMerged()
        }
      }

      attachFsListener()
      attachRtdbListener()

      awaitClose {
        clockSyncJob.cancel()
        staleExpiryJob?.cancel()
        rtdbRetryJob?.cancel()
        fsRetryJob?.cancel()
        currentFsListener?.remove()
        currentFsListener = null
        if (statusRef != null) {
          currentRtdbListener?.let { listener ->
            runCatching { statusRef.removeEventListener(listener) }
          }
        }
      }
    }
  }

  override fun observeTyping(chatId: String, partnerUid: String): Flow<Boolean> {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(partnerUid)) {
      return flowOf(false)
    }
    val db = database ?: return flowOf(false)

    return callbackFlow {
      val typingRef = db.getReference(PATH_TYPING).child(chatId).child(partnerUid)
      var currentListener: ValueEventListener? = null
      var staleResetJob: Job? = null
      var retryJob: Job? = null
      var retryAttempt = 0

      fun attachListener() {
        val listener = object : ValueEventListener {
          override fun onDataChange(snapshot: DataSnapshot) {
            retryAttempt = 0
            val isTyping = snapshot.getValue(Boolean::class.java) == true
            staleResetJob?.cancel()
            trySend(isTyping)
            if (isTyping) {
              staleResetJob = launch {
                delay(MioConstants.TYPING_STALE_TIMEOUT_MS)
                trySend(false)
              }
            }
          }

          override fun onCancelled(error: DatabaseError) {
            Log.w(TAG, "observeTyping cancelled for $chatId: ${error.code}")
            staleResetJob?.cancel()
            trySend(false)
            if (currentListener == this) {
              currentListener = null
            }
            if (error.code == DatabaseError.PERMISSION_DENIED && retryAttempt < MAX_LISTENER_RETRIES) {
              val backoffMs = LISTENER_RETRY_BASE_MS * (retryAttempt + 1)
              retryAttempt++
              retryJob?.cancel()
              retryJob = launch {
                delay(backoffMs)
                attachListener()
              }
            }
          }
        }
        currentListener = listener
        runCatching { typingRef.addValueEventListener(listener) }
          .onFailure { trySend(false) }
      }

      attachListener()

      awaitClose {
        retryJob?.cancel()
        staleResetJob?.cancel()
        currentListener?.let { listener ->
          runCatching { typingRef.removeEventListener(listener) }
        }
      }
    }
  }

  override suspend fun setTyping(chatId: String, myUid: String, typing: Boolean) {
    if (!MioConstants.SAFE_ID_REGEX.matches(chatId) || !MioConstants.SAFE_ID_REGEX.matches(myUid)) {
      return
    }
    val db = database ?: return
    val typingRef = db.getReference(PATH_TYPING).child(chatId).child(myUid)
    try {
      if (typing) {
        runCatching { typingRef.onDisconnect().setValue(false).await() }
        typingRef.setValue(true).await()
      } else {
        runCatching { typingRef.onDisconnect().cancel().await() }
        typingRef.setValue(false).await()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Typing indicator updates are best-effort
    }
  }

  private fun detachConnectedListener() {
    val listener = connectedListener
    val ref = connectedRef
    if (listener != null && ref != null) {
      runCatching { ref.removeEventListener(listener) }
    }
    connectedListener = null
    connectedRef = null
  }

  private companion object {
    const val TAG = "RtdbPresence"
    const val COLLECTION_PRESENCE = "presence"
    const val PATH_STATUS = "status"
    const val PATH_TYPING = "typing"
    const val PATH_INFO_CONNECTED = ".info/connected"
    const val FIELD_UID = "uid"
    const val FIELD_STATE = "state"
    const val FIELD_LAST_ACTIVE = "lastActive"
    const val FIELD_LAST_ACTIVE_AT = "lastActiveAt"
    const val FIELD_UPDATED_AT = "updatedAt"
    const val MAX_LISTENER_RETRIES = 4
    const val MAX_RTDB_RETRIES = 2
    const val MAX_FS_RETRIES = 4
    const val LISTENER_RETRY_BASE_MS = 1_500L
  }
}
