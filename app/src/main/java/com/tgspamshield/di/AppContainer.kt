package com.tgspamshield.di

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

interface AppContainer {
    val appContext: Context
    val applicationScope: CoroutineScope
    fun close()
}

class DefaultAppContainer(
    context: Context,
    mainDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : AppContainer {
    override val appContext: Context = context.applicationContext
    override val applicationScope: CoroutineScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    override fun close() {
        applicationScope.cancel()
    }
}
