package com.tgspamshield.fakes

import com.tgspamshield.data.telegram.TdRawClient
import com.tgspamshield.data.telegram.TdRawClientFactory
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import org.drinkless.tdlib.TdApi

class FakeTdRawClient : TdRawClient, TdRawClientFactory {

    class PendingQuery internal constructor(
        val query: TdApi.Function<*>,
        private val onResult: (TdApi.Object) -> Unit,
        private val onException: ((Throwable) -> Unit)?,
        private val fallbackExceptionHandler: ((Throwable) -> Unit)?,
    ) {
        fun complete(result: TdApi.Object) {
            onResult(result)
        }

        fun fail(error: Throwable) {
            onException?.invoke(error) ?: fallbackExceptionHandler?.invoke(error)
        }
    }

    private data class AsyncHandlerEntry(
        val predicate: (TdApi.Function<*>) -> Boolean,
        val handler: (PendingQuery) -> Unit,
    )

    private val _sentQueries = Collections.synchronizedList(mutableListOf<TdApi.Function<*>>())
    val sentQueries: List<TdApi.Function<*>>
        get() = synchronized(_sentQueries) { _sentQueries.toList() }

    private val typeHandlers = ConcurrentHashMap<Class<out TdApi.Function<*>>, (TdApi.Function<*>) -> TdApi.Object>()
    private val asyncHandlers = CopyOnWriteArrayList<AsyncHandlerEntry>()

    @Volatile
    var dynamicResponder: ((TdApi.Function<*>) -> TdApi.Object?)? = null

    @Volatile
    private var updateHandler: ((TdApi.Object) -> Unit)? = null

    @Volatile
    private var exceptionHandler: ((Throwable) -> Unit)? = null

    private val _createCount = AtomicInteger(0)
    val createCount: Int
        get() = _createCount.get()

    private val _closeCount = AtomicInteger(0)
    val closeCount: Int
        get() = _closeCount.get()

    @Volatile
    var isClosed: Boolean = false
        private set

    override fun create(
        updateHandler: (TdApi.Object) -> Unit,
        exceptionHandler: (Throwable) -> Unit,
    ): TdRawClient {
        _createCount.incrementAndGet()
        this.updateHandler = updateHandler
        this.exceptionHandler = exceptionHandler
        isClosed = false
        return this
    }

    override fun send(
        query: TdApi.Function<*>,
        onResult: (TdApi.Object) -> Unit,
        onException: ((Throwable) -> Unit)?,
    ) {
        _sentQueries.add(query)

        val pending = PendingQuery(
            query = query,
            onResult = onResult,
            onException = onException,
            fallbackExceptionHandler = exceptionHandler,
        )

        try {
            val asyncMatch = asyncHandlers.lastOrNull { it.predicate(query) }
            if (asyncMatch != null) {
                asyncMatch.handler(pending)
                return
            }

            val typedHandler = typeHandlers[query::class.java]
            if (typedHandler != null) {
                onResult(typedHandler(query))
                return
            }

            val dynamicResult = dynamicResponder?.invoke(query)
            if (dynamicResult != null) {
                onResult(dynamicResult)
                return
            }

            val defaultResult = defaultResponseFor(query)
            if (defaultResult != null) {
                onResult(defaultResult)
                return
            }

            onResult(TdApi.Error(404, "No fake handler for ${query::class.java.simpleName}"))
        } catch (t: Throwable) {
            onException?.invoke(t) ?: exceptionHandler?.invoke(t)
        }
    }

    override fun close() {
        _closeCount.incrementAndGet()
        isClosed = true
    }

    fun pushUpdate(update: TdApi.Object) {
        val handler = checkNotNull(updateHandler) {
            "FakeTdRawClient.create() must be called before pushUpdate()"
        }
        handler(update)
    }

    fun pushException(error: Throwable) {
        val handler = checkNotNull(exceptionHandler) {
            "FakeTdRawClient.create() must be called before pushException()"
        }
        handler(error)
    }

    fun clearSentQueries() {
        synchronized(_sentQueries) {
            _sentQueries.clear()
        }
    }

    inline fun <reified T : TdApi.Function<*>> queriesOfType(): List<T> =
        sentQueries.filterIsInstance<T>()

    fun <T : TdApi.Function<*>> registerHandler(
        queryClass: Class<T>,
        handler: (T) -> TdApi.Object,
    ) {
        @Suppress("UNCHECKED_CAST")
        typeHandlers[queryClass] = handler as (TdApi.Function<*>) -> TdApi.Object
    }

    inline fun <reified T : TdApi.Function<*>> registerHandler(
        noinline handler: (T) -> TdApi.Object,
    ) {
        registerHandler(T::class.java, handler)
    }

    fun <T : TdApi.Function<*>> registerAsyncHandler(
        queryClass: Class<T>,
        handler: (T, PendingQuery) -> Unit,
    ) {
        @Suppress("UNCHECKED_CAST")
        asyncHandlers.add(
            AsyncHandlerEntry(
                predicate = { queryClass.isInstance(it) },
                handler = { pending -> handler(pending.query as T, pending) },
            ),
        )
    }

    inline fun <reified T : TdApi.Function<*>> registerAsyncHandler(
        noinline handler: (T, PendingQuery) -> Unit,
    ) {
        registerAsyncHandler(T::class.java, handler)
    }

    fun onQueryAsync(
        predicate: (TdApi.Function<*>) -> Boolean,
        handler: (PendingQuery) -> Unit,
    ) {
        asyncHandlers.add(AsyncHandlerEntry(predicate = predicate, handler = handler))
    }

    fun clearHandlers() {
        typeHandlers.clear()
        asyncHandlers.clear()
        dynamicResponder = null
    }

    private fun defaultResponseFor(query: TdApi.Function<*>): TdApi.Object? = when (query) {
        is TdApi.SetTdlibParameters,
        is TdApi.SetAuthenticationPhoneNumber,
        is TdApi.CheckAuthenticationCode,
        is TdApi.CheckAuthenticationPassword,
        is TdApi.SetMessageSenderBlockList,
        is TdApi.DeleteChatHistory,
        is TdApi.DeleteChat,
        is TdApi.SetChatNotificationSettings,
        is TdApi.AddChatToList,
        is TdApi.LeaveChat,
        is TdApi.SetUserPrivacySettingRules,
        is TdApi.LogOut,
        is TdApi.Close,
        -> TdApi.Ok()
        else -> null
    }
}
