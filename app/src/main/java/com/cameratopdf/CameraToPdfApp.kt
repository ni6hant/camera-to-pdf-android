package com.cameratopdf

import android.app.Application
import com.cameratopdf.di.AppContainer
import kotlinx.coroutines.launch

class CameraToPdfApp : Application() {

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Startup recovery: clear staging files and orphaned page folders.
        container.applicationScope.launch {
            runCatching { container.repository.cleanupOrphans() }
        }
    }
}
