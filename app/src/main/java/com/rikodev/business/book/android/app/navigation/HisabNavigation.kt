package com.rikodev.business.book.android.app.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SpaceDashboard
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.rikodev.business.book.android.R
import com.rikodev.business.book.android.core.design.HisabColors
import com.rikodev.business.book.android.core.design.HisabMotion
import com.rikodev.business.book.android.core.design.HisabShapes
import com.rikodev.business.book.android.core.design.LocalReduceMotion
import com.rikodev.business.book.android.feature.ai_gateway.AiGatewayScreen
import com.rikodev.business.book.android.feature.analytics_settings.MoreScreen
import com.rikodev.business.book.android.feature.courier.CourierScreen
import com.rikodev.business.book.android.feature.dashboard.DashboardScreen
import com.rikodev.business.book.android.feature.memo.MemoScreen
import com.rikodev.business.book.android.feature.stock_ledger.StockScreen
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

@Serializable data object DashboardRoute
@Serializable data object MemoRoute
@Serializable data object CourierRoute
@Serializable data object StockRoute
@Serializable data object AiRoute
@Serializable data object MoreRoute

private data class TopLevel(val route: Any, val type: KClass<*>, val icon: ImageVector, val label: Int)

private val TOP_LEVEL = listOf(
    TopLevel(DashboardRoute, DashboardRoute::class, Icons.Outlined.SpaceDashboard, R.string.nav_home),
    TopLevel(MemoRoute, MemoRoute::class, Icons.Outlined.ReceiptLong, R.string.nav_memo),
    TopLevel(CourierRoute, CourierRoute::class, Icons.Outlined.LocalShipping, R.string.nav_courier),
    TopLevel(StockRoute, StockRoute::class, Icons.Outlined.Inventory2, R.string.nav_stock),
    TopLevel(AiRoute, AiRoute::class, Icons.Outlined.AutoAwesome, R.string.nav_ai),
    TopLevel(MoreRoute, MoreRoute::class, Icons.Outlined.Tune, R.string.nav_more),
)

@Composable
fun HisabRoot() {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val selected = TOP_LEVEL.indexOfFirst { top -> backStack?.destination?.hasRoute(top.type) == true }.coerceAtLeast(0)
    val reduce = LocalReduceMotion.current

    fun go(route: Any) {
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        containerColor = HisabColors.BgCanvas,
        bottomBar = { HisabBottomBar(selected) { go(TOP_LEVEL[it].route) } },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = DashboardRoute,
            modifier = Modifier.fillMaxSize().padding(padding),
            enterTransition = {
                if (reduce) fadeIn(tween(HisabMotion.ReducedMs))
                else fadeIn(HisabMotion.enter(HisabMotion.StandardMs)) +
                    slideInVertically(HisabMotion.enter(HisabMotion.StandardMs)) { 24 }
            },
            exitTransition = { fadeOut(tween(if (reduce) HisabMotion.ReducedMs else 120, easing = HisabMotion.ExitIn)) },
            popEnterTransition = { fadeIn(tween(if (reduce) HisabMotion.ReducedMs else HisabMotion.StandardMs)) },
            popExitTransition = { fadeOut(tween(if (reduce) HisabMotion.ReducedMs else 120, easing = HisabMotion.ExitIn)) },
        ) {
            composable<DashboardRoute> {
                DashboardScreen(
                    onNewMemo = { go(MemoRoute) },
                    onCourier = { go(CourierRoute) },
                    onStock = { go(StockRoute) },
                    onAi = { go(AiRoute) },
                )
            }
            composable<MemoRoute> { MemoScreen() }
            composable<CourierRoute> { CourierScreen() }
            composable<StockRoute> { StockScreen() }
            composable<AiRoute> { AiGatewayScreen() }
            composable<MoreRoute> { MoreScreen() }
        }
    }
}

/** Bottom bar with a spring-gliding sky pill behind the active item. */
@Composable
private fun HisabBottomBar(selected: Int, onSelect: (Int) -> Unit) {
    val reduce = LocalReduceMotion.current
    Column(Modifier.fillMaxWidth().background(HisabColors.SurfaceCard)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(HisabColors.BorderHairline))
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 6.dp, vertical = 6.dp),
        ) {
            val slot = maxWidth / TOP_LEVEL.size
            val offset by androidx.compose.animation.core.animateDpAsState(
                targetValue = slot * selected,
                animationSpec = if (reduce) tween(HisabMotion.ReducedMs) else HisabMotion.tabSpring(),
                label = "navPill",
            )
            Box(
                Modifier
                    .graphicsLayer { translationX = offset.toPx() }
                    .width(slot)
                    .height(56.dp)
                    .padding(horizontal = 4.dp)
                    .clip(HisabShapes.Control)
                    .background(HisabColors.SkySoftTint),
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                TOP_LEVEL.forEachIndexed { index, item ->
                    val active = index == selected
                    val interaction = remember { MutableInteractionSource() }
                    Column(
                        Modifier
                            .weight(1f)
                            .height(56.dp)
                            .clip(HisabShapes.Control)
                            .clickable(interactionSource = interaction, indication = null) { onSelect(index) },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val tint = if (active) HisabColors.PrimaryAction else HisabColors.TextSecondary
                        Icon(item.icon, null, tint = tint, modifier = Modifier.size(22.dp))
                        Text(
                            stringResource(item.label),
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Shared screen header. */
@Composable
fun ScreenHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

/** Placeholder card for screens whose real content arrives in a later phase. Clearly labeled, never fake logic. */
@Composable
fun PhasePlaceholder(title: String, body: String, phase: String) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title)
        com.rikodev.business.book.android.core.design.components.HairlineCard(Modifier.padding(16.dp).fillMaxWidth()) {
            Column {
                com.rikodev.business.book.android.core.design.components.StatusBadge(
                    phase,
                    com.rikodev.business.book.android.core.design.components.BadgeTone.Info,
                )
                Box(Modifier.height(12.dp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = HisabColors.TextSecondary)
            }
        }
        Box(Modifier.weight(1f).fillMaxWidth().border(0.dp, HisabColors.BgCanvas))
    }
}
