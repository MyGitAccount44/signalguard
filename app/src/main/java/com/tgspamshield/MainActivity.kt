package com.tgspamshield

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.tgspamshield.domain.messaging.TelegramChatKind
import com.tgspamshield.service.AndroidAllowedMessageNotifier
import com.tgspamshield.sms.AndroidIncomingSmsNotifier
import com.tgspamshield.ui.common.copyUriToShareCache
import com.tgspamshield.ui.navigation.ShieldApp
import com.tgspamshield.ui.navigation.SmsDeepLink
import com.tgspamshield.ui.navigation.TelegramDeepLink
import com.tgspamshield.ui.theme.TgSpamShieldTheme
import java.io.File

data class SharedMediaItem(
    val filePath: String,
    val mimeType: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
)

data class PendingSharePayload(
    val text: String? = null,
    val mediaFilePath: String? = null,
    val mimeType: String? = null,
    val fileName: String? = null,
    val fileSizeBytes: Long? = null,
    val mediaItems: List<SharedMediaItem> = emptyList(),
) {
    val allMediaItems: List<SharedMediaItem>
        get() = if (mediaItems.isNotEmpty()) {
            mediaItems
        } else if (!mediaFilePath.isNullOrBlank()) {
            listOf(
                SharedMediaItem(
                    filePath = mediaFilePath,
                    mimeType = mimeType,
                    fileName = fileName,
                    fileSizeBytes = fileSizeBytes,
                ),
            )
        } else {
            emptyList()
        }
}

class MainActivity : ComponentActivity() {

    private var pendingSmsDeepLink by mutableStateOf<SmsDeepLink?>(null)
    private var pendingTelegramDeepLink by mutableStateOf<TelegramDeepLink?>(null)
    private var pendingSharePayload by mutableStateOf<PendingSharePayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            pendingSmsDeepLink = parseSmsDeepLink(intent)
            pendingTelegramDeepLink = parseTelegramDeepLink(intent)
            if (pendingSmsDeepLink == null && pendingTelegramDeepLink == null) {
                pendingSharePayload = parseShareIntent(intent, contentResolver, cacheDir)
            }
        }
        val container = (application as ShieldApplication).container
        setContent {
            val settings by container.settingsRepository.settings.collectAsState()
            TgSpamShieldTheme(
                colorTheme = settings.colorTheme,
                themeMode = settings.themeMode,
                messageTextSizeSp = settings.messageTextSizeSp,
                messageCornerRadiusDp = settings.messageCornerRadiusDp,
                chatBackgroundPattern = settings.chatBackgroundPattern,
                customWallpaperPath = settings.customWallpaperPath,
                gradientBubblesEnabled = settings.gradientBubblesEnabled,
            ) {
                ShieldApp(
                    container = container,
                    pendingSmsDeepLink = pendingSmsDeepLink,
                    onConsumeSmsDeepLink = { pendingSmsDeepLink = null },
                    pendingTelegramDeepLink = pendingTelegramDeepLink,
                    onConsumeTelegramDeepLink = { pendingTelegramDeepLink = null },
                    pendingSharePayload = pendingSharePayload,
                    onConsumeSharePayload = { pendingSharePayload = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val smsDeepLink = parseSmsDeepLink(intent)
        val telegramDeepLink = parseTelegramDeepLink(intent)
        if (smsDeepLink != null) {
            pendingSmsDeepLink = smsDeepLink
        }
        if (telegramDeepLink != null) {
            pendingTelegramDeepLink = telegramDeepLink
        }
        if (smsDeepLink == null && telegramDeepLink == null) {
            parseShareIntent(intent, contentResolver, cacheDir)?.let { payload ->
                pendingSharePayload = payload
            }
        }
    }
}

internal fun parseTelegramDeepLink(intent: Intent?): TelegramDeepLink? {
    if (intent == null) return null
    if (!intent.hasExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID)) {
        return null
    }
    val chatId = intent.getLongExtra(
        AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_CHAT_ID,
        0L,
    )
    if (chatId == 0L) return null
    val title = intent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_TITLE)
        .orEmpty()
        .trim()
    val peerUserId = intent.getLongExtra(
        AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_PEER_ID,
        0L,
    ).takeIf { it > 0L }
    val kindName = intent.getStringExtra(AndroidAllowedMessageNotifier.EXTRA_OPEN_TG_KIND)
    val kind = TelegramChatKind.entries.firstOrNull { it.name == kindName }
        ?: TelegramChatKind.PRIVATE
    return TelegramDeepLink(
        chatId = chatId,
        title = title,
        peerUserId = peerUserId,
        kind = kind,
    )
}

