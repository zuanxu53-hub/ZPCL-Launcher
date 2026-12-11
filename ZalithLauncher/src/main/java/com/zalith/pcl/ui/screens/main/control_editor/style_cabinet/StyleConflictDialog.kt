/*
 * Zalith Launcher 2
 * Copyright (C) 2025-2026 MovTery <movtery228@qq.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 * See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/gpl-3.0.txt>.
 */

package com.zalith.pcl.ui.screens.main.control_editor.style_cabinet

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.zalith.pcl.R
import com.zalith.pcl.ui.pcl2.components.PclThreeChoiceDialog

/**
 * 样式操作遇到同 uuid 冲突时的三选对话框
 *
 * 走 PCL 弹窗外壳（[PclThreeChoiceDialog]），不再用 M3 `Surface` + Material 按钮：
 * 编辑器里其它弹窗都是 PCL 那套，这里原本是唯一的 Material 风格，
 * 圆角、阴影、按钮形状都跟旁边对不上。
 *
 * @param title 标题
 * @param message 正文
 * @param primaryText 第一个选项（主按钮）的文本
 * @param secondaryText 第二个选项的文本
 * @param onPrimary 点击第一个选项（如：覆盖现有）
 * @param onSecondary 点击第二个选项（如：独立收藏/独立加入）
 * @param onCancel 取消
 */
@Composable
fun StyleConflictDialog(
    title: String,
    message: String,
    primaryText: String,
    secondaryText: String,
    onPrimary: () -> Unit,
    onSecondary: () -> Unit,
    onCancel: () -> Unit
) {
    PclThreeChoiceDialog(
        title = title,
        content = message,
        firstText = primaryText,
        onFirst = onPrimary,
        secondText = secondaryText,
        onSecond = onSecondary,
        cancelText = stringResource(R.string.generic_cancel),
        onCancel = onCancel,
    )
}
