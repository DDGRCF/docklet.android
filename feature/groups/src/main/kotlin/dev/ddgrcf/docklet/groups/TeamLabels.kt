package dev.ddgrcf.docklet.groups

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource

@Composable
internal fun teamLabel(key: String): String {
    val res = when (key) {
        "edit" -> R.string.team_edit
        "delete" -> R.string.team_delete
        "fact" -> R.string.team_fact
        "personal" -> R.string.team_personal
        "task" -> R.string.team_task
        "experience" -> R.string.team_experience
        "decision" -> R.string.team_decision
        "role" -> R.string.team_role
        "plan" -> R.string.team_plan
        "reminder" -> R.string.team_reminder
        "rule" -> R.string.team_rule
        "approve" -> R.string.team_approve
        "revoke" -> R.string.team_revoke
        "pause" -> R.string.team_pause
        "resume" -> R.string.team_resume
        "run" -> R.string.team_run
        "restore" -> R.string.team_restore
        "pending" -> R.string.team_pending
        "active" -> R.string.team_active
        "paused" -> R.string.team_paused
        "done" -> R.string.team_done
        "revoked" -> R.string.team_revoked
        "expired" -> R.string.team_expired
        "once" -> R.string.team_once
        "daily" -> R.string.team_daily
        "weekdays" -> R.string.team_weekdays
        "weekly" -> R.string.team_weekly
        "interval" -> R.string.team_interval
        "success" -> R.string.team_success
        "failure" -> R.string.team_failure
        "manual" -> R.string.team_manual
        "team" -> R.string.team_team
        "auto" -> R.string.team_auto
        "interrupted" -> R.string.team_interrupted
        "amended" -> R.string.team_amended
        "stopped" -> R.string.team_stopped
        "timeout" -> R.string.team_timeout
        "limit" -> R.string.team_limit
        "member_changed" -> R.string.team_member_changed
        "human" -> R.string.team_human
        "create" -> R.string.team_create
        else -> return key
    }
    return stringResource(res)
}