internal fun parseSmsDeepLink(intent: Intent?): SmsDeepLink? {
    if (intent == null) return null

    if (
        intent.hasExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_THREAD_ID) ||
        intent.hasExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_ADDRESS)
    ) {
        val threadId = intent.getLongExtra(
            AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_THREAD_ID,
            0L,
        )
        val address = intent.getStringExtra(AndroidIncomingSmsNotifier.EXTRA_OPEN_SMS_ADDRESS)
            .orEmpty()
            .trim()
        if (threadId > 0L || address.isNotEmpty()) {
            return SmsDeepLink(threadId = threadId, address = address)
        }
    }

    if (intent.action == Intent.ACTION_SEND || intent.action == Intent.ACTION_SENDTO) {
        val data = intent.data
        val scheme = data?.scheme?.lowercase()
        if (scheme in SMS_URI_SCHEMES) {
            val ssp = data?.schemeSpecificPart.orEmpty()
            val queryIndex = ssp.indexOf('?')
            val rawRecipient = if (queryIndex >= 0) ssp.substring(0, queryIndex) else ssp
            val address = Uri.decode(rawRecipient.removePrefix("//")).trim()

            val queryString = if (queryIndex >= 0) ssp.substring(queryIndex + 1) else ""
            val queryBody = extractQueryParam(queryString, "body").orEmpty()
            val draft = intent.getStringExtra("sms_body")?.takeIf { it.isNotEmpty() }
                ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotEmpty() }
                ?: queryBody

            return SmsDeepLink(
                threadId = 0L,
                address = address,
                draft = draft,
            )
        }
    }

    return null
}

private val SMS_URI_SCHEMES = setOf("sms", "smsto", "mms", "mmsto")

private fun extractQueryParam(queryString: String, targetKey: String): String? {
    if (queryString.isEmpty()) return null
    return queryString.split('&').firstNotNullOfOrNull { param ->
        val eqIndex = param.indexOf('=')
        if (eqIndex > 0) {
            val key = Uri.decode(param.substring(0, eqIndex))
            if (key.equals(targetKey, ignoreCase = true)) {
                Uri.decode(param.substring(eqIndex + 1))
            } else {
                null
            }
        } else {
            null
        }
    }
}

internal fun parseShareIntent(
    intent: Intent?,
    contentResolver: ContentResolver,
    cacheDir: File,
): PendingSharePayload? {
    if (intent == null) return null
    val action = intent.action
    if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null
    if (intent.data?.scheme?.lowercase() in SMS_URI_SCHEMES) return null

    val rawText = intent.getStringExtra(Intent.EXTRA_TEXT)
        ?: intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        ?: intent.getStringArrayListExtra(Intent.EXTRA_TEXT)?.firstOrNull()
    val trimmedText = rawText?.trim()?.takeIf { it.isNotEmpty() }
    val rawSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)
        ?: intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString()
    val trimmedSubject = rawSubject?.trim()?.takeIf { it.isNotEmpty() }

    if (action == Intent.ACTION_SEND_MULTIPLE) {
        val streamUris = extractStreamUris(intent)
        val combinedText = when {
            trimmedText != null && trimmedSubject != null &&
                !trimmedText.contains(trimmedSubject, ignoreCase = true) ->
                "$trimmedSubject\n$trimmedText"
            trimmedText != null -> trimmedText
            trimmedSubject != null && streamUris.isEmpty() -> trimmedSubject
            else -> null
        }
        val copiedItems = streamUris.mapNotNull { uri ->
            copyUriToShareCache(
                contentResolver = contentResolver,
                uri = uri,
                cacheDir = cacheDir,
                fallbackMimeType = intent.type,
            )?.let { copied ->
                SharedMediaItem(
                    filePath = copied.file.absolutePath,
                    mimeType = copied.mimeType,
                    fileName = copied.file.name,
                    fileSizeBytes = copied.sizeBytes,
                )
            }
        }
        if (copiedItems.isNotEmpty()) {
            val first = copiedItems.first()
            return PendingSharePayload(
                text = combinedText,
                mediaFilePath = first.filePath,
                mimeType = first.mimeType,
                fileName = first.fileName,
                fileSizeBytes = first.fileSizeBytes,
                mediaItems = copiedItems,
            )
        }
        if (combinedText != null) {
            return PendingSharePayload(
                text = combinedText,
                mediaFilePath = null,
                mimeType = intent.type?.takeIf { it.isNotBlank() } ?: "text/plain",
            )
        }
        return null
    }

    val streamUri = extractStreamUri(intent)
    val combinedText = when {
        trimmedText != null && trimmedSubject != null &&
            !trimmedText.contains(trimmedSubject, ignoreCase = true) ->
            "$trimmedSubject\n$trimmedText"
        trimmedText != null -> trimmedText
        trimmedSubject != null && streamUri == null -> trimmedSubject
        else -> null
    }

    if (streamUri != null) {
        val copied = copyUriToShareCache(
            contentResolver = contentResolver,
            uri = streamUri,
            cacheDir = cacheDir,
            fallbackMimeType = intent.type,
        )
        if (copied != null) {
            return PendingSharePayload(
                text = combinedText,
                mediaFilePath = copied.file.absolutePath,
                mimeType = copied.mimeType,
                fileName = copied.file.name,
                fileSizeBytes = copied.sizeBytes,
            )
        }
    }

    if (combinedText != null) {
        return PendingSharePayload(
            text = combinedText,
            mediaFilePath = null,
            mimeType = intent.type?.takeIf { it.isNotBlank() } ?: "text/plain",
        )
    }

    return null
}

private fun extractStreamUri(intent: Intent): Uri? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(Intent.EXTRA_STREAM)
    }
}

private fun extractStreamUris(intent: Intent): List<Uri> {
    val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
    }
    if (!list.isNullOrEmpty()) return list
    val single = extractStreamUri(intent)
    if (single != null) return listOf(single)
    val clipData = intent.clipData ?: return emptyList()
    return buildList {
        for (i in 0 until clipData.itemCount) {
            clipData.getItemAt(i)?.uri?.let(::add)
        }
    }
}
