package com.abdullahforai

/** JNI bridge to the on-device llama.cpp inference engine. */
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
    external fun generate(prompt: String, maxTokens: Int): String
    external fun release()
}
