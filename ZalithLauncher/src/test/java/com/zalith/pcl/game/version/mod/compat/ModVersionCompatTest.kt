/*
 * ZPCL Launcher —— Zalith Launcher 2 的修改版（非官方）。
 * 上游版权：Copyright (C) 2025 MovTery <movtery228@qq.com> and contributors
 * 本文件为新增文件（2026 年）；修改声明与名称/标识的处理见仓库根目录 NOTICE.md。
 *
 * 本程序为自由软件：你可以依据 GNU 通用公共许可证第 3 版（或更高版本）重新发布
 * 和/或修改它。分发时请保留本声明、上游版权与 LICENSE。
 */

package com.zalith.pcl.game.version.mod.compat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 版本区间判定的回归测试。
 *
 * 这些写法都是从真实的模组 jar 里抄出来的：Fabric 的 `>=1.20 <1.21`、
 * Forge 的 `[1.20,1.21)`、以及各种 `~` / `x` 前缀。判断错的代价是给用户
 * 一堆假红字，所以宁可多写几条用例。
 */
class ModVersionCompatTest {

    private fun ok(constraint: String, version: String) =
        assertEquals("$constraint 应支持 $version", true, ModVersionCompat.evaluate(constraint, version))

    private fun no(constraint: String, version: String) =
        assertEquals("$constraint 不应支持 $version", false, ModVersionCompat.evaluate(constraint, version))

    @Test
    fun `maven 区间`() {
        ok("[1.20,1.21)", "1.20.1")
        ok("[1.20,1.21)", "1.20")
        no("[1.20,1.21)", "1.21")
        no("[1.20,1.21)", "1.19.4")
        ok("[1.20.1]", "1.20.1")
        no("[1.20.1]", "1.20.2")
        ok("[1.20,)", "1.99.9")
        no("(,1.21)", "1.21")
        ok("(,1.21)", "1.20.6")
    }

    @Test
    fun `fabric 比较符`() {
        ok(">=1.20 <1.21", "1.20.4")
        no(">=1.20 <1.21", "1.21")
        no(">=1.20 <1.21", "1.19.2")
        ok(">=1.20.1", "1.21.1")
        no("<1.20", "1.20.1")
        ok("=1.20.1", "1.20.1")
        no("=1.20.1", "1.20.2")
    }

    @Test
    fun `波浪号与通配符`() {
        ok("~1.20", "1.20.6")
        no("~1.20", "1.21")
        ok("^1.20", "1.20.1")
        ok("1.20.x", "1.20.4")
        no("1.20.x", "1.21")
        ok("1.20.*", "1.20.1")
    }

    @Test
    fun `裸版本号当前缀用`() {
        // 不少模组直接写 "1.20"，实际意思是整个 1.20 系
        ok("1.20", "1.20.1")
        no("1.20", "1.21")
        ok("1.20.1", "1.20.1")
        no("1.20.1", "1.20.2")
    }

    @Test
    fun `判断不了时返回 null`() {
        assertNull(ModVersionCompat.evaluate("*", "1.20.1"))
        assertNull(ModVersionCompat.evaluate("${'$'}{file.jarVersion}", "1.20.1"))
        assertNull(ModVersionCompat.evaluate(">=1.20", "24w14a"))
    }
}
