package com.example.core.config

object MioConstants {
  val USERNAME_REGEX = Regex("^[a-z0-9_]{3,20}$")
  val SAFE_ID_REGEX = Regex("^[a-zA-Z0-9_\\-]{1,128}$")
  val RESERVED_USERNAMES = setOf(
    "admin",
    "administrator",
    "support",
    "mio",
    "official",
    "system",
    "moderator",
    "mod",
    "staff",
    "security",
    "help",
    "root",
  )

  const val MIN_USERNAME_LENGTH = 3
  const val MAX_USERNAME_LENGTH = 20
  const val MAX_DISPLAY_NAME_LENGTH = 40
  const val MAX_PROFILE_CATEGORY_LENGTH = 60
  const val MAX_MESSAGE_LENGTH = 2000
  const val MESSAGE_COUNTER_THRESHOLD = 1600
  const val MAX_MIP_NOTE_LENGTH = 280
  const val MAX_MOMENT_CAPTION_LENGTH = 140

  val PROFILE_CATEGORIES = listOf(
    "Artist",
    "Musician/band",
    "Blogger",
    "Clothing (Brand)",
    "Community",
    "Digital creator",
    "Education",
    "Entrepreneur",
    "Health/beauty",
    "Editor",
    "Writer",
    "Personal blog",
    "Product/service",
    "Gamer",
    "Restaurant",
    "Beauty, cosmetic & personal care",
    "Grocery Store",
    "Photographer",
    "Shopping & retail",
    "Reel creator",
    "Software Developer",
    "Video Game Programmer",
    "Content Creator",
    "UI/UX Designer",
    "Podcaster",
    "Film & Video",
    "Illustrator",
    "Fitness Trainer",
    "Chef",
    "Coach",
    "Architect",
  )
  const val MOMENT_IMAGE_MAX_DIM = 1440
  const val AVATAR_IMAGE_MAX_DIM = 1440
  const val IMAGE_COMPRESS_MAX_EDGE_PX = 1440
  const val IMAGE_WEBP_QUALITY = 82
  const val IMAGE_UPLOAD_CACHE_DIR = "mio_image_upload_cache"
  const val MAX_REPORT_EXCERPT_LENGTH = 500
  const val MESSAGE_TTL_DAYS = 7L
  const val MIP_COOLDOWN_HOURS = 24L

  // Rate limits & Free-tier Firestore quota guards
  const val TYPING_THROTTLE_MS = 3_000L
  const val TYPING_IDLE_TIMEOUT_MS = 5_000L
  const val TYPING_STALE_TIMEOUT_MS = 6_000L
  const val PRESENCE_HEARTBEAT_INTERVAL_MS = 45_000L
  const val PRESENCE_ONLINE_STALE_MS = 150_000L
  const val CONNECT_COOLDOWN_MS = 2_000L
  const val REPORT_COOLDOWN_MS = 30_000L
  const val SEND_DEBOUNCE_MS = 350L
  const val STALE_SENDING_MS = 15_000L
  const val CHATS_QUERY_LIMIT = 50L
  const val MESSAGES_QUERY_LIMIT = 100L

  const val SWIPE_REPLY_THRESHOLD_DP = 64f
  const val MESSAGE_LONG_PRESS_MS = 700L
  const val MESSAGE_TIME_GROUP_GAP_MS = 15L * 60L * 1000L
  const val MESSAGE_EDIT_WINDOW_MS = 15L * 60L * 1000L
  const val MUTE_8_HOURS_MS = 8L * 60L * 60L * 1000L
  const val MUTE_1_WEEK_MS = 7L * 24L * 60L * 60L * 1000L
  const val MUTE_FOREVER_MS = Long.MAX_VALUE
  const val REMINDER_1_HOUR_MS = 60L * 60L * 1000L
  const val REMINDER_3_HOURS_MS = 3L * 60L * 60L * 1000L
  const val REMINDER_TOMORROW_MS = 24L * 60L * 60L * 1000L
  const val MAX_UNREAD_BADGE_COUNT = 99
  val QUICK_REACTIONS = listOf("❤️", "🥰", "😂", "🥺", "🔥", "🤍", "😿")
  val DEFAULT_REACTION_PILL_EMOJIS = listOf("❤️", "😂", "😮", "😢", "🙏", "👍")

  const val INTRO_VIDEO_ASPECT_RATIO = 16f / 9f
  const val INTRO_FADE_OUT_MS = 220
  const val INTRO_SAFETY_TIMEOUT_MS = 3_200L

  const val DEFAULT_RTDB_URL =
    "https://gen-lang-client-0609526912-default-rtdb.asia-southeast1.firebasedatabase.app"

