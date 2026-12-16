package com.replica.core.common

import kotlinx.coroutines.test.TestDispatcher

/** 测试实现：全部落到同一个测试 dispatcher。仅测试源集可见。 */
class TestAppDispatchers(private val dispatcher: TestDispatcher) : AppDispatchers {
    override val io: TestDispatcher get() = dispatcher
    override val default: TestDispatcher get() = dispatcher
    override val main: TestDispatcher get() = dispatcher
}
