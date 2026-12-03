package com.example.core.notifications

/**
 * Tracks whether Mio is foregrounded and which chat conversation (if any) is open
 * so incoming push notifications stay quiet when the user is already viewing that thread.
 */
object ActiveChatTracker {
  @Volatile
  var isAppForegrounded: Boolean = false
    private set

  @Volatile
  var activeChatId: String? = null
    private set

  fun setAppForegrounded(foregrounded: Boolean) {
    isAppForegrounded = foregrounded
  }

  fun setActiveChatId(chatId: String?) {
    activeChatId = chatId?.takeIf { it.isNotBlank() }
  }

  fun shouldSuppressMessageNotification(chatId: String): Boolean {
    return isAppForegrounded && activeChatId == chatId && chatId.isNotBlank()
  }
}
