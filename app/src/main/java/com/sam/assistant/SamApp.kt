package com.sam.assistant

import android.app.Application
import com.google.firebase.Firebase
import com.google.firebase.appcheck.appCheck
import com.google.firebase.appcheck.recaptcha.RecaptchaAppCheckProviderFactory
import com.google.firebase.initialize

/** Turns on App Check before anything uses Firebase, so only this app can use the project's Gemini. */
class SamApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // The site key only names the app to reCAPTCHA; it is not a secret. A failure here must not stop Bixby.
        runCatching {
            Firebase.initialize(context = this)
            Firebase.appCheck.installAppCheckProviderFactory(
                RecaptchaAppCheckProviderFactory.getInstance("6Le1hlUuAAAAAG-nYWH8OARLmdIu-SmnnEY-GUUD"))
        }.onFailure { android.util.Log.w("Bixby", "App Check did not start", it) }
    }
}
