package com.lumina.gallery

import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.content.Intent
import android.os.Bundle
import android.os.CancellationSignal
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {
    var externalUri by mutableStateOf<android.net.Uri?>(null); private set
    var backgroundEpoch by mutableIntStateOf(0); private set
    var appUnlocked by mutableStateOf(false)
    internal val photosStartup = GalleryTrace("Lumina:startup grid")
    private var authentication: CancellationSignal? = null
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge()
        if (savedInstanceState == null) photosStartup.start()
        appUnlocked=!(application as LuminaApplication).preferences.getBoolean("app_lock",false)
        acceptIntent(intent)
        setContent { LuminaTheme { LuminaApp(this) } }
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); acceptIntent(intent) }
    override fun onResume() {
        super.onResume()
        window.preferLuminaRefreshRate(display)
    }
    private fun acceptIntent(intent: Intent) { if(intent.action==Intent.ACTION_VIEW && intent.data?.scheme=="content") externalUri=intent.data }
    fun consumedExternal() { externalUri=null }
    fun protectScreen(secure: Boolean) {
        if(secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
    fun authenticate(reason: String, success: ()->Unit, failure: (String)->Unit) {
        if(!(getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isDeviceSecure) { failure("Set up a device screen lock in Android Settings first."); return }
        authentication?.cancel(); authentication=CancellationSignal()
        val prompt=BiometricPrompt.Builder(this).setTitle("Unlock Lumina").setSubtitle(reason)
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL).build()
        prompt.authenticate(authentication!!,mainExecutor,object: BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { authentication=null; success() }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { authentication=null; failure(errString.toString()) }
        })
    }
    override fun onStop() {
        super.onStop()
        (application as LuminaApplication).vault.lock(); backgroundEpoch++
        if((application as LuminaApplication).preferences.getBoolean("app_lock",false)) appUnlocked=false
    }
    override fun onDestroy() { photosStartup.finish(); authentication?.cancel(); super.onDestroy() }
}
