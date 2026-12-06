package com.tgspamshield.domain.model

enum class UserType {
    REGULAR,
    BOT,
    DELETED,
    UNKNOWN,
}

data class UserProfile(
    val id: Long,
    val firstName: String,
    val lastName: String = "",
    val username: String? = null,
    val phoneNumber: String? = null,
    val type: UserType = UserType.REGULAR,
    val isContact: Boolean = false,
    val isMutualContact: Boolean = false,
    val isSupport: Boolean = false,
) {
    val displayName: String
        get() = listOf(firstName.trim(), lastName.trim())
            .filter { it.isNotEmpty() }
            .joinToString(" ")
            .ifEmpty { username?.let { "@$it" } ?: "User $id" }
}
