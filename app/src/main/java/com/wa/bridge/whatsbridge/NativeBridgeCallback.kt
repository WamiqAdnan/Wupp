package com.wa.bridge.whatsbridge

/**
 * Callback interface invoked by `libwhatsbridge_rs.so` on a dedicated JVM-attached pump thread
 * whenever `whatsapp-rust` emits a JSON bridge event.
 */
fun interface NativeBridgeCallback {
    fun onJsonEvent(eventType: String, payloadJson: String)

    /**
     * Invoked by `libwhatsbridge_rs.so` with a JSON array of up to 64 batched events
     * (`[{"t":"EVENT_TYPE","p":{...}}, ...]`, Part A2.4).
     */
    fun onJsonEventBatch(batchJson: String) {
        BridgeEventBatchDecoder.dispatch(batchJson, ::onJsonEvent)
    }
}

/**
 * Concrete adapter passed to JNI so `onJsonEventBatch(Ljava/lang/String;)V` is always a real
 * virtual method on the callback object's class, even when callers pass a Kotlin SAM lambda.
 */
internal class NativeBridgeCallbackAdapter(
    private val delegate: NativeBridgeCallback
) : NativeBridgeCallback {
    override fun onJsonEvent(eventType: String, payloadJson: String) {
        delegate.onJsonEvent(eventType, payloadJson)
    }

    override fun onJsonEventBatch(batchJson: String) {
        delegate.onJsonEventBatch(batchJson)
    }
}
