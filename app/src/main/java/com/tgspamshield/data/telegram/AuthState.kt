package com.tgspamshield.data.telegram

import com.tgspamshield.domain.model.UserProfile

sealed interface AuthState {
    data object Uninitialized : AuthState
    data object WaitingTdlibParameters : AuthState
    data object WaitPhoneNumber : AuthState
    data class WaitCode(val phoneNumber: String? = null, val codeHint: String? = null) : AuthState
    data class WaitPassword(val passwordHint: String = "") : AuthState
    data class Ready(val currentUser: UserProfile? = null) : AuthState
    data object LoggingOut : AuthState
    data object Closed : AuthState
    data class Error(val message: String, val code: Int? = null) : AuthState
}
