package com.avans.rentacar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.tooling.preview.Preview
import com.avans.rentacar.account.LogInScreen
import com.avans.rentacar.account.RegisterScreen
import com.avans.rentacar.api.Api
import com.avans.rentacar.api.ApiError
import com.avans.rentacar.api.Page
import com.avans.rentacar.api.rememberTokenStore
import com.avans.rentacar.cars.Car
import com.avans.rentacar.cars.CarQuery
import com.avans.rentacar.cars.MyCarsScreen
import com.avans.rentacar.detail.CarDetailScreen
import com.avans.rentacar.reserve.ReserveScreen
import com.avans.rentacar.search.CarSearchScreen
import com.avans.rentacar.components.AppShell
import com.avans.rentacar.components.Destination
import com.avans.rentacar.components.StatTile
import com.avans.rentacar.gallery.ComponentGallery
import com.avans.rentacar.start.IntroScreen
import com.avans.rentacar.start.WelcomeScreen
import com.avans.rentacar.theme.AcidTheme
import com.avans.rentacar.theme.ThemeMode
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.jetbrains.compose.reload.DevelopmentEntryPoint

private val Destinations = listOf(
    Destination("find", "find"),
    Destination("bookings", "bookings"),
    Destination("cars", "my cars"),
    Destination("insights", "insights"),
    Destination("account", "account"),
)

/** Where the app is. No navigation library: one state in [App]. */
sealed interface Screen {
    data object Intro : Screen
    data object Welcome : Screen
    data object CarSearch : Screen
    data object CreateAccount : Screen
    data object LogIn : Screen
    data object MyCars : Screen
    /** [back] is where "Back" goes: Welcome or Car search. */
    data class CarDetail(val id: Int, val back: Screen) : Screen
    data class Reserve(val car: CarDetail) : Screen
}

/** Where the intro goes: logged in straight to Car search, otherwise Welcome. */
fun afterIntro(loggedIn: Boolean): Screen = if (loggedIn) Screen.CarSearch else Screen.Welcome

@Composable
@Preview
@DevelopmentEntryPoint
fun App() {
    // shortcut: the mode is not remembered across launches yet, store it on the device with Account settings
    var mode by remember { mutableStateOf(ThemeMode.System) }
    var screen by remember { mutableStateOf<Screen>(Screen.Intro) }
    // Where a visitor goes after logging in: the page that asked for the account, otherwise Car search.
    var afterLogIn by remember { mutableStateOf<Screen>(Screen.CarSearch) }
    val toWelcome = { afterLogIn = Screen.CarSearch; screen = Screen.Welcome }
    val tokens = rememberTokenStore()
    val api = remember { Api(store = tokens) }
    val needsAccount = { target: Screen ->
        if (api.token == null) {
            afterLogIn = target
            screen = Screen.LogIn
        } else {
            screen = target
        }
    }
    val scope = rememberCoroutineScope()
    var loginNotice by remember { mutableStateOf<String?>(null) }
    api.onSessionExpired = {
        loginNotice = "Your session expired. Log in again."
        screen = Screen.LogIn
    }
    // Checked while the intro plays; the intro waits at most 2 seconds more for a slow server.
    val loginCheck = remember { scope.async { api.checkLogin() } }
    val loggedIn = {
        loginNotice = null
        screen = afterLogIn
        afterLogIn = Screen.CarSearch
    }
    // Welcome's cars and count; it shows without them when the server can't be reached.
    var welcomeCars by remember { mutableStateOf<Page<Car>?>(null) }
    LaunchedEffect(api) {
        welcomeCars = try { api.cars(CarQuery(), limit = 14) } catch (e: ApiError) { null }
    }

    when (val s = screen) {
        Screen.Intro -> AcidTheme(mode) {
            IntroScreen(onFinish = {
                scope.launch {
                    val ok = withTimeoutOrNull(2000) { loginCheck.await() } ?: (api.token != null)
                    if (screen == Screen.Intro) screen = afterIntro(ok)
                }
            })
        }
        Screen.Welcome -> AcidTheme(mode) {
            WelcomeScreen(
                cars = welcomeCars?.items.orEmpty(),
                total = welcomeCars?.total,
                onCar = { screen = Screen.CarDetail(it, Screen.Welcome) },
                onBrowse = { screen = Screen.CarSearch },
                onCreateAccount = { screen = Screen.CreateAccount },
                onLogIn = { screen = Screen.LogIn },
            )
        }
        Screen.CarSearch -> AcidTheme(mode) {
            CarSearch(api, mode, { mode = it }, onCar = { screen = Screen.CarDetail(it, Screen.CarSearch) }, onBack = toWelcome.takeIf { api.token == null }, onMyCars = { needsAccount(Screen.MyCars) })
        }
        Screen.MyCars -> AcidTheme(mode) { MyCars(api, onFind = { screen = Screen.CarSearch }) }
        Screen.CreateAccount -> AcidTheme(mode) { RegisterScreen(api, loggedIn, onLogIn = { screen = Screen.LogIn }, onBack = toWelcome) }
        Screen.LogIn -> AcidTheme(mode) { LogInScreen(api, loginNotice, loggedIn, onCreateAccount = { screen = Screen.CreateAccount }, onBack = toWelcome) }
        is Screen.CarDetail -> AcidTheme(mode) {
            // shortcut: there is no "Manage" yet; pass it once the owner's pages exist
            CarDetailScreen(api, s.id, onBack = { screen = s.back }, onReserve = { needsAccount(Screen.Reserve(s)) })
        }
        is Screen.Reserve -> AcidTheme(mode) { ReserveScreen(api, s.car.id, onBack = { screen = s.car }) }
    }
}

/** Car search as a visitor. Until they are built, the other tabs show the component gallery. */
@Composable
private fun CarSearch(api: Api, mode: ThemeMode, onModeChange: (ThemeMode) -> Unit, onCar: (Int) -> Unit, onBack: (() -> Unit)?, onMyCars: () -> Unit) {
    var tab by remember { mutableStateOf("find") }
    AppShell(
        destinations = Destinations,
        selected = tab,
        onSelect = { if (it == "cars") onMyCars() else tab = it },
        sidebarFooter = { StatTile("bonus points", "1,240") },
    ) {
        if (tab == "find") CarSearchScreen(api, onCar, onBack)
        else ComponentGallery(mode, onModeChange)
    }
}

/** My cars: the tab is shown with its own page; the other tabs are still to come, so they go back to Find. */
@Composable
private fun MyCars(api: Api, onFind: () -> Unit) {
    AppShell(
        destinations = Destinations,
        selected = "cars",
        onSelect = { if (it != "cars") onFind() },
    ) {
        MyCarsScreen(api)
    }
}