  val GOOGLE_STUN_URLS = listOf(
    "stun:stun.l.google.com:19302",
    "stun:stun1.l.google.com:19302",
  )
  val EXTRA_STUN_URLS = listOf(
    "stun:stun2.l.google.com:19302",
    "stun:stun3.l.google.com:19302",
    "stun:stun4.l.google.com:19302",
  )
  const val DEFAULT_BACKEND_TURN_URL =
    "https://asia-southeast1-gen-lang-client-0609526912.cloudfunctions.net/getTurnCredentials"
  const val TURN_FETCH_TIMEOUT_MS = 5_000L
  const val CALL_RING_TIMEOUT_MS = 45_000L
  const val CALL_CONNECT_TIMEOUT_MS = 25_000L
  const val CALL_STALE_INVITE_MS = 90_000L
  const val CALL_DISCONNECT_GRACE_MS = 180_000L
  const val CALL_STATS_POLL_MS = 3_000L
  const val CALL_MEDIA_STALL_POLLS = 40
  const val CALL_KEEPALIVE_INTERVAL_MS = 15_000L
  const val CALL_ICE_RESTART_DEBOUNCE_MS = 4_000L
  const val CALL_ICE_RESTART_COOLDOWN_MS = 12_000L
  const val CALL_MAX_RECOVERY_WINDOW_MS = 180_000L
  const val CALL_SOCKET_PING_INTERVAL_MS = 6_000L
  const val CALL_SOCKET_PONG_TIMEOUT_MS = 3_000L
  val CALL_RECONNECT_BACKOFF_MS = listOf(500L, 1_000L, 2_000L)
  const val CALL_SIGNAL_MAX_INLINE_SDP_CHARS = 2_800
  const val CALL_SIGNAL_MAX_QUEUE_SIZE = 128
  const val CALL_SIGNAL_FCM_CANDIDATE_THROTTLE_MS = 2_000L

  const val PUSH_HTTP_TIMEOUT_MS = 6_000L

  const val CLOUDINARY_CLOUD_NAME = "mmx0gyph"
  const val CLOUDINARY_UPLOAD_PRESET = "mio_imgbase"
  const val CLOUDINARY_UPLOAD_URL =
    "https://api.cloudinary.com/v1_1/$CLOUDINARY_CLOUD_NAME/image/upload"
  const val CLOUDINARY_UPLOAD_TIMEOUT_MS = 30_000L

  // 24-Hour Stories
  const val STORY_DURATION_MS = 24 * 60 * 60 * 1000L
  const val STORIES_QUERY_LIMIT = 30L
  const val STORY_IMAGE_MAX_DIM = 1440
  const val STORY_GALLERY_ALBUM = "Mio"
  const val STORY_GALLERY_RELATIVE_PATH = "Pictures/Mio"
  val ALLOWED_STORY_EXTENSIONS = setOf("png", "jpg", "jpeg", "gif", "webp", "heic", "heif", "bmp", "avif")
  val ALLOWED_STORY_MIME_TYPES = setOf(
    "image/png",
    "image/jpeg",
    "image/jpg",
    "image/gif",
    "image/webp",
    "image/heic",
    "image/heif",
    "image/bmp",
    "image/avif",
  )
  const val MAX_STORY_LIKES = 500
  const val MAX_STORY_VIEWS_QUERY = 200L
  const val STORY_DELETE_TIMEOUT_MS = 10_000L

  // Voice Notes
  const val VOICE_NOTE_MIN_DURATION_MS = 500L
  const val VOICE_NOTE_MAX_DURATION_MS = 90_000L
  const val VOICE_NOTE_MAX_BYTES = 400_000
  const val VOICE_NOTE_SAMPLE_RATE_HZ = 22_050
  const val VOICE_NOTE_BIT_RATE = 24_000
  const val VOICE_NOTES_DIR = "voice_notes"
  const val VOICE_TAP_LOCK_MAX_MS = 260L
  const val VOICE_SWIPE_SEND_CM = 2
  const val VOICE_AMPLITUDE_POLL_MS = 33L

  // Notifications & Device Login Alerts
  const val NOTIFICATIONS_QUERY_LIMIT = 100L
  const val SESSIONS_QUERY_LIMIT = 20L
  const val LOGIN_ALERT_REOPEN_WINDOW_MS = 60L * 60L * 1000L
  const val MAX_NOTIFICATION_COMMENT_LENGTH = 200
  const val MAX_DEVICE_MODEL_LENGTH = 80
  const val MAX_OS_VERSION_LENGTH = 40
  const val MAX_LOCATION_LABEL_LENGTH = 100
  const val LOCATION_LOOKUP_TIMEOUT_MS = 4_000L
  const val MAX_NOTIFICATION_BADGE_COUNT = 99
}
