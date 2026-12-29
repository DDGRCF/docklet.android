package dev.ddgrcf.docklet.groups

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View

/** 与主应用 DockletHaptics 保持一致的分层触觉反馈。 */
internal object GroupHaptics {
    /** 轻量机械滴答：开关、勾选、菜单选项、返回、关闭与行切换。 */
    fun tick(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    /** 清脆主点击：打开群聊、进入子面板、新建、发送、回到底部。 */
    fun click(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
    }

    /** 正向确认脉冲：创建/保存群聊、保存分工、应用成员或邀请配置。 */
    fun confirm(view: View) {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        view.performHapticFeedback(code)
    }

    /** 较重震动：停止群讨论、删除群聊、替换已绑定会话。 */
    fun heavy(view: View) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }
}
