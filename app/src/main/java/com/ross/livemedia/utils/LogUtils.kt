package com.ross.livemedia.utils

import android.util.Log
import com.ross.livemedia.BuildConfig

class Logger(private val tag: String) {

    fun info(message: String) {
        if (BuildConfig.DEBUG) {
            Log.i(tag, message)
        }
    }

    fun e(message: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e(tag, message, throwable)
        } else {
            Log.e(tag, message)
        }
    }
}
