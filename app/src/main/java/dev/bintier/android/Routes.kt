package dev.bintier.android

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavController
import kotlinx.serialization.Serializable

/**
 * 类型化导航目的地。
 *
 * 底部 tab 仍是壳层内的状态切换（保留各自的滚动位置与切换动画），
 * 二级页面走 NavHost：真实的返回栈、系统返回/预测性返回、进程重建后自动恢复，
 * 且路由参数只带 id，不带密钥或 TOML。
 */

/** 壳层：底部五个 tab。 */
@Serializable
data object ShellRoute

@Serializable
data object DetailRoute

@Serializable
data object PerAppRoute

@Serializable
data object NewNetworkRoute

@Serializable
data class EditRoute(val id: String)

@Serializable
data class ShareQrRoute(val netId: String)

@Serializable
data object UpdateRoute

/** 二级页面内部取用，避免层层传回调；未在 NavHost 内时为 null（预览/单测安全）。 */
val LocalNavController = staticCompositionLocalOf<NavController?> { null }

/** 连点同一入口时不重复压栈；路由参数变化仍会更新当前目的地。 */
fun NavController.navigatePage(route: Any) {
    navigate(route) { launchSingleTop = true }
}