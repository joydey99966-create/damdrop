package com.damdrop.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.damdrop.app.ui.add.AddProductScreen
import com.damdrop.app.ui.detail.ProductDetailScreen
import com.damdrop.app.ui.home.HomeScreen
import com.damdrop.app.ui.settings.SettingsScreen
import com.damdrop.app.ui.theme.DamDropTheme
import java.util.Locale

class MainActivity : ComponentActivity() {

    private val notifPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    /** In-app language (Bangla/English) without AppCompat. Applied immediately via recreate(). */
    override fun attachBaseContext(newBase: Context) {
        val lang = Prefs.language(newBase)
        val ctx = if (lang == "en" || lang == "bn") {
            val config = Configuration(newBase.resources.configuration)
            config.setLocale(Locale(lang))
            newBase.createConfigurationContext(config)
        } else newBase
        super.attachBaseContext(ctx)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val openProductId = intent?.getLongExtra(Constants.EXTRA_PRODUCT_ID, -1L) ?: -1L
        val openAdd = intent?.getBooleanExtra(Constants.EXTRA_OPEN_ADD, false) == true

        setContent {
            var themeOverride by remember { mutableStateOf(Prefs.theme(this@MainActivity)) }
            val dark = when (themeOverride) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }

            DamDropTheme(darkTheme = dark) {
                val nav = rememberNavController()

                LaunchedEffect(Unit) {
                    when {
                        openProductId > 0L -> nav.navigate("product/$openProductId")
                        openAdd -> nav.navigate("add")
                    }
                }

                NavHost(navController = nav, startDestination = "home") {
                    composable("home") {
                        HomeScreen(
                            onAddProduct = { nav.navigate("add") },
                            onOpenProduct = { id -> nav.navigate("product/$id") },
                            onReselectPrice = { id -> nav.navigate("reselect/$id") },
                            onOpenSettings = { nav.navigate("settings") },
                        )
                    }
                    composable("add") {
                        AddProductScreen(
                            onCancel = { nav.popBackStack() },
                            onProductSaved = { id -> nav.popBackStack(); nav.navigate("product/$id") },
                        )
                    }
                    composable(
                        route = "reselect/{${Constants.RESELECT_PRODUCT_ID_ARG}}",
                        arguments = listOf(navArgument(Constants.RESELECT_PRODUCT_ID_ARG) { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong(Constants.RESELECT_PRODUCT_ID_ARG) ?: return@composable
                        AddProductScreen(
                            reselectProductId = id,
                            onCancel = { nav.popBackStack() },
                            onProductSaved = { saved -> nav.popBackStack(); nav.navigate("product/$saved") },
                        )
                    }
                    composable(
                        route = "product/{id}",
                        arguments = listOf(navArgument("id") { type = NavType.LongType }),
                    ) { entry ->
                        val id = entry.arguments?.getLong("id") ?: return@composable
                        ProductDetailScreen(productId = id, onBack = { nav.popBackStack() }, onReselectPrice = { pid -> nav.navigate("reselect/$pid") })
                    }
                    composable("settings") {
                        SettingsScreen(onBack = { nav.popBackStack() }, onThemeChanged = { themeOverride = it })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val pid = intent.getLongExtra(Constants.EXTRA_PRODUCT_ID, -1L)
        val add = intent.getBooleanExtra(Constants.EXTRA_OPEN_ADD, false)
        if (pid > 0L || add) recreate()
    }
}
