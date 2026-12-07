package com.tgspamshield.data.telegram

import org.drinkless.tdlib.Client
import org.drinkless.tdlib.TdApi

class TdLibException(
    val code: Int,
    val errorMessage: String,
) : Exception("TDLib error ($code): $errorMessage")

interface TdRawClient {
    fun send(
        query: TdApi.Function<*>,
        onResult: (TdApi.Object) -> Unit,
        onException: ((Throwable) -> Unit)? = null,
    )

    fun close() {}
}

fun interface TdRawClientFactory {
    fun create(
        updateHandler: (TdApi.Object) -> Unit,
        exceptionHandler: (Throwable) -> Unit,
    ): TdRawClient
}

object NativeTdRawClientFactory : TdRawClientFactory {
    override fun create(
        updateHandler: (TdApi.Object) -> Unit,
        exceptionHandler: (Throwable) -> Unit,
    ): TdRawClient {
        try {
            Client.execute(TdApi.SetLogVerbosityLevel(1))
        } catch (e: LinkageError) {
            throw e
        } catch (_: Throwable) {
            // Non-fatal if verbosity level cannot be configured before client creation.
        }

        val client = Client.create(
            { obj ->
                if (obj != null) {
                    updateHandler(obj)
                }
            },
            { ex ->
                if (ex != null) {
                    exceptionHandler(ex)
                }
            },
            { ex ->
                if (ex != null) {
                    exceptionHandler(ex)
                }
            },
        )

        return object : TdRawClient {
            override fun send(
                query: TdApi.Function<*>,
                onResult: (TdApi.Object) -> Unit,
                onException: ((Throwable) -> Unit)?,
            ) {
                client.send(
                    query,
                    { result ->
                        if (result != null) {
                            onResult(result)
                        }
                    },
                    { ex ->
                        if (ex != null) {
                            onException?.invoke(ex) ?: exceptionHandler(ex)
                        }
                    },
                )
            }
        }
    }
}
