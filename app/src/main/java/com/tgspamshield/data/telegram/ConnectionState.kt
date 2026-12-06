package com.tgspamshield.data.telegram

enum class ConnectionState {
    WAITING_FOR_NETWORK,
    CONNECTING_TO_PROXY,
    CONNECTING,
    UPDATING,
    CONNECTED,
}
