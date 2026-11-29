package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.delay
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.domain.model.RuntimeConfig
import com.example.domain.model.ThemeMode
import com.example.ui.components.GlassNavItem
import com.example.ui.components.LiquidAmbientCanvas
import com.example.ui.components.LiquidGlassBottomBar
import com.example.ui.components.LiquidGlassNavRail
import com.example.ui.components.LocalIsDarkTheme
import com.example.ui.navigation.ChatRoute
import com.example.ui.navigation.LabRoute
import com.example.ui.navigation.ModelsRoute
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.ChatViewModel
import com.example.ui.screens.LabScreen
import com.example.ui.screens.LabViewModel
import com.example.ui.screens.ModelsScreen
import com.example.ui.screens.ModelsViewModel
import com.example.ui.theme.EdgeLlmTheme
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = AppContainer.getInstance(applicationContext)
    setContent {
      val config by
        container.preferences.configFlow.collectAsStateWithLifecycle(initialValue = RuntimeConfig())
      val systemDark = isSystemInDarkTheme()
      val useDark =
        when (config.themeMode) {
          ThemeMode.DARK -> true
          ThemeMode.LIGHT -> false
          ThemeMode.SYSTEM -> systemDark
        }

      var showLaunchSplash by rememberSaveable { mutableStateOf(true) }
      LaunchedEffect(Unit) {
        delay(650L)
        showLaunchSplash = false
      }

      DisposableEffect(useDark) {
        val barStyle =
          if (useDark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
          } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
          }
        enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
        onDispose {}
      }

      EdgeLlmTheme(themeMode = config.themeMode) {
        CompositionLocalProvider(LocalIsDarkTheme provides useDark) {
          Box(modifier = Modifier.fillMaxSize()) {
            EdgeLlmWorkbenchApp(container = container, isDarkTheme = useDark)
            AnimatedVisibility(
              visible = showLaunchSplash,
              exit = fadeOut(animationSpec = tween(380)),
            ) {
              LaunchSplashOverlay(isDarkTheme = useDark)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun LaunchSplashOverlay(isDarkTheme: Boolean) {
  val colors = MaterialTheme.colorScheme
  Box(
    modifier = Modifier.fillMaxSize().background(colors.background),
    contentAlignment = Alignment.Center,
  ) {
    LiquidAmbientCanvas(isDarkTheme = isDarkTheme)
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Text(
        text = "Ciallo～(∠・ω< )⌒★",
        style = MaterialTheme.typography.headlineMedium,
        color = colors.primary,
      )
      Spacer(modifier = Modifier.height(10.dp))
      Text(
        text = "EdgeLLM · 离线端侧推理",
        style = MaterialTheme.typography.bodySmall,
        color = colors.onSurfaceVariant,
      )
    }
  }
}

@Composable
fun EdgeLlmWorkbenchApp(container: AppContainer, isDarkTheme: Boolean) {
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentDest = navBackStackEntry?.destination
  val rootBackdrop = rememberLayerBackdrop()

  val chatViewModel: ChatViewModel = viewModel(factory = ChatViewModel.factory(container))
  val modelsViewModel: ModelsViewModel = viewModel(factory = ModelsViewModel.factory(container))
  val labViewModel: LabViewModel = viewModel(factory = LabViewModel.factory(container))

  fun navigateTo(route: Any) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  val navItems =
    listOf(
      GlassNavItem(
        label = "对话",
        selectedIcon = Icons.Filled.ChatBubble,
        unselectedIcon = Icons.Outlined.ChatBubbleOutline,
        selected = currentDest?.hasRoute(ChatRoute::class) == true,
        testTag = "nav_chat",
        onClick = { navigateTo(ChatRoute) },
      ),
      GlassNavItem(
        label = "模型",
        selectedIcon = Icons.Filled.Folder,
        unselectedIcon = Icons.Outlined.Folder,
        selected = currentDest?.hasRoute(ModelsRoute::class) == true,
        testTag = "nav_models",
        onClick = { navigateTo(ModelsRoute) },
      ),
      GlassNavItem(
        label = "设置",
        selectedIcon = Icons.Filled.Tune,
        unselectedIcon = Icons.Outlined.Tune,
        selected = currentDest?.hasRoute(LabRoute::class) == true,
        testTag = "nav_lab",
        onClick = { navigateTo(LabRoute) },
      ),
    )

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 640.dp
    val bottomGlassClearance = if (useRail) 12.dp else 86.dp

    // Layer 1: Ambient Canvas + Active Screen Content captured by rootBackdrop
    Box(modifier = Modifier.fillMaxSize().layerBackdrop(rootBackdrop)) {
      LiquidAmbientCanvas(isDarkTheme = isDarkTheme)

      Row(modifier = Modifier.fillMaxSize()) {
        if (useRail) {
          androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(0.001f))
        }
        Box(
          modifier =
            Modifier.weight(1f)
              .fillMaxSize()
              .then(if (useRail) Modifier else Modifier)
        ) {
          NavHost(
            navController = navController,
            startDestination = ChatRoute,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable<ChatRoute> {
              ChatScreen(
                viewModel = chatViewModel,
                isDarkTheme = isDarkTheme,
                bottomBarClearance = bottomGlassClearance,
                leftRailClearance = if (useRail) 104.dp else 0.dp,
                onNavigateToModels = { navigateTo(ModelsRoute) },
                onNavigateToLab = { navigateTo(LabRoute) },
              )
            }
            composable<ModelsRoute> {
              ModelsScreen(
                viewModel = modelsViewModel,
                bottomBarClearance = bottomGlassClearance,
                leftRailClearance = if (useRail) 104.dp else 0.dp,
              )
            }
            composable<LabRoute> {
              LabScreen(
                viewModel = labViewModel,
                bottomBarClearance = bottomGlassClearance,
                leftRailClearance = if (useRail) 104.dp else 0.dp,
              )
            }
          }
        }
      }
    }

    // Layer 2: Floating AndroidLiquidGlass Navigation Overlay (sibling above layerBackdrop)
    if (useRail) {
      LiquidGlassNavRail(
        backdrop = rootBackdrop,
        items = navItems,
        isDarkTheme = isDarkTheme,
        modifier = Modifier.align(Alignment.CenterStart),
      )
    } else {
      LiquidGlassBottomBar(
        backdrop = rootBackdrop,
        items = navItems,
        isDarkTheme = isDarkTheme,
        modifier = Modifier.align(Alignment.BottomCenter),
      )
    }
  }
}
