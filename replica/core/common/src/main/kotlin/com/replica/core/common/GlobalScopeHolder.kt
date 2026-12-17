package com.replica.core.common

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers

/**
 * 应用级协程作用域（复刻文档第 2 节：原版 `XyApplication` 有一个 app 级 scope）。
 *
 * 只在“比单个界面活得久”的一次性收尾里用（例如退出播放器时落一次播放位置），
 * 业务逻辑一律走 ViewModel/Repository 自己的作用域。
 */
object GlobalScopeHolder {
    val appScope: CoroutineScope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
}