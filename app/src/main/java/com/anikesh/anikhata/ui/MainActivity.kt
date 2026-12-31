package com.anikesh.anikhata.ui

import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.anikesh.anikhata.App
import com.anikesh.anikhata.t
import java.time.LocalDate

/** Whether the PIN screen is up. Starts locked whenever a PIN is set. */
object Lock {
    var locked by mutableStateOf(App.prefs.pinHash.isNotEmpty())
    var leftAt = 0L
    const val GRACE_MS = 60_000L
}

class MainActivity : ComponentActivity() {
    private var day = LocalDate.now()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val dark = when (App.prefs.theme) { "dark" -> true; "light" -> false; else -> isSystemInDarkTheme() }
            LaunchedEffect(dark) {
                val c = android.graphics.Color.TRANSPARENT
                val style = if (dark) SystemBarStyle.dark(c) else SystemBarStyle.light(c, c)
                enableEdgeToEdge(style, style)
            }
            val secure = App.prefs.blockScreenshots
            LaunchedEffect(secure) {
                if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE) else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            }
            AppTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root(this) } }
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) Lock.leftAt = SystemClock.elapsedRealtime()
    }

    override fun onStart() {
        super.onStart()
        if (App.prefs.pinHash.isNotEmpty() && Lock.leftAt > 0 && SystemClock.elapsedRealtime() - Lock.leftAt > Lock.GRACE_MS) Lock.locked = true
        // Left open overnight: "today" has moved on.
        if (day != LocalDate.now()) { day = LocalDate.now(); App.repo.changed() }
    }

    val canUseFingerprint: Boolean get() = Build.VERSION.SDK_INT >= 29 && getSystemService(BiometricManager::class.java)?.canAuthenticate() == BiometricManager.BIOMETRIC_SUCCESS

    fun askFingerprint(onOk: () -> Unit) {
        if (Build.VERSION.SDK_INT < 29) return
        BiometricPrompt.Builder(this).setTitle(t("Open AniKhata", "AniKhata खोलें"))
            .setNegativeButton(t("Use PIN", "पिन डालें"), mainExecutor) { _, _ -> }.build()
            .authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) = onOk()
            })
    }
}

@Composable
fun Root(activity: MainActivity?) {
    // What was being typed is kept while the PIN screen covers it.
    val holder = rememberSaveableStateHolder()
    when {
        App.prefs.ownerName.isEmpty() -> Welcome()
        Lock.locked -> LockScreen(activity)
        App.prefs.phone.isEmpty() -> Welcome()
        else -> holder.SaveableStateProvider("app") { Screens(rememberNavController(), activity) }
    }
}

@Composable
fun Screens(nav: NavHostController, activity: MainActivity?, start: String = "today") {
    val tabs = listOf(
        Triple("today", t("Day book", "रोज़नामचा"), Icons.Filled.Today),
        Triple("customers", t("Customers", "ग्राहक"), Icons.Filled.People),
        Triple("reports", t("Reports", "रिपोर्ट"), Icons.Filled.BarChart),
        Triple("settings", t("Settings", "सेटिंग"), Icons.Filled.Settings),
    )
    val entry by nav.currentBackStackEntryAsState()
    val bar: @Composable () -> Unit = {
        NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
            tabs.forEach { (route, label, icon) ->
                NavigationBarItem(entry?.destination?.route == route, {
                    nav.navigate(route) { popUpTo("today") { saveState = true }; launchSingleTop = true; restoreState = true }
                }, { Icon(icon, null) }, label = { Text(label) })
            }
        }
    }
    val back: () -> Unit = { nav.popBackStack() }
    val go: (String) -> Unit = { nav.navigate(it) }
    NavHost(nav, start) {
        composable("today") { DayBook(go, bar) }
        composable("customers") { CustomerList(go, bar) }
        composable("reports") { Reports(go, bar) }
        composable("settings") { SettingsHome(go, bar) }
        composable("customer/{id}") { CustomerScreen(it.arguments!!.getString("id")!!, go, back) }
        composable("customer-new") { CustomerForm("", back) { id -> nav.navigate("customer/$id") { popUpTo("customer-new") { inclusive = true } } } }
        composable("customer-edit/{id}") { CustomerForm(it.arguments!!.getString("id")!!, back) { nav.popBackStack() } }
        composable("pick-customer") { PickCustomer(go, back) }
        composable("loan-new/{customer}") { LoanForm("", it.arguments!!.getString("customer")!!, back) { id -> nav.navigate("loan/$id") { popUpTo("loan-new/{customer}") { inclusive = true } } } }
        composable("loan-edit/{id}") { LoanForm(it.arguments!!.getString("id")!!, "", back) { nav.popBackStack() } }
        composable("loan/{id}") { LoanScreen(it.arguments!!.getString("id")!!, go, back) }
        composable("collect/{loan}?date={date}") { e ->
            CollectForm(e.arguments!!.getString("loan")!!, "", e.arguments!!.getString("date"), back) { id -> nav.navigate("receipt/$id") { popUpTo("collect/{loan}?date={date}") { inclusive = true } } }
        }
        composable("receipt-edit/{id}") { CollectForm("", it.arguments!!.getString("id")!!, null, back) { nav.popBackStack() } }
        composable("receipt/{id}") { ReceiptScreen(it.arguments!!.getString("id")!!, go, back) }
        composable("close/{loan}") { CloseForm(it.arguments!!.getString("loan")!!, back) }
        composable("payments") { AllPayments(go, back) }
        composable("reminders") { Reminders(go, back) }
        composable("export/{customer}") { ExportScreen(it.arguments!!.getString("customer")!!, back) }
        composable("export-all") { ExportScreen("", back) }
        composable("profile") { ProfileForm(back) }
        composable("security") { Security(activity, back) }
        composable("backup") { BackupScreen(back) }
        composable("collectors") { Collectors(back) }
        composable("about") { About(back) }
    }
}
