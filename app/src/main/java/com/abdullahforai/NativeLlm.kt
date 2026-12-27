package com.abdullahforai

/**
 * JNI boundary for the llama.cpp runtime.
 * The native library is optional until its ABI build has passed on the target device.
 */
object NativeLlm {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("abdullah_native")
            isAvailable()
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    external fun isAvailable(): Boolean
    external fun loadModel(path: String, contextSize: Int): String
    external fun release()
}
