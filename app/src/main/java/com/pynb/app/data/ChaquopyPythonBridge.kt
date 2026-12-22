package com.pynb.app.data

import android.content.Context
import com.chaquo.python.PyObject
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ChaquopyPythonBridge @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val initMutex = Mutex()
    private var kernelModule: PyObject? = null

    val notebooksDir: File
        get() = File(context.filesDir, "notebooks")

    private val userPkgsDir: File
        get() = File(context.filesDir, "user_pkgs")

    suspend fun ensureModule(): Pair<PyObject, String?> = initMutex.withLock {
        withContext(Dispatchers.IO) {
            val existing = kernelModule
            if (existing != null) {
                return@withContext existing to null
            }
            if (!Python.isStarted()) {
                Python.start(AndroidPlatform(context))
            }
            val py = Python.getInstance()
            val module = py.getModule("pynb_kernel")
            val initJson = module.callAttr(
                "init_kernel",
                notebooksDir.absolutePath,
                userPkgsDir.absolutePath,
            ).toString()
            kernelModule = module
            module to initJson
        }
    }

    suspend fun callExecute(code: String): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("execute_code", code).toString()
        }
    }

    suspend fun callInstallPackage(packageSpec: String): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("install_package", packageSpec).toString()
        }
    }

    suspend fun callInterrupt(): Boolean {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("interrupt_kernel").toBoolean()
        }
    }

    suspend fun callRestart(): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("restart_kernel").toString()
        }
    }

    suspend fun callComplete(code: String, cursorOffset: Int): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("complete_code", code, cursorOffset).toString()
        }
    }

    suspend fun callDiagnostics(code: String): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("check_diagnostics", code).toString()
        }
    }

    suspend fun callRuntimeInfo(): String {
        val (module, _) = ensureModule()
        return withContext(Dispatchers.IO) {
            module.callAttr("get_runtime_info").toString()
        }
    }
}
