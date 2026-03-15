package com.taskautomation

import android.app.Application
import com.taskautomation.nlp.LocalNlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class TaskAutoApp : Application() {

    lateinit var nlpEngine: LocalNlpEngine
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        nlpEngine = LocalNlpEngine(this)
        // Initialize on IO thread to avoid ANR (ONNX model loading can take a few seconds)
        appScope.launch {
            nlpEngine.initialize()
        }
    }

    override fun onTerminate() {
        super.onTerminate()
        nlpEngine.release()
    }
}
