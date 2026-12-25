package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import org.json.JSONObject

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    error: Throwable,
    operationType: OperationType,
    path: String?,
) {
    val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
    val payload = JSONObject().apply {
        put("error", error.message ?: error::class.java.simpleName)
        put("operationType", operationType.value)
        put("path", path ?: "")
        put("userId", user?.uid ?: "")
        put("isSignedIn", user != null)
    }
    Log.e("FirestoreError", payload.toString(), error)
}
